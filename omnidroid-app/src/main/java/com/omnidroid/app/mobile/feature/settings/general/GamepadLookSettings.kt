package com.omnidroid.app.mobile.feature.settings.general

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.alorma.compose.settings.storage.base.SettingValueState
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.ui.chromeColors
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor
import com.omnidroid.app.mobile.shared.compose.ui.onLibraryAccentColor
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.app.shared.game.GamepadColor
import com.omnidroid.app.utils.android.settings.indexPreferenceState
import com.omnidroid.app.utils.android.settings.stringPreferenceState
import com.omnidroid.touchinput.radial.DpadLook
import com.omnidroid.touchinput.radial.LocalOmnidroidPadTheme
import com.omnidroid.touchinput.radial.OmnidroidPadTheme
import com.omnidroid.touchinput.radial.settings.TouchControllerID
import com.omnidroid.touchinput.radial.ui.OmnidroidButtonForeground
import com.omnidroid.touchinput.radial.ui.OmnidroidControlBackground
import com.omnidroid.touchinput.radial.ui.OmnidroidCrossForeground

/** The pad theme for the saved style, shape and D-pad look. It follows changes made while a game runs. */
@Composable
internal fun rememberGamepadTheme(controller: TouchControllerID?): OmnidroidPadTheme {
    val style = stringPreferenceState(R.string.pref_key_gamepad_color, GamepadColor.DEFAULT).value
    val shape = stringPreferenceState(R.string.pref_key_gamepad_shape, GamepadColor.SHAPE_ROUND).value
    val dpad = stringPreferenceState(R.string.pref_key_gamepad_dpad_look, GamepadColor.DPAD_DIAL).value
    val accent = libraryAccentColor
    val onAccent = onLibraryAccentColor
    return remember(style, shape, dpad, accent, onAccent, controller) {
        GamepadColor.padTheme(style, accent, onAccent, shape, dpad, controller)
    }
}

/** The saved button shape, for the shortcut and Speed buttons that are drawn outside the pad. */
@Composable
internal fun rememberGamepadButtonShape(): Shape {
    val key = stringPreferenceState(R.string.pref_key_gamepad_shape, GamepadColor.SHAPE_ROUND).value
    return remember(key) { GamepadColor.shape(key).asShape() }
}

/** Returns an action that puts back the look saved when this was first shown, for an editor's Cancel button. */
@Composable
internal fun rememberGamepadLookUndo(): () -> Unit {
    val states =
        listOf(
            stringPreferenceState(R.string.pref_key_gamepad_color, GamepadColor.DEFAULT),
            stringPreferenceState(R.string.pref_key_gamepad_shape, GamepadColor.SHAPE_ROUND),
            stringPreferenceState(R.string.pref_key_gamepad_dpad_look, GamepadColor.DPAD_DIAL),
        )
    val saved = remember { states.map { it.value } }
    return {
        states.forEachIndexed { index, state ->
            if (state.value != saved[index]) state.value = saved[index]
        }
    }
}

/**
 * Style, button shape and D-pad look with a live preview. Shown in Settings and in the in-game control
 * editor. The preview is a SNES pad, whose four colours show what the classic style does.
 */
@Composable
internal fun GamepadLookSettings(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GamepadPreview(rememberGamepadTheme(TouchControllerID.SNES))
        LookChoice(
            titleRes = R.string.settings_title_gamepad_style,
            subtitleRes = R.string.settings_description_gamepad_style,
            state = indexPreferenceState(R.string.pref_key_gamepad_color, GamepadColor.DEFAULT, GamepadColor.keys),
            options =
                listOf(
                    R.string.gamepad_color_default,
                    R.string.gamepad_color_accent,
                    R.string.gamepad_color_black,
                    R.string.gamepad_color_outline,
                    R.string.gamepad_color_solid,
                    R.string.gamepad_color_classic,
                ),
        )
        LookChoice(
            titleRes = R.string.settings_title_gamepad_shape,
            state =
                indexPreferenceState(
                    R.string.pref_key_gamepad_shape,
                    GamepadColor.SHAPE_ROUND,
                    GamepadColor.shapeKeys,
                ),
            options =
                listOf(
                    R.string.gamepad_shape_round,
                    R.string.gamepad_shape_rounded_square,
                    R.string.gamepad_shape_squircle,
                ),
        )
        LookChoice(
            titleRes = R.string.settings_title_gamepad_dpad_look,
            state =
                indexPreferenceState(
                    R.string.pref_key_gamepad_dpad_look,
                    GamepadColor.DPAD_DIAL,
                    GamepadColor.dpadKeys,
                ),
            options = listOf(R.string.gamepad_dpad_dial, R.string.gamepad_dpad_arrows),
        )
    }
}

/** One choice as pills that wrap onto more lines, because six styles don't fit on one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LookChoice(
    titleRes: Int,
    state: SettingValueState<Int>,
    options: List<Int>,
    subtitleRes: Int? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(titleRes), style = MaterialTheme.typography.bodyLarge, color = chromeColors.content)
        if (subtitleRes != null) {
            Text(stringResource(subtitleRes), style = MaterialTheme.typography.bodySmall, color = chromeColors.muted)
        }
        FlowRow(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEachIndexed { index, option ->
                val selected = state.value == index
                Box(
                    modifier =
                        Modifier
                            .heightIn(min = 40.dp)
                            .controllerFocusGlow(CircleShape)
                            .clip(CircleShape)
                            .background(if (selected) libraryAccentColor else Color.Transparent)
                            .border(BorderStroke(1.dp, chromeColors.panelBorder), CircleShape)
                            .selectable(selected = selected, role = Role.RadioButton) { state.value = index }
                            .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(option),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) onLibraryAccentColor else chromeColors.content,
                    )
                }
            }
        }
    }
}

/** A D-pad and four buttons over a dark and a bright half, with one of each held down. */
@Composable
private fun GamepadPreview(theme: OmnidroidPadTheme) {
    CompositionLocalProvider(
        LocalOmnidroidPadTheme provides theme,
        // The D-pad stays on the left in right-to-left languages, as it does in games.
        LocalLayoutDirection provides LayoutDirection.Ltr,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(136.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clearAndSetSemantics { },
        ) {
            Box(
                Modifier.weight(1f).fillMaxHeight().background(Color(0xFF14213D)),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(120.dp)) {
                    if (theme.dpadLook == DpadLook.DIAL) OmnidroidControlBackground()
                    OmnidroidCrossForeground(
                        allowDiagonals = true,
                        directionState = remember { mutableStateOf(Offset(1f, 0f)) },
                    )
                }
            }
            Box(
                Modifier.weight(1f).fillMaxHeight().background(Color(0xFFE9D8A6)),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(120.dp)) {
                    OmnidroidControlBackground()
                    PreviewButton("X", Alignment.TopCenter)
                    PreviewButton("Y", Alignment.CenterStart)
                    PreviewButton("A", Alignment.CenterEnd, pressed = true)
                    PreviewButton("B", Alignment.BottomCenter)
                }
            }
        }
    }
}

@Composable
private fun PreviewButton(
    label: String,
    alignment: Alignment,
    pressed: Boolean = false,
) {
    Box(Modifier.fillMaxWidth().fillMaxHeight(), contentAlignment = alignment) {
        OmnidroidButtonForeground(
            modifier = Modifier.size(52.dp),
            pressed = remember { mutableStateOf(pressed) },
            label = label,
        )
    }
}
