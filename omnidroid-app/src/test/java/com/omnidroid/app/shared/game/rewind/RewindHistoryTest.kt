package com.omnidroid.app.shared.game.rewind

import org.junit.Assert.*
import org.junit.Test

class RewindHistoryTest {
    @Test fun evictsOldestSnapshotsToHonorBothBudgets() {
        val history = RewindHistory(maxEntries = 3, maxBytes = 5)
        history.push(byteArrayOf(1, 1))
        history.push(byteArrayOf(2, 2))
        history.push(byteArrayOf(3, 3))
        assertEquals(2, history.size)
        assertEquals(4L, history.bytes)
        assertArrayEquals(byteArrayOf(2, 2), history.back(10))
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

    @Test fun aSingleHugeStateCannotExceedTheMemoryLimit() {
        val history = RewindHistory(maxBytes = 3)
        history.push(byteArrayOf(1))
        assertFalse(history.push(ByteArray(4)))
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
