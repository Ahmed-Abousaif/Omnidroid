package com.omnidroid.app.mobile.feature.game

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import com.omnidroid.app.mobile.shared.compose.dialog.DialogWidth
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.mobile.shared.compose.ui.CutoutClearance
import com.omnidroid.app.mobile.shared.compose.ui.LeftToRight
import com.omnidroid.app.mobile.shared.compose.ui.hugDisplayCutout
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.app.shared.game.GameScreenPlacement
import com.omnidroid.app.shared.game.GameScreenPreset
import com.omnidroid.app.shared.game.GameScreenSettings
import com.omnidroid.app.shared.game.inside
import java.text.NumberFormat
import kotlin.math.roundToInt

@Composable
internal fun GameScreenEditor(
    consoleName: String,
    landscape: Boolean,
    settings: GameScreenSettings,
    placement: GameScreenPlacement?,
    preview: Bitmap?,
    onChange: (GameScreenSettings) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    /** Where each screen is in [preview], in the order of the parts of [placement]. */
    previewParts: List<Rect> = emptyList(),
) {
    var previewOnly by remember { mutableStateOf(false) }
    val image = remember(preview) { preview?.asImageBitmap() }
    val outline = stringResource(R.string.game_screen_preview_outline)
    val hasTwoScreens = placement?.parts?.isNotEmpty() == true
    val currentSettings by rememberUpdatedState(settings)
    val currentPlacement by rememberUpdatedState(placement)
    val currentOnChange by rememberUpdatedState(onChange)

    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .background(if (image != null) Color.Black else Color.Black.copy(alpha = 0.36f))
                .semantics { contentDescription = outline }
                .pointerInput(previewOnly) {
                    if (previewOnly) {
                        var start = currentSettings
                        var distance = Offset.Zero
                        detectDragGestures(
                            onDragStart = {
                                start = currentSettings
                                distance = Offset.Zero
                            },
                        ) { change, amount ->
                            change.consume()
                            distance += amount
                            currentPlacement?.let { currentOnChange(start.movedBy(distance.x, distance.y, it)) }
                        }
                        return@pointerInput
                    }
                    awaitEachGesture {
                        awaitFirstDown().consume()
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                },
        ) {
            val bounds = placement?.image ?: return@Canvas
            val screens = placement.parts.map { it.bounds }
            if (image != null) {
                if (screens.isNotEmpty() && screens.size == previewParts.size) {
                    screens.forEachIndexed { index, screen -> drawPart(image, previewParts[index], screen) }
                } else {
                    drawPart(image, Rect(0f, 0f, 1f, 1f), bounds)
                }
            }
            val apart = screens.isNotEmpty() && (settings.gap > 0 || placement.bigAndSmall)
            val outlines = if (apart) screens else listOf(bounds)
            outlines.forEach { drawRect(Color.White, it.topLeft, it.size, style = Stroke(1.dp.toPx())) }
        }
        if (previewOnly) {
            val focusRequester = remember { FocusRequester() }
            LaunchedEffect(Unit) { focusRequester.requestFocus() }
            OmnidroidDialogButton(
                onClick = { previewOnly = false },
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .hugDisplayCutout(WindowInsetsSides.Top + WindowInsetsSides.Horizontal, CutoutClearance.InGame)
                        .padding(8.dp)
                        .focusRequester(focusRequester),
            ) { Text(stringResource(R.string.game_screen_show_controls)) }
            if (placement?.canMove() == true) {
                Text(
                    stringResource(R.string.game_screen_drag_hint),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .hugDisplayCutout(
                                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
                                CutoutClearance.InGame,
                            ).padding(16.dp)
                            .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        } else {
            OmnidroidDialog(
                onDismissRequest = onCancel,
                width = DialogWidth.Standard,
                dismissButton = {
                    OmnidroidDialogButton(onClick = onCancel) { Text(stringResource(android.R.string.cancel)) }
                    OmnidroidDialogButton(
                        onClick = {
                            // Settings saved for a two-screen layout can't be seen here, so leave them alone.
                            val defaults = GameScreenSettings()
                            val hasSmallScreen = placement?.bigAndSmall == true
                            onChange(
                                defaults.copy(
                                    gap = if (hasTwoScreens) defaults.gap else settings.gap,
                                    smallScreen = if (hasSmallScreen) defaults.smallScreen else settings.smallScreen,
                                ),
                            )
                        },
                        role = DialogActionRole.Alternative,
                    ) { Text(stringResource(R.string.game_screen_reset)) }
                    OmnidroidDialogButton(
                        onClick = { previewOnly = true },
                        role = DialogActionRole.Alternative,
                    ) { Text(stringResource(R.string.game_screen_preview)) }
                },
                confirmButton = {
                    OmnidroidDialogButton(onClick = onSave) { Text(stringResource(R.string.save)) }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val orientation =
                            if (landscape) R.string.game_screen_landscape else R.string.game_screen_portrait
                        Text(stringResource(orientation, consoleName), style = MaterialTheme.typography.bodySmall)
                        // A big and a small screen always keep their own shapes.
                        if (placement?.bigAndSmall != true) {
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                                GameScreenPreset.entries.forEachIndexed { index, preset ->
                                    val label =
                                        when (preset) {
                                            GameScreenPreset.DEFAULT -> R.string.game_screen_default
                                            GameScreenPreset.FULL_SCREEN -> R.string.game_screen_full
                                            GameScreenPreset.FOUR_THREE -> R.string.game_screen_four_three
                                            GameScreenPreset.SIXTEEN_NINE -> R.string.game_screen_sixteen_nine
                                        }
                                    SegmentedButton(
                                        selected = preset == settings.preset,
                                        onClick = { onChange(settings.copy(preset = preset)) },
                                        shape = SegmentedButtonDefaults.itemShape(index, GameScreenPreset.entries.size),
                                        modifier = Modifier.weight(1f).fillMaxHeight().controllerFocusGlow(),
                                        colors =
                                            SegmentedButtonDefaults.colors(
                                                activeContainerColor = MaterialTheme.colorScheme.primary,
                                                activeContentColor = MaterialTheme.colorScheme.onPrimary,
                                            ),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                        icon = {},
                                        label = { Text(stringResource(label), textAlign = TextAlign.Center) },
                                    )
                                }
                            }
                        }
                        ScreenSlider(R.string.game_screen_size, settings.size, GameScreenSettings.MIN_SIZE) {
                            onChange(settings.copy(size = it))
                        }
                        val horizontalRoom = placement?.hasHorizontalRoom() == true
                        val verticalRoom = placement?.hasVerticalRoom() == true
                        ScreenSlider(R.string.game_screen_horizontal, settings.horizontal, enabled = horizontalRoom) {
                            onChange(settings.copy(horizontal = it))
                        }
                        ScreenSlider(R.string.game_screen_vertical, settings.vertical, enabled = verticalRoom) {
                            onChange(settings.copy(vertical = it))
                        }
                        if (hasTwoScreens) {
                            ScreenSlider(R.string.game_screen_gap, settings.gap, max = GameScreenSettings.MAX_GAP) {
                                onChange(settings.copy(gap = it))
                            }
                        }
                        if (placement?.bigAndSmall == true) {
                            ScreenSlider(
                                R.string.game_screen_small_size,
                                settings.smallScreen,
                                min = GameScreenSettings.MIN_SMALL_SCREEN,
                                max = GameScreenSettings.MAX_SMALL_SCREEN,
                            ) {
                                onChange(settings.copy(smallScreen = it))
                            }
                        }
                        if (!horizontalRoom || !verticalRoom) {
                            Text(
                                stringResource(R.string.game_screen_no_room),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        GameEditorSwitch(
                            label = stringResource(R.string.game_screen_margins),
                            checked = settings.marginsEnabled,
                            onCheckedChange = { onChange(settings.copy(marginsEnabled = it)) },
                        )
                        if (settings.marginsEnabled) {
                            val limit = GameScreenSettings.MAX_MARGIN_SUM
                            ScreenSlider(R.string.game_screen_left, settings.left, max = limit - settings.right) {
                                onChange(settings.copy(left = it))
                            }
                            ScreenSlider(R.string.game_screen_top, settings.top, max = limit - settings.bottom) {
                                onChange(settings.copy(top = it))
                            }
                            ScreenSlider(R.string.game_screen_right, settings.right, max = limit - settings.left) {
                                onChange(settings.copy(right = it))
                            }
                            ScreenSlider(R.string.game_screen_bottom, settings.bottom, max = limit - settings.top) {
                                onChange(settings.copy(bottom = it))
                            }
                        }
                    }
                },
            )
        }
    }
}

private fun GameScreenPlacement.hasHorizontalRoom() = area.width - image.width > GameScreenSettings.MIN_ROOM

private fun GameScreenPlacement.hasVerticalRoom() = area.height - image.height > GameScreenSettings.MIN_ROOM

private fun GameScreenPlacement.canMove() = hasHorizontalRoom() || hasVerticalRoom()

/** Draws the [source] part of [image], given from 0 to 1, over [target]. */
private fun DrawScope.drawPart(
    image: ImageBitmap,
    source: Rect,
    target: Rect,
) {
    val from = source.inside(Rect(0f, 0f, image.width.toFloat(), image.height.toFloat())).toPixels()
    val to = target.toPixels()
    drawImage(
        image,
        srcOffset = from.topLeft,
        srcSize = from.size,
        dstOffset = to.topLeft,
        dstSize = to.size,
    )
}

/** Rounds the edges, not the size, so that two screens next to each other still touch. */
private fun Rect.toPixels(): IntRect {
    val topLeft = IntOffset(left.roundToInt(), top.roundToInt())
    val size =
        IntSize(
            (right.roundToInt() - topLeft.x).coerceAtLeast(1),
            (bottom.roundToInt() - topLeft.y).coerceAtLeast(1),
        )
    return IntRect(topLeft, size)
}

@Composable
private fun ScreenSlider(
    labelId: Int,
    value: Int,
    min: Int = 0,
    max: Int = 1000,
    enabled: Boolean = true,
    onChange: (Int) -> Unit,
) {
    val label = stringResource(labelId)
    val focusManager = LocalFocusManager.current
    val percentFormat = remember { NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 } }
    val percentage = percentFormat.format(value / 1000.0)
    Text("$label  $percentage", style = MaterialTheme.typography.bodyMedium)
    // Moving the slider right moves the picture right, so it is not mirrored.
    LeftToRight {
        Slider(
            value = value.toFloat(),
            valueRange = min.toFloat()..maxOf(min + 1, max).toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(min, max)) },
            enabled = enabled && max > min,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .controllerFocusGlow()
                    .semantics {
                        contentDescription = label
                        stateDescription = percentage
                    }.onPreviewKeyEvent { event ->
                        when (event.key) {
                            Key.DirectionUp, Key.DirectionDown ->
                                if (event.type == KeyEventType.KeyDown) {
                                    val direction =
                                        if (event.key ==
                                            Key.DirectionUp
                                        ) {
                                            FocusDirection.Up
                                        } else {
                                            FocusDirection.Down
                                        }
                                    focusManager.moveFocus(direction)
                                }
                            Key.DirectionLeft, Key.DirectionRight ->
                                if (event.type == KeyEventType.KeyDown) {
                                    val direction = if (event.key == Key.DirectionLeft) -1 else 1
                                    val step = if (event.nativeKeyEvent.repeatCount >= 4) 10 else 1
                                    onChange((value + direction * step).coerceIn(min, max))
                                }
                            else -> return@onPreviewKeyEvent false
                        }
                        true
                    },
        )
    }
}
