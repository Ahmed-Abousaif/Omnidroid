package com.omnidroid.app.shared.game.viewmodel

import android.view.KeyEvent
import com.omnidroid.app.shared.game.viewmodel.GamepadRewindShortcut.Binding
import com.omnidroid.app.shared.game.viewmodel.GamepadRewindShortcut.Button
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GamepadRewindShortcutTest {
    private val holds = mutableListOf<Boolean>()
    private val releases = mutableListOf<Int>()
    private val shortcut = GamepadRewindShortcut({ holds += it }, { releases += it })
    private val select = Button(KeyEvent.KEYCODE_BUTTON_SELECT, fromAxis = false)
    private val trigger = Button(KeyEvent.KEYCODE_BUTTON_L2, fromAxis = true)
    private val chord = setOf(select.keyCode, trigger.keyCode)

    @Test
    fun chordReleasesForwardedGameInputAndStopsWhenEitherButtonGoesUp() {
        shortcut.updateBinding(Binding(1, chord))
        assertNull(shortcut.consume(1, select, pressed = true) { true })
        shortcut.recordForwarded(1, select, KeyEvent.KEYCODE_BUTTON_START, pressed = true)
        assertNull(shortcut.consume(2, trigger, pressed = true) { true })
        assertEquals(emptyList<Boolean>(), holds)

        assertEquals(chord, shortcut.consume(1, trigger, pressed = true) { true })
        assertEquals(listOf(KeyEvent.KEYCODE_BUTTON_START), releases)
        assertNull(shortcut.consume(1, Button(KeyEvent.KEYCODE_BUTTON_A, fromAxis = false), pressed = true) { true })
        assertEquals(chord, shortcut.consume(1, select, pressed = false) { true })
        assertEquals(listOf(true, false), holds)
        assertEquals(chord, shortcut.consume(1, trigger, pressed = false) { true })
    }

    @Test
    fun digitalAndAxisEventsForOneTriggerDoNotStartOrStopTwice() {
        val keys = setOf(trigger.keyCode)
        val digitalTrigger = trigger.copy(fromAxis = false)
        shortcut.updateBinding(Binding(1, keys))
        assertEquals(keys, shortcut.consume(1, trigger, pressed = true) { true })
        assertEquals(keys, shortcut.consume(1, digitalTrigger, pressed = true) { true })
        assertEquals(keys, shortcut.consume(1, trigger, pressed = false) { true })
        assertEquals(listOf(true), holds)
        assertEquals(keys, shortcut.consume(1, digitalTrigger, pressed = false) { true })
        assertEquals(listOf(true, false), holds)
    }

    @Test
    fun unavailableRewindLeavesButtonsForTheGame() {
        shortcut.updateBinding(Binding(1, chord))
        assertNull(shortcut.consume(1, select, pressed = true) { false })
        assertNull(shortcut.consume(1, trigger, pressed = true) { false })
        assertNull(shortcut.consume(1, select, pressed = false) { false })
        assertNull(shortcut.consume(1, trigger, pressed = false) { false })
        assertEquals(emptyList<Boolean>(), holds)
    }

    @Test
    fun pauseAndControllerReplacementCancelHoldAndForgetPressedButtons() {
        shortcut.updateBinding(Binding(1, chord))
        shortcut.consume(1, select, pressed = true) { true }
        shortcut.consume(1, trigger, pressed = true) { true }
        shortcut.reset()
        assertNull(shortcut.consume(1, trigger, pressed = true) { true })
        shortcut.consume(1, select, pressed = true) { true }
        shortcut.updateBinding(Binding(2, chord))
        assertNull(shortcut.consume(1, select, pressed = true) { true })
        assertNull(shortcut.consume(2, trigger, pressed = true) { true })
        assertEquals(listOf(true, false, true, false), holds)
    }
}
