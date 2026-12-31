package com.omnidroid.app.mobile.feature.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.ui.LocalAdaptiveLayout
import com.omnidroid.app.mobile.shared.compose.ui.chromeColors
import com.omnidroid.app.mobile.shared.compose.ui.chromeEdgeGap
import com.omnidroid.app.mobile.shared.compose.ui.chromeSelectionTint
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor
import com.omnidroid.app.mobile.shared.compose.ui.localizedNumber
import com.omnidroid.app.mobile.shared.compose.ui.topBarTopInset
import com.omnidroid.app.mobile.shared.controller.LocalControllerNavigation
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.app.mobile.shared.controller.trapFocusExit
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.MetaSystemID
import kotlinx.coroutines.delay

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
    Column(
        modifier =
            modifier
                .fillMaxHeight()
                .width(adaptiveSpec.sidebarWidth)
                .padding(vertical = if (adaptiveSpec.isCompact) 6.dp else 12.dp)
                .dockFocusGroup(filter, selectedRequester),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DockFilterButtons(filter, startupFilter, onFilterSelected, selectedRequester, gap = Modifier.height(4.dp))
        HorizontalDivider(
            modifier = Modifier.width((if (adaptiveSpec.isCompact) 20.dp else 28.dp) * adaptiveSpec.uiScale),
            color = chromeColors.divider,
        )
        val scrollState = rememberScrollState()
        KeepInView(systems.indexOf((filter as? LibraryFilter.System)?.metaSystemID), scrollState)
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
            verticalArrangement = Arrangement.spacedBy(SidebarSpacing),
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

/** Scrolls to the console at [index] once it is chosen, which L1/R1 do from anywhere, clear of the faded edges. */
@Composable
private fun KeepInView(
    index: Int,
    scrollState: ScrollState,
) {
    val buttonSize = LocalAdaptiveLayout.current.sidebarButtonSize
    val density = LocalDensity.current
    val view = scrollState.viewportSize
    LaunchedEffect(index, view, scrollState.maxValue) {
        if (index < 0 || view == 0) return@LaunchedEffect
        val (top, bottom) = with(density) { railSpan(index, buttonSize, SidebarSpacing, DockFadeLength) }
        val to = scrollToShow(scrollState.value, top, bottom, view)
        if (to != scrollState.value) scrollState.animateScrollTo(to, tween(220, easing = FastOutSlowInEasing))
    }
}

/**
 * Top and bottom of the button at [index] with the [fade] around it. Each length is rounded by itself, as
 * the layout does, or the error adds up along the rail.
 */
internal fun Density.railSpan(
    index: Int,
    button: Dp,
    spacing: Dp,
    fade: Dp,
): Pair<Int, Int> {
    val top = index * (button.roundToPx() + spacing.roundToPx())
    return top to top + button.roundToPx() + fade.roundToPx() * 2
}

/** The nearest scroll position to [now] that shows [top] to [bottom] in a [view] this high. */
internal fun scrollToShow(
    now: Int,
    top: Int,
    bottom: Int,
    view: Int,
): Int = if (now > top) top else maxOf(now, bottom - view)

/** Favorites and All, the filters both docks start with, each followed by [gap]. */
@Composable
private fun DockFilterButtons(
    filter: LibraryFilter,
    startupFilter: LibraryFilter,
    onFilterSelected: (LibraryFilter) -> Unit,
    selectedRequester: FocusRequester,
    gap: Modifier,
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
    Spacer(modifier = gap)
    SidebarIconButton(
        selected = filter is LibraryFilter.All,
        icon = Icons.Filled.GridView,
        contentDescription = stringResource(R.string.show_all),
        onClick = { onFilterSelected(LibraryFilter.All) },
        selectOnFocus = true,
        selectedRequester = selectedRequester,
    )
    Spacer(modifier = gap)
}

/**
 * Either dock's focus group: entering it lands on the selected button, and while it has focus that
 * button follows L1/R1.
 */
@Composable
private fun Modifier.dockFocusGroup(
    filter: LibraryFilter,
    selectedRequester: FocusRequester,
    horizontal: Boolean = false,
): Modifier {
    var focused by remember { mutableStateOf(false) }
    FollowSelectionWithFocus(filter, { focused }, selectedRequester)
    return onFocusChanged { focused = it.hasFocus }
        .dockEnterOnSelected(selectedRequester, horizontal)
        .focusGroup()
}

private val DockFadeLength = 14.dp
private val SidebarSpacing = 4.dp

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
            val mirrored = horizontal && layoutDirection == LayoutDirection.Rtl
            if (if (mirrored) fadeEnd() else fadeStart()) mask(fromTransparent = true, start = 0f)
            if (if (mirrored) fadeStart() else fadeEnd()) mask(fromTransparent = false, start = extent - length)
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
                tint = chromeSelectionTint(selected),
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
                .dockFocusGroup(filter, selectedRequester, horizontal = true),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockFilterButtons(filter, startupFilter, onFilterSelected, selectedRequester, gap = Modifier.width(8.dp))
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
                    label = if (selectedGameCount != null) "$title • ${localizedNumber(selectedGameCount)}" else title,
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
    focusProperties { onEnter = { runCatching { selectedRequester.requestFocus() } } }
        .then(if (horizontal) Modifier.trapFocusExit(::isHorizontal) else Modifier)

/** Focus ring, circle clip and selectable click for a console bar button, kept within the button. */
private fun Modifier.dockButtonClick(
    selected: Boolean,
    onClick: () -> Unit,
): Modifier =
    controllerFocusGlow(CircleShape)
        .clip(CircleShape)
        .selectable(selected = selected, onClick = onClick)

private fun isHorizontal(direction: FocusDirection): Boolean =
    direction == FocusDirection.Left || direction == FocusDirection.Right
