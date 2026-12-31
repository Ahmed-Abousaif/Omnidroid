package com.omnidroid.app.mobile.feature.library

import androidx.compose.runtime.BroadcastFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConsoleCarouselStateTest {
    private val clock = BroadcastFrameClock()
    private val state = ConsoleCarouselState(0).apply { itemCount = 20 }
    private var now = 0L

    /** Runs [frames] frames at 120 Hz and returns how far each one moved. */
    private fun TestScope.run(frames: Int): List<Float> =
        List(frames) {
            val before = state.position
            now += 8_333_333L
            clock.sendFrame(now)
            runCurrent()
            state.position - before
        }

    @Test
    fun `steps in quick succession keep moving`() =
        runTest {
            val scope = CoroutineScope(backgroundScope.coroutineContext + clock)
            state.animateTo(scope, 1)
            runCurrent()
            val first = run(12)
            state.animateTo(scope, 2)
            runCurrent()
            val second = run(12)
            assertTrue("stopped: $second", second.take(5).min() > first.last() * 0.8f)
            run(120)
            assertEquals(2f, state.position, 0f)
        }

    @Test
    fun `a step after it came to rest starts from rest`() =
        runTest {
            val scope = CoroutineScope(backgroundScope.coroutineContext + clock)
            state.animateTo(scope, 1)
            runCurrent()
            run(120)
            state.animateTo(scope, 0)
            runCurrent()
            assertTrue(run(12).all { it <= 0f })
            run(120)
            assertEquals(0f, state.position, 0f)
        }

    @Test
    fun `a drag takes over and a step after it does not inherit the old speed`() =
        runTest {
            val scope = CoroutineScope(backgroundScope.coroutineContext + clock)
            state.animateTo(scope, 10)
            runCurrent()
            run(12)
            state.dragBy(0f)
            val held = state.position
            run(12)
            assertEquals(held, state.position, 0f)
            state.animateTo(scope, 0)
            runCurrent()
            assertTrue(run(12).all { it <= 0f })
        }

    @Test
    fun `turning back slows down before it reverses`() =
        runTest {
            val scope = CoroutineScope(backgroundScope.coroutineContext + clock)
            state.animateTo(scope, 5)
            runCurrent()
            run(12)
            state.animateTo(scope, 0)
            runCurrent()
            assertTrue(run(1).single() > 0f)
            run(200)
            assertEquals(0f, state.position, 0f)
        }

    @Test
    fun `it stops at the last game when the one it moves to is gone`() =
        runTest {
            val scope = CoroutineScope(backgroundScope.coroutineContext + clock)
            state.animateTo(scope, 10)
            runCurrent()
            run(4)
            state.itemCount = 4
            state.clampToCount()
            run(200)
            assertEquals(3f, state.position, 0f)
            assertEquals(3, state.targetIndex)
        }
}
