package com.omnidroid.app.shared.game.viewmodel

import android.view.KeyEvent

/**
 * Turns one controller's Android key codes into the RetroPad key codes the cores receive.
 *
 * Omnidroid works by position: Android reports the bottom face button as BUTTON_A on every
 * controller (even a Nintendo one), and the default bindings move it to RetroPad B, which is the
 * bottom button on a Nintendo pad. With [matchButtonLabels] on a Nintendo-labelled system, the
 * face buttons are swapped back after the bindings, so the button printed "A" on an Xbox-style
 * pad presses A in the game. Bindings the player changed by hand go through the same swap.
 *
 * Built once per routing change; lookups during play are a single array read.
 */
internal class GamepadKeyMap private constructor(
    private val table: IntArray,
) {
    fun map(keyCode: Int): Int = if (keyCode in table.indices) table[keyCode] else keyCode

    companion object {
        /** Covers every Android key code; anything past it passes through unchanged. */
        private const val TABLE_SIZE = 512

        val IDENTITY = build(emptyMap(), matchButtonLabels = false)

        fun build(
            bindings: Map<Int, Int>,
            matchButtonLabels: Boolean,
        ): GamepadKeyMap {
            val table = IntArray(TABLE_SIZE) { it }
            bindings.forEach { (input, output) ->
                if (input in table.indices) table[input] = output
            }
            if (matchButtonLabels) {
                for (i in table.indices) table[i] = swapFaceButton(table[i])
            }
            return GamepadKeyMap(table)
        }

        fun swapFaceButton(keyCode: Int): Int =
            when (keyCode) {
                KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B
                KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A
                KeyEvent.KEYCODE_BUTTON_X -> KeyEvent.KEYCODE_BUTTON_Y
                KeyEvent.KEYCODE_BUTTON_Y -> KeyEvent.KEYCODE_BUTTON_X
                else -> keyCode
            }
    }
}
