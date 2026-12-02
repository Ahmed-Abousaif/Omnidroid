package com.omnidroid.touchinput.radial.layouts

import android.view.KeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.omnidroid.touchinput.R
import com.omnidroid.touchinput.radial.controls.OmnidroidControlButton
import com.omnidroid.touchinput.radial.controls.OmnidroidControlCross
import com.omnidroid.touchinput.radial.controls.OmnidroidControlFaceButtons
import com.omnidroid.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.omnidroid.touchinput.radial.layouts.shared.SecondaryAnalogLeft
import com.omnidroid.touchinput.radial.layouts.shared.SecondaryButtonFastForward
import com.omnidroid.touchinput.radial.layouts.shared.SecondaryButtonMenu
import com.omnidroid.touchinput.radial.layouts.shared.SecondaryButtonRewind
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager
import com.omnidroid.touchinput.radial.ui.OmnidroidButtonForeground
import gg.padkit.PadKitScope
import gg.padkit.ids.Id
import kotlinx.collections.immutable.toPersistentList
import kotlinx.collections.immutable.toPersistentMap

@Composable
fun PadKitScope.CdiLeft(
    modifier: Modifier,
    settings: TouchControllerSettingsManager.Settings,
) {
    BaseLayoutLeft(
        modifier = modifier,
        settings = settings,
        primaryDial = {
            OmnidroidControlCross(
                id = Id.DiscreteDirection(ComposeTouchLayouts.MOTION_SOURCE_DPAD),
                allowDiagonals = settings.allowDiagonals,
                dpadStyle = settings.dpadStyle,
            )
        },
        secondaryDials = {
            OmnidroidControlButton(
                modifier = Modifier.radialPosition(90f),
                id = Id.Key(KeyEvent.KEYCODE_BUTTON_L1),
                label = stringResource(R.string.cdi_pad_speed),
            )
            SecondaryAnalogLeft()
            SecondaryButtonRewind(positionDegrees = 120f)
        },
    )
}

@Composable
fun PadKitScope.CdiRight(
    modifier: Modifier,
    settings: TouchControllerSettingsManager.Settings,
) {
    // OpenCDi maps RetroPad B/Y/A to button 1, button 2 and both buttons.
    val buttons =
        listOf(
            KeyEvent.KEYCODE_BUTTON_B to "1",
            KeyEvent.KEYCODE_BUTTON_Y to "2",
            KeyEvent.KEYCODE_BUTTON_A to "1+2",
        )
    BaseLayoutRight(
        modifier = modifier,
        settings = settings,
        primaryDial = {
            OmnidroidControlFaceButtons(
                ids = buttons.map { Id.Key(it.first) }.toPersistentList(),
                idsForegrounds =
                    buttons
                        .associate { (code, label) ->
                            Id.Key(code) to @Composable { pressed: State<Boolean> ->
                                OmnidroidButtonForeground(pressed = pressed, label = label)
                            }
                        }.toPersistentMap(),
            )
        },
        secondaryDials = {
            OmnidroidControlButton(
                modifier = Modifier.radialPosition(30f),
                id = Id.Key(KeyEvent.KEYCODE_BUTTON_R1),
                label = stringResource(R.string.cdi_cursor_boost),
            )
            SecondaryButtonFastForward()
            SecondaryButtonMenu(settings)
        },
    )
}
