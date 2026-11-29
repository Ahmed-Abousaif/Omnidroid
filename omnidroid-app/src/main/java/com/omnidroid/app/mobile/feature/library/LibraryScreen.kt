package com.omnidroid.app.mobile.feature.library

import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor
import android.content.Context
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.omnidroid.BuildConfig
import com.omnidroid.R
import com.omnidroid.app.shared.settings.StorageFrameworkPickerLauncher
import com.omnidroid.app.utils.android.benchmarkTag
import com.omnidroid.app.mobile.shared.compose.ui.homeChromeBackground
import com.omnidroid.app.mobile.shared.compose.ui.OmnidroidEmptyView
import com.omnidroid.app.mobile.shared.compose.ui.LocalAdaptiveLayout
import com.omnidroid.app.mobile.shared.compose.ui.chromeEdgeGap
import com.omnidroid.app.mobile.shared.compose.ui.topBarTopInset
import com.omnidroid.app.mobile.shared.compose.ui.chromeColors
import com.omnidroid.app.mobile.shared.compose.ui.hugDisplayCutout
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import com.omnidroid.app.mobile.shared.controller.LocalControllerNavigation
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.MetaSystemID
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

val LibrarySidebarWidth = 80.dp
val LibrarySidebarButtonSize = 48.dp

fun libraryGridRows(zoomDensity: Int, availableHeight: Dp, isSquare: Boolean = false): Int {
    if (isSquare) {
        return when (zoomDensity) {
            0 -> 2
            1 -> 3
            else -> 4
        }
    }
    val h = availableHeight.value
    return when {
        h < 440f -> {
            when (zoomDensity) {
                0 -> 1
                1 -> 2
                else -> 3
            }
        }
        h < 640f -> {
            when (zoomDensity) {
                0 -> 2
                1 -> 3
                else -> 5
            }
        }
        h < 880f -> {
            when (zoomDensity) {
                0 -> 3
                1 -> 5
                else -> 7
            }
        }
        else -> {
            when (zoomDensity) {
                0 -> 3
                1 -> (h / 140f).toInt().coerceIn(5, 6)
                else -> (h / 90f).toInt().coerceIn(7, 9)
            }
        }
    }
}

fun libraryPortraitColumns(zoomDensity: Int, availableWidth: Dp, isSquare: Boolean = false): Int {
    if (isSquare) {
        return when (zoomDensity) {
            0 -> 3
            1 -> 4
            else -> 5
        }
    }
    val w = availableWidth.value
    val cardWidth =
        when (zoomDensity) {
            0 -> if (w < 400f) 110f else 150f
            1 -> if (w < 400f) 85f else 112f
            else -> if (w < 400f) 65f else 84f
        }
    return (w / cardWidth).toInt().coerceIn(2, 6)
}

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
    // Lets the view model show portrait's own layout when layouts are separate (Settings > Display).
    val orientation = LocalConfiguration.current.orientation
    LaunchedEffect(orientation) { viewModel.setPortrait(orientation == Configuration.ORIENTATION_PORTRAIT) }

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
                LibraryGames(
                    modifier = Modifier.weight(1f),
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
                    onBackdropGameChange = { backdropGame = it },
                    consoleSelection = consoleSelection,
                    pagedScrollState = pagedScrollState,
                    requestInitialFocus = controllerConnected,
                    dockFocused = { dockFocused },
                    showZoomBar = !controllerConnected,
                    portrait = portrait,
                    consoleBarAtBottom = true,
                )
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
                LibraryGames(
                    modifier = Modifier.weight(1f),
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
                    onBackdropGameChange = { backdropGame = it },
                    consoleSelection = consoleSelection,
                    pagedScrollState = pagedScrollState,
                    requestInitialFocus = controllerConnected,
                    dockFocused = { dockFocused },
                    showZoomBar = !controllerConnected,
                    portrait = false,
                    consoleBarAtBottom = false,
                )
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

