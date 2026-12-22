package com.omnidroid.app.shared.game.viewmodel

import com.omnidroid.app.shared.game.MotionControls
import com.omnidroid.app.shared.game.MicrophoneAccess
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import android.os.SystemClock
import com.omnidroid.app.shared.gamecrash.GameSessionMarker
import android.content.Context
import android.text.format.Formatter
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.omnidroid.BuildConfig
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.settings.SettingsManager
import com.omnidroid.app.shared.game.ShaderChooser
import com.omnidroid.app.shared.game.view.GLRetroGameViewWrapper
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.app.shared.game.view.LibretroDroidBridge
import com.omnidroid.app.shared.game.view.VulkanRetroView
import com.omnidroid.app.shared.rumble.RumbleManager
import com.omnidroid.app.shared.settings.HDModeQuality
import com.omnidroid.common.coroutines.MutableStateProperty
import com.omnidroid.common.coroutines.launchOnState
import com.omnidroid.common.view.disableTouchEvents
import com.omnidroid.lib.core.CoreDownloadProgress
import com.omnidroid.lib.core.CoreVariable
import com.omnidroid.lib.core.CoreVariablesManager
import com.omnidroid.lib.game.GameLoader
import com.omnidroid.lib.game.GameLoaderError
import com.omnidroid.lib.game.GameLoaderException
import com.omnidroid.lib.core.CoreAssets
import com.omnidroid.lib.library.metaSystemID
import com.omnidroid.lib.graphics.VulkanDetector
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.savesync.GameFrameSpeedPreferences
import com.omnidroid.lib.storage.RomFiles
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.GLRetroViewData
import com.omnidroid.libretrodroid.ImmersiveMode
import com.omnidroid.libretrodroid.Variable
import com.omnidroid.libretrodroid.VirtualFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

