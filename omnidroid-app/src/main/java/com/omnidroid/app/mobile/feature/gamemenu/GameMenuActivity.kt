package com.omnidroid.app.mobile.feature.gamemenu

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.omnidroid.R
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.mobile.feature.game.GameService
import com.omnidroid.app.mobile.feature.gamemenu.coreoptions.GameMenuCoreOptionsScreen
import com.omnidroid.app.mobile.feature.gamemenu.coreoptions.GameMenuCoreOptionsViewModel
import com.omnidroid.app.mobile.feature.gamemenu.states.GameMenuStatesScreen
import com.omnidroid.app.mobile.feature.gamemenu.states.GameMenuStatesViewModel
import com.omnidroid.app.mobile.feature.gamemenu.states.StatesMenuMode
import com.omnidroid.app.mobile.shared.compose.sidemenu.LocalSideMenuFillsScreen
import com.omnidroid.app.mobile.shared.compose.sidemenu.SideMenuDestination
import com.omnidroid.app.mobile.shared.compose.sidemenu.SideMenuNavHost
import com.omnidroid.app.mobile.shared.compose.sidemenu.SideMenuScaffold
import com.omnidroid.app.mobile.shared.compose.sidemenu.rememberSideMenuState
import com.omnidroid.app.mobile.shared.compose.sidemenu.validateSideMenuDestinations
import com.omnidroid.app.mobile.shared.compose.ui.AppTheme
import com.omnidroid.app.mobile.shared.compose.ui.localizedNumber
import com.omnidroid.app.mobile.shared.controller.ControllerHintBar
import com.omnidroid.app.mobile.shared.controller.ControllerHintBarRowHeight
import com.omnidroid.app.mobile.shared.controller.ControllerHints
import com.omnidroid.app.mobile.shared.controller.ControllerInputBridge
import com.omnidroid.app.mobile.shared.controller.ControllerNavigationState
import com.omnidroid.app.mobile.shared.controller.LocalControllerNavigation
import com.omnidroid.app.shared.GameMenuContract
import com.omnidroid.app.shared.coreoptions.OmnidroidCoreOption
import com.omnidroid.app.shared.game.rewind.RewindUnavailable
import com.omnidroid.app.shared.input.InputDeviceManager
import com.omnidroid.app.shared.input.omnidroiddevice.OmnidroidInputDeviceGamePad
import com.omnidroid.app.shared.input.omnidroiddevice.getOmnidroidInputDevice
import com.omnidroid.app.shared.ra.RetroAchievementsCoordinator
import com.omnidroid.app.shared.ra.messageRes
import com.omnidroid.common.kotlin.serializable
import com.omnidroid.lib.android.RetrogradeComponentActivity
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.ra.HardcorePolicy
import com.omnidroid.lib.ra.RaCoreCatalog
import com.omnidroid.lib.saves.StatesManager
import com.omnidroid.lib.saves.StatesPreviewManager
import com.omnidroid.lib.savesync.SaveSyncManager
import dagger.hilt.android.AndroidEntryPoint
import java.security.InvalidParameterException
import javax.inject.Inject

@AndroidEntryPoint
class GameMenuActivity : RetrogradeComponentActivity() {
    @Inject
    lateinit var inputDeviceManager: InputDeviceManager

    @Inject
    lateinit var statesManager: StatesManager

    @Inject
    lateinit var statesPreviewManager: StatesPreviewManager

    @Inject
    lateinit var saveSyncManager: SaveSyncManager

    @Inject
    lateinit var raCoordinator: RetroAchievementsCoordinator

    @Inject
    lateinit var hardcorePolicy: HardcorePolicy

    private val controllerBridge = ControllerInputBridge()

    private val onExtraDisplay by lazy { intent.getBooleanExtra(EXTRA_ON_EXTRA_DISPLAY, false) }
    private var extraDisplayResult: Intent? = null
    private var reported = false

