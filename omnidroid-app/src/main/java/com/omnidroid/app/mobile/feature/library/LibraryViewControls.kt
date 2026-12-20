package com.omnidroid.app.mobile.feature.library

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.ui.LeftToRight
import com.omnidroid.app.mobile.shared.compose.ui.LocalAdaptiveLayout
import com.omnidroid.app.mobile.shared.compose.ui.chromeColors
import com.omnidroid.app.mobile.shared.compose.ui.chromePill
import com.omnidroid.app.mobile.shared.compose.ui.chromeSelectionTint
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import kotlin.math.roundToInt

/**
 * Two-finger pinch steps through the grid densities. [liveScale] tracks the pinch between steps
 * so the grid can follow the fingers before the next density lands.
 */
internal fun Modifier.libraryPinchZoom(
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
                .chromePill()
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
            tint = chromeSelectionTint(selected),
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
    // Out on the left and in on the right in every language, so the track and its keys agree.
    LeftToRight {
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
