package com.omnidroid.app.mobile.feature.main

import com.omnidroid.common.displayToast
import com.omnidroid.app.shared.GameShortcut
import com.omnidroid.app.shared.settings.SaveFolderOfferDialog
import androidx.lifecycle.withResumed
import androidx.compose.material3.Text

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import com.omnidroid.BuildConfig
import com.omnidroid.R
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.mobile.feature.addconsole.AddConsoleScreen
import com.omnidroid.app.mobile.feature.addconsole.AddConsoleViewModel
import com.omnidroid.app.mobile.feature.displays.DisplaysDialog
import com.omnidroid.app.mobile.feature.gamedetails.GameDetailsScreen
import com.omnidroid.app.mobile.feature.gamedetails.GameDetailsViewModel
import com.omnidroid.app.mobile.feature.gamedetails.SecondaryGameDetails
import com.omnidroid.app.mobile.feature.library.LibraryFilter
import com.omnidroid.app.mobile.feature.library.LibraryLayout
import com.omnidroid.app.mobile.feature.library.LibraryScreen
import com.omnidroid.app.mobile.feature.library.LibrarySelection
import com.omnidroid.app.mobile.feature.library.LibraryStartupStore
import com.omnidroid.app.mobile.feature.library.LibraryTopBar
import com.omnidroid.app.mobile.feature.library.LibraryViewModel
import com.omnidroid.app.mobile.feature.library.activeZoom
import com.omnidroid.app.mobile.feature.library.activeZoomMax
import com.omnidroid.app.mobile.feature.library.libraryCanZoom
import com.omnidroid.app.mobile.feature.library.usesListZoom
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import com.omnidroid.app.mobile.feature.library.RegisteredSystemsStore
import com.omnidroid.app.mobile.feature.library.gamemenu.LibraryGameMenu
import com.omnidroid.app.mobile.feature.library.gamemenu.LibraryGameMenuActions
import com.omnidroid.app.mobile.feature.profile.ProfileScreen
import com.omnidroid.app.mobile.feature.profile.ProfileViewModel
import com.omnidroid.app.mobile.feature.settings.general.SettingsViewModel
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.DialogWidth
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.mobile.shared.compose.ui.AppTheme
import com.omnidroid.app.mobile.shared.compose.ui.GameCoverOrigin
import com.omnidroid.app.mobile.shared.compose.ui.LocalAdaptiveLayout
import com.omnidroid.app.mobile.shared.compose.ui.topBarTopInset
import com.omnidroid.app.mobile.shared.compose.ui.calculateAdaptiveLayoutSpec
import com.omnidroid.app.mobile.shared.compose.ui.homeChromeColor
import com.omnidroid.app.mobile.shared.controller.ControllerHintBar
import com.omnidroid.app.mobile.shared.controller.ControllerHints
import com.omnidroid.app.mobile.shared.controller.ControllerInputBridge
import com.omnidroid.app.mobile.shared.controller.ControllerNavigationState
import com.omnidroid.app.mobile.shared.controller.LocalControllerNavigation
import com.omnidroid.app.shared.GameInteractor
import com.omnidroid.app.shared.displays.DisplayClient
import com.omnidroid.app.shared.displays.LibraryPanel
import com.omnidroid.app.shared.displays.SecondarySettingsActivity
import com.omnidroid.app.shared.displays.SettingsPanel
import com.omnidroid.app.shared.game.BaseGameActivity
import com.omnidroid.app.shared.game.GamePlatformSession
import com.omnidroid.app.shared.input.InputDeviceManager
import com.omnidroid.app.shared.input.omnidroiddevice.OmnidroidInputDeviceGamePad
import com.omnidroid.app.shared.input.omnidroiddevice.getOmnidroidInputDevice
import com.omnidroid.app.shared.library.PendingOperationsMonitor
import com.omnidroid.app.shared.main.BusyActivity
import com.omnidroid.app.shared.main.GameLaunchTaskHandler
import com.omnidroid.app.shared.ra.RetroAchievementsCoordinator
import com.omnidroid.app.shared.settings.SettingsInteractor
import com.omnidroid.app.tv.channel.ChannelUpdateWork
import com.omnidroid.app.tv.shared.TVHelper
import com.omnidroid.app.mobile.shared.compose.ui.TvSafeMargin
import com.omnidroid.app.update.AppUpdateOverlay
import com.omnidroid.app.update.AppUpdater
import com.omnidroid.common.coroutines.safeLaunch
import com.omnidroid.ext.feature.review.ReviewManager
import com.omnidroid.lib.android.RetrogradeComponentActivity
import com.omnidroid.lib.bios.BiosManager
import com.omnidroid.lib.core.CoreUpdater
import com.omnidroid.lib.core.CoresSelection
import com.omnidroid.lib.core.MetadataSliceInstaller
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.library.MetaSystemID
import android.content.Context
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.savesync.SaveSyncManager
import com.omnidroid.lib.storage.DirectoriesManager
import dagger.hilt.android.AndroidEntryPoint
import de.charlex.compose.material3.HtmlText
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import retrofit2.Retrofit

@AndroidEntryPoint
class MainActivity : RetrogradeComponentActivity(), BusyActivity {
    private var consoleRequest by mutableStateOf<Pair<MetaSystemID, Int>?>(null)
    private var consoleRequestSequence = 0
    private var resumeCheckPending = false

