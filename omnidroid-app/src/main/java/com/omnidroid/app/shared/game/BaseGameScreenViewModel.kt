package com.omnidroid.app.shared.game
import kotlinx.coroutines.CancellationException
import com.omnidroid.app.tv.shared.TVHelper
import java.io.IOException
import android.graphics.Bitmap
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.channels.Channel
import com.omnidroid.lib.savesync.GameSpeed
import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.game.GameService
import com.omnidroid.app.mobile.feature.settings.SettingsManager
import com.omnidroid.app.shared.cheats.GameCheatsController
import com.omnidroid.app.shared.game.backend.libretro.LibretroBackendSession
import com.omnidroid.app.shared.game.rewind.GameRewindController
import com.omnidroid.app.shared.game.rewind.RewindMemory
import com.omnidroid.app.shared.game.rewind.RewindUnavailable
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.app.shared.game.viewmodel.GameViewModelInput
import com.omnidroid.app.shared.game.viewmodel.GameViewModelRetroGameView
import com.omnidroid.app.shared.game.viewmodel.GameViewModelSaves
import com.omnidroid.app.shared.game.viewmodel.GameViewModelSideEffects
import com.omnidroid.app.shared.game.viewmodel.GameViewModelTilt
import com.omnidroid.app.shared.game.viewmodel.GameViewModelTouchControls
import com.omnidroid.app.shared.game.viewmodel.ConsoleScreenLayout
import com.omnidroid.app.shared.input.InputDeviceManager
import com.omnidroid.app.shared.ra.PreparedRaContent
import com.omnidroid.app.shared.ra.RaContentResolverDelegate
import com.omnidroid.app.shared.ra.RetroAchievementsCoordinator
import com.omnidroid.app.shared.ra.awaitConnectionReturned
import com.omnidroid.app.shared.rumble.RumbleManager
import com.omnidroid.app.shared.settings.ControllerConfigsManager
import com.omnidroid.app.shared.settings.HapticFeedbackMode
import com.omnidroid.common.longAnimationDuration
import com.omnidroid.lib.backend.BackendCapabilities
import com.omnidroid.lib.backend.BackendID
import com.omnidroid.lib.backend.BackendSession
import com.omnidroid.lib.backend.ConsoleBackendRegistry
import com.omnidroid.lib.controller.ControllerConfig
import com.omnidroid.lib.core.CoreVariablesManager
import com.omnidroid.lib.game.GameLoader
import com.omnidroid.lib.game.GameLoaderException
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.ra.HardcoreBlockReason
import com.omnidroid.lib.ra.HardcoreDecision
import com.omnidroid.lib.ra.HardcorePolicy
import com.omnidroid.lib.ra.RaApiException
import com.omnidroid.lib.ra.RaCoreCatalog
import com.omnidroid.lib.ra.RaCoreResolution
import com.omnidroid.lib.ra.RaGameInfo
import com.omnidroid.lib.ra.RaGameLoader
import com.omnidroid.lib.ra.RaLoadProblem
import com.omnidroid.lib.ra.RaLoadStatus
import com.omnidroid.lib.ra.RaPauseDecision
import com.omnidroid.lib.ra.RetroAchievementsEngine
import com.omnidroid.lib.ra.RetroAchievementsEvent
import com.omnidroid.lib.saves.SavesManager
import com.omnidroid.lib.saves.StatesManager
import com.omnidroid.lib.saves.StatesPreviewManager
import com.omnidroid.lib.savesync.GameFrameSpeedPreferences
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.touchinput.radial.sensors.TiltConfiguration
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager
import gg.padkit.inputevents.InputEvent
import gg.padkit.inputstate.InputState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

