package com.omnidroid.app.shared.game

import com.omnidroid.lib.game.GameLoaderError
import com.omnidroid.app.shared.gamecrash.GameSessionMarker
import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.omnidroid.R
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.mobile.feature.game.GameActivity
import com.omnidroid.app.mobile.feature.game.GameService
import com.omnidroid.app.mobile.feature.gamemenu.GameMenuActivity
import com.omnidroid.app.mobile.feature.main.MainActivity
import com.omnidroid.app.mobile.feature.settings.SettingsManager
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogAction
import com.omnidroid.app.mobile.shared.compose.dialog.showOmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.ui.AppTheme
import com.omnidroid.app.mobile.shared.controller.ControllerInputBridge
import com.omnidroid.app.mobile.shared.controller.ControllerNavigationState
import com.omnidroid.app.shared.GameMenuContract
import com.omnidroid.app.shared.ImmersiveActivity
import com.omnidroid.app.shared.coreoptions.CoreOption
import com.omnidroid.app.shared.coreoptions.OmnidroidCoreOption
import com.omnidroid.app.shared.displays.SamsungDex
import com.omnidroid.app.shared.displays.SecondaryDisplayGame
import com.omnidroid.app.shared.displays.SecondaryDisplayHost
import com.omnidroid.app.shared.game.viewmodel.GameViewModelRetroGameView
import com.omnidroid.app.shared.game.viewmodel.GameViewModelSideEffects
import com.omnidroid.app.shared.input.InputDeviceManager
import com.omnidroid.app.shared.ra.RetroAchievementsCoordinator
import com.omnidroid.app.shared.rumble.RumbleManager
import com.omnidroid.app.shared.settings.ControllerConfigsManager
import com.omnidroid.app.tv.shared.TVHelper
import com.omnidroid.common.coroutines.launchOnState
import com.omnidroid.common.coroutines.safeCollect
import com.omnidroid.common.displayToast
import com.omnidroid.common.dump
import com.omnidroid.lib.backend.BackendID
import com.omnidroid.lib.backend.ConsoleBackendRegistry
import com.omnidroid.lib.core.CoreVariable
import com.omnidroid.lib.core.CoreVariablesManager
import com.omnidroid.lib.game.GameLoader
import com.omnidroid.lib.library.ExposedSetting
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.metaSystemID
import com.omnidroid.lib.saves.SavesManager
import com.omnidroid.lib.saves.StatesManager
import com.omnidroid.lib.saves.StatesPreviewManager
import dagger.Lazy
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import timber.log.Timber

abstract class BaseGameActivity : ImmersiveActivity() {

    protected lateinit var game: Game

    private lateinit var system: GameSystem

    protected lateinit var systemCoreConfig: SystemCoreConfig

    @Inject

    lateinit var settingsManager: SettingsManager

    @Inject

    lateinit var statesManager: StatesManager

    @Inject

    lateinit var savesManager: SavesManager

    @Inject

    lateinit var statesPreviewManager: StatesPreviewManager

    @Inject

    lateinit var coreVariablesManager: CoreVariablesManager

    @Inject

    lateinit var inputDeviceManager: InputDeviceManager

    @Inject

    lateinit var gameLoader: GameLoader

    @Inject

    lateinit var controllerConfigsManager: ControllerConfigsManager

    @Inject

    lateinit var rumbleManager: RumbleManager

    @Inject

    lateinit var sharedPreferences: Lazy<SharedPreferences>

    @Inject

    lateinit var retrogradeDatabase: RetrogradeDatabase

    @Inject
    lateinit var raCoordinator: RetroAchievementsCoordinator

    private lateinit var baseGameScreenViewModel: BaseGameScreenViewModel

    private val microphoneAccess = MicrophoneAccess(this)

    private val startGameTime = System.currentTimeMillis()

    private lateinit var playClock: PlayClock

    private var finishTriggered = false

    private var backgroundedAt: Long? = null

    private var isExternalLaunch = false

    lateinit var playbackLifecycle: GamePlaybackLifecycle
        private set

    internal var secondaryDisplayGame: SecondaryDisplayGame? = null
        private set

