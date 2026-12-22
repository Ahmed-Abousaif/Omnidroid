package com.omnidroid.app.mobile.feature.game

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.settings.general.rememberGamepadButtonShape
import com.omnidroid.app.mobile.shared.compose.gamemenu.gameSpeedLabel
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor
import com.omnidroid.lib.savesync.GameSpeed
import kotlin.math.floor
import kotlin.math.roundToInt

/** Names shown next to each of [GameSpeed.PRESETS], slowest first. */
@StringRes
private fun speedNameRes(speed: Float): Int =
    when {
        speed < 1f -> R.string.game_speed_slow
        speed == 1f -> R.string.game_speed_normal
        speed < 2f -> R.string.game_speed_quick
        speed == 2f -> R.string.game_speed_fast
        speed <= 4f -> R.string.game_speed_faster
        else -> R.string.game_speed_fastest
    }

/** The speed button is drawn 5% larger than the other shortcuts so it is easier to hold and slide from. */
private const val SCALE = 1.05f

/** How long to hold before the speed list opens. A shorter press is a tap. */
private const val HOLD_MILLIS = 200L

// The list's rows are hit-tested from the finger's position: each is the button's height plus this gap.
private val RowGap = 4.dp * SCALE
private val ListPadding = 2.dp * SCALE

private val Foreground = Color(0xFFF5F3FA)
private val PillPadding = PaddingValues(start = 10.dp * SCALE, end = 4.dp * SCALE, top = 4.dp * SCALE, bottom = 4.dp * SCALE)

/**
 * Tap to go through 1x, 2x, and 4x. Hold and the button expands downward into the
 * list of speeds; slide to one and let go to pick it. Letting go on the button itself keeps the
 * current speed.
 */