    // Built once: dispatchGenericMotionEvent runs for every stick, trigger and mouse event.
    private val stickKeyDispatch: (
        KeyEvent,
    ) -> Boolean by lazy { controllerBridge.keyed(this) { super.dispatchKeyEvent(it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        hideSystemBars()
        if (onExtraDisplay) {
            // There is no game behind it here, only the launcher.
            window.setBackgroundDrawableResource(R.color.secondary_display_background)
            GameService.activeGameActivity?.extraDisplayMenu = this
        }

        val extras = intent.extras
        val legacyFastForwardEnabled = extras?.getBoolean(GameMenuContract.EXTRA_FAST_FORWARD, false) ?: false
        val frameSpeed =
            extras?.getFloat(
                GameMenuContract.EXTRA_FRAME_SPEED,
                if (legacyFastForwardEnabled) 2f else 1f,
            ) ?: 1f

        val gameMenuRequest =
            GameMenuRequest(
                coreOptions =
                    intent
                        .serializable<Array<OmnidroidCoreOption>>(GameMenuContract.EXTRA_CORE_OPTIONS)
                        ?.toList()
                        ?: throw InvalidParameterException("Missing EXTRA_CORE_OPTIONS"),
                advancedCoreOptions =
                    intent
                        .serializable<Array<OmnidroidCoreOption>>(GameMenuContract.EXTRA_ADVANCED_CORE_OPTIONS)
                        ?.toList()
                        ?: throw InvalidParameterException("Missing EXTRA_ADVANCED_CORE_OPTIONS"),
                game =
                    intent.serializable<Game>(GameMenuContract.EXTRA_GAME)
                        ?: throw InvalidParameterException("Missing EXTRA_GAME"),
                coreConfig =
                    intent.serializable<SystemCoreConfig>(GameMenuContract.EXTRA_SYSTEM_CORE_CONFIG)
                        ?: throw InvalidParameterException("Missing EXTRA_SYSTEM_CORE_CONFIG"),
                audioEnabled =
                    extras?.getBoolean(GameMenuContract.EXTRA_AUDIO_ENABLED, false) ?: false,
                fastForwardSupported =
                    extras?.getBoolean(GameMenuContract.EXTRA_FAST_FORWARD_SUPPORTED, false) ?: false,
                frameSpeed = frameSpeed,
                numDisks =
                    extras?.getInt(GameMenuContract.EXTRA_DISKS, 0) ?: 0,
                currentDisk =
                    extras?.getInt(GameMenuContract.EXTRA_CURRENT_DISK, 0) ?: 0,
                rewindSupported = extras?.getBoolean(GameMenuContract.EXTRA_REWIND_SUPPORTED, false) ?: false,
                rewindUnavailable =
                    extras?.getString(GameMenuContract.EXTRA_REWIND_UNAVAILABLE)?.let(RewindUnavailable::valueOf),
                editTouchControlsSupported =
                    extras?.getBoolean(GameMenuContract.EXTRA_EDIT_TOUCH_CONTROLS_SUPPORTED, true) ?: true,
                tiltSensorSupported = extras?.getBoolean(GameMenuContract.EXTRA_TILT_SENSOR_SUPPORTED, false) ?: false,
                quitLosesProgress = extras?.getBoolean(GameMenuContract.EXTRA_QUIT_LOSES_PROGRESS, false) ?: false,
            )

        setContent {
            GameMenuScreen(gameMenuRequest)
        }
    }

    @Composable
    private fun GameMenuScreen(gameMenuRequest: GameMenuRequest) {
        AppTheme(syncSystemBars = false) {
            remember {
                validateSideMenuDestinations(
                    GameMenuRoute.entries.map { SideMenuDestination(it.route, it.titleId, it.parent?.route) },
                )
            }
            val navController = rememberNavController()
            val controllerNav = remember { ControllerNavigationState() }
            val menu = rememberSideMenuState()
            var pendingCommand by remember { mutableStateOf<InGameMenuCommand?>(null) }
            val currentRoute =
                navController
                    .currentBackStackEntryAsState()
                    .value
                    ?.destination
                    ?.route
                    ?.let { GameMenuRoute.findByRoute(it) } ?: GameMenuRoute.HOME
            val gamePads = remember { inputDeviceManager.getGamePadsObservable() }
            val gamepadConnected =
                gamePads
                    .collectAsState(emptyList())
                    .value
                    .any { it.getOmnidroidInputDevice() is OmnidroidInputDeviceGamePad }
            val enabledGamepads =
                remember { inputDeviceManager.getEnabledInputsObservable() }
                    .collectAsState(emptyList())
                    .value
                    .filter { it.getOmnidroidInputDevice() is OmnidroidInputDeviceGamePad }
                    .distinctBy { it.descriptor }
            val raSessionState by hardcorePolicy.sessionState.collectAsState()
            val raActiveGame by raCoordinator.engine.activeGame.collectAsState()
            val raSummary by raCoordinator.engine.activeSummary.collectAsState()
            val raLoadStatus by raCoordinator.loadStatus.collectAsState()
            val raReady = raSessionState.moduleLoaded && raSessionState.loggedIn
            val hardcoreActive = raSessionState.isHardcoreActive && raCoordinator.engine.isModuleLoaded()
            val raResolution =
                remember(gameMenuRequest.game.systemId, gameMenuRequest.coreConfig.coreID) {
                    val sys = runCatching { GameSystem.findById(gameMenuRequest.game.systemId) }.getOrNull()
                    if (sys != null) {
                        RaCoreCatalog.resolve(
                            coreID = gameMenuRequest.coreConfig.coreID,
                            systemID = sys.id,
                            engine = raCoordinator.engine,
                        )
                    } else {
                        null
                    }
                }
            val raSummaryText =
                remember(raActiveGame, raSummary, hardcoreActive) {
                    val badge =
                        getString(
                            if (hardcoreActive) R.string.ra_menu_hardcore_badge else R.string.ra_menu_softcore_badge,
                        )
                    raSummary?.let { s ->
                        val unlocked = localizedNumber(s.numUnlockedAchievements)
                        "$unlocked/${localizedNumber(s.numCoreAchievements)} • $badge"
                    } ?: raActiveGame?.title?.let { "$it ($badge)" }
                }
            val hints =
                ControllerHints.standard(
                    select = stringResource(R.string.controller_hint_select),
                    back = stringResource(R.string.controller_hint_back),
                )

            fun requestClose(command: InGameMenuCommand) {
                if (!menu.transition.targetState) return
                pendingCommand = command
                menu.closeThen()
            }
            SideEffect {
                controllerBridge.navigation = controllerNav
                controllerNav.onBack = {
                    if (currentRoute.canGoBack()) navController.popBackStack() else menu.closeThen()
                }
                controllerNav.setHints(hints)
            }
            CompositionLocalProvider(
                LocalControllerNavigation provides controllerNav,
                LocalSideMenuFillsScreen provides onExtraDisplay,
            ) {
                Box(Modifier.fillMaxSize()) {
                    SideMenuScaffold(
                        state = menu,
                        title = stringResource(currentRoute.titleId),
                        canGoBack = currentRoute.canGoBack(),
                        onBack = { navController.popBackStack() },
                        bottomReserved = if (gamepadConnected) ControllerHintBarRowHeight else 0.dp,
                        onClosed = { onResult { pendingCommand?.writeTo(this) } },
                    ) {
                        SideMenuNavHost(navController, GameMenuRoute.HOME.route) {
                            composable(GameMenuRoute.HOME) {
                                GameMenuHomeScreen(
                                    navController,
                                    gameMenuRequest,
                                    onCommand = { requestClose(it) },
                                    saveSyncSupported = saveSyncManager.isSupported(),
                                    raVisible =
                                        raResolution?.supported == true && (raReady || raLoadStatus.problem != null),
                                    raReady = raReady,
                                    hardcoreActive = hardcoreActive,
                                    raSummarySubtitle =
                                        raLoadStatus.messageRes()?.let { stringResource(it) } ?: raSummaryText,
                                    gamepads = enabledGamepads,
                                )
                            }
                            composable(GameMenuRoute.ON_SCREEN_SHORTCUTS) {
                                GameMenuShortcutsScreen(gameMenuRequest)
                            }
                            composable(GameMenuRoute.PERFORMANCE_OVERLAY) {
                                GameMenuPerformanceOverlayScreen()
                            }
                            composable(GameMenuRoute.CHEATS) {
                                com.omnidroid.app.mobile.feature.gamemenu.cheats.GameMenuCheatsScreen(
                                    viewModel(
                                        factory =
                                            com.omnidroid.app.mobile.feature.gamemenu.cheats.GameMenuCheatsViewModel
                                                .Factory(
                                                    applicationContext,
                                                    gameMenuRequest,
                                                ),
                                    ),
                                    gameMenuRequest,
                                    hardcoreActive,
                                )
                            }
                            composable(GameMenuRoute.ACHIEVEMENTS) {
                                GameMenuAchievementsScreen(coordinator = raCoordinator)
                            }
                            composable(GameMenuRoute.SAVE) {
                                GameMenuStatesScreen(
                                    viewModel(
                                        factory =
                                            GameMenuStatesViewModel.Factory(
                                                application,
                                                gameMenuRequest,
                                                statesManager,
                                                false,
                                                statesPreviewManager,
                                            ),
                                    ),
                                    mode = StatesMenuMode.SAVE,
                                    onStateClicked = {
                                        requestClose(InGameMenuCommand.Save(it))
                                    },
                                    onNewStateClicked = { requestClose(InGameMenuCommand.SaveNew) },
                                )
                            }
                            composable(GameMenuRoute.LOAD) {
                                GameMenuStatesScreen(
                                    viewModel(
                                        factory =
                                            GameMenuStatesViewModel.Factory(
                                                application,
                                                gameMenuRequest,
                                                statesManager,
                                                true,
                                                statesPreviewManager,
                                            ),
                                    ),
                                    mode = StatesMenuMode.LOAD,
                                    onStateClicked = {
                                        requestClose(InGameMenuCommand.Load(it))
                                    },
                                    onAutoSaveClicked = { requestClose(InGameMenuCommand.LoadAutoSave) },
                                    hardcoreActive = hardcoreActive,
                                )
                            }
                            composable(GameMenuRoute.OPTIONS) {
                                GameMenuCoreOptionsScreen(
                                    viewModel(
                                        factory =
                                            GameMenuCoreOptionsViewModel.Factory(
                                                inputDeviceManager,
                                            ),
                                    ),
                                    gameMenuRequest,
                                    canApplyCoreOption = { key, value ->
                                        hardcorePolicy.canApplyCoreOption(
                                            libraryName =
                                                raResolution?.libraryName?.ifBlank { null }
                                                    ?: raCoordinator.engine.getLoadedLibraryName(),
                                            consoleId = raResolution?.consoleId ?: 0,
                                            key = key,
                                            value = value,
                                        )
                                    },
                                )
                            }
                        }
                    }
                    if (gamepadConnected) {
                        ControllerHintBar(
                            visible = menu.transition.targetState,
                            hints = controllerNav.hints.value,
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    private fun onResult(block: Intent.() -> Unit) {
        val resultIntent = Intent()
        resultIntent.block()
        setResult(RESULT_OK, resultIntent)
        extraDisplayResult = resultIntent
        finish()
        overridePendingTransition(0, 0)
    }

    override fun finish() {
        super.finish()
        reportToGame()
        if (onExtraDisplay) (application as OmnidroidApplication).displays.returnFocus(this)
    }

    override fun onDestroy() {
        // The system can remove the task without calling finish().
        if (isFinishing) reportToGame()
        super.onDestroy()
    }

    /** A menu in a task of its own can't return an activity result; the game shares this process. */
    private fun reportToGame() {
        if (!onExtraDisplay || reported) return
        reported = true
        GameService.activeGameActivity?.onExtraDisplayMenuClosed(this, extraDisplayResult)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && isNavigationKey(event.keyCode)) {
            runCatching { controllerBridge.navigation?.contentFocusRequester?.requestFocus() }
        }
        return controllerBridge.dispatchKey(event) { super.dispatchKeyEvent(it) }
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        // No focus grab here: a stick streams motion events and would pull focus back mid-move.
        if (controllerBridge.dispatchMotion(event, stickKeyDispatch)) {
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun isNavigationKey(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_DPAD_UP ||
            keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
            keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
            keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ||
            keyCode == KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == KeyEvent.KEYCODE_BUTTON_A ||
            keyCode == KeyEvent.KEYCODE_BUTTON_1 ||
            keyCode == KeyEvent.KEYCODE_ENTER

    override fun onResume() {
        super.onResume()
        hideSystemBars()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    companion object {
        const val EXTRA_ON_EXTRA_DISPLAY = "on_extra_display"
    }
}