    override fun onCreate(savedInstanceState: Bundle?) {

        // Keep sensor rotation including reverse orientations so in-game layouts can adapt.

        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_USER

        super.onCreate(savedInstanceState)

        playbackLifecycle =
            GamePlaybackLifecycle(
                lifecycle,
                menuRequired = savedInstanceState?.getBoolean(STATE_MENU_REQUIRED) ?: false,
                menuOpen = savedInstanceState?.getBoolean(STATE_MENU_OPEN) ?: false,
            )

        setUpExceptionsHandler()

        GameService.activeGameActivity = this
        GameService.startService(applicationContext, intent, startGameTime)

        isExternalLaunch = intent.getBooleanExtra(EXTRA_EXTERNAL_LAUNCH, false)

        game = intent.getSerializableExtra(EXTRA_GAME) as Game

        systemCoreConfig = intent.getSerializableExtra(EXTRA_SYSTEM_CORE_CONFIG) as SystemCoreConfig

        system = GameSystem.findById(game.systemId)

        playClock = PlayClock.of(restart = savedInstanceState == null) { GameSessionMarker.playedBefore(this, game) }

        val loadSave = intent.getBooleanExtra(EXTRA_LOAD_SAVE, false)
        GameSessionMarker.write(this, game, loadSave, startGameTime, playClock.playedMs)
        PlayClock.update(this)

        val viewModel by viewModels<BaseGameScreenViewModel> {

            BaseGameScreenViewModel.Factory(

                applicationContext,

                game,

                settingsManager,

                inputDeviceManager,

                controllerConfigsManager,

                system,

                systemCoreConfig,

                sharedPreferences.get(),

                savesManager,

                statesManager,

                statesPreviewManager,

                coreVariablesManager,

                rumbleManager,
                raCoordinator,
            )

        }

        baseGameScreenViewModel = viewModel
        val displays = (application as OmnidroidApplication).displays
        secondaryDisplayGame =
            SecondaryDisplayGame(
                game.title,
                systemCoreConfig.coreID,
                viewModel,
                playbackLifecycle.lifecycle,
                SecondaryDisplayHost(this, onQuit = ::quitFromBack),
                displays::reportGameState,
            )
        updateDesktopMode(resources.configuration)
        if (viewModel.gameScreenEditorOpen.value || viewModel.touchControlsEditorOpen.value) {
            playbackLifecycle.onSettingsEditorOpened()
        }

        lifecycle.addObserver(baseGameScreenViewModel)

        setContent {

            AppTheme(followUserPreference = false) {

                BaseGameScreen(viewModel = baseGameScreenViewModel) {

                    GameScreen(viewModel)

                }

            }

        }

        val descriptor = ConsoleBackendRegistry.findDescriptorForCore(systemCoreConfig.coreID)

        if (descriptor != null && descriptor.id != BackendID.LIBRETRO) {

            lifecycleScope.launch {

                baseGameScreenViewModel.loadNativeGame(

                    this@BaseGameActivity,

                    systemCoreConfig,

                    gameLoader,

                )

            }

        } else {

            lifecycleScope.launch {

                microphoneAccess.askOnce(systemCoreConfig)

                baseGameScreenViewModel.loadGame(

                    applicationContext,

                    game,

                    systemCoreConfig,

                    gameLoader,

                    intent.getBooleanExtra(EXTRA_LOAD_SAVE, false),

                )

            }

        }

        onBackPressedDispatcher.addCallback(

            this,

            object : OnBackPressedCallback(true) {

                override fun handleOnBackPressed() {
                    if (playbackLifecycle.settingsEditorOpen) {
                        closeSettingsEditor()
                    } else {
                        quitFromBack()
                    }
                }

            },

        )

        initialiseFlows()

    }

    @Composable

    abstract fun GameScreen(viewModel: BaseGameScreenViewModel)

    private fun initialiseFlows() {

        launchOnState(Lifecycle.State.CREATED) {

            initializeViewModelsEffectsFlow()

        }

        launchOnState(Lifecycle.State.STARTED) {

            reportPlatformGameState()

        }

        launchOnState(Lifecycle.State.RESUMED) {
            baseGameScreenViewModel.showMenuHint()
        }

        if (TVHelper.isTV(this)) {

            launchOnState(Lifecycle.State.CREATED) {

                inputDeviceManager

                    .getEnabledInputsObservable()

                    .filter { it.isEmpty() }

                    .safeCollect {

                        displayToast(R.string.tv_game_message_missing_gamepad)

                    }

            }

        }

    }