@Composable
internal fun LibrarySidebar(
    modifier: Modifier = Modifier,
    filter: LibraryFilter,
    systems: List<MetaSystemID>,
    startupFilter: LibraryFilter,
    onFilterSelected: (LibraryFilter) -> Unit,
    onConsoleLongClick: (MetaSystemID) -> Unit,
    onAddConsole: () -> Unit,
) {
    val adaptiveSpec = LocalAdaptiveLayout.current
    val selectedRequester = remember { FocusRequester() }
    var railFocused by remember { mutableStateOf(false) }
    FollowSelectionWithFocus(filter, { railFocused }, selectedRequester)
    Column(
        modifier =
            modifier
                .fillMaxHeight()
                .width(adaptiveSpec.sidebarWidth)
                .padding(vertical = if (adaptiveSpec.isCompact) 6.dp else 12.dp)
                .onFocusChanged { railFocused = it.hasFocus }
                .dockEnterOnSelected(selectedRequester)
                .focusGroup(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SidebarIconButton(
            selected = filter is LibraryFilter.Favorites,
            icon = if (filter is LibraryFilter.Favorites) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = stringResource(R.string.favorites),
            onClick = { onFilterSelected(LibraryFilter.Favorites) },
            pinned = startupFilter is LibraryFilter.Favorites,
            selectOnFocus = true,
            selectedRequester = selectedRequester,
        )
        Spacer(modifier = Modifier.height(4.dp))
        SidebarIconButton(
            selected = filter is LibraryFilter.All,
            icon = Icons.Filled.GridView,
            contentDescription = stringResource(R.string.show_all),
            onClick = { onFilterSelected(LibraryFilter.All) },
            selectOnFocus = true,
            selectedRequester = selectedRequester,
        )
        Spacer(modifier = Modifier.height(4.dp))
        HorizontalDivider(
            modifier = Modifier.width((if (adaptiveSpec.isCompact) 20.dp else 28.dp) * adaptiveSpec.uiScale),
            color = chromeColors.divider,
        )
        val scrollState = rememberScrollState()
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .dockEdgeFade(
                        horizontal = false,
                        fadeStart = { scrollState.value > 0 },
                        fadeEnd = { scrollState.value < scrollState.maxValue },
                    )
                    .verticalScroll(scrollState)
                    .padding(vertical = DockFadeLength),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            systems.forEach { system ->
                SidebarSystemLogoButton(
                    meta = system,
                    selected = (filter as? LibraryFilter.System)?.metaSystemID == system,
                    pinned = startupFilter == LibraryFilter.System(system),
                    onClick = { onFilterSelected(LibraryFilter.System(system)) },
                    onLongClick = { onConsoleLongClick(system) },
                    selectOnFocus = true,
                    selectedRequester = selectedRequester,
                )
            }
            SidebarIconButton(
                selected = false,
                icon = Icons.Filled.Add,
                contentDescription = stringResource(R.string.title_add_console),
                onClick = onAddConsole,
            )
        }
    }
}

private val DockFadeLength = 14.dp

/** Fades scrolling dock content into its edges instead of clipping it against an invisible line. */
private fun Modifier.dockEdgeFade(
    horizontal: Boolean,
    fadeStart: () -> Boolean,
    fadeEnd: () -> Boolean,
): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val length = DockFadeLength.toPx()
            val extent = if (horizontal) size.width else size.height
            fun mask(fromTransparent: Boolean, start: Float) {
                val colors = if (fromTransparent) listOf(Color.Transparent, Color.Black) else listOf(Color.Black, Color.Transparent)
                val brush =
                    if (horizontal) {
                        Brush.horizontalGradient(colors, startX = start, endX = start + length)
                    } else {
                        Brush.verticalGradient(colors, startY = start, endY = start + length)
                    }
                drawRect(
                    brush = brush,
                    topLeft = if (horizontal) Offset(start, 0f) else Offset(0f, start),
                    size = if (horizontal) Size(length, size.height) else Size(size.width, length),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (fadeStart()) mask(fromTransparent = true, start = 0f)
            if (fadeEnd()) mask(fromTransparent = false, start = extent - length)
        }

@Composable
private fun SidebarIconButton(
    selected: Boolean,
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    pinned: Boolean = false,
    selectOnFocus: Boolean = false,
    selectedRequester: FocusRequester? = null,
) {
    val adaptiveSpec = LocalAdaptiveLayout.current
    val dockFocus = dockFocusBinding(selected, selectOnFocus, selectedRequester, onClick)
    Surface(
        // A plain Surface: a clickable one pads itself out to the 48 dp touch minimum, which put the
        // focus ring outside this smaller button where the bar cuts it off. Selectable still tells
        // screen readers which console or filter is showing.
        modifier =
            Modifier
                .size(adaptiveSpec.sidebarButtonSize)
                .then(dockFocus.modifier)
                .dockButtonClick(selected, dockFocus.onClick),
        shape = CircleShape,
        color = chromeColors.panel,
        tonalElevation = 0.dp,
        border =
            if (selected) {
                BorderStroke(2.dp, libraryAccentColor)
            } else {
                BorderStroke(1.dp, chromeColors.panelBorder)
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(adaptiveSpec.sidebarIconSize),
                tint = if (selected) libraryAccentColor else chromeColors.muted,
            )
            StartupBadge(visible = pinned)
        }
    }
}

