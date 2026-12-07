package com.omnidroid.app.shared.game

import com.omnidroid.app.shared.game.GameSessionCoordinator.Companion.interruptedSessionDuration
import org.junit.Assert.assertEquals
import org.junit.Test

class InterruptedSessionDurationTest {
    @Test
    fun countsUntilNowWhileTheGameIsInTheForeground() {
        assertEquals(30_000L, interruptedSessionDuration(startedAt = 1_000L, backgroundedAt = null, now = 31_000L))
    }

    @Test
    fun stopsCountingWhenTheGameLeftTheForeground() {
        // Played 30 s, then sat in recents for an hour before being swiped away.
        assertEquals(
            30_000L,
            interruptedSessionDuration(startedAt = 1_000L, backgroundedAt = 31_000L, now = 3_631_000L),
        )
    }

    @Test
    fun neverReturnsANegativeDuration() {
        assertEquals(0L, interruptedSessionDuration(startedAt = 5_000L, backgroundedAt = 1_000L, now = 6_000L))
    }
}