    private suspend fun reportPlatformGameState() {

        baseGameScreenViewModel.getGameState().collect { state ->

            when (state) {

                is GameViewModelRetroGameView.GameState.Ready ->

                    GamePlatformSession.reportPlaying(this@BaseGameActivity)

                else ->

                    GamePlatformSession.reportLoading(this@BaseGameActivity)

            }

        }

    }

    private fun setUpExceptionsHandler() {

        Thread.setDefaultUncaughtExceptionHandler { thread, exception ->

            performUnexpectedErrorFinish(exception)

        }

    }

    private fun transformExposedSetting(

        exposedSetting: ExposedSetting,

        coreOptions: List<CoreOption>,

    ): OmnidroidCoreOption? {

        val matched = coreOptions.firstOrNull { it.variable.key == exposedSetting.key }

        if (matched != null) {

            return OmnidroidCoreOption(exposedSetting, matched)

        }

        if (exposedSetting.values.isNotEmpty()) {

            val key = CoreVariablesManager.computeSharedPreferenceKey(exposedSetting.key, system.id.dbname)

            val currentVal =

                sharedPreferences.get().getString(key, exposedSetting.values.first().key)

                    ?: exposedSetting.values.first().key

            val variable = CoreVariable(exposedSetting.key, currentVal)

            val coreOption =

                CoreOption(

                    variable,

                    getString(exposedSetting.titleId),

                    exposedSetting.values.map { it.key },

                )

            return OmnidroidCoreOption(exposedSetting, coreOption)

        }

        val key = CoreVariablesManager.computeSharedPreferenceKey(exposedSetting.key, system.id.dbname)

        val isEnabled = sharedPreferences.get().getBoolean(key, false)

        val variable = CoreVariable(exposedSetting.key, if (isEnabled) "enabled" else "disabled")

        val coreOption = CoreOption(variable, getString(exposedSetting.titleId), listOf("disabled", "enabled"))

        return OmnidroidCoreOption(exposedSetting, coreOption)

    }