@Composable
private fun BoxScope.StartupBadge(visible: Boolean) {
    if (!visible) return
    val scale = LocalAdaptiveLayout.current.uiScale
    Icon(
        imageVector = Icons.Filled.Star,
        contentDescription = null,
        modifier = Modifier.align(Alignment.TopEnd).size(14.dp * scale).padding(1.dp),
        tint = libraryAccentColor,
    )
}

/**
 * Consoles sit on the same charcoal as the other dock buttons and only take their brand colour
 * when selected. With [label] set, the selected button widens into a pill showing it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SidebarSystemLogoButton(
    meta: MetaSystemID,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    pinned: Boolean = false,
    label: String? = null,
    selectOnFocus: Boolean = false,
    selectedRequester: FocusRequester? = null,
) {
    val adaptiveSpec = LocalAdaptiveLayout.current
    val buttonSize = adaptiveSpec.sidebarButtonSize
    val dockFocus = dockFocusBinding(selected, selectOnFocus, selectedRequester, onClick)
    val dockIdle = chromeColors.panel
    val background by animateColorAsState(
        targetValue = if (selected) Color(meta.color()) else dockIdle,
        animationSpec = tween(220),
        label = "dockConsoleColor",
    )
    Surface(
        modifier =
            Modifier
                .height(buttonSize)
                .widthIn(min = buttonSize)
                .then(dockFocus.modifier)
                .controllerFocusGlow(CircleShape)
                .clip(CircleShape)
                .combinedClickable(
                    role = Role.Button,
                    onClick = dockFocus.onClick,
                    onLongClick = onLongClick,
                ),
        shape = CircleShape,
        color = background,
        tonalElevation = 0.dp,
    ) {
        Box(contentAlignment = Alignment.CenterStart) {
            Row(
                modifier = Modifier.animateContentSize(tween(220, easing = FastOutSlowInEasing)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(id = meta.imageResId),
                    contentDescription = stringResource(id = meta.titleResId),
                    modifier =
                        Modifier
                            .size(buttonSize)
                            .padding(buttonSize * 0.08f),
                    contentScale = ContentScale.Fit,
                    colorFilter = if (selected) null else ColorFilter.tint(chromeColors.muted),
                )
                if (selected && label != null) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        modifier = Modifier.padding(end = 16.dp),
                    )
                }
            }
            StartupBadge(visible = pinned)
        }
    }
}

@Composable
internal fun BottomConsoleBar(
    modifier: Modifier = Modifier,
    filter: LibraryFilter,
    systems: List<MetaSystemID>,
    selectedGameCount: Int?,
    startupFilter: LibraryFilter,
    onFilterSelected: (LibraryFilter) -> Unit,
    onConsoleLongClick: (MetaSystemID) -> Unit,
    onAddConsole: () -> Unit,
) {
    val adaptiveSpec = LocalAdaptiveLayout.current
    val listState = rememberLazyListState()
    val selectedRequester = remember { FocusRequester() }
    var barFocused by remember { mutableStateOf(false) }
    FollowSelectionWithFocus(filter, { barFocused }, selectedRequester)
    val selectedSystemIndex =
        (filter as? LibraryFilter.System)?.let { systems.indexOf(it.metaSystemID) } ?: -1
    LaunchedEffect(selectedSystemIndex, systems.size) {
        if (selectedSystemIndex >= 0) {
            runCatching { listState.animateScrollToItem(selectedSystemIndex) }
            // The selected button widens into a pill after the scroll, which can push it past the end.
            delay(260)
            val layout = listState.layoutInfo
            val item = layout.visibleItemsInfo.firstOrNull { it.index == selectedSystemIndex } ?: return@LaunchedEffect
            val overflow = item.offset + item.size - (layout.viewportEndOffset - layout.afterContentPadding)
            if (overflow > 0) runCatching { listState.animateScrollBy(overflow.toFloat()) }
        }
    }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                // Gives back the space the top bar adds above its row: the buttons keep their gap to
                // the bottom edge and lose the matching gap above them, so the library keeps its height.
                .height(adaptiveSpec.consoleBarHeight - adaptiveSpec.topBarTopInset)
                .padding(
                    top = adaptiveSpec.chromeEdgeGap - adaptiveSpec.topBarTopInset,
                    bottom = adaptiveSpec.chromeEdgeGap,
                )
                .padding(horizontal = if (adaptiveSpec.isCompact) 8.dp else 12.dp)
                .onFocusChanged { barFocused = it.hasFocus }
                .dockEnterOnSelected(selectedRequester, horizontal = true)
                .focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SidebarIconButton(
            selected = filter is LibraryFilter.Favorites,
            icon = if (filter is LibraryFilter.Favorites) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            contentDescription = stringResource(R.string.favorites),
            onClick = { onFilterSelected(LibraryFilter.Favorites) },
            pinned = startupFilter is LibraryFilter.Favorites,
            selectOnFocus = true,
            selectedRequester = selectedRequester,
        )
        Spacer(modifier = Modifier.width(8.dp))
        SidebarIconButton(
            selected = filter is LibraryFilter.All,
            icon = Icons.Filled.GridView,
            contentDescription = stringResource(R.string.show_all),
            onClick = { onFilterSelected(LibraryFilter.All) },
            selectOnFocus = true,
            selectedRequester = selectedRequester,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Box(
            modifier =
                Modifier
                    .padding(horizontal = 2.dp)
                    .width(1.dp)
                    .height(28.dp * adaptiveSpec.uiScale)
                    .background(chromeColors.divider),
        )
        LazyRow(
            state = listState,
            modifier =
                Modifier
                    .weight(1f)
                    .dockEdgeFade(
                        horizontal = true,
                        fadeStart = { listState.canScrollBackward },
                        fadeEnd = { listState.canScrollForward },
                    ),
            contentPadding = PaddingValues(horizontal = DockFadeLength),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(systems, key = { it.name }) { system ->
                val selected = (filter as? LibraryFilter.System)?.metaSystemID == system
                val title =
                    stringResource(
                        GameSystem.findById(system.systemIDs.first().dbname).shortTitleResId,
                    )
                SidebarSystemLogoButton(
                    meta = system,
                    selected = selected,
                    pinned = startupFilter == LibraryFilter.System(system),
                    onClick = { onFilterSelected(LibraryFilter.System(system)) },
                    onLongClick = { onConsoleLongClick(system) },
                    label = if (selectedGameCount != null) "$title • $selectedGameCount" else title,
                    selectOnFocus = true,
                    selectedRequester = selectedRequester,
                )
            }
            item(key = "add_console") {
                SidebarIconButton(
                    selected = false,
                    icon = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.title_add_console),
                    onClick = onAddConsole,
                )
            }
        }
    }
}

@Deprecated(
    message = "Use BottomConsoleBar instead",
    replaceWith = ReplaceWith("BottomConsoleBar(filter, systems, selectedGameCount, startupFilter, onFilterSelected, onConsoleLongClick, onAddConsole)"),
)
@Composable
internal fun PortraitConsoleBar(
    filter: LibraryFilter,
    systems: List<MetaSystemID>,
    selectedGameCount: Int?,
    startupFilter: LibraryFilter,
    onFilterSelected: (LibraryFilter) -> Unit,
    onConsoleLongClick: (MetaSystemID) -> Unit,
    onAddConsole: () -> Unit,
) = BottomConsoleBar(
    filter = filter,
    systems = systems,
    selectedGameCount = selectedGameCount,
    startupFilter = startupFilter,
    onFilterSelected = onFilterSelected,
    onConsoleLongClick = onConsoleLongClick,
    onAddConsole = onAddConsole,
)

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
        if (requestInitialFocus && (games.itemCount > 0 || showContinue) && !dockFocused()) {
            runCatching { firstItemRequester.requestFocus() }
        }
    }
    val isRefreshing = games.loadState.refresh is LoadState.Loading
    val isEmpty = games.itemCount == 0 && !showContinue && !isRefreshing
    // Re-read after scans so "pick a folder" turns into "no games found" once one is chosen.
    val hasGamesFolder =
        remember(state.operationInProgress, isEmpty) {
            !SharedPreferencesHelper.getLegacySharedPreferences(context)
                .getString(context.getString(com.omnidroid.lib.R.string.pref_key_extenral_folder), null)
                .isNullOrBlank()
        }
    val pinchScale = remember { mutableFloatStateOf(1f) }
    // The landscape list zooms between one and two columns, kept apart from the grid's zoom.
    val listZoomActive = usesListZoom(state.layout, portrait)
    val currentZoomDensity by rememberUpdatedState(if (listZoomActive) state.listZoom else state.zoomDensity)
    val currentOnZoomDensityChange by rememberUpdatedState(
        if (listZoomActive) onListZoomChange else onZoomDensityChange,
    )
    val currentZoomMax by rememberUpdatedState(
        if (listZoomActive) LibraryViewModel.MAX_LIST_ZOOM else LibraryViewModel.MAX_ZOOM_DENSITY,
    )
    val adaptiveSpec = LocalAdaptiveLayout.current
    val scale = adaptiveSpec.uiScale
    val showFloatingControls = games.itemCount > 0 || showContinue || portrait
    val showZoom = showZoomBar && (state.layout == LibraryLayout.GRID || listZoomActive)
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
                        enabled = state.layout == LibraryLayout.GRID || listZoomActive,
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
                    if (state.layout == LibraryLayout.CONSOLE) {
                        ConsoleLibrary(
                            modifier = Modifier.fillMaxSize(),
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            games = games,
                            featured = featured,
                            selection = consoleSelection,
                            portrait = portrait,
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

        if (showFloatingControls && !consoleBarAtBottom && !portrait && state.layout == LibraryLayout.CONSOLE) {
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
        } else if (!consoleBarAtBottom && state.layout != LibraryLayout.CONSOLE) {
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

/**
 * Two-finger pinch steps through the grid densities. [liveScale] tracks the pinch between steps
 * so the grid can follow the fingers before the next density lands.
 */
