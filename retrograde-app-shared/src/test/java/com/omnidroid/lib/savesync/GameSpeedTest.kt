package com.omnidroid.lib.savesync

import org.junit.Assert.assertEquals
import org.junit.Test

class GameSpeedTest {
    @Test
    fun `tapping goes through the speeds and back to normal`() {
        assertEquals(listOf(2f, 4f, 1f), generateSequence(GameSpeed.next(1f)) { GameSpeed.next(it) }.take(3).toList())
    }

    @Test
    fun `a speed picked elsewhere goes back to normal first`() {
        assertEquals(1f, GameSpeed.next(0.5f))
        assertEquals(1f, GameSpeed.next(8f))
    }
}
