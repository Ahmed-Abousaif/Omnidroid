package com.omnidroid.app.mobile.feature.library

import android.content.Context
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.omnidroid.BuildConfig
import com.omnidroid.app.mobile.shared.compose.ui.LocalAdaptiveLayout
import com.omnidroid.app.mobile.shared.compose.ui.LocalShowConsoleName
import com.omnidroid.app.mobile.shared.compose.ui.homeChromeBackground
import com.omnidroid.app.mobile.shared.compose.ui.hugDisplayCutout
import com.omnidroid.app.mobile.shared.controller.LocalControllerNavigation
import com.omnidroid.app.shared.settings.StorageFrameworkPickerLauncher
import com.omnidroid.app.utils.android.benchmarkTag
import com.omnidroid.lib.library.MetaSystemID
import com.omnidroid.lib.library.db.entity.Game

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    viewModel: LibraryViewModel,
    onGameClick: (Game) -> Unit,
    onContinueClick: (Game) -> Unit,
    onGameLongClick: (Game) -> Unit,
    onFavoriteToggle: (Game, Boolean) -> Unit,
    onAddConsole: () -> Unit,
    controllerConnected: Boolean = false,
    portraitColumnWidth: Dp = Dp.Unspecified,
    backdropTopBleed: Dp = 0.dp,
    onOpenContinueGame: (Game) -> Unit = onGameClick,
    selection: LibrarySelection = remember { LibrarySelection() },
) {
    val state = viewModel.state.collectAsState().value
    val games = viewModel.games.collectAsLazyPagingItems()
    if (BuildConfig.BUILD_TYPE == "benchmarkRelease" || BuildConfig.BUILD_TYPE == "nonMinifiedRelease") {
        ReportDrawnWhen { games.loadState.refresh is LoadState.NotLoading }
    }
    var startupTarget by remember { mutableStateOf<MetaSystemID?>(null) }
    var backdropGame by remember { mutableStateOf<Game?>(null) }
    val consoleSelection =
        rememberConsoleSelection(listOf(state.filter, state.searchQuery, state.continueGame?.id, state.sort))
    val pagedScrollState = key(state.filter, state.searchQuery, state.sort) {
        rememberLibraryPagedScrollState()
    }

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxSize()
                .homeChromeBackground(),
    ) {
        val portrait = maxHeight > maxWidth
        // Optional in landscape: the horizontal bar along the bottom instead of the side rail.
        val consoleBarAtBottom = portrait || state.consoleBarBottomInLandscape
        // Whether a controller is in the console bar or rail, so the games don't pull focus back.
        var dockFocused by remember { mutableStateOf(false) }
        // The same games in either arrangement; only the dock around them differs.
        val libraryGames: @Composable (Modifier) -> Unit = { gamesModifier ->
            LibraryGames(
                modifier = gamesModifier,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                state = state,
                games = games,
                onGameClick = onGameClick,
                onOpenContinueGame = onOpenContinueGame,
                onContinueClick = onContinueClick,
                onGameLongClick = onGameLongClick,
                onFavoriteToggle = onFavoriteToggle,
                onSync = { viewModel.syncLibrary(it) },
                onClearSearch = { viewModel.clearSearchQuery() },
                onZoomDensityChange = { viewModel.setZoomDensity(it) },
                onListZoomChange = { viewModel.setListZoom(it) },
                onLayoutChange = { viewModel.setLayout(it) },
                onBackdropGameChange = {
                    backdropGame = it
                    it?.let(selection::choose)
                },
                selection = selection,
                consoleSelection = consoleSelection,
                pagedScrollState = pagedScrollState,
                requestInitialFocus = controllerConnected,
                dockFocused = { dockFocused },
                showZoomBar = !controllerConnected,
                portrait = portrait,
                consoleBarAtBottom = consoleBarAtBottom,
            )
        }
        if (state.layout == LibraryLayout.CONSOLE) {
            ConsoleBackdrop(
                game = backdropGame,
                modifier =
                    Modifier
                        .matchParentSize()
                        .bleedTop(backdropTopBleed),
            )
        }
        if (consoleBarAtBottom) {
            Column(
                modifier =
                    Modifier
                        .then(
                            if (!portrait) {
                                // Landscape: keep the games and the bar clear of the camera cutout.
                                Modifier.fillMaxWidth().hugDisplayCutout(WindowInsetsSides.Horizontal)
                            } else if (portraitColumnWidth != Dp.Unspecified) {
                                Modifier.width(portraitColumnWidth)
                            } else {
                                Modifier.fillMaxWidth()
                            },
                        )
                        .fillMaxHeight()
                        .align(Alignment.TopCenter),
            ) {
                libraryGames(Modifier.weight(1f))
                BottomConsoleBar(
                    modifier = Modifier.onFocusChanged { dockFocused = it.hasFocus },
                    filter = state.filter,
                    systems = state.sidebarSystems,
                    selectedGameCount = state.selectedSystemGameCount,
                    startupFilter = state.startupFilter,
                    onFilterSelected = { viewModel.selectFilter(it) },
                    onConsoleLongClick = { startupTarget = it },
                    onAddConsole = onAddConsole,
                )
            }
        } else {
            // The sidebar rail is pinned to the screen edge, so in landscape it runs under the
            // camera cutout. Inset the whole row rather than the rail itself, which is only
            // 80.dp wide and could not absorb the inset without clipping its buttons.
            Row(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .hugDisplayCutout(WindowInsetsSides.Horizontal),
            ) {
                LibrarySidebar(
                    modifier = Modifier.onFocusChanged { dockFocused = it.hasFocus },
                    filter = state.filter,
                    systems = state.sidebarSystems,
                    startupFilter = state.startupFilter,
                    onFilterSelected = { viewModel.selectFilter(it) },
                    onConsoleLongClick = { startupTarget = it },
                    onAddConsole = onAddConsole,
                )
                libraryGames(Modifier.weight(1f))
            }
        }

        startupTarget?.let { target ->
            SetStartupScreenDialog(
                console = target,
                isStartupScreen = state.startupFilter == LibraryFilter.System(target),
                onConfirm = {
                    viewModel.setStartupFilter(
                        if (state.startupFilter == LibraryFilter.System(target)) {
                            LibraryFilter.All
                        } else {
                            LibraryFilter.System(target)
                        },
                    )
                    startupTarget = null
                },
                onDismiss = { startupTarget = null },
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LibraryGames(
    modifier: Modifier,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    state: LibraryViewModel.UiState,
    games: LazyPagingItems<Game>,
    onGameClick: (Game) -> Unit,
    onOpenContinueGame: (Game) -> Unit,
    onContinueClick: (Game) -> Unit,
    onGameLongClick: (Game) -> Unit,
    onFavoriteToggle: (Game, Boolean) -> Unit,
    onSync: (Context) -> Unit,
    onClearSearch: () -> Unit,
    onZoomDensityChange: (Int) -> Unit,
    onListZoomChange: (Int) -> Unit,
    onLayoutChange: (LibraryLayout) -> Unit,
    onBackdropGameChange: (Game?) -> Unit,
    selection: LibrarySelection,
    consoleSelection: MutableIntState,
    pagedScrollState: LibraryPagedScrollState,
    requestInitialFocus: Boolean = false,
    dockFocused: () -> Boolean = { false },
    showZoomBar: Boolean = true,
    portrait: Boolean = false,
    consoleBarAtBottom: Boolean = false,
) {
    val context = LocalContext.current
    val firstItemRequester = remember { FocusRequester() }
    val navigation = LocalControllerNavigation.current
    navigation?.contentFocusRequester = firstItemRequester
    val continueGame = state.continueGame
    val showContinue = pinnedContinueGameId(state.filter, state.searchQuery, continueGame) != null
    // The first game is a key too: L1/R1 between two consoles with the same number of games would
    // otherwise leave focus on the disposed list and it would fall to the top bar. Keying on the
    // first game rather than the filter waits until the new console's games have loaded.
    val firstGameId = if (games.itemCount > 0) games.peek(0)?.id else null
    LaunchedEffect(requestInitialFocus, games.itemCount, showContinue, state.layout, firstGameId) {
        // Moving along the dock switches console, which changes the count; re-focusing the games then
        // would pull a controller out of the dock after every step.
        // Nor out of the search field, or a menu open over them, which returns to the games by itself.
        val busyElsewhere = dockFocused() || navigation?.modalNavigation != null || navigation?.textInputActive == true
        if (requestInitialFocus && (games.itemCount > 0 || showContinue) && !busyElsewhere) {
            runCatching { firstItemRequester.requestFocus() }
        }
    }
    val firstGame = if (showContinue) continueGame else games.takeIf { it.itemCount > 0 }?.peek(0)
    LaunchedEffect(selection, state.filter, state.searchQuery, state.sort, firstGame?.id) {
        selection.onListShown(Triple(state.filter, state.searchQuery, state.sort), firstGame)
    }
    LaunchedEffect(selection, navigation) {
        snapshotFlow { navigation?.focusedGame?.value }.collect { it?.let(selection::choose) }
    }
    val isRefreshing = games.loadState.refresh is LoadState.Loading
    val isEmpty = games.itemCount == 0 && !showContinue && !isRefreshing
    // Re-read after scans so "pick a folder" turns into "no games found" once one is chosen.
    val hasGamesFolder =
        remember(state.operationInProgress, isEmpty) { hasGamesFolder(context) }
    val pinchScale = remember { mutableFloatStateOf(1f) }
    // The landscape list zooms between one and two columns, kept apart from the grid's zoom.
    val listZoomActive = usesListZoom(state.layout, portrait)
    val currentZoomDensity by rememberUpdatedState(state.activeZoom(portrait))
    val currentOnZoomDensityChange by rememberUpdatedState(
        if (listZoomActive) onListZoomChange else onZoomDensityChange,
    )
    val currentZoomMax by rememberUpdatedState(activeZoomMax(state.layout, portrait))
    val adaptiveSpec = LocalAdaptiveLayout.current
    val scale = adaptiveSpec.uiScale
    val showFloatingControls = games.itemCount > 0 || showContinue || portrait
    val showZoom = showZoomBar && libraryCanZoom(state.layout, portrait)
    val hasBottomBar =
        when {
            portrait -> state.layout == LibraryLayout.GRID && showZoom
            !consoleBarAtBottom -> state.layout != LibraryLayout.CONSOLE
            else -> false
        }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .benchmarkTag(if (isRefreshing) "library-loading" else "library-ready"),
    ) {
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .libraryPinchZoom(
                        enabled = libraryCanZoom(state.layout, portrait),
                        density = { currentZoomDensity },
                        maxDensity = { currentZoomMax },
                        onDensityChange = { currentOnZoomDensityChange(it) },
                        liveScale = pinchScale,
                    ),
        ) {
            when {
                isRefreshing && games.itemCount == 0 -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                isEmpty -> {
                    LibraryEmptyState(
                        kind = libraryEmptyKind(hasGamesFolder, state.filter, state.searchQuery),
                        filter = state.filter,
                        searchQuery = state.searchQuery,
                        scanning = state.operationInProgress,
                        onPickFolder = { StorageFrameworkPickerLauncher.pickFolder(context) },
                        onRescan = { onSync(context) },
                        onClearSearch = onClearSearch,
                    )
                }
                else -> {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = pinchScale.floatValue
                                    scaleY = pinchScale.floatValue
                                },
                    ) {
                        val featured = continueGame.takeIf { showContinue }
                        // One console's page names that console already; its cards leave it out.
                        CompositionLocalProvider(LocalShowConsoleName provides (state.filter !is LibraryFilter.System)) {
                            if (state.layout == LibraryLayout.CONSOLE) {
                                ConsoleLibrary(
                                    modifier = Modifier.fillMaxSize(),
                                    sharedTransitionScope = sharedTransitionScope,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    games = games,
                                    featured = featured,
                                    selection = consoleSelection,
                                    portrait = portrait,
                                    carouselStyle = state.carouselStyle,
                                    showControllerGlyph = requestInitialFocus,
                                    focusRequester = firstItemRequester,
                                    onOpenGame = onGameClick,
                                    onOpenContinueGame = onOpenContinueGame,
                                    onPlayGame = onContinueClick,
                                    onGameLongClick = onGameLongClick,
                                    onFavoriteToggle = onFavoriteToggle,
                                    onBackdropGameChange = onBackdropGameChange,
                                )
                            } else {
                                key(state.filter, state.searchQuery, state.sort) {
                                    LibraryPagedContent(
                                        games = games,
                                        featured = featured,
                                        layout = state.layout,
                                        zoomDensity = state.zoomDensity,
                                        listZoom = state.listZoom,
                                        portrait = portrait,
                                        sharedTransitionScope = sharedTransitionScope,
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        firstItemRequester = firstItemRequester,
                                        onGameClick = onGameClick,
                                        onContinueClick = onContinueClick,
                                        onGameLongClick = onGameLongClick,
                                        scrollState = pagedScrollState,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showFloatingControls && !consoleBarAtBottom && state.layout == LibraryLayout.CONSOLE) {
                // Side rail mode (Console view): float layout toggle at bottom-right
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 12.dp),
                ) {
                    LibraryLayoutToggle(
                        layout = state.layout,
                        onLayoutChange = onLayoutChange,
                    )
                }
            }
        }

        if (hasBottomBar) {
            val barHeight = 36.dp * scale
            if (portrait) {
                // Portrait grid view: zoom takes full width on its own bottom bar
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(barHeight)
                            .padding(start = 8.dp, end = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LibraryZoomControls(
                        density = currentZoomDensity,
                        onDensityChange = { currentOnZoomDensityChange(it) },
                        trackWidth = null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                // Landscape side rail grid and list views: 36dp bar with zoom and view selector
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(barHeight)
                            .padding(bottom = 6.dp),
                ) {
                    if (showZoom) {
                        LibraryZoomControls(
                            density = currentZoomDensity,
                            onDensityChange = { currentOnZoomDensityChange(it) },
                            maxDensity = currentZoomMax,
                            trackWidth = 168.dp,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                    LibraryLayoutToggle(
                        layout = state.layout,
                        onLayoutChange = onLayoutChange,
                        modifier =
                            Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 8.dp),
                    )
                }
            }
        }
    }
}