private fun Modifier.libraryPinchZoom(
    enabled: Boolean,
    density: () -> Int,
    maxDensity: () -> Int,
    onDensityChange: (Int) -> Unit,
    liveScale: MutableFloatState,
): Modifier {
    if (!enabled) return this
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var scale = 1f
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } >= 2) {
                    scale *= event.calculateZoom()
                    val current = density()
                    when {
                        scale > PinchStepScale && current > 0 -> {
                            onDensityChange(current - 1)
                            scale = 1f
                        }
                        scale < 1f / PinchStepScale && current < maxDensity() -> {
                            onDensityChange(current + 1)
                            scale = 1f
                        }
                    }
                    liveScale.floatValue = scale.coerceIn(1f / PinchStepScale, PinchStepScale)
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
            liveScale.floatValue = 1f
        }
    }
}

private const val PinchStepScale = 1.25f

@Composable
internal fun LibraryLayoutToggle(
    layout: LibraryLayout,
    onLayoutChange: (LibraryLayout) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 28.dp * LocalAdaptiveLayout.current.uiScale,
) {
    val scale = LocalAdaptiveLayout.current.uiScale
    val segment = height - 4.dp * scale
    Row(
        modifier =
            modifier
                .height(height)
                .background(chromeColors.panel, CircleShape)
                .border(BorderStroke(1.dp, chromeColors.panelBorder), CircleShape)
                .padding(2.dp * scale),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LayoutToggleIcon(
            selected = layout == LibraryLayout.CONSOLE,
            icon = Icons.Outlined.ViewCarousel,
            contentDescription = stringResource(R.string.library_view_console),
            onClick = { onLayoutChange(LibraryLayout.CONSOLE) },
            boxSize = segment,
            iconSize = 16.dp * scale,
        )
        LayoutToggleIcon(
            selected = layout == LibraryLayout.GRID,
            icon = Icons.Filled.GridView,
            contentDescription = stringResource(R.string.library_view_grid),
            onClick = { onLayoutChange(LibraryLayout.GRID) },
            boxSize = segment,
            iconSize = 16.dp * scale,
        )
        LayoutToggleIcon(
            selected = layout == LibraryLayout.LIST,
            icon = Icons.AutoMirrored.Outlined.ViewList,
            contentDescription = stringResource(R.string.library_view_list),
            onClick = { onLayoutChange(LibraryLayout.LIST) },
            boxSize = segment,
            iconSize = 16.dp * scale,
        )
    }
}

