package com.omnidroid.app.mobile.shared.compose.gamemenu

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.lib.savesync.GameSpeed
import kotlin.math.roundToInt

@Composable
fun gameSpeedLabel(speed: Float): String = stringResource(R.string.game_playback_speed, GameSpeed.format(speed))

/** Picks a game speed from [GameSpeed.PRESETS] with a stepped slider. */
@Composable
fun GameSpeedDialog(
    value: Float,
    onDismiss: () -> Unit,
    onConfirm: (Float) -> Unit,
) {
    val presets = GameSpeed.PRESETS
    val initialIndex = presets.indexOf(GameSpeed.sanitize(value)).coerceAtLeast(0)
    var index by rememberSaveable { mutableIntStateOf(initialIndex) }
    val lastIndex = presets.lastIndex

    val sliderFocus = remember { FocusRequester() }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val inputMode = LocalInputModeManager.current.inputMode
    LaunchedEffect(windowFocused, inputMode) {
        // With a controller, start on the slider so Left/Right change the speed right away.
        if (windowFocused && inputMode != InputMode.Touch) {
            withFrameNanos { }
            runCatching { sliderFocus.requestFocus() }
        }
    }

    OmnidroidDialog(
        title = { Text(stringResource(R.string.game_menu_game_speed)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.game_menu_fast_forward_note))
                Spacer(Modifier.height(16.dp))
                Text(
                    text = gameSpeedLabel(presets[index]),
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(sliderFocus)
                            .controllerFocusGlow(RoundedCornerShape(8.dp))
                            .focusable()
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionLeft -> {
                                        index = (index - 1).coerceAtLeast(0)
                                        true
                                    }
                                    Key.DirectionRight -> {
                                        index = (index + 1).coerceAtMost(lastIndex)
                                        true
                                    }
                                    else -> false
                                }
                            }.padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    Slider(
                        value = index.toFloat(),
                        onValueChange = { index = it.roundToInt().coerceIn(0, lastIndex) },
                        valueRange = 0f..lastIndex.toFloat(),
                        steps = (lastIndex - 1).coerceAtLeast(0),
                        // The wrapper takes focus and handles Left/Right for controllers.
                        modifier = Modifier.fillMaxWidth().focusProperties { canFocus = false },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        presets.forEachIndexed { i, preset ->
                            Text(
                                text = gameSpeedLabel(preset),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (i == index) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            OmnidroidDialogButton(onClick = { onConfirm(presets[index]) }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = {
            OmnidroidDialogButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
