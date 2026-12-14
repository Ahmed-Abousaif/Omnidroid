package com.omnidroid.app.shared.input.inputclass

import android.view.InputDevice
import android.view.MotionEvent
import com.omnidroid.app.shared.input.InputKey

interface InputClass {
    fun getInputKeys(): Set<InputKey>

    fun getAxesMap(): Map<Int, Int>
}

fun MotionEvent.pressedGamepadAxisButtons(): Set<Int> =
    device.getInputClass().getAxesMap().mapNotNullTo(mutableSetOf()) { (axis, keyCode) ->
        keyCode.takeIf { getAxisValue(axis) > 0.5f }
    }

fun InputDevice?.getInputClass(): InputClass {
    return when {
        this == null -> InputClassUnknown
        (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD -> InputClassGamePad
        (sources and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD -> InputClassKeyboard
        else -> InputClassUnknown
    }
}