@Composable
private fun LayoutToggleIcon(
    selected: Boolean,
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    boxSize: Dp = 24.dp,
    iconSize: Dp = 16.dp,
) {
    Box(
        modifier =
            Modifier
                .size(boxSize)
                .controllerFocusGlow(CircleShape)
                .background(
                    color = if (selected) chromeColors.panelSelected else Color.Transparent,
                    shape = CircleShape,
                )
                // One of console / grid / list: announced as tabs with the current one selected.
                .selectable(selected = selected, onClick = onClick, role = Role.Tab),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
            tint = if (selected) libraryAccentColor else chromeColors.muted,
        )
    }
}

@Composable
internal fun LibraryZoomControls(
    density: Int,
    onDensityChange: (Int) -> Unit,
    trackWidth: Dp?,
    modifier: Modifier = Modifier,
    maxDensity: Int = LibraryViewModel.MAX_ZOOM_DENSITY,
) {
    val zoomOutEnabled = density < maxDensity
    val zoomInEnabled = density > 0
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(32.dp)
                    .controllerFocusGlow(CircleShape)
                    .clickable(enabled = zoomOutEnabled) {
                        onDensityChange(density + 1)
                    },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.ZoomOut,
                contentDescription = stringResource(R.string.library_zoom_out),
                modifier = Modifier.size(18.dp),
                tint = chromeColors.content.copy(alpha = if (zoomOutEnabled) 1f else 0.35f),
            )
        }
        ZoomTrack(
            position = maxDensity - density,
            steps = maxDensity,
            onPositionChange = { onDensityChange(maxDensity - it) },
            modifier =
                Modifier
                    .then(
                        if (trackWidth != null) {
                            Modifier.width(trackWidth)
                        } else {
                            Modifier.weight(1f)
                        },
                    )
                    .height(24.dp)
                    .padding(horizontal = 8.dp)
                    .controllerFocusGlow()
                    .focusable()
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyUp) return@onKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft -> {
                                if (zoomOutEnabled) onDensityChange(density + 1)
                                true
                            }
                            Key.DirectionRight -> {
                                if (zoomInEnabled) onDensityChange(density - 1)
                                true
                            }
                            else -> false
                        }
                    },
        )
        Box(
            modifier =
                Modifier
                    .size(32.dp)
                    .controllerFocusGlow(CircleShape)
                    .clickable(enabled = zoomInEnabled) {
                        onDensityChange(density - 1)
                    },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.ZoomIn,
                contentDescription = stringResource(R.string.library_zoom_in),
                modifier = Modifier.size(18.dp),
                tint = chromeColors.content.copy(alpha = if (zoomInEnabled) 1f else 0.35f),
            )
        }
    }
}

