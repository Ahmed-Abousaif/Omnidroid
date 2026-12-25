package com.omnidroid.app.shared.game.rewind

import com.omnidroid.lib.library.RewindConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RewindCaptureTest {
    private val slow = RewindCaptureGuard.SLOW_CAPTURE_MS + 1

    @Test
    fun `a failed capture is tried again later and later`() {
        val guard = RewindCaptureGuard(intervalMs = 1_000)
        val delays =
            List(RewindCaptureGuard.MAX_FAILURES - 1) {
                assertNull(guard.onFailed())
                guard.nextDelayMs
            }
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 8_000L), delays)
        assertEquals(RewindUnavailable.CAPTURE_FAILED, guard.onFailed())
    }

    @Test
    fun `one good capture forgets earlier failures`() {
        val guard = RewindCaptureGuard(intervalMs = 1_000)
        repeat(RewindCaptureGuard.MAX_FAILURES - 1) { guard.onFailed() }
        assertNull(guard.onCaptured(elapsedMs = 5))
        assertEquals(1_000L, guard.nextDelayMs)
        assertNull(guard.onFailed())
    }

    @Test
    fun `only captures that are slow every time turn rewind off`() {
        val guard = RewindCaptureGuard(intervalMs = 1_000)
        repeat(RewindCaptureGuard.MAX_SLOW_CAPTURES - 1) { assertNull(guard.onCaptured(slow)) }
        assertNull(guard.onCaptured(elapsedMs = 5))
        repeat(RewindCaptureGuard.MAX_SLOW_CAPTURES - 1) { assertNull(guard.onCaptured(slow)) }
        assertEquals(RewindUnavailable.TOO_SLOW, guard.onCaptured(slow))
    }

    @Test
    fun `the memory limit follows the phone`() {
        val mb = 1024L * 1024
        val config = RewindConfig(memoryLimitMb = 48)
        assertEquals(48 * mb, RewindMemory.limitBytes(config, appMemoryBytes = 512 * mb, lowRamDevice = false))
        assertEquals(32 * mb, RewindMemory.limitBytes(config, appMemoryBytes = 256 * mb, lowRamDevice = false))
        assertEquals(8 * mb, RewindMemory.limitBytes(config, appMemoryBytes = 128 * mb, lowRamDevice = true))
    }
}