@Composable
internal fun GameSpeedButton(
    frameSpeed: Float,
    slowMotionAllowed: Boolean,
    onToggle: () -> Unit,
    onSelect: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val presets = GameSpeed.PRESETS
    val label = stringResource(R.string.game_speed)
    val multiplier = gameSpeedLabel(frameSpeed)
    val toggleLabel = stringResource(R.string.game_cycle_speed)
    val accent = libraryAccentColor
    val buttonShape = rememberGamepadButtonShape()
    val shadowRadius = with(LocalDensity.current) { 1.5.dp.toPx() }
    val baseStyle = MaterialTheme.typography.labelMedium
    val labelStyle =
        baseStyle.copy(
            fontSize = baseStyle.fontSize * SCALE,
            lineHeight = if (baseStyle.lineHeight.isSpecified) baseStyle.lineHeight * SCALE else baseStyle.lineHeight,
            shadow = Shadow(Color.Black, blurRadius = shadowRadius),
        )
    val haptics = LocalHapticFeedback.current

    var pressed by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var hovered by remember { mutableStateOf<Int?>(null) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var pillSize by remember { mutableStateOf(IntSize.Zero) }

    val currentToggle by rememberUpdatedState(onToggle)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentSlowAllowed by rememberUpdatedState(slowMotionAllowed)
    val currentPillHeight by rememberUpdatedState(pillSize.height)
    fun selectable(index: Int) = currentSlowAllowed || presets[index] >= 1f

    val active = frameSpeed != 1f || pressed

    val speedActions =
        presets.indices.filter(::selectable).map { index ->
            val speed = presets[index]
            CustomAccessibilityAction(
                stringResource(R.string.game_speed_set, stringResource(speedNameRes(speed)), gameSpeedLabel(speed)),
            ) {
                onSelect(speed)
                true
            }
        }

    Box(
        modifier =
            modifier
                .sizeIn(minWidth = 48.dp * SCALE, minHeight = 48.dp * SCALE)
                .onSizeChanged { boxSize = it }
                .clearAndSetSemantics {
                    role = Role.Button
                    contentDescription = label
                    stateDescription = multiplier
                    onClick(label = toggleLabel) {
                        onToggle()
                        true
                    }
                    customActions = speedActions
                }.pointerInput(presets) {
                    val rowGap = RowGap.toPx()

                    fun indexAt(y: Float): Int? {
                        val pillHeight = currentPillHeight.toFloat()
                        val rowHeight = pillHeight + rowGap
                        // Letting go a little under the last row still counts as picking it.
                        val bottomSlack = rowHeight / 2
                        val rowsTop = (size.height - pillHeight) / 2 + pillHeight
                        val offset = y - rowsTop
                        if (offset < 0f) return null
                        val index =
                            when {
                                offset < presets.size * rowHeight -> floor(offset / rowHeight).toInt()
                                offset < presets.size * rowHeight + bottomSlack -> presets.lastIndex
                                else -> return null
                            }
                        return index.takeIf(::selectable)
                    }

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        pressed = true
                        try {
                            var tapped = false
                            val held =
                                withTimeoutOrNull(HOLD_MILLIS) {
                                    while (true) {
                                        val change =
                                            awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                                                ?: return@withTimeoutOrNull
                                        if (change.changedToUp()) {
                                            change.consume()
                                            val position = change.position
                                            tapped = position.x in 0f..size.width.toFloat() &&
                                                position.y in 0f..size.height.toFloat()
                                            return@withTimeoutOrNull
                                        }
                                    }
                                } == null
                            if (!held) {
                                if (tapped) currentToggle()
                                return@awaitEachGesture
                            }

                            expanded = true
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                change.consume()
                                val index = indexAt(change.position.y)
                                if (index != hovered) {
                                    hovered = index
                                    if (index != null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                if (!change.pressed) {
                                    if (index != null) currentSelect(presets[index])
                                    break
                                }
                            }
                        } finally {
                            pressed = false
                            expanded = false
                            hovered = null
                        }
                    }
                },
        contentAlignment = Alignment.Center,
    ) {
        // As wide as the widest speed row, so the list it opens into is exactly the button's width.
        // While open, the list draws the button's row itself, so the resting button is hidden.
        Column(
            modifier =
                Modifier
                    .width(IntrinsicSize.Max)
                    .onSizeChanged { pillSize = it }
                    .alpha(if (expanded) 0f else 1f),
        ) {
            SpeedPill(
                name = label,
                value = multiplier,
                active = active,
                style = labelStyle,
                accent = accent,
                fillWidth = true,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(buttonShape)
                        .background(Color(0x701B1B22), buttonShape)
                        .border(1.dp, if (active) accent.copy(alpha = 0.40f) else Foreground.copy(alpha = 0.10f), buttonShape),
            )
            presets.forEach { speed ->
                SpeedPill(
                    name = stringResource(speedNameRes(speed)),
                    value = gameSpeedLabel(speed),
                    active = false,
                    style = labelStyle.copy(fontWeight = FontWeight.Bold),
                    accent = accent,
                    fillWidth = true,
                    modifier = Modifier.height(0.dp).clipToBounds(),
                )
            }
        }

        if (expanded && pillSize != IntSize.Zero) {
            val density = LocalDensity.current
            Popup(
                alignment = Alignment.TopEnd,
                // Sit exactly over the pill so the button itself appears to grow into the list.
                offset = IntOffset(0, (boxSize.height - pillSize.height) / 2),
                // The rows must stay where the finger tracking expects them.
                properties = PopupProperties(clippingEnabled = false),
            ) {
                SpeedList(
                    name = label,
                    current = frameSpeed,
                    hovered = hovered,
                    isSelectable = ::selectable,
                    pillHeight = with(density) { pillSize.height.toDp() },
                    width = with(density) { pillSize.width.toDp() },
                    style = labelStyle,
                    accent = accent,
                )
            }
        }
    }
}

/** The button's look: a name and a multiplier chip, lit with the accent when [active]. */
@Composable
private fun SpeedPill(
    name: String,
    value: String,
    active: Boolean,
    style: TextStyle,
    accent: Color,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false,
) {
    Row(
        modifier = modifier.padding(PillPadding),
        horizontalArrangement = if (fillWidth) Arrangement.SpaceBetween else Arrangement.spacedBy(6.dp * SCALE),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = name, color = Foreground, style = style)
        if (fillWidth) Box(Modifier.width(10.dp * SCALE))
        Text(
            text = value,
            modifier =
                Modifier
                    .background(if (active) accent.copy(alpha = 0.38f) else Foreground.copy(alpha = 0.08f), CircleShape)
                    .padding(horizontal = 7.dp * SCALE, vertical = 3.dp * SCALE),
            color = Foreground,
            style = style,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** The button grown downward: its own row on top, then one row per speed in the same style. */
@Composable
private fun SpeedList(
    name: String,
    current: Float,
    hovered: Int?,
    isSelectable: (Int) -> Boolean,
    pillHeight: Dp,
    width: Dp,
    style: TextStyle,
    accent: Color,
) {
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(140)) }
    val buttonShape = rememberGamepadButtonShape()
    // The list is much taller than the button, so its corners are sized from the button's height.
    val shape = RoundedCornerShape(if (buttonShape == CircleShape) pillHeight / 2 else pillHeight * 0.3f)
    val pillHeightPx = with(LocalDensity.current) { pillHeight.toPx() }
    val previewSpeed = hovered?.let { GameSpeed.PRESETS[it] } ?: current

    Column(
        modifier =
            Modifier
                .width(width)
                .clip(shape)
                .background(Color(0xD91B1B22), shape)
                .border(1.dp, accent.copy(alpha = 0.40f), shape)
                // Grow from the button's height to the full list.
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val height = lerp(pillHeightPx, placeable.height.toFloat(), reveal.value).roundToInt()
                    layout(placeable.width, height) { placeable.place(0, 0) }
                },
    ) {
        // The button's own row, showing the speed under the finger.
        SpeedPill(
            name = name,
            value = gameSpeedLabel(previewSpeed),
            active = true,
            style = style,
            accent = accent,
            fillWidth = true,
            modifier = Modifier.fillMaxWidth().height(pillHeight),
        )
        Column(Modifier.padding(bottom = ListPadding)) {
            GameSpeed.PRESETS.forEachIndexed { index, speed ->
                val enabled = isSelectable(index)
                val selected = hovered == index
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(pillHeight + RowGap),
                    contentAlignment = Alignment.Center,
                ) {
                    SpeedPill(
                        name = stringResource(speedNameRes(speed)),
                        value = gameSpeedLabel(speed),
                        active = selected,
                        style = style.copy(fontWeight = if (speed == current) FontWeight.Bold else style.fontWeight),
                        accent = accent,
                        fillWidth = true,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(pillHeight)
                                .clip(buttonShape)
                                .background(if (selected) accent.copy(alpha = 0.18f) else Color.Transparent, buttonShape)
                                .border(
                                    1.dp,
                                    if (selected) accent.copy(alpha = 0.40f) else Color.Transparent,
                                    buttonShape,
                                ).alpha(if (enabled) 1f else 0.35f),
                    )
                }
            }
        }
    }
}