    private suspend fun displayOptionsDialog() {
        if (baseGameScreenViewModel.loadingState.value ||
            playbackLifecycle.menuOpen ||
            playbackLifecycle.settingsEditorOpen ||
            isFinishing ||
            isDestroyed ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {

            return

        }

        val coreOptions = getCoreOptions()

        val options =

            systemCoreConfig.exposedSettings

                .mapNotNull { transformExposedSetting(it, coreOptions) }

        val advancedOptions =

            systemCoreConfig.exposedAdvancedSettings

                .mapNotNull { transformExposedSetting(it, coreOptions) }

        val currentDisk =

            if (system.hasMultiDiskSupport) {

                baseGameScreenViewModel.retroGameView.retroGameView?.getCurrentDisk(false) ?: 0

            } else {

                0

            }

        val availableDisks =

            if (system.hasMultiDiskSupport) {

                baseGameScreenViewModel.retroGameView.retroGameView?.getAvailableDisks(false) ?: 0

            } else {

                0

            }

        val canEditTouchControls = baseGameScreenViewModel.isTouchControllerVisible().first()
        val intent =

            Intent(this, getDialogClass()).apply {

                this.putExtra(GameMenuContract.EXTRA_CORE_OPTIONS, options.toTypedArray())

                this.putExtra(GameMenuContract.EXTRA_ADVANCED_CORE_OPTIONS, advancedOptions.toTypedArray())

                this.putExtra(

                    GameMenuContract.EXTRA_CURRENT_DISK,

                    currentDisk,

                )

                this.putExtra(

                    GameMenuContract.EXTRA_DISKS,

                    availableDisks,

                )

                this.putExtra(GameMenuContract.EXTRA_GAME, game)

                this.putExtra(GameMenuContract.EXTRA_SYSTEM_CORE_CONFIG, systemCoreConfig)

                this.putExtra(

                    GameMenuContract.EXTRA_AUDIO_ENABLED,

                    baseGameScreenViewModel.retroGameView.retroGameView?.audioEnabled,

                )

                val currentFrameSpeed = baseGameScreenViewModel.retroGameView.retroGameView?.frameSpeed ?: 1f

                this.putExtra(GameMenuContract.EXTRA_EDIT_TOUCH_CONTROLS_SUPPORTED, canEditTouchControls)
                this.putExtra(
                    GameMenuContract.EXTRA_TILT_SENSOR_SUPPORTED,
                    baseGameScreenViewModel.isTiltSensorSupported(),
                )
                this.putExtra(GameMenuContract.EXTRA_REWIND_SUPPORTED, baseGameScreenViewModel.rewind.supported)
                this.putExtra(
                    GameMenuContract.EXTRA_REWIND_UNAVAILABLE,
                    baseGameScreenViewModel.rewind.unavailableReason()?.name,
                )
                this.putExtra(GameMenuContract.EXTRA_FAST_FORWARD_SUPPORTED, system.fastForwardSupport)
                this.putExtra(
                    GameMenuContract.EXTRA_QUIT_LOSES_PROGRESS,
                    baseGameScreenViewModel.quitLosesProgress(),
                )

                this.putExtra(GameMenuContract.EXTRA_FRAME_SPEED, currentFrameSpeed)

                this.putExtra(

                    GameMenuContract.EXTRA_FAST_FORWARD,

                    currentFrameSpeed > 1f,

                )

            }

        playbackLifecycle.onMenuOpened()
        val extraDisplayIntent = Intent(intent).putExtra(GameMenuActivity.EXTRA_ON_EXTRA_DISPLAY, true)
        if ((application as OmnidroidApplication).displays.openOnExtraDisplay(this, extraDisplayIntent)) return
        startActivityForResult(intent, DIALOG_REQUEST)

        overridePendingTransition(0, 0)

    }

    protected abstract fun getDialogClass(): Class<out Activity>

    private fun getCoreOptions(): List<CoreOption> {

        return baseGameScreenViewModel.retroGameView.retroGameView?.getVariables()

            ?.mapNotNull {

                val coreOptionResult =

                    runCatching {

                        CoreOption.fromLibretroDroidVariable(it)

                    }

                coreOptionResult.getOrNull()

            } ?: listOf()

    }

    private suspend fun initializeViewModelsEffectsFlow() {

        baseGameScreenViewModel.getSideEffects()

            .collect {

                when (it) {

                    GameViewModelSideEffects.UiEffect.ShowMenu -> {
                        if (playbackLifecycle.menuRequired || baseGameScreenViewModel.canOpenMenu()) {
                            displayOptionsDialog()
                        }
                    }

                    is GameViewModelSideEffects.UiEffect.ShowToast -> displayToast(it.message)

                    is GameViewModelSideEffects.UiEffect.Share -> startActivity(it.intent)

                    is GameViewModelSideEffects.UiEffect.SuccessfulFinish -> performSuccessfulActivityFinish()

                    is GameViewModelSideEffects.UiEffect.SaveFailedOnQuit -> displaySaveFailureDialog()

                    is GameViewModelSideEffects.UiEffect.FailureFinish -> performErrorFinish(it.message, it.error)
                    is GameViewModelSideEffects.UiEffect.Relaunch -> sessionCoordinator.performRelaunch(it.message)
                    is GameViewModelSideEffects.UiEffect.ConsoleSetupRequired -> displayConsoleSetupDialog(it.message)

                    is GameViewModelSideEffects.UiEffect.SaveQuickSave -> performSaveQuickSave()

                    is GameViewModelSideEffects.UiEffect.LoadQuickSave -> performLoadQuickSave()

                    is GameViewModelSideEffects.UiEffect.ToggleFastForward -> performToggleFastForward()

                    is GameViewModelSideEffects.UiEffect.CycleScreenLayout -> baseGameScreenViewModel.cycleScreenLayout()

                }

            }

    }

    /** Back saves and quits. When nothing would bring the game back to this point, it asks first. */
    private fun quitFromBack() {
        if (playbackLifecycle.quitPromptOpen) return
        if (playbackLifecycle.menuOpen) closeMenu()
        lifecycleScope.launch {
            if (!baseGameScreenViewModel.shouldConfirmQuit()) {
                baseGameScreenViewModel.requestFinish()
            } else if (!playbackLifecycle.quitPromptOpen && baseGameScreenViewModel.canOpenMenu()) {
                displayQuitDialog()
            }
        }
    }

    internal var extraDisplayMenu: Activity? = null

    /** The game can be quit while its menu is open, when they are on different displays. */
    private fun closeMenu() {
        extraDisplayMenu?.finish() ?: finishActivity(DIALOG_REQUEST)
    }

    internal fun onExtraDisplayMenuClosed(
        menu: Activity,
        result: Intent?,
    ) {
        if (extraDisplayMenu === menu) extraDisplayMenu = null
        if (isDestroyed) return
        onActivityResult(DIALOG_REQUEST, if (result == null) RESULT_CANCELED else RESULT_OK, result)
    }

    private fun displayQuitDialog() {
        if (isFinishing || isDestroyed) return
        playbackLifecycle.onQuitPromptOpened()
        showOmnidroidDialog(
            activity = this,
            title = getString(R.string.game_menu_quit_confirm_title),
            message = getString(R.string.game_menu_confirm_progress_loss),
            forceDark = true,
            onDismiss = { playbackLifecycle.onQuitPromptClosed() },
            actions = listOf(
                OmnidroidDialogAction(getString(R.string.cancel), DialogActionRole.Cancel),
                OmnidroidDialogAction(getString(R.string.game_menu_quit), DialogActionRole.Destructive) {
                    baseGameScreenViewModel.requestFinish()
                },
            ),
        )
    }

    private fun displaySaveFailureDialog() {
        if (isFinishing || isDestroyed) return
        playbackLifecycle.onQuitPromptOpened()
        showOmnidroidDialog(
            activity = this,
            title = getString(R.string.game_save_failed_title),
            message = getString(R.string.game_save_failed_message),
            forceDark = true,
            onDismiss = { playbackLifecycle.onQuitPromptClosed() },
            actions = listOf(
                OmnidroidDialogAction(getString(R.string.cancel), DialogActionRole.Cancel),
                OmnidroidDialogAction(getString(R.string.game_quit_without_saving), DialogActionRole.Destructive) {
                    baseGameScreenViewModel.requestFinishWithoutSaving()
                },
                OmnidroidDialogAction(getString(R.string.game_menu_states_retry)) { baseGameScreenViewModel.requestFinish() },
            ),
        )
    }

    private fun displayConsoleSetupDialog(message: String) {
        if (isFinishing || isDestroyed) return
        showOmnidroidDialog(
            activity = this,
            title = getString(R.string.game_console_setup_title),
            message = message,
            forceDark = true,
            actions = listOf(
                OmnidroidDialogAction(getString(R.string.cancel), DialogActionRole.Cancel) { finishAndExitProcess() },
                OmnidroidDialogAction(getString(R.string.game_open_console)) {
                    startActivity(MainActivity.consoleIntent(this, system.metaSystemID()))
                    finishAndExitProcess()
                },
            ),
        )
    }

    private fun performSaveQuickSave() {

        baseGameScreenViewModel.saveQuickSave()

    }

    private fun performLoadQuickSave() {

        baseGameScreenViewModel.loadQuickSave()

    }

    private fun performToggleFastForward() {

        baseGameScreenViewModel.cycleFrameSpeed()

    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus && ::baseGameScreenViewModel.isInitialized) {
            baseGameScreenViewModel.resetGamepadShortcuts()
        }
    }