@Composable
private fun ZoomTrack(
    position: Int,
    steps: Int,
    onPositionChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val thumbColor = libraryAccentColor
    val trackColor = chromeColors.muted.copy(alpha = 0.45f)
    val currentOnPositionChange by rememberUpdatedState(onPositionChange)
    Box(
        modifier =
            modifier.pointerInput(steps) {
                val snap = { x: Float ->
                    val pad = size.height / 2f
                    val usable = (size.width - 2f * pad).coerceAtLeast(1f)
                    val t = ((x - pad) / usable).coerceIn(0f, 1f)
                    currentOnPositionChange((t * steps).roundToInt())
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    snap(down.position.x)
                    drag(down.id) { change ->
                        snap(change.position.x)
                        change.consume()
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pad = size.height / 2f
            val y = size.height / 2f
            val start = pad
            val end = size.width - pad
            drawLine(
                color = trackColor,
                start = Offset(start, y),
                end = Offset(end, y),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round,
            )
            val cx = start + (end - start) * (position / steps.coerceAtLeast(1).toFloat())
            drawCircle(
                color = thumbColor,
                radius = 7.dp.toPx(),
                center = Offset(cx, y),
            )
        }
    }
}

@Composable
internal fun LibrarySyncEmpty(
    modifier: Modifier,
    scanning: Boolean,
    onSync: () -> Unit,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        FilledTonalButton(
            onClick = { if (!scanning) onSync() },
            enabled = !scanning,
            modifier = Modifier.controllerFocusGlow(),
        ) {
            RescanIcon(
                spinning = scanning,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(
                    if (scanning) R.string.library_scanning else R.string.library_pick_games_folder,
                ),
            )
        }
    }
}

/**
 * With a controller the dock keeps one highlight: moving focus onto Favorites, All or a console shows
 * it, as L1/R1 do, and A on the one that is showing moves on to its games. Touch is unchanged.
 */
private class DockFocusBinding(
    val modifier: Modifier,
    val onClick: () -> Unit,
)

@Composable
private fun dockFocusBinding(
    selected: Boolean,
    selectOnFocus: Boolean,
    selectedRequester: FocusRequester?,
    onClick: () -> Unit,
): DockFocusBinding {
    if (!selectOnFocus) return DockFocusBinding(Modifier, onClick)
    val navigation = LocalControllerNavigation.current
    val inputModeManager = LocalInputModeManager.current
    val modifier =
        (if (selected && selectedRequester != null) Modifier.focusRequester(selectedRequester) else Modifier)
            .onFocusChanged { if (it.isFocused && !selected) onClick() }
    val click = {
        val content = navigation?.contentFocusRequester
        if (selected && content != null && inputModeManager.inputMode == InputMode.Keyboard) {
            runCatching { content.requestFocus() }
        } else {
            onClick()
        }
        Unit
    }
    return DockFocusBinding(modifier, click)
}

/**
 * While a controller is in the dock, focus follows the console that is showing, so L1/R1 move the
 * focus ring with the selection. The new console may first need scrolling into view, so it retries
 * briefly until its button is composed.
 */
@Composable
private fun FollowSelectionWithFocus(
    filter: LibraryFilter,
    dockFocused: () -> Boolean,
    selectedRequester: FocusRequester,
) {
    LaunchedEffect(filter) {
        if (!dockFocused()) return@LaunchedEffect
        repeat(5) {
            withFrameNanos { }
            if (runCatching { selectedRequester.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(60)
        }
    }
}

/**
 * Entering the dock lands on what is showing, so arriving there doesn't switch console. A horizontal
 * bar also keeps focus at its ends: past either end, focus search would jump to the top bar.
 */
private fun Modifier.dockEnterOnSelected(
    selectedRequester: FocusRequester,
    horizontal: Boolean = false,
): Modifier =
    focusProperties {
        onEnter = { runCatching { selectedRequester.requestFocus() } }
        if (horizontal) {
            onExit = {
                if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) {
                    cancelFocusChange()
                }
            }
        }
    }

/** Focus ring, circle clip and selectable click for a console bar button, kept within the button. */
private fun Modifier.dockButtonClick(
    selected: Boolean,
    onClick: () -> Unit,
): Modifier =
    controllerFocusGlow(CircleShape)
        .clip(CircleShape)
        .selectable(selected = selected, onClick = onClick)