@OptIn(FlowPreview::class)
class GameViewModelRetroGameView(
    private val appContext: Context,
    private val system: GameSystem,
    private val systemCoreConfig: SystemCoreConfig,
    private val settingsManager: SettingsManager,
    private val coreVariablesManager: CoreVariablesManager,
    private val sideEffects: GameViewModelSideEffects,
    private val rumbleManager: RumbleManager,
    private val scope: CoroutineScope,
) : DefaultLifecycleObserver {
    sealed interface GameState {
        data object Uninitialized : GameState

        /** [progress] goes from 0 to 1, or is null while there is nothing to measure. */
        data class Loading(
            val message: String,
            val progress: Float? = null,
        ) : GameState

        data class Loaded(
            val gameData: GameLoader.GameData,
            val retroViewData: GLRetroViewData,
        ) : GameState

        data object Ready : GameState
    }

    private val gameState: MutableStateFlow<GameState> = MutableStateFlow(GameState.Uninitialized)

    private val retroGameViewFlow = MutableStateFlow<IRetroGameView?>(null)
    var retroGameView: IRetroGameView? by MutableStateProperty(retroGameViewFlow)
    private val _frameSpeed = MutableStateFlow(1f)
    val frameSpeed = _frameSpeed.asStateFlow()
    private val frameSpeedPreferences = GameFrameSpeedPreferences(appContext)
    private var rendererSettingsGuard: RendererSettingsGuard? = null
    private var requestedConsoleLayout: ConsoleScreenLayout? = null
    private var consoleLayoutView: IRetroGameView? = null
    private var secondaryOptions = emptyMap<String, CoreVariable>()
    private var originalScreenOptions = emptyMap<String, CoreVariable>()

    @Volatile
    var raCoreOptionValidator: ((key: String, value: String) -> Boolean)? = null

    fun currentGameData(): GameLoader.GameData? =
        when (val state = gameState.value) {
            is GameState.Loaded -> state.gameData
            else -> loadedGameDataSnapshot
        }

    @Volatile
    private var loadedGameDataSnapshot: GameLoader.GameData? = null

    // Short steps are skipped to avoid flicker, but progress must come through while it keeps changing.
    fun getGameState(): Flow<GameState> =
        gameState.debounce { if (it is GameState.Loading && it.progress != null) 0L else LOADING_DEBOUNCE_MS }

    fun setFrameSpeed(multiplier: Float) {
        val view = retroGameView ?: return
        view.frameSpeed = multiplier
        _frameSpeed.value = view.frameSpeed
    }

    fun setLoadingForNative(message: String) {
        gameState.value = GameState.Loading(message)
    }

    fun setCoreDownloadProgress(progress: CoreDownloadProgress) {
        gameState.value = coreDownloadState(progress)
    }

    fun setReadyForNative() {
        gameState.value = GameState.Ready
    }

    suspend fun initialize(
        applicationContext: Context,
        game: Game,
        systemCoreConfig: SystemCoreConfig,
        gameLoader: GameLoader,
        requestLoadSave: Boolean,
    ) {
        val currentState = gameState.value
        if (currentState != GameState.Uninitialized) return

        val autoSaveEnabled = settingsManager.autoSave()
        val filter = settingsManager.screenFilter()
        val hdMode = settingsManager.hdMode()
        val hdModeQuality = settingsManager.hdModeQuality()
        val lowLatencyAudio = settingsManager.lowLatencyAudio()
        val enableRumble = settingsManager.enableRumble()
        val directLoad = settingsManager.allowDirectGameLoad()
        val enableImmersiveMode = settingsManager.enableImmersiveMode()

        val enableMicrophone = systemCoreConfig.supportsMicrophone && MicrophoneAccess.isGranted(applicationContext)

        val loadingStatesFlow =
            gameLoader.load(
                applicationContext,
                game,
                requestLoadSave && autoSaveEnabled,
                systemCoreConfig,
                directLoad,
            )

        loadingStatesFlow
            .flowOn(Dispatchers.IO)
            .catch {
                Timber.e(it, "Unable to load the game")
                val error = (it as? GameLoaderException)?.error ?: GameLoaderError.Generic
                if (error is GameLoaderError.MissingAssets || error is GameLoaderError.CoreUninstalled) {
                    sideEffects.requestConsoleSetup(getErrorMessage(error))
                } else {
                    sideEffects.requestFailureFinish(getErrorMessage(error), error)
                }
            }
            .debounce { if (it.hasProgress()) 0L else LOADING_DEBOUNCE_MS }
            .collect { loadingState ->
                gameState.value =
                    if (loadingState is GameLoader.LoadingState.Ready) {
                        Timber.i("Setting state to loaded")
                        if (loadingState.gameData.quickSaveData != null) GameSessionMarker.markAutosaveLoaded(appContext)
                        val retroViewData =
                            buildRetroViewData(
                                applicationContext,
                                systemCoreConfig,
                                loadingState.gameData,
                                hdMode,
                                hdModeQuality,
                                filter,
                                lowLatencyAudio,
                                enableRumble,
                                enableMicrophone,
                                enableImmersiveMode,
                            )
                        GameState.Loaded(
                            gameData = loadingState.gameData,
                            retroViewData = retroViewData,
                        )
                    } else {
                        getLoadingState(loadingState)
                    }
            }
    }

    fun createRetroView(
        context: Context,
        lifecycle: LifecycleOwner,
    ): Pair<GameLoader.GameData, IRetroGameView> {
        val (gameData, viewData) =
            run {
                val currentState = gameState.value
                if (currentState !is GameState.Loaded) throw IllegalStateException("Game is not loaded.")
                loadedGameDataSnapshot = currentState.gameData
                currentState.gameData to currentState.retroViewData
            }

        rendererSettingsGuard = RendererSettingsGuard(gameData.coreVariables.asList())

        val isVulkanPreferred = isVulkanRequested(gameData)
        if (isVulkanPreferred && !VulkanDetector.isVulkanSupported(context)) {
            handleRetroViewError(GLRetroView.ERROR_VULKAN_UNAVAILABLE)
        }

        val retroView: IRetroGameView =
            if (isVulkanPreferred) {
                Timber.i("Initializing VulkanRetroView for core ${systemCoreConfig.coreID.coreName}")
                VulkanRetroView(context, viewData).apply {
                    isFocusable = false
                    isFocusableInTouchMode = false
                }
            } else {
                Timber.i("Initializing GLRetroView for core ${systemCoreConfig.coreID.coreName}")
                GLRetroGameViewWrapper(
                    GLRetroView(context, viewData).apply {
                        isFocusable = false
                        isFocusableInTouchMode = false
                    },
                )
            }

        // Framework touch is disabled for all systems. Touchscreen consoles (NDS/3DS) receive
        // stylus input via GameTouchInput, which supports a second finger while
        // virtual buttons are held. GLRetroView.onTouchEvent only handles the primary pointer.
        retroView.disableTouchEvents()

        if (systemCoreConfig.coreID == CoreID.MGBA) {
            runCatching {
                LibretroDroidBridge.enableMotionSensors(retroView.asView(), lifecycle.lifecycle)
                MotionControls.applyStickMode(context)
            }.onFailure { Timber.w(it, "Could not enable GBA motion sensors") }
        }

        // Apply after addObserver: LibretroDroid.create() (ON_CREATE) always resets frameSpeed to 1.
        lifecycle.lifecycle.addObserver(retroView)

        if (system.fastForwardSupport) {
            retroView.frameSpeed = frameSpeedPreferences.get(gameData.game.id)
        }

        if (BuildConfig.DEBUG) {
            runCatching {
                printRetroVariables(retroView)
            }
        }

        retroGameViewFlow.value = retroView
        if (ConsoleScreenLayout.forCore(systemCoreConfig.coreID) != null) {
            scope.launch {
                retroView.getGLRetroEvents().first { it is GLRetroView.GLRetroEvents.FrameRendered }
                if (retroGameView === retroView) {
                    consoleLayoutView = retroView
                    secondaryOptions = emptyMap()
                    originalScreenOptions = emptyMap()
                    applyConsoleScreenLayout(retroView, requestedConsoleLayout)
                }
            }
        }
        _frameSpeed.value = retroView.frameSpeed
        gameState.value = GameState.Ready

        return gameData to retroView
    }

    private fun isVulkanRequested(gameData: GameLoader.GameData): Boolean =
        RendererSettingsGuard.requestsVulkan(gameData.coreVariables.asList())

    suspend fun retroGameViewFlow() =
        retroGameViewFlow
            .filterNotNull()
            .first()

    suspend fun waitRetroGameViewInitialized() {
        retroGameViewFlow()
    }

    suspend inline fun <reified T> waitGLEvent() {
        val retroView = retroGameViewFlow()
        retroView.getGLRetroEvents()
            .filterIsInstance<T>()
            .first()
    }

    private fun buildRetroViewData(
        appContext: Context,
        systemCoreConfig: SystemCoreConfig,
        gameData: GameLoader.GameData,
        hdMode: Boolean,
        hdModeQuality: HDModeQuality,
        screenFilter: String,
        lowLatencyAudio: Boolean,
        requestRumble: Boolean,
        requestMicrophone: Boolean,
        enableImmersiveMode: Boolean,
    ): GLRetroViewData {
        return GLRetroViewData(appContext).apply {
            coreFilePath = gameData.coreLibrary

            when (val gameFiles = gameData.gameFiles) {
                is RomFiles.Standard -> {
                    gameFilePath = gameFiles.files.first().absolutePath
                }

                is RomFiles.Virtual -> {
                    gameVirtualFiles = gameFiles.files.map { VirtualFile(it.filePath, it.fd) }
                }
            }

            systemDirectory = gameData.systemDirectory.absolutePath
            savesDirectory = gameData.savesDirectory.absolutePath
            val validator = raCoreOptionValidator
            val allowedInitialVars =
                if (validator != null) {
                    gameData.coreVariables.filter { validator(it.key, it.value) }
                } else {
                    gameData.coreVariables.asList()
                }
            variables = allowedInitialVars.map { Variable(it.key, it.value) }.toTypedArray()
            saveRAMState = gameData.saveRAMData
            shader =
                ShaderChooser.getShaderForSystem(
                    appContext,
                    hdMode,
                    hdModeQuality,
                    screenFilter,
                    GameSystem.findById(gameData.game.systemId),
                )
            preferLowLatencyAudio = lowLatencyAudio && !systemCoreConfig.forceStandardAudioBuffer
            rumbleEventsEnabled = requestRumble
            skipDuplicateFrames = systemCoreConfig.skipDuplicateFrames
            allowFrameCatchUp = systemCoreConfig.allowFrameCatchUp
            nonBlockingVulkanPresent = systemCoreConfig.nonBlockingVulkanPresent
            asyncVulkanPresentation = systemCoreConfig.asyncVulkanPresentation
            enableMicrophone = requestMicrophone
            immersiveMode = buildImmersiveModeConfiguration(enableImmersiveMode)
        }
    }

    private fun buildImmersiveModeConfiguration(enableImmersiveMode: Boolean): ImmersiveMode? {
        return if (enableImmersiveMode) {
            ImmersiveMode(blendFactor = 0.05f)
        } else {
            null
        }
    }

    private fun GameLoader.LoadingState.hasProgress() =
        this is GameLoader.LoadingState.DownloadingCore || this is GameLoader.LoadingState.PreparingGame

    private fun getLoadingState(loadingState: GameLoader.LoadingState): GameState.Loading =
        when (loadingState) {
            is GameLoader.LoadingState.DownloadingCore -> coreDownloadState(loadingState.progress)
            is GameLoader.LoadingState.PreparingGame ->
                GameState.Loading(
                    appContext.getString(R.string.game_loading_preparing_game_percent, loadingState.percent),
                    loadingState.percent / 100f,
                )
            else -> GameState.Loading(appContext.getString(R.string.game_loading_preparing_game))
        }

    private fun coreDownloadState(progress: CoreDownloadProgress): GameState.Loading {
        val name = progress.coreID.coreDisplayName
        val downloaded = Formatter.formatShortFileSize(appContext, progress.downloadedBytes)
        if (progress.totalBytes <= 0L) {
            return GameState.Loading(appContext.getString(R.string.game_loading_download_core_size, name, downloaded))
        }
        val total = Formatter.formatShortFileSize(appContext, progress.totalBytes)
        return GameState.Loading(
            appContext.getString(R.string.game_loading_download_core_progress, name, downloaded, total),
            (progress.downloadedBytes.toFloat() / progress.totalBytes).coerceIn(0f, 1f),
        )
    }

    private fun printRetroVariables(retroGameView: IRetroGameView) {
        scope.launch {
            // Some cores do not immediately call SET_VARIABLES so we might need to wait a little bit
            delay(1.seconds)
            retroGameView.getVariables()?.forEach {
                Timber.i("Libretro variable: $it")
            }
        }
    }

    override fun onCreate(owner: LifecycleOwner) {
        super.onCreate(owner)

        owner.launchOnState(Lifecycle.State.STARTED) {
            initializeRetroGameViewErrorsFlow()
        }

        owner.launchOnState(Lifecycle.State.RESUMED) {
            initializeCoreVariablesFlow()
        }

        owner.launchOnState(Lifecycle.State.RESUMED) {
            initializeRumbleFlow()
        }

        owner.launchOnState(Lifecycle.State.STARTED) {
            initializeCoreMessagesFlow()
        }
    }

    private suspend fun initializeCoreVariablesFlow() {
        try {
            waitRetroGameViewInitialized()
            val options = coreVariablesManager.getOptionsForCore(system.id, systemCoreConfig)
            updateCoreVariables(options)
        } catch (e: Exception) {
            Timber.e(e)
        }
    }

    private suspend fun initializeRumbleFlow() {
        val retroGameView = retroGameViewFlow()
        val rumbleEvents = retroGameView.getRumbleEvents()
        rumbleManager.collectAndProcessRumbleEvents(systemCoreConfig, rumbleEvents)
    }

    private suspend fun initializeCoreMessagesFlow() {
        retroGameViewFlow().getCoreMessages().collect { message ->
            val text = message.text.trim()
            val now = SystemClock.elapsedRealtime()
            // Cores can repeat a warning every frame.
            val shownAt = shownCoreMessages.put(text, now)
            if (text.isNotEmpty() && (shownAt == null || now - shownAt > CORE_MESSAGE_REPEAT_MS)) {
                sideEffects.showToast(text)
            }
        }
    }

    private val shownCoreMessages = mutableMapOf<String, Long>()

    private suspend fun initializeRetroGameViewErrorsFlow() {
        retroGameViewFlow().getGLRetroErrors()
            .catch { Timber.e(it, "Exception in GLRetroErrors. Ironic.") }
            .collect { handleRetroViewError(it) }
    }

    private fun updateCoreVariables(options: List<CoreVariable>) {
        val update = rendererSettingsGuard?.filter(options)
        if (update?.notifyDeferredChange == true) {
            sideEffects.showToast(appContext.getString(R.string.game_toast_renderer_change_deferred))
        }
        val validator = raCoreOptionValidator
        val candidateVariables = update?.applicable ?: options
        val filteredVariables =
            if (validator != null) {
                candidateVariables.filter { opt ->
                    val ok = validator(opt.key, opt.value)
                    if (!ok) {
                        sideEffects.showToast(
                            appContext.getString(R.string.ra_hardcore_blocked_core_option, opt.key, opt.value),
                        )
                    }
                    ok
                }
            } else {
                candidateVariables
            }
        if (secondaryOptions.isNotEmpty()) {
            originalScreenOptions = originalScreenOptions +
                filteredVariables.filter { it.key in secondaryOptions }.associateBy { it.key }
        }
        val updatedVariables =
            filteredVariables
                .map { secondaryOptions[it.key] ?: it }
                .map { Variable(it.key, it.value) }
                .toTypedArray()

        updatedVariables.forEach {
            Timber.i("Updating core variable: ${it.key} ${it.value}")
        }

        retroGameView?.updateVariables(*updatedVariables)
    }

    internal fun setConsoleScreenLayout(layout: ConsoleScreenLayout?) {
        requestedConsoleLayout = layout
        val view = consoleLayoutView?.takeIf { it === retroGameView } ?: return
        applyConsoleScreenLayout(view, layout)
    }

    private fun applyConsoleScreenLayout(
        view: IRetroGameView,
        layout: ConsoleScreenLayout?,
    ) {
        if (layout == null) {
            if (secondaryOptions.isEmpty()) return
            secondaryOptions = emptyMap()
            val restore = originalScreenOptions.values.toList()
            originalScreenOptions = emptyMap()
            updateCoreVariables(restore)
            return
        }
        val options = layout.options.associateBy { it.key }
        if (options == secondaryOptions) return
        val addedKeys = options.keys - secondaryOptions.keys
        val savedOptions =
            if (addedKeys.isEmpty()) {
                emptyMap()
            } else {
                view.getVariables().orEmpty()
                    .mapNotNull { variable ->
                        val key = variable.key ?: return@mapNotNull null
                        val value = variable.value ?: return@mapNotNull null
                        if (key in addedKeys) key to CoreVariable(key, value) else null
                    }.toMap()
            }
        val restore = originalScreenOptions.values.filter { it.key !in options }
        originalScreenOptions = originalScreenOptions.filterKeys { it in options } + savedOptions
        secondaryOptions = options
        view.updateVariables(*(restore + layout.options).map { Variable(it.key, it.value) }.toTypedArray())
    }

    fun applyCoreVariables(options: List<CoreVariable>) {
        if (options.isEmpty()) return
        updateCoreVariables(options)
    }

    fun refreshCoreVariables() {
        scope.launch {
            try {
                val options = coreVariablesManager.getOptionsForCore(system.id, systemCoreConfig)
                updateCoreVariables(options)
            } catch (e: Exception) {
                Timber.e(e)
            }
        }
    }

    private fun handleRetroViewError(errorCode: Int) {
        Timber.e("Error in GLRetroView $errorCode")
        val gameLoaderError =
            when (errorCode) {
                GLRetroView.ERROR_GL_NOT_COMPATIBLE -> GameLoaderError.GLIncompatible
                GLRetroView.ERROR_LOAD_GAME -> GameLoaderError.LoadGame
                GLRetroView.ERROR_LOAD_LIBRARY -> GameLoaderError.LoadCore
                GLRetroView.ERROR_SERIALIZATION -> GameLoaderError.Saves
                GLRetroView.ERROR_VULKAN_UNAVAILABLE -> GameLoaderError.VulkanUnavailable
                else -> GameLoaderError.Generic
            }

        if (gameLoaderError is GameLoaderError.VulkanUnavailable && switchToOpenGl()) return

        scope.launch {
            if ((gameLoaderError is GameLoaderError.LoadGame || gameLoaderError is GameLoaderError.LoadCore) &&
                CoreAssets.hasAssets(systemCoreConfig.coreID) && !CoreAssets.isReady(appContext, systemCoreConfig.coreID)
            ) {
                sideEffects.requestConsoleSetup(getErrorMessage(GameLoaderError.MissingAssets(systemCoreConfig.coreID)))
            } else {
                sideEffects.requestFailureFinish(getErrorMessage(gameLoaderError), gameLoaderError)
            }
        }
    }

    /** Vulkan drivers vary a lot. Most emulators can draw with OpenGL instead, so use that from now on. */
    private fun switchToOpenGl(): Boolean {
        if (switchingToOpenGl) return true
        val option = RendererSettingsGuard.openGlOption(systemCoreConfig) ?: return false
        // Already tried: this emulator asks for Vulkan whatever the setting says.
        if (currentGameData()?.let(::isVulkanRequested) != true) return false
        switchingToOpenGl = true
        scope.launch(Dispatchers.IO) {
            Timber.w("Vulkan is unavailable for ${systemCoreConfig.coreID.coreName}; switching to OpenGL")
            // The game starts again in a new process, so the setting has to be on disk first.
            SharedPreferencesHelper
                .getSharedPreferences(appContext)
                .edit()
                .putString(CoreVariablesManager.computeSharedPreferenceKey(option.key, system.id.dbname), option.value)
                .commit()
            sideEffects.requestRelaunch(
                appContext.getString(
                    R.string.game_vulkan_fallback,
                    appContext.getString(system.metaSystemID().titleResId),
                ),
            )
        }
        return true
    }

    private var switchingToOpenGl = false

    fun getErrorMessage(gameError: GameLoaderError): String {
        val message =
            when (gameError) {
                is GameLoaderError.MissingAssets -> appContext.getString(
                    R.string.game_missing_assets_message,
                    appContext.getString(system.metaSystemID().titleResId),
                )
                is GameLoaderError.CoreUninstalled -> appContext.getString(R.string.game_core_uninstalled_message)
                is GameLoaderError.GLIncompatible -> {
                    appContext.getString(R.string.game_loader_error_gl_incompatible)
                }
                is GameLoaderError.VulkanUnavailable -> {
                    appContext.getString(R.string.game_loader_error_vulkan)
                }
                is GameLoaderError.Generic -> {
                    appContext.getString(R.string.game_loader_error_generic)
                }
                is GameLoaderError.LoadCore -> {
                    appContext.getString(com.omnidroid.ext.R.string.game_loader_error_load_core)
                }
                is GameLoaderError.LoadGame -> {
                    appContext.getString(R.string.game_loader_error_load_game)
                }
                is GameLoaderError.Saves -> {
                    appContext.getString(R.string.game_loader_error_save)
                }
                is GameLoaderError.UnsupportedArchitecture -> {
                    appContext.getString(R.string.game_loader_error_unsupported_architecture)
                }
                is GameLoaderError.MissingBiosFiles -> {
                    appContext.getString(
                        R.string.game_loader_error_missing_bios,
                        appContext.getString(system.metaSystemID().titleResId),
                        gameError.missingFiles.joinToString(", ") { it.substringAfterLast('/') },
                    )
                }
                is GameLoaderError.NotEnoughSpace -> {
                    appContext.getString(
                        R.string.game_loader_error_not_enough_space,
                        Formatter.formatShortFileSize(appContext, gameError.requiredBytes),
                    )
                }
                is GameLoaderError.WaitingForWifi ->
                    gameError.downloadBytes?.let {
                        appContext.getString(
                            R.string.game_loader_error_wifi_only_size,
                            Formatter.formatShortFileSize(appContext, it),
                        )
                    } ?: appContext.getString(R.string.game_loader_error_wifi_only)
                is GameLoaderError.ArchiveError -> {
                    gameError.reason
                }
            }

        return message
    }

    private companion object {
        const val LOADING_DEBOUNCE_MS = 200L
        const val CORE_MESSAGE_REPEAT_MS = 60_000L
    }
}