    private val settingsEditorController =
        ControllerInputBridge().apply {
            navigation = ControllerNavigationState().apply { onBack = ::closeSettingsEditor }
        }

    private val settingsEditorStickDispatch by lazy {
        settingsEditorController.keyed(this) { super.dispatchKeyEvent(it) }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        if (isSettingsEditorOpen()) {
            settingsEditorController.dispatchKey(event) { super.dispatchKeyEvent(it) }
        } else {
            super.dispatchKeyEvent(event)
        }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (isSettingsEditorOpen() && settingsEditorController.dispatchMotion(event, settingsEditorStickDispatch)) {
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun isSettingsEditorOpen(): Boolean =
        ::playbackLifecycle.isInitialized && playbackLifecycle.settingsEditorOpen

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (isSettingsEditorOpen()) return super.onGenericMotionEvent(event)

        val handled = baseGameScreenViewModel.sendMotionEvent(event)

        if (handled) {

            return true

        }

        return super.onGenericMotionEvent(event)

    }

    override fun onKeyDown(

        keyCode: Int,

        event: KeyEvent,

    ): Boolean {
        if (isSettingsEditorOpen()) return super.onKeyDown(keyCode, event)
        val handled = baseGameScreenViewModel.sendKeyEvent(keyCode, event)

        if (handled) {

            return true

        }

        return super.onKeyDown(keyCode, event)

    }

    override fun onKeyUp(

        keyCode: Int,

        event: KeyEvent,

    ): Boolean {
        if (isSettingsEditorOpen()) {
            if (keyCode == KeyEvent.KEYCODE_BUTTON_B) {
                closeSettingsEditor()
                return true
            }
            return super.onKeyUp(keyCode, event)
        }
        val handled = baseGameScreenViewModel.sendKeyEvent(keyCode, event)

        if (handled) {

            return true

        }

        return super.onKeyUp(keyCode, event)

    }

    private val sessionCoordinator by lazy {

        GameSessionCoordinator(

            activity = this,

            retrogradeDatabase = retrogradeDatabase,

            gameProvider = { if (::game.isInitialized) game else null },

            playClock = playClock,

            isExternalLaunch = isExternalLaunch,

            onFinishTriggered = { onFinishTriggered() },

        )

    }

    private fun performSuccessfulActivityFinish() {

        if (playbackLifecycle.menuOpen) closeMenu()
        sessionCoordinator.performSuccessfulActivityFinish()

    }

    private fun performUnexpectedErrorFinish(exception: Throwable) {

        sessionCoordinator.performUnexpectedErrorFinish(exception)

    }

    private fun performErrorFinish(message: String, error: GameLoaderError?) {

        sessionCoordinator.performErrorFinish(message, error)

    }

    private fun finishAndExitProcess() {

        sessionCoordinator.finishAndExitProcess()

    }

    private suspend fun performExternalGameFinishCleanup() {

        sessionCoordinator.performExternalGameFinishCleanup()

    }

    open fun onFinishTriggered() {

        finishTriggered = true

    }

    override fun onStop() {

        if (!finishTriggered && !isFinishing && !isChangingConfigurations) {

            baseGameScreenViewModel.requestBackgroundSave()

        }

        super.onStop()

    }

    override fun onPause() {
        backgroundedAt = System.currentTimeMillis()
        if (!finishTriggered && !isFinishing && !isChangingConfigurations) {
            val resumeOnReturn =
                baseGameScreenViewModel.retroGameView.retroGameView != null &&
                    !baseGameScreenViewModel.loadingState.value &&
                    sharedPreferences.get().getBoolean(getString(R.string.pref_key_resume_on_return), false)
            playbackLifecycle.onBackground(resumeOnReturn)
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        updateDesktopMode(resources.configuration)
        backgroundedAt = null
        openRequiredGameMenu()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateDesktopMode(newConfig)
    }

    private fun updateDesktopMode(configuration: Configuration) {
        if (secondaryDisplayGame?.updateDesktopMode(SamsungDex.isActive(this, configuration)) == true) {
            (application as OmnidroidApplication).displays.updateHost()
        }
    }

    private fun openRequiredGameMenu() {
        if (!playbackLifecycle.menuRequired || playbackLifecycle.settingsEditorOpen) return
        lifecycleScope.launch {
            // Loading can finish while the app is in the background. Wait for the view
            // before building the menu, without resuming its emulation lifecycle.
            baseGameScreenViewModel.retroGameView.retroGameViewFlow()
            baseGameScreenViewModel.loadingState.first { !it }
            lifecycle.withResumed {
                if (playbackLifecycle.menuRequired &&
                    !playbackLifecycle.settingsEditorOpen &&
                    !finishTriggered &&
                    !isFinishing
                ) {
                    baseGameScreenViewModel.requestMenu()
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_MENU_REQUIRED, playbackLifecycle.menuRequired || playbackLifecycle.settingsEditorOpen)
        outState.putBoolean(STATE_MENU_OPEN, playbackLifecycle.menuOpen)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        secondaryDisplayGame?.configure(null, false)
        secondaryDisplayGame?.updateDesktopMode(false)

        if (GameService.activeGameActivity == this) {

            GameService.activeGameActivity = null

        }

        // A normal finish records the session and terminates the process itself. Anything else,
        // e.g. being swiped away from recents, never sends the library a result, so record the
        // session here before the game process exits.
        if (!isChangingConfigurations && !finishTriggered) {

            if (::game.isInitialized) {
                sessionCoordinator.recordInterruptedSession(backgroundedAt)
            }

            GameService.requestTermination()

        }

        super.onDestroy()

    }

    override fun onNewIntent(intent: Intent) {

        super.onNewIntent(intent)

        setIntent(intent)

    }

    fun saveAndQuitFromNotification() {

        Timber.i("BaseGameActivity: saveAndQuitFromNotification invoked")

        if (baseGameScreenViewModel.loadingState.value) {

            lifecycleScope.launch {

                while (baseGameScreenViewModel.loadingState.value) {

                    delay(100)

                }

                baseGameScreenViewModel.requestFinish()

            }

        } else {

            baseGameScreenViewModel.requestFinish()

        }

    }

    override fun onActivityResult(

        requestCode: Int,

        resultCode: Int,

        data: Intent?,

    ) {

        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == DIALOG_REQUEST) {
            val editGameScreen = data?.getBooleanExtra(GameMenuContract.RESULT_EDIT_GAME_SCREEN, false) == true
            val editTouchControls = data?.getBooleanExtra(GameMenuContract.RESULT_EDIT_TOUCH_CONTROLS, false) == true
            if (editGameScreen || editTouchControls) {
                playbackLifecycle.onSettingsEditorOpened()
                baseGameScreenViewModel.gameScreenEditorOpen.value = editGameScreen
                baseGameScreenViewModel.touchControlsEditorOpen.value = editTouchControls
            }
            playbackLifecycle.onMenuClosed()

            Timber.i("Game menu dialog response: ${data?.extras.dump()}")

            baseGameScreenViewModel.refreshSettings()

            if (data?.getBooleanExtra(GameMenuContract.RESULT_RESET, false) == true) {

                lifecycleScope.launch {

                    baseGameScreenViewModel.reset()

                }

            }

            if (data?.hasExtra(GameMenuContract.RESULT_SAVE) == true) {

                lifecycleScope.launch {

                    baseGameScreenViewModel.saveSlot(data.getIntExtra(GameMenuContract.RESULT_SAVE, 0))

                }

            }

            if (data?.hasExtra(GameMenuContract.RESULT_LOAD) == true) {

                lifecycleScope.launch {

                    baseGameScreenViewModel.loadSlot(data.getIntExtra(GameMenuContract.RESULT_LOAD, 0))

                }

            }

            if (data?.getBooleanExtra(GameMenuContract.RESULT_SAVE_NEW, false) == true) {
                lifecycleScope.launch { baseGameScreenViewModel.saveNewSlot() }
            }

            if (data?.getBooleanExtra(GameMenuContract.RESULT_SCREENSHOT, false) == true) {
                baseGameScreenViewModel.requestScreenshot()
            }

            // The menu may have changed the tilt source; recentering reads the new one.
            MotionControls.applyStickMode(this)
            if (data?.getBooleanExtra(GameMenuContract.RESULT_RECENTER_TILT, false) == true) {
                MotionControls.recenter(this)
            }

            if (data?.getBooleanExtra(GameMenuContract.RESULT_LOAD_AUTOSAVE, false) == true) {
                lifecycleScope.launch { baseGameScreenViewModel.loadAutoSave() }
            }

            if (data?.getBooleanExtra(GameMenuContract.RESULT_QUIT, false) == true) {

                baseGameScreenViewModel.requestFinish()

            }

            if (data?.hasExtra(GameMenuContract.RESULT_CHANGE_DISK) == true) {

                val index = data.getIntExtra(GameMenuContract.RESULT_CHANGE_DISK, 0)

                baseGameScreenViewModel.onDiscChanged(index)

            }

            if (data?.hasExtra(GameMenuContract.RESULT_ENABLE_AUDIO) == true) {

                baseGameScreenViewModel.retroGameView.retroGameView?.apply {

                    this.audioEnabled =

                        data.getBooleanExtra(

                            GameMenuContract.RESULT_ENABLE_AUDIO,

                            true,

                        )

                }

            }

            val frameSpeedResult =

                data?.takeIf { it.hasExtra(GameMenuContract.RESULT_SET_FRAME_SPEED) }

            if (frameSpeedResult != null) {

                val frameSpeed =

                    frameSpeedResult.getFloatExtra(

                        GameMenuContract.RESULT_SET_FRAME_SPEED,

                        1f,

                    )

                baseGameScreenViewModel.applyFrameSpeed(frameSpeed)

            }

            if (frameSpeedResult == null && data?.hasExtra(GameMenuContract.RESULT_ENABLE_FAST_FORWARD) == true) {

                val fastForwardEnabled =

                    data.getBooleanExtra(

                        GameMenuContract.RESULT_ENABLE_FAST_FORWARD,

                        false,

                    )

                baseGameScreenViewModel.applyFrameSpeed(if (fastForwardEnabled) 2f else 1f)

            }

            if (data?.hasExtra(GameMenuContract.RESULT_SET_HARDCORE) == true) {
                baseGameScreenViewModel.setHardcoreModeEnabled(
                    data.getBooleanExtra(GameMenuContract.RESULT_SET_HARDCORE, true),
                )
            }
        }

    }

    internal fun closeSettingsEditor() {
        if (!playbackLifecycle.settingsEditorOpen) return
        baseGameScreenViewModel.gameScreenEditorOpen.value = false
        baseGameScreenViewModel.touchControlsEditorOpen.value = false
        playbackLifecycle.onSettingsEditorClosed()
        openRequiredGameMenu()
    }

    companion object {

        private const val STATE_MENU_REQUIRED = "game_menu_required"
        private const val STATE_MENU_OPEN = "game_menu_open"

        const val DIALOG_REQUEST = 100

        const val EXTRA_GAME = "GAME"

        const val EXTRA_LOAD_SAVE = "LOAD_SAVE"

        const val EXTRA_LEANBACK = "LEANBACK"

        const val EXTRA_SYSTEM_CORE_CONFIG = "EXTRA_SYSTEM_CORE_CONFIG"

        const val REQUEST_PLAY_GAME = 1001

        const val PLAY_GAME_RESULT_SESSION_DURATION = "PLAY_GAME_RESULT_SESSION_DURATION"

        const val PLAY_GAME_RESULT_GAME = "PLAY_GAME_RESULT_GAME"

        const val PLAY_GAME_RESULT_LEANBACK = "PLAY_GAME_RESULT_LEANBACK"

        const val PLAY_GAME_RESULT_FAILURE = "PLAY_GAME_RESULT_FAILURE"

        const val EXTRA_EXTERNAL_LAUNCH = "EXTRA_EXTERNAL_LAUNCH"

        const val RESULT_ERROR = Activity.RESULT_FIRST_USER + 2

        /** Play the same game again; [PLAY_GAME_RESULT_MESSAGE] says why. */
        const val RESULT_RELAUNCH = Activity.RESULT_FIRST_USER + 4

        const val PLAY_GAME_RESULT_MESSAGE = "PLAY_GAME_RESULT_MESSAGE"

        fun launchGame(

            activity: Activity,

            systemCoreConfig: SystemCoreConfig,

            game: Game,

            loadSave: Boolean,

            useLeanback: Boolean,

            isExternalLaunch: Boolean = false,

        ) {

            val descriptor = ConsoleBackendRegistry.findDescriptorForCore(systemCoreConfig.coreID)

            val unfulfilled = descriptor?.requirementsFor(systemCoreConfig)?.items?.filter {

                it.severity == com.omnidroid.lib.backend.RequirementSeverity.REQUIRED && !it.isFulfilled(activity)

            }

            if (!unfulfilled.isNullOrEmpty()) {

                showMissingRequirementsDialog(
                    activity,
                    descriptor.requirementsFor(systemCoreConfig)!!,
                    unfulfilled,
                )

                return

            }

            val intent =

                Intent(activity, GameActivity::class.java).apply {

                    val uri = Uri.parse(game.fileUri)

                    if (uri.scheme.equals("content", ignoreCase = true)) {

                        data = uri

                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

                    }

                    putExtra(EXTRA_GAME, game)

                    putExtra(EXTRA_LOAD_SAVE, loadSave)

                    putExtra(EXTRA_LEANBACK, useLeanback)

                    putExtra(EXTRA_SYSTEM_CORE_CONFIG, systemCoreConfig)

                    putExtra(EXTRA_EXTERNAL_LAUNCH, isExternalLaunch)

                    if (isExternalLaunch) {

                        addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT)

                    }

                }

            if (isExternalLaunch) {

                activity.startActivity(intent)

            } else {

                activity.startActivityForResult(intent, REQUEST_PLAY_GAME)

            }

            activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)

        }

    }

}

