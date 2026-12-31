package com.omnidroid.app.shared.game

import android.app.Activity
import com.omnidroid.app.shared.gamecrash.GameSessionMarker
import com.omnidroid.lib.library.db.entity.Game
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class PlayClockTest {
    private var now = 1_000L
    private val clock = PlayClock { now }

    @Test
    fun leavesOutTimeInTheBackground() {
        clock.start()
        now += 30_000
        assertEquals(30_000L, clock.playedMs)
        clock.stop()
        // Five hours in recents, then ten more seconds of play.
        now += 5 * 3_600_000L
        assertEquals(30_000L, clock.playedMs)
        clock.start()
        now += 10_000
        assertEquals(40_000L, clock.playedMs)
    }

    @Test
    fun goesOnFromWhatAnEarlierProcessHadPlayed() {
        val restored = PlayClock(played = 3_600_000L) { now }
        restored.start()
        now += 10_000
        assertEquals(3_610_000L, restored.playedMs)
    }

    @Test
    fun startingOrStoppingTwiceChangesNothing() {
        clock.start()
        now += 5_000
        clock.start()
        now += 5_000
        clock.stop()
        now += 5_000
        clock.stop()
        assertEquals(10_000L, clock.playedMs)
        assertFalse(clock.running)
    }

    @Test
    fun aKilledGameCountsUpToItsEndOnlyWhileItWasInFront() {
        val session = GameSessionMarker.Session(game, loadSave = false, startedAt = 0L, pid = 1, playedMs = 20_000L)
        val left = session.copy(notedAt = 100_000L)
        assertEquals(20_000L, left.playedUntil(9_000_000L))
        assertEquals(100_000L, left.lastSeen(9_000_000L))
        val inFront = left.copy(inFront = true)
        assertEquals(25_000L, inFront.playedUntil(105_000L))
        assertEquals(105_000L, inFront.lastSeen(105_000L))
        assertEquals(20_000L, inFront.playedUntil(90_000L))
        assertEquals(20_000L, inFront.playedUntil(null))
    }

    @Test
    fun theProcessClockRunsWhileAnyScreenOfTheGameIsInFront() {
        val process = PlayClock.of(restart = true) { error("a new game starts at zero") }
        val gameScreen = Robolectric.buildActivity(Activity::class.java).get()
        val menu = Robolectric.buildActivity(Activity::class.java).get()

        PlayClock.onActivityResumed(gameScreen)
        assertTrue(process.running)
        PlayClock.onActivityPaused(gameScreen)
        assertFalse(process.running)
        PlayClock.onActivityResumed(menu)
        assertTrue(process.running)
        PlayClock.onActivityPaused(menu)
        assertFalse(process.running)
    }

    @Test
    fun aRecreatedGameKeepsItsClockAndANewOneStartsOver() {
        val first = PlayClock.of(restart = true) { 0L }
        assertSame(first, PlayClock.of(restart = false) { error("the process still has its clock") })
        assertNotSame(first, PlayClock.of(restart = true) { error("a new game starts at zero") })
    }

    private val game =
        Game(
            fileName = "a.gba",
            fileUri = "content://a.gba",
            title = "A",
            systemId = "gba",
            developer = null,
            coverFrontUrl = null,
            lastIndexedAt = 0L,
        )
}
