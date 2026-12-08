package com.omnidroid.app.mobile.feature.game

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.ui.CutoutClearance
import com.omnidroid.app.mobile.shared.compose.ui.hugDisplayCutout
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.app.mobile.shared.controller.trapFocusExit
import com.omnidroid.app.shared.game.GameScreenPlacement
import com.omnidroid.app.shared.game.GameScreenPreset
import com.omnidroid.app.shared.game.GameScreenSettings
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
) {
    var collapsed by remember { mutableStateOf(false) }
    var showMargins by remember { mutableStateOf(false) }
    val initialFocus = remember { FocusRequester() }
    val image = remember(preview) { preview?.asImageBitmap() }
    val outline = stringResource(R.string.game_screen_preview_outline)

    LaunchedEffect(collapsed) { runCatching { initialFocus.requestFocus() } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .background(if (image != null) Color.Black else Color.Black.copy(alpha = 0.36f))
                .semantics { contentDescription = outline }
                .pointerInput(Unit) {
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
            if (image != null) {
                drawImage(
                    image,
                    dstOffset = IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()),
                    dstSize =
                        IntSize(
                            bounds.width.roundToInt().coerceAtLeast(1),
                            bounds.height.roundToInt().coerceAtLeast(1),
                        ),
                )
            }
            drawRect(Color.White, bounds.topLeft, bounds.size, style = Stroke(1.dp.toPx()))
        }
        val safeControls =
            Modifier.hugDisplayCutout(
                WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                CutoutClearance.InGame,
            )
        if (collapsed) {
            Button(
                onClick = { collapsed = false },
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .then(safeControls)
                        .padding(8.dp)
                        .focusRequester(initialFocus)
                        .controllerFocusGlow(),
            ) { Text(stringResource(R.string.game_screen_show_controls)) }
        } else {
            val heightLimit = if (landscape) maxHeight else maxHeight * 0.69f
            Surface(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .then(safeControls)
                        .widthIn(max = 360.dp)
                        .fillMaxWidth()
                        .heightIn(max = heightLimit),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(
                    Modifier.trapFocusExit().focusGroup().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(stringResource(R.string.game_screen_title), style = MaterialTheme.typography.titleLarge)
                    val orientation = if (landscape) R.string.game_screen_landscape else R.string.game_screen_portrait
                    Text(stringResource(orientation, consoleName), style = MaterialTheme.typography.bodySmall)

                    Column(
                        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        GameScreenPreset.entries.chunked(2).forEach { presets ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                presets.forEach { preset ->
                                    val label =
                                        when (preset) {
                                            GameScreenPreset.DEFAULT -> R.string.game_screen_default
                                            GameScreenPreset.FULL_SCREEN -> R.string.game_screen_full
                                            GameScreenPreset.FOUR_THREE -> R.string.game_screen_four_three
                                            GameScreenPreset.SIXTEEN_NINE -> R.string.game_screen_sixteen_nine
                                        }
                                    val selected = preset == settings.preset
                                    FilterChip(
                                        selected = selected,
                                        onClick = { onChange(settings.copy(preset = preset)) },
                                        label = { Text(stringResource(label)) },
                                        modifier =
                                            (if (selected) Modifier.focusRequester(initialFocus) else Modifier)
                                                .controllerFocusGlow(),
                                    )
                                }
                            }
                        }
                        ScreenSlider(R.string.game_screen_size, settings.size, GameScreenSettings.MIN_SIZE) {
                            onChange(settings.copy(size = it))
                        }
                        val horizontalRoom = placement?.let { it.area.width - it.image.width > 0.5f } == true
                        val verticalRoom = placement?.let { it.area.height - it.image.height > 0.5f } == true
                        ScreenSlider(R.string.game_screen_horizontal, settings.horizontal, enabled = horizontalRoom) {
                            onChange(settings.copy(horizontal = it))
                        }
                        ScreenSlider(R.string.game_screen_vertical, settings.vertical, enabled = verticalRoom) {
                            onChange(settings.copy(vertical = it))
                        }
                        if (!horizontalRoom || !verticalRoom) {
                            Text(
                                stringResource(R.string.game_screen_no_room),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        FilterChip(
                            selected = showMargins,
                            onClick = { showMargins = !showMargins },
                            label = { Text(stringResource(R.string.game_screen_margins)) },
                            modifier = Modifier.controllerFocusGlow(),
                        )
                        if (showMargins) {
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
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton({ onChange(GameScreenSettings()) }, Modifier.controllerFocusGlow()) {
                            Text(stringResource(R.string.game_screen_reset))
                        }
                        TextButton({ collapsed = true }, Modifier.controllerFocusGlow()) {
                            Text(stringResource(R.string.game_screen_preview))
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onCancel, Modifier.controllerFocusGlow()) {
                            Text(stringResource(android.R.string.cancel))
                        }
                        Button(onSave, Modifier.controllerFocusGlow()) { Text(stringResource(R.string.save)) }
                    }
                }
            }
        }
    }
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
