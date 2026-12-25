package com.omnidroid.app.shared.input

import android.view.InputDevice
import com.omnidroid.app.shared.input.omnidroiddevice.OmnidroidInputDeviceGamePad.Companion.isGamePad
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GamePadDetectionTest {
    private val buttonsAndAxes = InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_JOYSTICK

    @Test
    fun numberedGamepadsAreAccepted() {
        assertTrue(isGamePad(buttonsAndAxes, controllerNumber = 1))
        assertTrue(isGamePad(InputDevice.SOURCE_GAMEPAD, controllerNumber = 1))
    }

    @Test
    fun unnumberedGamepadsWithAxesAreAccepted() {
        assertTrue(isGamePad(buttonsAndAxes, controllerNumber = 0))
        assertTrue(isGamePad(buttonsAndAxes or InputDevice.SOURCE_KEYBOARD, controllerNumber = 0))
    }

    @Test
    fun remotesAndButtonOnlyDevicesAreNotGamepads() {
        val remote = InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD
        assertFalse(isGamePad(remote, controllerNumber = 0))
        assertFalse(isGamePad(InputDevice.SOURCE_GAMEPAD or remote, controllerNumber = 0))
        assertFalse(isGamePad(InputDevice.SOURCE_JOYSTICK, controllerNumber = 1))
    }
}