class BaseGameScreenViewModel(
    private val appContext: Context,
    val game: Game,
    private val settingsManager: SettingsManager,
    inputDeviceManager: InputDeviceManager,
    controllerConfigsManager: ControllerConfigsManager,
    val system: GameSystem,
    val systemCoreConfig: SystemCoreConfig,
    private val sharedPreferences: SharedPreferences,
    savesManager: SavesManager,
    statesManager: StatesManager,
    statesPreviewManager: StatesPreviewManager,
    coreVariablesManager: CoreVariablesManager,
    rumbleManager: RumbleManager,
    val raCoordinator: RetroAchievementsCoordinator,
) : ViewModel(),
    DefaultLifecycleObserver {
    var activeSession: BackendSession? = null

        private set

    val hasTouchScreen: Boolean = system.hasTouchScreen

    val hardcorePolicy: HardcorePolicy
        get() = raCoordinator.hardcorePolicy

    val raEngine: RetroAchievementsEngine
        get() = raCoordinator.engine

    private val _raCoreResolution = MutableStateFlow<RaCoreResolution?>(null)
    val raCoreResolution: StateFlow<RaCoreResolution?> = _raCoreResolution.asStateFlow()

    @Volatile
    private var preparedRaContent: PreparedRaContent? = null

    private var raLoadJob: Job? = null
    private var raIdleJob: Job? = null
    private var wasRaDisconnected: Boolean = false

    init {
        startRaEventCollector()
    }

    class Factory(
        private val appContext: Context,
        private val game: Game,
        private val settingsManager: SettingsManager,
        private val inputDeviceManager: InputDeviceManager,
        private val controllerConfigsManager: ControllerConfigsManager,
        private val system: GameSystem,
        private val systemCoreConfig: SystemCoreConfig,
        private val sharedPreferences: SharedPreferences,
        private val savesManager: SavesManager,
        private val statesManager: StatesManager,
        private val statesPreviewManager: StatesPreviewManager,
        private val coreVariablesManager: CoreVariablesManager,
        private val rumbleManager: RumbleManager,
        private val raCoordinator: RetroAchievementsCoordinator,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            BaseGameScreenViewModel(
                appContext,
                game,
                settingsManager,
                inputDeviceManager,
                controllerConfigsManager,
                system,
                systemCoreConfig,
                sharedPreferences,
                savesManager,
                statesManager,
                statesPreviewManager,
                coreVariablesManager,
                rumbleManager,
                raCoordinator,
            ) as T
    }

    private val sideEffects = GameViewModelSideEffects(viewModelScope)

    val retroGameView =

        GameViewModelRetroGameView(
            appContext,
            system,
            systemCoreConfig,
            settingsManager,
            coreVariablesManager,
            sideEffects,
            rumbleManager,
            viewModelScope,
        )

    private val tilt = GameViewModelTilt(appContext, settingsManager)

    private val inputs =

        GameViewModelInput(
            appContext,
            system,
            systemCoreConfig,
            inputDeviceManager,
            controllerConfigsManager,
            retroGameView,
            sideEffects,
            viewModelScope,
            canRewind = { rewind.acceptsGamepadHold() },
            onRewindHold = { rewind.holdFromGamepad(it) },
        )

    private val touchControls =

        GameViewModelTouchControls(
            appContext,
            settingsManager,
            TouchControllerSettingsManager(sharedPreferences),
            retroGameView,
            inputs,
            sideEffects,
            viewModelScope,
            system.id,
            systemCoreConfig,
            sharedPreferences,
            system.hasTouchScreen,
        )

    private val saves =

        GameViewModelSaves(
            appContext,
            system,
            game,
            systemCoreConfig,
            retroGameView,
            settingsManager,
            savesManager,
            statesManager,
            statesPreviewManager,
            sideEffects,
            raCoordinator.hardcorePolicy,
            raCoordinator.engine,
        )

    val loadingState = MutableStateFlow(false)

    private val sessionMutationLock = Mutex()
    private val rewindConfig =
        systemCoreConfig.rewind?.takeIf {
            systemCoreConfig.statesSupported &&
                ConsoleBackendRegistry.findDescriptorForCore(systemCoreConfig.coreID)?.id == BackendID.LIBRETRO
        }
    val rewind =
        GameRewindController(
            rewindConfig,
            rewindConfig?.let { RewindMemory.limitBytes(it, appContext) } ?: 0L,
            { settingsManager.rewindEnabled() },
            { retroGameView.getGameState().first { it is GameViewModelRetroGameView.GameState.Ready }; Unit },
            { retroGameView.retroGameView },
            hardcorePolicy,
            raEngine,
            viewModelScope,
            sessionMutationLock,
        )
    private val cheats =
        GameCheatsController(
            appContext,
            game,
            systemCoreConfig.coreID,
            retroGameView,
            hardcorePolicy,
            sessionMutationLock,
            { rewind.clearLocked() },
            { sideEffects.showToast(it) },
        )

    private inline fun withLoading(block: () -> Unit) {
        loadingState.value = true

        try {
            block()
        } finally {
            loadingState.value = false
        }
    }

    fun getGameState(): Flow<GameViewModelRetroGameView.GameState> = retroGameView.getGameState()

    fun getSideEffects(): Flow<GameViewModelSideEffects.UiEffect> = sideEffects.getUiEffects()

    fun getTiltConfiguration(): Flow<TiltConfiguration> = tilt.getTiltConfiguration()

    fun getSimulatedTiltEvents(): Flow<InputState> = tilt.getSimulatedTiltEvents()

    fun getTouchControlsSettings(): Flow<TouchControllerSettingsManager.Settings?> =
        touchControls.getTouchControlsSettings()

    fun getTouchHapticFeedbackMode(): Flow<HapticFeedbackMode> = touchControls.getTouchHapticFeedbackMode()

    fun getTouchVibrationIntensity(): Flow<Float> = touchControls.getTouchVibrationIntensity()

    fun getVirtualPadOpacity(): Flow<Float> = touchControls.getVirtualPadOpacity()

    suspend fun loadNativeGame(
        activity: Activity,
        systemCoreConfig: SystemCoreConfig,
        gameLoader: GameLoader,
    ) {
        val descriptor = requireNotNull(ConsoleBackendRegistry.findDescriptorForCore(systemCoreConfig.coreID))
        val loadingMessage = appContext.getString(R.string.game_loading_console, descriptor.displayName)
        retroGameView.setLoadingForNative(loadingMessage)
        try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                gameLoader.ensureCoreDownloaded(
                    activity.applicationContext,
                    systemCoreConfig.coreID,
                    retroGameView::setCoreDownloadProgress,
                )
            }
            retroGameView.setLoadingForNative(loadingMessage)
            val runtime = requireNotNull(ConsoleBackendRegistry.getRuntime(activity, descriptor.id))
            runtime.prepare(activity, game, systemCoreConfig).getOrThrow()
            retroGameView.setReadyForNative()
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (failure: GameLoaderException) {
            Timber.e(failure, "Failed to load native backend")
            sideEffects.requestFailureFinish(retroGameView.getErrorMessage(failure.error), failure.error)
        } catch (failure: Exception) {
            Timber.e(failure, "Failed to load native backend")
            sideEffects.requestFailureFinish(
                failure.message ?: appContext.getString(R.string.native_error_load, descriptor.displayName),
            )
        }
    }

    fun createGameView(
        context: Context,
        lifecycle: LifecycleOwner,
    ): View {
        val playbackOwner = (context as? BaseGameActivity)?.playbackLifecycle ?: lifecycle
        val descriptor = ConsoleBackendRegistry.findDescriptorForCore(systemCoreConfig.coreID)

        val capabilities = descriptor?.capabilities(systemCoreConfig) ?: BackendCapabilities()

        if (descriptor != null && descriptor.id != BackendID.LIBRETRO) {
            val activity = context as? Activity ?: throw IllegalStateException("Context must be an Activity")

            val runtime = requireNotNull(ConsoleBackendRegistry.getRuntime(context, descriptor.id))
            val session =
                runtime.createSession(
                    activity,
                    game,
                    systemCoreConfig,
                    android.widget.FrameLayout(activity),
                ) { resultCode ->
                    if (resultCode != 0) {
                        sideEffects.requestFailureFinish(appContext.getString(R.string.game_failure_native_exit, resultCode))
                    } else if (activeSession is com.omnidroid.lib.backend.NativeSaveSession) {
                        requestFinish()
                    } else {
                        sideEffects.requestSuccessfulFinish()
                    }
                }
            val gameView = session as IRetroGameView

            activeSession = session

            retroGameView.retroGameView = gameView
            gameView.disableTouchEvents()

            playbackOwner.lifecycle.addObserver(
                object : DefaultLifecycleObserver {
                    override fun onPause(owner: LifecycleOwner) {
                        session.pause()
                    }

                    override fun onResume(owner: LifecycleOwner) {
                        session.resume()
                    }

                    override fun onDestroy(owner: LifecycleOwner) {
                        session.stop()
                    }
                },
            )

            return session.view
        } else {
            val retroView = createRetroView(context, playbackOwner)

            val res = _raCoreResolution.value
            val session =
                LibretroBackendSession(
                    retroGameView = retroView,
                    capabilities =
                        ConsoleBackendRegistry
                            .findDescriptorForCore(
                                systemCoreConfig.coreID,
                            )?.capabilities(systemCoreConfig)
                            ?: BackendCapabilities(),
                    hardcorePolicy = raCoordinator.hardcorePolicy,
                    onHardcoreBlocked = { blocked -> showHardcoreBlockedToast(blocked) },
                    libraryNameProvider = {
                        res?.libraryName?.ifBlank { null } ?: raCoordinator.engine.getLoadedLibraryName()
                    },
                    consoleId = res?.consoleId ?: 0,
                )

            activeSession = session
            attachRetroAchievementsIfReady(retroView, playbackOwner)
            playbackOwner.lifecycle.addObserver(rewind)
            playbackOwner.lifecycle.addObserver(
                object : DefaultLifecycleObserver {
                    override fun onResume(owner: LifecycleOwner) {
                        viewModelScope.launch {
                            retroGameView.getGameState().first { it is GameViewModelRetroGameView.GameState.Ready }
                            cheats.apply()
                        }
                    }
                },
            )
            viewModelScope.launch {
                com.omnidroid.app.shared.cheats.CheatsStore.changes.collect { uri ->
                    if (uri == game.fileUri &&
                        playbackOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    ) {
                        cheats.apply()
                    }
                }
            }

            return retroView.asView()
        }
    }

    fun createRetroView(
        context: Context,
        lifecycle: LifecycleOwner,
    ): IRetroGameView {
        val (gameData, result) = retroGameView.createRetroView(context, lifecycle)

        viewModelScope.launch {
            gameData.autoSaveLoadError?.let { saves.onAutoSaveLoadFailed(it) }

            gameData.quickSaveData?.let {
                saves.restoreAutoSaveAsync(it)
            }
        }

        return result
    }

    suspend fun loadGame(
        applicationContext: Context,
        game: Game,
        systemCoreConfig: SystemCoreConfig,
        gameLoader: GameLoader,
        requestLoadSave: Boolean,
    ) {
        Timber.i("Calling load game: $game")

        prepareRetroAchievementsPreLoad(systemCoreConfig)
        retroGameView.initialize(applicationContext, game, systemCoreConfig, gameLoader, requestLoadSave)
    }

    private suspend fun prepareRetroAchievementsPreLoad(systemCoreConfig: SystemCoreConfig) {
        val raEnabled = settingsManager.raEnabled()
        val preliminaryResolution =
            RaCoreCatalog.resolve(
                coreID = systemCoreConfig.coreID,
                systemID = system.id,
                engine = null,
            )
        _raCoreResolution.value = preliminaryResolution
        val signedOut = raEnabled && preliminaryResolution.supported && !raCoordinator.isSignedIn()
        raCoordinator.reportLoad(
            RaLoadStatus(
                consoleId = preliminaryResolution.consoleId,
                problem = RaLoadProblem.SIGNED_OUT.takeIf { signedOut },
            ),
        )

        if (!raEnabled || !preliminaryResolution.supported || !raCoordinator.isSignedIn()) {
            raCoordinator.hardcorePolicy.clearSession()
            retroGameView.raCoreOptionValidator = null
            return
        }

        val moduleResult =
            raCoordinator.ensureModuleLoaded(
                coreLabel = "${systemCoreConfig.coreID.coreName}/${systemCoreConfig.coreID.libretroFileName}",
                downloadIfMissing = com.omnidroid.BuildConfig.GITHUB_UPDATES,
            )
        val engine = raCoordinator.engine
        val moduleLoaded = moduleResult.isSuccess && engine.isModuleLoaded()
        if (moduleLoaded) {
            val login = raCoordinator.silentLoginIfNeeded(systemCoreConfig.coreID.coreName)
            login?.exceptionOrNull()?.let { reportRaStartFailure(RaLoadProblem.of(it), it) }
            raCoordinator.syncSettingsToEngine()
        } else {
            reportRaStartFailure(RaLoadProblem.MODULE_MISSING, moduleResult.exceptionOrNull())
        }
        val resolution =
            RaCoreCatalog.resolve(
                coreID = systemCoreConfig.coreID,
                systemID = system.id,
                engine = if (moduleLoaded) engine else null,
            )
        _raCoreResolution.value = resolution

        val loggedIn = moduleLoaded && engine.getUserInfo() != null
        val hardcoreRequested = settingsManager.raHardcore()
        raCoordinator.hardcorePolicy.updateSession(
            moduleLoaded = moduleLoaded,
            loggedIn = loggedIn,
            raEnabled = raEnabled,
            hardcoreRequested = hardcoreRequested,
            gameLoaded = false,
            coreSupported = resolution.supported,
            hardcoreUnavailableReason = null,
        )
        retroGameView.raCoreOptionValidator = { key, value ->
            raCoordinator.hardcorePolicy.canApplyCoreOption(
                libraryName = resolution.libraryName.ifBlank { engine.getLoadedLibraryName() },
                consoleId = resolution.consoleId,
                key = key,
                value = value,
            ) is HardcoreDecision.Allowed
        }
    }

    private fun reportRaStartFailure(
        problem: RaLoadProblem,
        error: Throwable?,
    ) = raCoordinator.reportLoad(
        raCoordinator.loadStatus.value.copy(
            problem = problem,
            errorCode = (error as? RaApiException)?.code,
            errorMessage = error?.message,
        ),
    )

    private fun attachRetroAchievementsIfReady(
        retroView: IRetroGameView,
        lifecycle: LifecycleOwner,
    ) {
        val resolution = _raCoreResolution.value ?: return
        val sessionState = raCoordinator.hardcorePolicy.sessionState.value
        val engine = raCoordinator.engine
        if (!sessionState.moduleLoaded || !sessionState.loggedIn || !resolution.supported) return

        if (raCoordinator.hardcorePolicy.isHardcoreActive && retroView.frameSpeed < 1) {
            retroGameView.setFrameSpeed(1f)
        }

        engine.attachToLibretroSession(resolution.consoleId)

        raLoadJob?.cancel()
        raLoadJob =
            viewModelScope.launch(Dispatchers.IO) {
                val gameData = retroGameView.currentGameData() ?: return@launch
                val dataFiles = raCoordinator.dataFilesForGame(game.id)
                val prepared = RaContentResolverDelegate.prepare(appContext, game, gameData, dataFiles)
                if (prepared == null) {
                    reportRaStartFailure(RaLoadProblem.FAILED, IllegalStateException("No readable game file"))
                    return@launch
                }
                preparedRaContent = prepared

                val raGame =
                    RaGameLoader(raCoordinator::reportLoad, appContext::awaitConnectionReturned).load(
                        consoleId = resolution.consoleId,
                        awaitFirstFrame = { retroGameView.waitGLEvent<GLRetroView.GLRetroEvents.FrameRendered>() },
                        mapMemory = { engine.refreshMemoryMap(resolution.consoleId) },
                        loadGame = {
                            raCoordinator.matchHardcoreToSession()
                            engine.identifyAndLoadGame(
                                consoleId = resolution.consoleId,
                                filePath = prepared.primaryPath,
                                fileOpenDelegate = prepared.openDelegate,
                            )
                        },
                        summary = { engine.activeSummary.value },
                    ) ?: return@launch
                raCoordinator.hardcorePolicy.updateSession(
                    gameLoaded = true,
                    hardcoreUnavailableReason = raGame.hardcoreUnavailableReason,
                )
                raCoordinator.persistGameCache(game, raGame, fromServerLoad = true)
                raCoordinator.syncPendingUnlocks()
                if (raCoordinator.takeCasualSaveNotice() > 0) {
                    sideEffects.showToast(appContext.getString(R.string.ra_offline_saved_as_casual))
                }
            }

        lifecycle.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onPause(owner: LifecycleOwner) {
                    if (!engine.isModuleLoaded()) return
                    raIdleJob?.cancel()
                    raIdleJob =
                        viewModelScope.launch {
                            while (isActive && engine.isModuleLoaded()) {
                                engine.idle()
                                delay(450L)
                            }
                        }
                }

                override fun onResume(owner: LifecycleOwner) {
                    raIdleJob?.cancel()
                    raIdleJob = null
                    viewModelScope.launch {
                        raCoordinator.syncSettingsToEngine()
                        enforceHardcoreRuntimeLimits(retroView)
                    }
                }
            },
        )
    }

    private fun startRaEventCollector() {
        viewModelScope.launch {
            raCoordinator.engine.events.collect { event ->
                when (event) {
                    is RetroAchievementsEvent.ResetRequired -> {
                        sideEffects.showToast(appContext.getString(R.string.ra_reset_required_banner))
                        reset()
                    }
                    is RetroAchievementsEvent.AchievementTriggered,
                    is RetroAchievementsEvent.GameCompleted,
                    is RetroAchievementsEvent.SubsetCompleted,
                    -> {
                        val info: RaGameInfo? = raCoordinator.engine.activeGame.value
                        if (info != null) {
                            runCatching { raCoordinator.persistGameCache(game, info) }
                        }
                    }
                    is RetroAchievementsEvent.Disconnected -> {
                        if (!wasRaDisconnected) {
                            wasRaDisconnected = true
                            sideEffects.showToast(appContext.getString(R.string.ra_disconnected_warning))
                        }
                    }
                    is RetroAchievementsEvent.Reconnected -> {
                        if (wasRaDisconnected) {
                            wasRaDisconnected = false
                            sideEffects.showToast(appContext.getString(R.string.ra_reconnected_notice))
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun enforceHardcoreRuntimeLimits(retroView: IRetroGameView) {
        if (!raCoordinator.hardcorePolicy.isHardcoreActive) return
        if (retroView.frameSpeed < 1) {
            retroGameView.setFrameSpeed(1f)
        }
        retroGameView.refreshCoreVariables()
    }

    fun canOpenMenu(): Boolean =
        when (val decision = raCoordinator.hardcorePolicy.canPauseGame()) {
            is RaPauseDecision.Allowed -> true
            is RaPauseDecision.Cooldown -> {
                val secs = ((decision.framesRemaining + 59) / 60).coerceAtLeast(1)
                sideEffects.showToast(appContext.getString(R.string.ra_pause_cooldown_toast, secs))
                false
            }
        }

    fun requestMenu() {
        sideEffects.showMenu()
    }

    fun applyFrameSpeed(requestedSpeed: Float) {
        val decision = raCoordinator.hardcorePolicy.canSetFrameSpeedMultiplier(requestedSpeed)
        if (decision is HardcoreDecision.Blocked) {
            showHardcoreBlockedToast(decision)
            retroGameView.setFrameSpeed(1f)
            GameFrameSpeedPreferences(appContext).set(game.id, 1f)
            return
        }
        retroGameView.setFrameSpeed(requestedSpeed)
        GameFrameSpeedPreferences(appContext).set(game.id, requestedSpeed)
    }

    /** The on-screen Speed button. */
    fun cycleFrameSpeedFromTouch() {
        touchControls.playTouchHapticForButton(pressed = true)
        cycleFrameSpeed()
    }

    /** 1x, 2x, 4x, and back, the same for touch and controllers. */
    fun cycleFrameSpeed() {
        if (!system.fastForwardSupport) return
        val currentSpeed = retroGameView.retroGameView?.frameSpeed ?: return
        applyFrameSpeed(GameSpeed.next(currentSpeed))
    }

    /** Waits for the game to start, then explains the on-screen menu button to new players. */
    suspend fun showMenuHint() {
        getGameState().first { it is GameViewModelRetroGameView.GameState.Ready }
        loadingState.first { !it }
        touchControls.showMenuHint()
    }

    /** Says why the greyed-out Rewind button doesn't work. */
    fun explainRewind() {
        rewind.unavailableReason()?.let { sideEffects.showToast(appContext.getString(it.messageRes)) }
    }

    fun holdTouchRewind(pressed: Boolean) {
        rewind.hold(pressed)
        touchControls.playTouchHapticForButton(pressed)
    }

    fun onDiscChanged(discIndex: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            sessionMutationLock.withLock {
                rewind.clearLocked()
                retroGameView.retroGameView?.changeDisk(discIndex, true)
            }
            val prepared = preparedRaContent ?: return@launch
            if (!raCoordinator.engine.isModuleLoaded()) return@launch
            val discPath =
                RaContentResolverDelegate.resolveDiscPath(appContext, discIndex, game, prepared) ?: return@launch
            raCoordinator.engine
                .identifyAndChangeMedia(
                    filePath = discPath,
                    fileOpenDelegate = prepared.openDelegate,
                ).onSuccess { raGame ->
                    hardcorePolicy.updateSession(hardcoreUnavailableReason = raGame.hardcoreUnavailableReason)
                    raCoordinator.persistGameCache(game, raGame, fromServerLoad = true)
                }
        }
    }

    fun setHardcoreModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val unavailableReason = raEngine.activeGame.value?.hardcoreUnavailableReason
            if (enabled && unavailableReason != null) {
                sideEffects.showToast(unavailableReason)
                return@launch
            }
            try {
                withContext(Dispatchers.IO) {
                    sessionMutationLock.withLock {
                        if (enabled) {
                            cheats.clearAppliedLocked()
                            retroGameView.retroGameView?.reset(true)
                        }
                        raCoordinator.setHardcorePreference(enabled)
                        raCoordinator.hardcorePolicy.updateSession(hardcoreRequested = enabled)
                        retroGameView.retroGameView?.let { enforceHardcoreRuntimeLimits(it) }
                    }
                }
                if (!enabled) cheats.apply()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Timber.e(failure, "Could not change Hardcore mode")
                sideEffects.showToast(appContext.getString(R.string.cheats_hardcore_change_failed))
            }
        }
    }

    private fun showHardcoreBlockedToast(blocked: HardcoreDecision.Blocked) {
        val resId =
            when (blocked.reason) {
                HardcoreBlockReason.LOAD_AUTO_SAVE_ON_LAUNCH -> R.string.ra_hardcore_autosave_skipped
                HardcoreBlockReason.LOAD_SAVE_STATE -> R.string.ra_hardcore_blocked_load
                HardcoreBlockReason.REWIND -> R.string.ra_hardcore_blocked_rewind
                HardcoreBlockReason.SLOW_MOTION -> R.string.ra_hardcore_blocked_slow_motion
                HardcoreBlockReason.CHEATS,
                HardcoreBlockReason.MEMORY_EDIT,
                -> R.string.ra_hardcore_blocked_cheats
                HardcoreBlockReason.DISALLOWED_CORE_OPTION -> {
                    sideEffects.showToast(blocked.detail)
                    return
                }
            }
        sideEffects.showToast(appContext.getString(resId))
    }

    override fun onCleared() {
        cheats.endSession()
        raIdleJob?.cancel()
        raLoadJob?.cancel()
        runCatching { raCoordinator.engine.detachFromLibretroSession() }
        runCatching { raCoordinator.engine.unloadGame() }
        raCoordinator.hardcorePolicy.clearSession()
        super.onCleared()
    }

    fun updateTouchControllerSettings(touchControllerSettings: TouchControllerSettingsManager.Settings) {
        touchControls.updateTouchControllerSettings(touchControllerSettings)
    }

    fun onScreenOrientationChanged(orientation: TouchControllerSettingsManager.Orientation) {
        touchControls.updateScreenOrientation(orientation)
    }

    fun isSingleScreenLayout() = touchControls.isSingleScreenLayout()

    fun getGameAspectRatio(): Flow<Float> = touchControls.getGameAspectRatio()

    internal val gameScreenEditorOpen = MutableStateFlow(false)
    internal val touchControlsEditorOpen = MutableStateFlow(false)
    internal val gameScreenPreferences = GameScreenPreferences(sharedPreferences, system.id)

    fun getTouchScreenRegion() = touchControls.getTouchScreenRegion()

    internal fun getScreenSplit() = touchControls.getScreenSplit()

    internal fun setSecondaryConsoleLayout(layout: ConsoleScreenLayout?) = touchControls.setSecondaryConsoleLayout(layout)

    internal fun setDesktopConsoleMode(enabled: Boolean) = touchControls.setDesktopConsoleMode(enabled)

    internal fun getScreenLayoutRevision() = touchControls.getScreenLayoutRevision()

    fun cycleScreenLayout() = touchControls.cycleScreenLayout()

    fun refreshSettings() {
        touchControls.refreshLayout()

        retroGameView.refreshCoreVariables()

        inputs.refreshControllers()
        viewModelScope.launch { cheats.apply() }
    }

    fun isTouchControllerVisible(): Flow<Boolean> = touchControls.isTouchControllerVisible()

    fun isForceHideTouchControls(): Flow<Boolean> = touchControls.isForceHideTouchControls()

    fun showTouchControls() {
        touchControls.showTouchControls()
    }

    internal fun canSwitchRewind(): Boolean =
        when (rewind.unavailableReason()) {
            RewindUnavailable.NOT_SUPPORTED, RewindUnavailable.HARDCORE -> false
            else -> true
        }

    /** The same setting as "Enable rewind" in the game menu. */
    internal fun toggleRewind() {
        val enabled = !rewind.state.value.enabled
        SharedPreferencesHelper
            .getSharedPreferences(appContext)
            .edit()
            .putBoolean(appContext.getString(R.string.pref_key_rewind_enabled), enabled)
            .apply()
        rewind.setEnabled(enabled)
    }

    fun getTouchControllerConfig(): Flow<ControllerConfig> = touchControls.getTouchControllerConfig()

    internal fun isTiltSensorSupported(): Boolean =
        inputs.getAllTiltConfigurations().any { it != TiltConfiguration.Disabled }

    fun changeTiltConfiguration(tiltConfig: TiltConfiguration) {
        tilt.changeTiltConfiguration(tiltConfig)
    }

    fun isMenuPressed(): Flow<Boolean> = touchControls.isMenuPressed()

    suspend fun saveSlot(index: Int) {
        if (loadingState.value) return

        withLoading {
            saves.saveSlot(index)
        }
    }

    suspend fun loadSlot(index: Int) {
        if (loadingState.value) return

        withLoading {
            withContext(Dispatchers.IO) {
                sessionMutationLock.withLock {
                    rewind.clearLocked()
                    saves.loadSlot(index)
                }
            }
        }
    }

    private val screenshotChannel = Channel<Unit>(Channel.CONFLATED)

    /** The game screen answers with [onScreenshot], since only it knows where the picture is. */
    val screenshotRequests = screenshotChannel.receiveAsFlow()

    fun requestScreenshot() {
        screenshotChannel.trySend(Unit)
    }

    suspend fun onScreenshot(picture: Bitmap?) {
        try {
            val uri = GameScreenshot.save(appContext, game, picture ?: throw IOException("No picture"))
            if (GameScreenshot.savesToGallery) sideEffects.showToast(appContext.getString(R.string.game_screenshot_saved))
            if (!TVHelper.isTV(appContext)) sideEffects.share(GameScreenshot.shareIntent(uri))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Cannot save the screenshot")
            sideEffects.showToast(appContext.getString(R.string.game_screenshot_failed))
        }
    }

    suspend fun saveNewSlot() {
        if (loadingState.value) return
        withLoading { saves.saveNewSlot() }
    }

    suspend fun loadAutoSave() {
        if (loadingState.value) return
        withLoading {
            withContext(Dispatchers.IO) {
                sessionMutationLock.withLock {
                    rewind.clearLocked()
                    saves.loadAutoSave()
                }
            }
        }
    }

    fun saveQuickSave() {
        Timber.d("Saving quick save")

        if (loadingState.value) return

        viewModelScope.launch { withLoading { saves.saveQuickSave() } }
    }

    fun loadQuickSave() {
        Timber.d("Loading quick save")

        if (loadingState.value) return

        viewModelScope.launch {
            withLoading {
                withContext(Dispatchers.IO) {
                    sessionMutationLock.withLock {
                        rewind.clearLocked()
                        saves.loadQuickSave()
                    }
                }
            }
        }
    }

    suspend fun reset() =

        withLoading {
            try {
                delay(appContext.longAnimationDuration().toLong())

                withContext(Dispatchers.IO) {
                    sessionMutationLock.withLock {
                        rewind.clearLocked()
                        retroGameView.retroGameViewFlow().reset()
                    }
                }
            } catch (e: Throwable) {
                Timber.e(e, "Error in reset")
            }
        }

    suspend fun quitLosesProgress(): Boolean = saves.quitLosesProgress()

    /** True when leaving now needs the player's OK: a game is running and its progress would be lost. */
    suspend fun shouldConfirmQuit(): Boolean =
        retroGameView.retroGameView != null && settingsManager.confirmProgressLoss() && saves.quitLosesProgress()

    fun requestFinish() {
        rewind.cancelHold()
        cheats.endSession()
        if (loadingState.value) return

        viewModelScope.launch {
            withLoading {
                val nativeSaves = activeSession as? com.omnidroid.lib.backend.NativeSaveSession
                if (nativeSaves != null) {
                    try {
                        nativeSaves.persistNativeSaves(stop = true)
                        sideEffects.requestSuccessfulFinish()
                    } catch (failure: Exception) {
                        Timber.e(failure, "Could not back up native saves")
                        sideEffects.requestSaveFailureOnQuit()
                    }
                    return@withLoading
                }
                if (activeSession !is com.omnidroid.lib.backend.StateSaveableSession) {
                    sideEffects.requestSuccessfulFinish()

                    return@withLoading
                }

                val snapshot =
                    withContext(Dispatchers.IO) { sessionMutationLock.withLock { saves.captureSaveSnapshot(true) } }

                if (!saves.writeSaveSnapshot(snapshot, notifyFailure = false)) {
                    sideEffects.requestSaveFailureOnQuit()
                    return@withLoading
                }

                sideEffects.requestSuccessfulFinish()
            }
        }
    }

    fun requestBackgroundSave() {
        if (loadingState.value ||
            (
                activeSession !is com.omnidroid.lib.backend.StateSaveableSession &&
                    activeSession !is com.omnidroid.lib.backend.NativeSaveSession
            )
        ) {
            return
        }

        GameService.schedule {
            val nativeSaves = activeSession as? com.omnidroid.lib.backend.NativeSaveSession
            if (nativeSaves != null) {
                try {
                    nativeSaves.persistNativeSaves()
                } catch (
                    failure: Exception,
                ) {
                    Timber.e(failure, "Could not back up native saves")
                }
                return@schedule
            }
            // Serialize between frames, including when the UI is returning. Calling
            // a core directly from this service thread races its renderer and GPU.
            val snapshot = sessionMutationLock.withLock { saves.captureSaveSnapshot(true) }

            saves.writeSaveSnapshot(snapshot)
        }
    }

    fun requestFinishWithoutSaving() {
        if (!loadingState.value) sideEffects.requestSuccessfulFinish()
    }

    fun handleVirtualInputEvent(events: List<InputEvent>) {
        touchControls.handleVirtualInputEvent(events)
    }

    override fun onCreate(owner: LifecycleOwner) {
        super.onCreate(owner)

        owner.lifecycle.addObserver(tilt)

        owner.lifecycle.addObserver(inputs)

        owner.lifecycle.addObserver(retroGameView)

        owner.lifecycle.addObserver(touchControls)
    }

    fun sendKeyEvent(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean = inputs.sendKeyEvent(keyCode, event)

    fun sendMotionEvent(event: MotionEvent): Boolean = inputs.sendMotionEvent(event)

    fun resetGamepadShortcuts() = inputs.resetGamepadShortcuts()
}
