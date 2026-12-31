package com.omnidroid.app.shared.game

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PausedFrameTest {
    @Test
    fun `asks for the picture before the game pauses`() =
        runTest {
            val frame = PausedFrame<String>(backgroundScope)
            var asked = false
            frame.capture {
                asked = true
                awaitCancellation()
            }
            assertTrue(asked)
        }

    @Test
    fun `stays until the game has drawn again`() =
        runTest {
            val frame = PausedFrame<String>(backgroundScope)
            val drawn = CompletableDeferred<Unit>()
            frame.capture { "paused" }
            frame.release { drawn.await() }
            runCurrent()
            assertEquals("paused", frame.shown)
            drawn.complete(Unit)
            runCurrent()
            assertNull(frame.shown)
        }

    @Test
    fun `goes away by itself when the game never says it drew`() =
        runTest {
            val frame = PausedFrame<String>(backgroundScope)
            frame.capture { "paused" }
            frame.release { awaitCancellation() }
            advanceTimeBy(PausedFrame.RELEASE_TIMEOUT_MS + 1)
            assertNull(frame.shown)
        }

    @Test
    fun `pausing again before the game drew keeps a picture`() =
        runTest {
            val frame = PausedFrame<String>(backgroundScope)
            frame.capture { "first" }
            frame.release { awaitCancellation() }
            runCurrent()
            frame.capture { null }
            advanceTimeBy(PausedFrame.RELEASE_TIMEOUT_MS * 2)
            assertEquals("first", frame.shown)
        }

    @Test
    fun `a copy that arrives after the game resumed is dropped`() =
        runTest {
            val frame = PausedFrame<String>(backgroundScope)
            val copy = CompletableDeferred<String>()
            frame.capture { copy.await() }
            frame.release { }
            copy.complete("late")
            runCurrent()
            assertNull(frame.shown)
        }
}