    companion object {
        private const val EXTRA_CONSOLE = "console_setup_meta_system"
        private const val EXTRA_PLAY_GAME_ID = "play_game_id"
        private const val EXTRA_PLAY_LOAD_SAVE = "play_load_save"

        fun consoleIntent(context: Context, console: MetaSystemID): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_CONSOLE, console.name)

        fun playIntent(
            context: Context,
            gameId: Int,
            loadSave: Boolean,
        ): Intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_PLAY_GAME_ID, gameId)
                .putExtra(EXTRA_PLAY_LOAD_SAVE, loadSave)
    }

    private fun readPlayRequest(intent: Intent) {
        val gameId = intent.getIntExtra(EXTRA_PLAY_GAME_ID, 0)
        if (gameId == 0) return
        val loadSave = intent.getBooleanExtra(EXTRA_PLAY_LOAD_SAVE, true)
        intent.removeExtra(EXTRA_PLAY_GAME_ID)
        lifecycleScope.launch {
            val game =
                retrogradeDb.gameDao().selectById(gameId)?.takeIf { it.isAvailable } ?: run {
                    // A home screen shortcut outlives its game.
                    displayToast(R.string.game_shortcut_missing)
                    return@launch
                }
            lifecycle.withResumed {
                if (loadSave) gameInteractor.onGamePlay(game) else gameInteractor.onGameRestart(game)
            }
        }
    }

    private fun readConsoleRequest(intent: Intent) {
        val console = intent.getStringExtra(EXTRA_CONSOLE)?.let {
            runCatching { MetaSystemID.valueOf(it) }.getOrNull()
        } ?: return
        consoleRequest = console to ++consoleRequestSequence
        intent.removeExtra(EXTRA_CONSOLE)
    }
    @Inject
    lateinit var gameLaunchTaskHandler: GameLaunchTaskHandler

    @Inject
    lateinit var saveSyncManager: SaveSyncManager

    @Inject
    lateinit var retrogradeDb: RetrogradeDatabase

    @Inject
    lateinit var libretroDb: com.omnidroid.metadata.libretrodb.db.LibretroDBManager

    @Inject
    lateinit var sliceInstaller: MetadataSliceInstaller

    @Inject
    lateinit var settingsManager: com.omnidroid.app.mobile.feature.settings.SettingsManager

    @Inject
    lateinit var gameInteractor: GameInteractor

    @Inject
    lateinit var gameDeletion: com.omnidroid.app.shared.library.GameDeletion

    @Inject
    lateinit var biosManager: BiosManager

    @Inject
    lateinit var directoriesManager: DirectoriesManager

    @Inject
    lateinit var retrofit: Retrofit

    @Inject
    lateinit var sharedPreferences: android.content.SharedPreferences

    @Inject
    lateinit var coresSelection: CoresSelection

    @Inject
    lateinit var settingsInteractor: SettingsInteractor

    @Inject
    lateinit var inputDeviceManager: InputDeviceManager

    @Inject
    lateinit var coreUpdater: CoreUpdater

    @Inject
    lateinit var coreVariablesManager: com.omnidroid.lib.core.CoreVariablesManager

    @Inject
    lateinit var raCoordinator: RetroAchievementsCoordinator

    @Inject
    lateinit var displayClient: DisplayClient

    @Inject
    lateinit var appUpdater: AppUpdater

    private val reviewManager = ReviewManager()
    private val controllerBridge = ControllerInputBridge()

    // Built once: dispatchGenericMotionEvent runs for every stick, trigger and mouse event.
    private val stickKeyDispatch: (KeyEvent) -> Boolean by lazy { controllerBridge.keyed(this) { super.dispatchKeyEvent(it) } }
    private var notificationPermissionCallback: ((Boolean) -> Unit)? = null
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            notificationPermissionCallback?.invoke(granted)
            notificationPermissionCallback = null
        }

    private val appUpdateLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { }

    private val mainViewModel: MainViewModel by viewModels {
        MainViewModel.Factory(applicationContext)
    }

    private val storagePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        enableEdgeToEdge(
            SystemBarStyle.dark(Color.TRANSPARENT),
            SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (LauncherReentry.finishIfDuplicate(this)) return
        readConsoleRequest(intent)
        resumeCheckPending =
            isLauncherOpen(savedInstanceState == null, intent.action, intent.categories, intent.flags)
        readPlayRequest(intent)
        hideSystemBars()
        ensureLegacyStoragePermissionsIfNeeded()

        OmnidroidApplication.scope(this).safeLaunch {
            reviewManager.initialize(applicationContext)
        }

        OmnidroidApplication.scope(this).safeLaunch {
            runCatching { appUpdater.checkForUpdate(force = false) }
        }

        setContent {
            val navController = rememberNavController()
            MainScreen(navController)
        }
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
    @Composable
    private fun MainScreen(navController: NavHostController) {
        AppTheme {
            LaunchedEffect(consoleRequest) {
                if (consoleRequest != null) {
                    navController.navigate(MainRoute.ADD_CONSOLES.route) { launchSingleTop = true }
                }
            }
            val controllerNav = remember { ControllerNavigationState() }
            val focusManager = LocalFocusManager.current
            val navBackStackEntry = navController.currentBackStackEntryAsState()
            val currentDestination = navBackStackEntry.value?.destination
            val currentRoute =
                currentDestination?.route
                    ?.let { MainRoute.findByRoute(it) }
                    ?: MainRoute.HOME

            val infoDialogDisplayed =
                remember {
                    mutableStateOf(false)
                }
            val showDisplays =
                remember {
                    mutableStateOf(false)
                }
            val displaysState = displayClient.state.collectAsState().value

            val selectedGameState =
                remember {
                    mutableStateOf<Game?>(null)
                }
            val scope = rememberCoroutineScope()

            var lastClickedGame by remember { mutableStateOf<Game?>(null) }

            val openGameDetails = { game: Game ->
                lastClickedGame = game
                navController.navigateToGameDetails(game.id)
            }

            val closeGameDetails = {
                navController.popBackStack()
            }

            val librarySelection = remember { LibrarySelection() }

            val onGameFavoriteToggle = { game: Game, isFavorite: Boolean ->
                gameInteractor.onFavoriteToggle(game, isFavorite)
            }

            // Keep the lazily started pending-operation monitor active for isBusy().
            mainViewModel.state.collectAsState()

            val registeredSystemsStore =
                remember {
                    RegisteredSystemsStore(applicationContext)
                }
            val startupStore =
                remember {
                    LibraryStartupStore(applicationContext)
                }
            val libraryViewModel =
                viewModel<LibraryViewModel>(
                    factory =
                        LibraryViewModel.Factory(
                            applicationContext,
                            retrogradeDb,
                            registeredSystemsStore,
                            startupStore,
                        ),
                )
            val libraryState = libraryViewModel.state.collectAsState().value
            val waitingFor by libraryViewModel.waitingFor.collectAsState()
            val onGameClick = { game: Game ->
                // With details on an extra display, the first tap picks the game to show there. A
                // controller has already picked it, and the console view picks by centring.
                if (displaysState.hasOutput &&
                    libraryState.layout != LibraryLayout.CONSOLE &&
                    librarySelection.game?.id != game.id
                ) {
                    librarySelection.choose(game)
                } else {
                    openGameDetails(game)
                }
            }
            val gamepadConnected =
                inputDeviceManager.getGamePadsObservable()
                    .collectAsState(emptyList())
                    .value
                    .any { it.getOmnidroidInputDevice() is OmnidroidInputDeviceGamePad }

            // The same menu opens over this screen, or on a dual-screen device's other display.
            val latestRoute by rememberUpdatedState(currentRoute)
            val gameMenu: @Composable (MutableState<Game?>) -> Unit = { menuGame ->
                LibraryGameMenu(
                    selectedGameState = menuGame,
                    retrogradeDb = retrogradeDb,
                    saveSyncSupported = gameInteractor.isSaveSyncSupported(),
                    gamepadConnected = gamepadConnected,
                    deletion = gameDeletion,
                    actions = LibraryGameMenuActions(
                        play = {
                            libraryViewModel.clearSearchQuery()
                            gameInteractor.onGamePlay(it)
                        },
                        restart = {
                            libraryViewModel.clearSearchQuery()
                            gameInteractor.onGameRestart(it)
                        },
                        favorite = { game: Game, isFavorite: Boolean ->
                            gameInteractor.onFavoriteToggle(game, isFavorite)
                        },
                        cloudOverride = { game, override -> gameInteractor.setCloudOverride(game, override) },
                        frameSpeed = { game, speed -> gameInteractor.setFrameSpeed(game, speed) },
                        syncNow = { gameInteractor.syncGameNow(it) },
                        setThumbnail = { game, uri -> gameInteractor.onSetCustomCover(game, uri) },
                        removeThumbnail = { gameInteractor.onRemoveCustomCover(it) },
                        setCoverUrl = { game, result -> gameInteractor.onSetCoverUrl(game, result) },
                        fixMatch = { game, result -> gameInteractor.onFixGameMatch(game, result) },
                        setName = { game, name -> gameInteractor.onSetCustomName(game, name) },
                        removeName = { gameInteractor.onRemoveCustomName(it) },
                        hide = {
                            menuGame.value = null
                            librarySelection.forget(it)
                            if (latestRoute == MainRoute.GAME_DETAILS) closeGameDetails()
                            gameInteractor.onHide(it)
                        },
                        deleted = { game, savesLeft ->
                            menuGame.value = null
                            librarySelection.forget(game)
                            if (latestRoute == MainRoute.GAME_DETAILS) closeGameDetails()
                            val message = if (savesLeft) R.string.game_delete_file_saves_left else R.string.game_delete_file_done
                            displayToast(message)
                        },
                        addShortcut = gameInteractor::onAddShortcut.takeIf { GameShortcut.isSupported(this@MainActivity) },
                    ),
                )
            }
            val latestGameMenu by rememberUpdatedState(gameMenu)
            val openGameSettings = { game: Game ->
                val opened =
                    openSettingsPanel { host ->
                        val menuGame = remember { mutableStateOf<Game?>(game) }
                        SecondaryGameSettings { latestGameMenu(menuGame) }
                        LaunchedEffect(menuGame.value == null) { if (menuGame.value == null) host.finish() }
                    }
                if (!opened) selectedGameState.value = game
            }
            val openSettings = {
                val opened =
                    openSettingsPanel { host ->
                        SecondarySettings(
                            host = host,
                            viewModelFactory =
                                settingsViewModelFactory(SettingsInteractor(host, directoriesManager)),
                            availableConsoles =
                                libraryViewModel.state
                                    .collectAsState()
                                    .value.sidebarSystems,
                            gamepadConnected = gamepadConnected,
                        )
                    }
                if (!opened) navController.navigateToRoute(MainRoute.SETTINGS)
            }
            // The panel draws with this screen's state, so it can't outlive it.
            DisposableEffect(Unit) { onDispose { displayClient.closeSettings() } }
            val showLibraryPanel = currentRoute == MainRoute.HOME && librarySelection.game != null
            DisposableEffect(showLibraryPanel) {
                val panel =
                    LibraryPanel(this@MainActivity) {
                        // GameDetailsScreen registers a file picker, which the extra display's window can't host.
                        CompositionLocalProvider(LocalActivityResultRegistryOwner provides this@MainActivity) {
                            SecondaryGameDetails(
                                selected = librarySelection.game,
                                viewModelFactory = { game ->
                                    GameDetailsViewModel.Factory(
                                        applicationContext,
                                        retrogradeDb,
                                        settingsManager,
                                        game.id,
                                        initialGame = game,
                                        raUsername = { raCoordinator.dataUsername() },
                                    )
                                },
                                onPlay = {
                                    libraryViewModel.clearSearchQuery()
                                    gameInteractor.onGamePlay(it)
                                },
                                onFavoriteToggle = onGameFavoriteToggle,
                                onOpenSettings = openGameSettings,
                            )
                        }
                    }
                if (showLibraryPanel) displayClient.showLibraryPanel(panel)
                onDispose { displayClient.removeLibraryPanel(panel) }
            }
            val lifecycleOwner = LocalLifecycleOwner.current
            LaunchedEffect(lifecycleOwner) {
                lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    libraryViewModel.autoSyncLibrary(this@MainActivity)
                }
            }
            DisposableEffect(libraryViewModel) {
                val watcher =
                    com.omnidroid.app.shared.library.LocalFolderWatcher(this@MainActivity) {
                        libraryViewModel.autoSyncLibrary(this@MainActivity)
                    }
                watcher.start()
                onDispose { watcher.stop() }
            }
            val portraitNow = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
            // L2/R2 zoom the grid, and the list between one and two columns in landscape.
            val canZoom = libraryCanZoom(libraryState.layout, portraitNow)
            val libraryHints =
                ControllerHints.library(
                    switchConsoles = stringResource(R.string.controller_hint_switch_consoles),
                    zoom = if (canZoom) stringResource(R.string.controller_hint_zoom) else null,
                    select = stringResource(R.string.controller_hint_select),
                    back = stringResource(R.string.controller_hint_back),
                    options = stringResource(R.string.controller_hint_options),
                    search = stringResource(R.string.controller_hint_search),
                )
            val standardHints =
                ControllerHints.standard(
                    select = stringResource(R.string.controller_hint_select),
                    back = stringResource(R.string.controller_hint_back),
                    options = stringResource(R.string.controller_hint_options),
                )
            val simpleHints =
                ControllerHints.standard(
                    select = stringResource(R.string.controller_hint_select),
                    back = stringResource(R.string.controller_hint_back),
                )
            val addConsoleHints =
                ControllerHints.carousel(
                    switchConsoles = stringResource(R.string.controller_hint_switch_consoles),
                    select = stringResource(R.string.controller_hint_manage),
                    back = stringResource(R.string.controller_hint_back),
                )
            val settingsHints =
                ControllerHints.carousel(
                    switchConsoles = stringResource(R.string.controller_hint_switch_categories),
                    select = stringResource(R.string.controller_hint_select),
                    back = stringResource(R.string.controller_hint_back),
                )

            LaunchedEffect(currentRoute, selectedGameState.value, libraryState.layout) {
                controllerNav.setHints(
                    when {
                        selectedGameState.value != null -> simpleHints
                        currentRoute == MainRoute.HOME -> libraryHints
                        currentRoute == MainRoute.GAME_DETAILS -> standardHints
                        currentRoute == MainRoute.ADD_CONSOLES -> addConsoleHints
                        currentRoute == MainRoute.SETTINGS -> settingsHints
                        else -> simpleHints
                    },
                )
            }

            controllerNav.onBack = {
                if (controllerNav.modalNavigation != null) {
                    controllerNav.modalNavigation?.onBack?.invoke()
                } else if (controllerNav.textInputActive || controllerNav.searchArmed.value) {
                    controllerNav.dismissSearch()
                } else if (currentRoute == MainRoute.GAME_DETAILS) {
                    closeGameDetails()
                } else if (currentRoute == MainRoute.ADD_CONSOLES) {
                    onBackPressedDispatcher.onBackPressed()
                } else {
                    handleLauncherBack(
                        navController = navController,
                        currentRoute = currentRoute,
                        libraryState = libraryState,
                        infoDialogDisplayed = infoDialogDisplayed,
                        selectedGameState = selectedGameState,
                        showDisplays = showDisplays,
                        libraryViewModel = libraryViewModel,
                    )
                }
            }
            controllerNav.onOptions = {
                val focusedGame = controllerNav.focusedGame.value
                when {
                    controllerNav.modalNavigation != null -> controllerNav.modalNavigation?.onOptions?.invoke()
                    focusedGame != null -> openGameSettings(focusedGame)
                    currentRoute != MainRoute.SETTINGS -> openSettings()
                }
            }
            controllerNav.onSearch = {
                when (currentRoute) {
                    MainRoute.HOME -> { }
                    MainRoute.GAME_DETAILS -> closeGameDetails()
                    else -> navigateToLibraryHome(navController)
                }
                controllerNav.searchArmed.value = true
            }
            controllerNav.onScan = {
                if (currentRoute == MainRoute.HOME && !libraryState.operationInProgress) {
                    libraryViewModel.syncLibrary(this@MainActivity)
                }
            }
            controllerNav.onZoomIn = {
                if (currentRoute == MainRoute.HOME) {
                    libraryViewModel.zoomIn(resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT)
                }
            }
            controllerNav.onZoomOut = {
                if (currentRoute == MainRoute.HOME) {
                    libraryViewModel.zoomOut(resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT)
                }
            }
            controllerNav.onPrevConsole = {
                when (currentRoute) {
                    MainRoute.HOME -> libraryViewModel.cycleFilter(-1)
                    MainRoute.ADD_CONSOLES -> controllerNav.onCarouselPrev()
                    MainRoute.SETTINGS -> controllerNav.onCycleSettings?.invoke(-1)
                    else -> { }
                }
            }
            controllerNav.onNextConsole = {
                when (currentRoute) {
                    MainRoute.HOME -> libraryViewModel.cycleFilter(1)
                    MainRoute.ADD_CONSOLES -> controllerNav.onCarouselNext()
                    MainRoute.SETTINGS -> controllerNav.onCycleSettings?.invoke(1)
                    else -> { }
                }
            }
            SideEffect {
                controllerBridge.navigation = controllerNav
            }

            val detailsBackIsAPlainPop =
                currentRoute == MainRoute.GAME_DETAILS &&
                    selectedGameState.value == null &&
                    !infoDialogDisplayed.value &&
                    !showDisplays.value
            BackHandler(enabled = !detailsBackIsAPlainPop) {
                if (selectedGameState.value != null) {
                    selectedGameState.value = null
                } else if (currentRoute == MainRoute.GAME_DETAILS) {
                    closeGameDetails()
                } else {
                    handleLauncherBack(
                        navController = navController,
                        currentRoute = currentRoute,
                        libraryState = libraryState,
                        infoDialogDisplayed = infoDialogDisplayed,
                        selectedGameState = selectedGameState,
                        showDisplays = showDisplays,
                        libraryViewModel = libraryViewModel,
                    )
                }
            }

            // On a TV, keep the app clear of the picture edges many sets crop (overscan).
            val tvSafeArea =
                remember {
                    if (TVHelper.isTV(applicationContext)) {
                        Modifier.padding(horizontal = TvSafeMargin.horizontal, vertical = TvSafeMargin.vertical)
                    } else {
                        Modifier
                    }
                }
            BoxWithConstraints(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .then(tvSafeArea)
                        // The first D-pad press after a touch leaves touch mode and hands focus to the
                        // app from the top, which landed on the top bar's first icon. Send it to the
                        // screen's content instead (the games, a menu's rows).
                        .focusProperties {
                            onEnter = {
                                val navigation = controllerNav.modalNavigation ?: controllerNav
                                if (!navigation.searchArmed.value && !navigation.textInputActive) {
                                    navigation.contentFocusRequester?.let { runCatching { it.requestFocus() } }
                                }
                            }
                        }.focusGroup(),
            ) {
            val uiScaleStep =
                com.omnidroid.app.utils.settings.rememberSafePreferenceIntSettingState(
                    key = stringResource(id = R.string.pref_key_button_ui_scale_step),
                    defaultValue = com.omnidroid.app.mobile.feature.settings.uiscale.UiScaleHelper.DEFAULT_STEP,
                    preferences = sharedPreferences,
                )
            val uiScale =
                remember(uiScaleStep.value) {
                    com.omnidroid.app.mobile.feature.settings.uiscale.UiScaleHelper.scaleForStep(uiScaleStep.value)
                }
            val adaptiveSpec =
                remember(maxWidth, maxHeight, uiScale) {
                    calculateAdaptiveLayoutSpec(maxWidth, maxHeight, uiScale)
                }
            val portrait = maxHeight > maxWidth
            val portraitColumnWidth = maxWidth
            val libraryTopPadding =
                adaptiveSpec.topBarTopInset +
                    if (portrait) adaptiveSpec.topBarPortraitHeight else adaptiveSpec.topBarRowHeight
            val standardTopPadding = adaptiveSpec.topBarTopInset + adaptiveSpec.topBarRowHeight
            CompositionLocalProvider(
                LocalControllerNavigation provides controllerNav,
                LocalAdaptiveLayout provides adaptiveSpec,
            ) {
            val updateState by appUpdater.state.collectAsState()

            Scaffold(
                containerColor = homeChromeColor,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    if (gamepadConnected && controllerNav.modalNavigation == null) {
                        ControllerHintBar(
                            visible = true,
                            hints = controllerNav.hints.value,
                        )
                    }
                },
            ) { padding ->
                SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                    NavHost(
                        modifier = Modifier.fillMaxSize(),
                        navController = navController,
                        startDestination = MainRoute.HOME.route,
                        predictivePopEnterTransition = { _ ->
                            fadeIn(animationSpec = tween(predictiveFadeMillis(targetState)))
                        },
                        predictivePopExitTransition = { _ ->
                            fadeOut(animationSpec = tween(predictiveFadeMillis(initialState)))
                        },
                    ) {
                        composable(
                            MainRoute.HOME,
                            enterTransition = { fadeIn(animationSpec = tween(400, easing = FastOutSlowInEasing)) },
                            exitTransition = { fadeOut(animationSpec = tween(400, easing = FastOutSlowInEasing)) },
                            popEnterTransition = { fadeIn(animationSpec = tween(400, easing = FastOutSlowInEasing)) },
                            popExitTransition = { fadeOut(animationSpec = tween(400, easing = FastOutSlowInEasing)) },
                        ) {
                            LibraryScreen(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(padding)
                                        .padding(top = libraryTopPadding),
                                sharedTransitionScope = this@SharedTransitionLayout,
                                animatedVisibilityScope = this,
                                viewModel = libraryViewModel,
                                onGameClick = onGameClick,
                                onOpenContinueGame = { game ->
                                    lastClickedGame = game
                                    navController.navigateToGameDetails(game.id, GameCoverOrigin.Continue)
                                },
                                onContinueClick = {
                                    libraryViewModel.clearSearchQuery()
                                    gameInteractor.onGamePlay(it)
                                },
                                onGameLongClick = openGameSettings,
                                onFavoriteToggle = onGameFavoriteToggle,
                                onAddConsole = { navController.navigateToRoute(MainRoute.ADD_CONSOLES) },
                                controllerConnected = gamepadConnected,
                                portraitColumnWidth = portraitColumnWidth,
                                backdropTopBleed = libraryTopPadding,
                                selection = librarySelection,
                            )
                        }
                        composable(
                            MainRoute.GAME_DETAILS,
                            enterTransition = { fadeIn(animationSpec = tween(400, easing = FastOutSlowInEasing)) },
                            exitTransition = { fadeOut(animationSpec = tween(400, easing = FastOutSlowInEasing)) },
                            popEnterTransition = { fadeIn(animationSpec = tween(400, easing = FastOutSlowInEasing)) },
                            popExitTransition = { fadeOut(animationSpec = tween(400, easing = FastOutSlowInEasing)) },
                        ) { entry ->
                            val gameId = entry.arguments?.getInt("gameId") ?: return@composable
                            val initialGame = lastClickedGame?.takeIf { it.id == gameId }
                            var coverSearchGame by remember { mutableStateOf<Game?>(null) }
                            coverSearchGame?.let { searched ->
                                CoverSearchDialog(
                                    searched,
                                    onDismiss = { coverSearchGame = null },
                                    onUpdateCoverOnly = { gameInteractor.onSetCoverUrl(searched, it) },
                                    onFixFullMatch = { gameInteractor.onFixGameMatch(searched, it) },
                                )
                            }
                            GameDetailsScreen(
                                modifier =
                                    Modifier
                                        .fillMaxSize()
                                        .padding(padding)
                                        .padding(top = standardTopPadding),
                                sharedTransitionScope = this@SharedTransitionLayout,
                                animatedVisibilityScope = this,
                                coverOrigin = entry.gameCoverOrigin,
                                viewModel =
                                    viewModel(
                                        factory =
                                            GameDetailsViewModel.Factory(
                                                applicationContext,
                                                retrogradeDb,
                                                settingsManager,
                                                gameId,
                                                initialGame = initialGame,
                                                raUsername = { raCoordinator.dataUsername() },
                                            ),
                                    ),
                                onBack = {
                                    navController.popBackStack()
                                },
                                onPlay = {
                                    libraryViewModel.clearSearchQuery()
                                    gameInteractor.onGamePlay(it)
                                },
                                onFavoriteToggle = onGameFavoriteToggle,
                                onOpenSettings = openGameSettings,
                                onSetCustomName = { game, name -> gameInteractor.onSetCustomName(game, name) },
                                onSetCustomThumbnail = { game, uri -> gameInteractor.onSetCustomCover(game, uri) },
                                onSearchCover = { coverSearchGame = it },
                                onRemoveCover = { gameInteractor.onRemoveCustomCover(it) },
                                backdropTopBleed = standardTopPadding,
                            )
                        }
                    composable(MainRoute.ADD_CONSOLES) {
                        AddConsoleScreen(
                            initialConsole = consoleRequest?.first,
                            selectionRequest = consoleRequest?.second ?: 0,
                            onSelectionConsumed = { consoleRequest = null },
                            onOpenLibrary = { console ->
                                libraryViewModel.clearSearchQuery()
                                libraryViewModel.selectFilter(LibraryFilter.System(console))
                                navigateToLibraryHome(navController)
                            },
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(padding)
                                    .padding(top = standardTopPadding),
                            viewModel =
                                viewModel(
                                    factory =
                                        AddConsoleViewModel.Factory(
                                            applicationContext,
                                            retrogradeDb,
                                            registeredSystemsStore,
                                            coreUpdater,
                                            coresSelection,
                                            libretroDb,
                                            sliceInstaller,
                                        ),
                                ),
                        )
                    }
                    settingsDestinations(
                        navController = navController,
                        modifier = Modifier.fillMaxSize().padding(padding).padding(top = standardTopPadding),
                        viewModelFactory = settingsViewModelFactory(settingsInteractor),
                        availableConsoles = libraryState.sidebarSystems,
                    )
                    composable(MainRoute.PROFILE) {
                        ProfileScreen(
                            onGameClick = { gameId -> navController.navigateToGameDetails(gameId) },
                            onOpenRetroAchievementsSettings = openSettings,
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .padding(padding)
                                    .padding(top = standardTopPadding),
                            viewModel =
                                viewModel(
                                    factory =
                                        ProfileViewModel.Factory(
                                            applicationContext,
                                            retrogradeDb,
                                            registeredSystemsStore,
                                            raCoordinator,
                                        ),
                                ),
                        )
                    }
                }
            }

            gameMenu(selectedGameState)

            if (showDisplays.value) {
                DisplaysDialog(
                    state = displaysState,
                    onAutomaticChanged = displayClient::setAutomatic,
                    onHiddenChanged = displayClient::setHidden,
                    onConnectionSettings = { DisplayClient.openConnectionSettings(this@MainActivity) },
                    onDismiss = { showDisplays.value = false },
                )
            }

            SaveFolderOfferDialog(enabled = currentRoute == MainRoute.HOME)

            if (infoDialogDisplayed.value) {
                val message =
                    remember {
                        val systemFolders =
                            SystemID.values()
                                .joinToString(", ") { "<i>${it.dbname}</i>" }

                        getString(R.string.omnidroid_help_content)
                            .replace("\$SYSTEMS", systemFolders)
                    }

                OmnidroidDialog(
                    text = { HtmlText(text = message) },
                    width = DialogWidth.Standard,
                    onDismissRequest = { infoDialogDisplayed.value = false },
                    confirmButton = {
                        OmnidroidDialogButton(onClick = { infoDialogDisplayed.value = false }) {
                            Text(stringResource(R.string.settings_action_close))
                        }
                    },
                )
            }

            if (currentRoute != MainRoute.SETTINGS_UI_SCALE) {
                val listZoomActive = usesListZoom(libraryState.layout, portrait)
                val onTopBarZoomChange: (Int) -> Unit =
                    if (listZoomActive) libraryViewModel::setListZoom else libraryViewModel::setZoomDensity
                LibraryTopBar(
                    modifier = Modifier.fillMaxSize(),
                    bottomPadding = padding.calculateBottomPadding(),
                    syncProgress = libraryState.syncProgress,
                    waitingFor = waitingFor.takeIf { currentRoute == MainRoute.HOME },
                    gamepadConnected = gamepadConnected,
                    onRandomPressed = {
                        scope.launch { libraryViewModel.randomGame()?.let(openGameDetails) }
                    },
                    sort = libraryState.sort,
                    onSortChange = { libraryViewModel.setSort(it) },
                    onDisplaysPressed = {
                        displayClient.refresh()
                        showDisplays.value = true
                    },
                    onSettingsPressed = openSettings,
                    onProfilePressed = { navController.navigateToRoute(MainRoute.PROFILE) },
                    searchQuery = libraryState.searchQuery,
                    onSearchQueryChange = { libraryViewModel.changeQueryString(it) },
                    onClearSearch = { libraryViewModel.clearSearchQuery() },
                    hasSecondaryOutput = displaysState.hasOutput,
                    consoleTitleId =
                        (libraryState.filter as? LibraryFilter.System)?.metaSystemID?.titleResId,
                    consoleGameCount = libraryState.selectedSystemGameCount,
                    portrait = portrait,
                    showLibraryControls = currentRoute == MainRoute.HOME,
                    layout = libraryState.layout,
                    onLayoutChange = { libraryViewModel.setLayout(it) },
                    consoleBarAtBottom = portrait || libraryState.consoleBarBottomInLandscape,
                    zoomDensity = libraryState.activeZoom(portrait),
                    onZoomDensityChange = onTopBarZoomChange,
                    zoomMax = activeZoomMax(libraryState.layout, portrait),
                    showZoom = !gamepadConnected && libraryCanZoom(libraryState.layout, portrait),
                    onBackPressed =
                        if (currentRoute == MainRoute.HOME) {
                            null
                        } else ({
                            if (currentRoute == MainRoute.ADD_CONSOLES) onBackPressedDispatcher.onBackPressed()
                            else navController.popBackStack()
                        }),
                )
            }

            AppUpdateOverlay(
                state = updateState,
                supportsGitHubOptions = appUpdater.supportsGitHubOptions,
                onUpdate = {
                    appUpdater.startUpdate(this@MainActivity, appUpdateLauncher)
                },
                onLater = { appUpdater.dismissAvailable() },
                onSkip = { appUpdater.skipCurrentVersion() },
                onRestart = {
                    if (BuildConfig.GITHUB_UPDATES) {
                        appUpdater.onUnknownSourcesReturned(this@MainActivity)
                    } else {
                        appUpdater.completeFlexibleUpdate()
                    }
                },
                onDismissError = { appUpdater.dismissAvailable() },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            }
            }
            }
        }
    }

    private fun openSettingsPanel(content: @Composable (SecondarySettingsActivity) -> Unit) =
        displayClient.openSettings(this, SettingsPanel(content))

    private fun settingsViewModelFactory(interactor: SettingsInteractor) =
        SettingsViewModel.Factory(
            applicationContext,
            interactor,
            saveSyncManager,
            FlowSharedPreferences(SharedPreferencesHelper.getLegacySharedPreferences(applicationContext)),
        )

    /** Settings left open on the other display would keep the game's dashboard away. */
    @Deprecated("Deprecated in Java")
    override fun startActivityForResult(
        intent: Intent,
        requestCode: Int,
        options: Bundle?,
    ) {
        if (requestCode == BaseGameActivity.REQUEST_PLAY_GAME) displayClient.closeSettings()
        super.startActivityForResult(intent, requestCode, options)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        return controllerBridge.dispatchKey(event) { super.dispatchKeyEvent(it) }
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (controllerBridge.dispatchMotion(event, stickKeyDispatch)) {
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    override fun onResume() {
        super.onResume()
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        hideSystemBars()
        GamePlatformSession.reportLibrary(this)
        appUpdater.onHostResumed(this)
        resumeLastGameIfRequested()
    }

    /**
     * Settings > Startup: go straight back into the last game, once per launcher open. Pausing, a
     * new intent or an activity result clears [resumeCheckPending], which abandons a lookup in flight.
     */
    private fun resumeLastGameIfRequested() {
        if (!resumeCheckPending) return
        lifecycleScope.safeLaunch {
            if (!settingsManager.resumeLastGameOnLaunch()) return@safeLaunch
            val game =
                retrogradeDb
                    .gameDao()
                    .selectLastPlayed()
                    .first()
                    .firstOrNull()
                    ?.takeIf { it.isAvailable } ?: return@safeLaunch
            // The busy state starts idle until WorkManager reports, so read save syncs directly, just before launching.
            if (PendingOperationsMonitor(applicationContext).anySaveOperationInProgress().first()) return@safeLaunch
            if (!resumeCheckPending) return@safeLaunch
            resumeCheckPending = false
            gameInteractor.onGamePlay(game)
        }
    }

    override fun onPause() {
        super.onPause()
        resumeCheckPending = false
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readConsoleRequest(intent)
        resumeCheckPending = false
        readPlayRequest(intent)
    }

    private fun predictiveFadeMillis(entry: NavBackStackEntry): Int {
        return when (entry.destination.route) {
            MainRoute.HOME.route, MainRoute.GAME_DETAILS.route -> 400
            else -> 700
        }
    }

    private fun navigateToLibraryHome(navController: NavHostController) {
        val returnedHome = navController.popBackStack(MainRoute.HOME.route, inclusive = false)
        if (!returnedHome) {
            navController.navigate(MainRoute.HOME.route) {
                launchSingleTop = true
            }
        }
    }

    private fun handleLauncherBack(
        navController: NavHostController,
        currentRoute: MainRoute,
        libraryState: LibraryViewModel.UiState,
        infoDialogDisplayed: MutableState<Boolean>,
        selectedGameState: MutableState<Game?>,
        showDisplays: MutableState<Boolean>,
        libraryViewModel: LibraryViewModel,
    ) {
        when {
            showDisplays.value -> {
                showDisplays.value = false
            }
            infoDialogDisplayed.value -> {
                infoDialogDisplayed.value = false
            }
            selectedGameState.value != null -> {
                selectedGameState.value = null
            }
            currentRoute != MainRoute.HOME -> {
                navigateToLibraryHome(navController)
            }
            libraryState.searchQuery.isNotEmpty() -> {
                libraryViewModel.clearSearchQuery()
            }
            libraryState.filter !is LibraryFilter.All -> {
                libraryViewModel.selectFilter(LibraryFilter.All)
            }
        }
    }

    fun requestNotificationPermission(onResult: (Boolean) -> Unit) {
        notificationPermissionCallback = onResult
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun ensureLegacyStoragePermissionsIfNeeded() {
        if (TVHelper.isSAFSupported(this) || hasLegacyStoragePermission()) {
            return
        }
        storagePermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun hasLegacyStoragePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun activity(): Activity = this

    override fun isBusy(): Boolean = mainViewModel.state.value.operationInProgress

    override fun isSyncingSaves(): Boolean = mainViewModel.state.value.saveSyncInProgress

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        super.onActivityResult(requestCode, resultCode, data)
        // Coming back from a game or a picker (even into a recreated activity) is not a launcher open.
        resumeCheckPending = false

        when (requestCode) {
            BaseGameActivity.REQUEST_PLAY_GAME -> {
                lifecycleScope.safeLaunch {
                    gameLaunchTaskHandler.handleGameFinish(
                        this@MainActivity,
                        resultCode,
                        data,
                    )
                    if (TVHelper.isTV(applicationContext)) {
                        ChannelUpdateWork.enqueue(applicationContext)
                    }
                }
            }
        }
    }
}
