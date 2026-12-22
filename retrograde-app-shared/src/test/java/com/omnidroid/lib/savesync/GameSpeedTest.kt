package com.omnidroid.lib.savesync

import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemID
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
        assertEquals(1f, GameSpeed.next(1.5f))
        assertEquals(1f, GameSpeed.next(8f))
    }

    @Test
    fun `presets go from slowest to fastest`() {
        assertEquals(listOf(0.5f, 1f, 1.5f, 2f, 4f, 8f), GameSpeed.PRESETS)
    }

    @Test
    fun `a saved 1_5x speed is kept and an unknown one becomes normal`() {
        assertEquals(1.5f, GameSpeed.sanitize(1.5f))
        assertEquals(1f, GameSpeed.sanitize(1.75f))
    }

    @Test
    fun `labels drop a trailing zero only`() {
        assertEquals(listOf("0.5", "1", "1.5", "2", "4", "8"), GameSpeed.PRESETS.map(GameSpeed::format))
    }

    @Test
    fun `engines that cannot change speed do not offer it`() {
        val fixedSpeed = listOf(SystemID.SWITCH, SystemID.PS3, SystemID.PSVITA)
        assertEquals(
            fixedSpeed.map { it to false },
            fixedSpeed.map { it to GameSystem.findById(it.dbname).fastForwardSupport },
        )
    }
}
