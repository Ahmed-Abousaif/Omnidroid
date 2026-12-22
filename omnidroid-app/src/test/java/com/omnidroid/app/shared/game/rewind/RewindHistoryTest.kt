package com.omnidroid.app.shared.game.rewind

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class RewindHistoryTest {
    /** Random data doesn't compress, so its size is easy to predict. */
    private fun noise(
        size: Int,
        seed: Int,
    ) = Random(seed).nextBytes(size)

    @Test fun everyStateComesBackUnchanged() {
        val history = RewindHistory()
        val states =
            List(20) { index ->
                ByteArray(100_000) { if (it % 997 == 0) index.toByte() else (it / 7).toByte() }
            }
        states.forEach { assertTrue(history.push(it.copyOf())) }
        states.reversed().forEach { assertArrayEquals(it, history.back()) }
        assertNull(history.back())
        assertEquals(0L, history.bytes)
    }

    @Test fun similarStatesTakeLittleMemory() {
        val history = RewindHistory()
        val state = noise(1_000_000, seed = 1)
        repeat(30) { index -> history.push(state.copyOf().also { it[index] = 0 }) }
        assertEquals(30, history.size)
        assertTrue("${history.bytes} bytes", history.bytes < 1_300_000)
    }

    @Test fun statesOfDifferentSizesComeBackUnchanged() {
        val history = RewindHistory()
        val states = listOf(500, 800, 300, 800).mapIndexed { index, size -> noise(size, index) }
        states.forEach { history.push(it.copyOf()) }
        states.reversed().forEach { assertArrayEquals(it, history.back()) }
    }

    @Test fun evictsOldestSnapshotsToHonorTheMemoryLimit() {
        val history = RewindHistory(maxBytes = 3_500)
        val states = List(6) { noise(1_000, it) }
        states.forEach {
            history.push(it.copyOf())
            assertTrue(history.bytes <= 3_500)
        }
        assertEquals(3, history.size)
        assertArrayEquals(states[3], history.back(10))
        assertEquals(0L, history.bytes)
        assertNull(history.back())
    }

    @Test fun rewindDiscardsTheFutureAndNewCaptureCreatesANewTimeline() {
        val history = RewindHistory()
        (1..5).forEach { history.push(byteArrayOf(it.toByte())) }
        assertArrayEquals(byteArrayOf(3), history.back(3))
        history.push(byteArrayOf(9))
        assertArrayEquals(byteArrayOf(9), history.back())
        assertArrayEquals(byteArrayOf(2), history.back())
    }

    @Test fun aStateThatLeavesNoRoomForCopiesIsRefused() {
        val history = RewindHistory(maxBytes = 3_000)
        assertTrue(history.push(noise(1_000, 1)))
        assertFalse(history.push(noise(1_001, 2)))
        assertEquals(0, history.size)
        assertEquals(0L, history.bytes)
    }

    @Test fun entryLimitAndClearReleaseEverySnapshot() {
        val history = RewindHistory(maxEntries = 2)
        (1..10).forEach { history.push(byteArrayOf(it.toByte())) }
        assertEquals(2, history.size)
        assertArrayEquals(byteArrayOf(9), history.back(2))
        history.push(byteArrayOf(3))
        history.clear()
        assertEquals(0L, history.bytes)
        assertNull(history.back())
    }
}
