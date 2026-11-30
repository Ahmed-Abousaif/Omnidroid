package com.omnidroid.touchinput.radial.layouts.shared

import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import com.omnidroid.common.compose.textUnit
import com.omnidroid.touchinput.R
import com.omnidroid.touchinput.radial.controls.OmnidroidControlAnalog
import com.omnidroid.touchinput.radial.LocalOmnidroidPadTheme
import com.omnidroid.touchinput.radial.controls.OmnidroidControlButton
import com.omnidroid.touchinput.radial.ui.OmnidroidButtonForeground
import com.omnidroid.touchinput.radial.ui.OmnidroidControlBackground
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager
import gg.padkit.PadKitScope
import gg.padkit.controls.ControlButton
import gg.padkit.ids.Id
import gg.padkit.layouts.radial.secondarydials.LayoutRadialSecondaryDialsScope

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonSelect(position: Int = 0) {
    OmnidroidControlButton(
        modifier = Modifier.radialPosition(120f - 30f * position),
        id = Id.Key(KeyEvent.KEYCODE_BUTTON_SELECT),
        icon = R.drawable.button_select,
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonL1() {
    OmnidroidControlButton(
        modifier = Modifier.radialPosition(90f),
        id = Id.Key(KeyEvent.KEYCODE_BUTTON_L1),
        label = "L1",
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonL2() {
    OmnidroidControlButton(
        modifier = Modifier.radialPosition(120f),
        id = Id.Key(KeyEvent.KEYCODE_BUTTON_L2),
        label = "L2",
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonR1() {
    OmnidroidControlButton(
        modifier = Modifier.radialPosition(90f),
        id = Id.Key(KeyEvent.KEYCODE_BUTTON_R1),
        label = "R1",
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonR2() {
    OmnidroidControlButton(
        modifier = Modifier.radialPosition(60f),
        id = Id.Key(KeyEvent.KEYCODE_BUTTON_R2),
        label = "R2",
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonL() {
    OmnidroidControlButton(
        modifier = Modifier.radialPosition(120f),
        id = Id.Key(KeyEvent.KEYCODE_BUTTON_L1),
        label = "L",
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonR() {
    OmnidroidControlButton(
        modifier = Modifier.radialPosition(60f),
        id = Id.Key(KeyEvent.KEYCODE_BUTTON_R1),
        label = "R",
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonStart(position: Int = 0) {
    OmnidroidControlButton(
        modifier = Modifier.radialPosition(60f + 30f * position),
        id = Id.Key(KeyEvent.KEYCODE_BUTTON_START),
        icon = R.drawable.button_start,
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonMenu(settings: TouchControllerSettingsManager.Settings) {
    val menuLabel =
        androidx.compose.ui.res
            .stringResource(R.string.touch_control_game_menu)
    OmnidroidControlButton(
        modifier =
            Modifier
                .radialPosition(-60f + 2f * settings.rotation * TouchControllerSettingsManager.MAX_ROTATION)
                .semantics { contentDescription = menuLabel },
        id = Id.Key(KeyEvent.KEYCODE_BUTTON_MODE),
        icon = R.drawable.button_menu,
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonMenuPlaceholder(settings: TouchControllerSettingsManager.Settings) {
    Box(
        modifier =
            Modifier.radialPosition(
                -120f - 2f * settings.rotation * TouchControllerSettingsManager.MAX_ROTATION,
            ),
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryAnalogLeft() {
    OmnidroidControlAnalog(
        modifier =
            Modifier
                .radialPosition(-80f)
                .radialScale(2.0f),
        id = Id.ContinuousDirection(ComposeTouchLayouts.MOTION_SOURCE_LEFT_STICK),
        analogPressId = Id.Key(KeyEvent.KEYCODE_BUTTON_THUMBL),
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryAnalogRight() {
    OmnidroidControlAnalog(
        modifier =
            Modifier
                .radialPosition(+80f - 180f)
                .radialScale(2.0f),
        id = Id.ContinuousDirection(ComposeTouchLayouts.MOTION_SOURCE_RIGHT_STICK),
        analogPressId = Id.Key(KeyEvent.KEYCODE_BUTTON_THUMBR),
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonCoin() {
    OmnidroidControlButton(
        modifier = Modifier.radialPosition(120f),
        id = Id.Key(KeyEvent.KEYCODE_BUTTON_SELECT),
        icon = R.drawable.button_coin,
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonScreenLayout(positionDegrees: Float = -120f) {
    OmnidroidControlButton(
        modifier = Modifier.radialPosition(positionDegrees),
        id = Id.Key(ComposeTouchLayouts.HOST_KEY_SCREEN_LAYOUT),
        icon = R.drawable.button_screen_layout,
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonHidePads(positionDegrees: Float = -90f) {
    OmnidroidControlButton(
        modifier = Modifier.radialPosition(positionDegrees),
        id = Id.Key(ComposeTouchLayouts.HOST_KEY_HIDE_PADS),
        icon = R.drawable.button_hide_pads,
    )
}

context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonCloseLid(positionDegrees: Float = -60f) {
    OmnidroidControlButton(
        modifier = Modifier.radialPosition(positionDegrees),
        id = Id.Key(ComposeTouchLayouts.HOST_KEY_CLOSE_LID),
        icon = R.drawable.button_close_screen,
    )
}

/** What the pads' fast-forward button shows; null when the core can't change speed. */
@Immutable
data class FastForwardButtonState(
    val speedLabel: String,
    val active: Boolean,
    val description: String,
)

val LocalFastForwardButtonState = compositionLocalOf<FastForwardButtonState?> { null }

/** Fast-forward, placed by each layout between Start and R (or next to them when that's taken). */
context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonFastForward(positionDegrees: Float = 90f) {
    val state = LocalFastForwardButtonState.current ?: return
    val theme = LocalOmnidroidPadTheme.current
    val active by rememberUpdatedState(state.active)
    ControlButton(
        modifier =
            Modifier
                .radialPosition(positionDegrees)
                .padding(theme.padding)
                .semantics {
                    contentDescription = state.description
                    stateDescription = state.speedLabel
                },
        id = Id.Key(ComposeTouchLayouts.HOST_KEY_FAST_FORWARD),
        foreground = { pressed ->
            val lit = remember(pressed) { derivedStateOf { pressed.value || active } }
            OmnidroidButtonForeground(
                pressed = lit,
                label = {},
                icon = {
                    val tint = theme.icons(lit.value)
                    val iconSize = maxWidth * 0.4f
                    val fontSize = (maxHeight * 0.2f).textUnit()
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.button_fast_forward),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(iconSize),
                        )
                        Text(
                            text = state.speedLabel,
                            color = tint,
                            fontWeight = FontWeight.Bold,
                            fontSize = fontSize,
                        )
                    }
                },
            )
        },
        background = { OmnidroidControlBackground() },
    )
}

/** What the pads' rewind button announces; null while rewind isn't available. */
@Immutable
data class RewindButtonState(
    val description: String,
)

val LocalRewindButtonState = compositionLocalOf<RewindButtonState?> { null }

/** Hold to rewind, placed by each layout between L and Select (or next to them when that's taken). */
context(PadKitScope, LayoutRadialSecondaryDialsScope)
@Composable
fun SecondaryButtonRewind(positionDegrees: Float = 90f) {
    val state = LocalRewindButtonState.current ?: return
    OmnidroidControlButton(
        modifier =
            Modifier
                .radialPosition(positionDegrees)
                .semantics { contentDescription = state.description },
        id = Id.Key(ComposeTouchLayouts.HOST_KEY_REWIND),
        icon = R.drawable.button_rewind,
    )
}

object ComposeTouchLayouts {
    const val MOTION_SOURCE_DPAD = 0
    const val MOTION_SOURCE_LEFT_STICK = 1
    const val MOTION_SOURCE_RIGHT_STICK = 2
    const val MOTION_SOURCE_DPAD_AND_LEFT_STICK = 3
    const val MOTION_SOURCE_RIGHT_DPAD = 4

    /** Host-only: toggle DS/3DS dual ↔ top-only layout (not sent to core). */
    const val HOST_KEY_SCREEN_LAYOUT = KeyEvent.KEYCODE_BUTTON_1

    /** Host-only: slide virtual pads away / restore (not sent to core). */
    const val HOST_KEY_HIDE_PADS = KeyEvent.KEYCODE_BUTTON_2

    /** Host-only: close/open DS lid across different core mappings. */
    const val HOST_KEY_CLOSE_LID = KeyEvent.KEYCODE_BUTTON_3

    /** Host-only: toggle double speed (not sent to core). */
    const val HOST_KEY_FAST_FORWARD = KeyEvent.KEYCODE_BUTTON_4

    /** Host-only: rewind while held (not sent to core). */
    const val HOST_KEY_REWIND = KeyEvent.KEYCODE_BUTTON_5
}
