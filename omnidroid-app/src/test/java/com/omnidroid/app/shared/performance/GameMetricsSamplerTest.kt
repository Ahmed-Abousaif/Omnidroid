package com.omnidroid.app.shared.performance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameMetricsSamplerTest {
    private class FakeProfiling(
        var on: Boolean = false,
    ) : GameMetricsSampler.Profiling {
        val changes = mutableListOf<Boolean>()

        override fun isEnabled() = on

        override fun setEnabled(enabled: Boolean) {
            on = enabled
            changes += enabled
        }

        override fun stats(): DoubleArray? = doubleArrayOf(1.0, 2.0, 3.0, 16.7, 59.9, 0.0, 0.0, 0.0, 120.0, 0.0)
    }

    @Test fun firstLeaseTurnsProfilingOnAndLastTurnsItBackOff() {
        val profiling = FakeProfiling()
        val sampler = GameMetricsSampler(profiling)

        val overlay = sampler.acquire()
        val metricsScreen = sampler.acquire()
        assertTrue(profiling.on)
        assertEquals(2, sampler.activeLeases)

        overlay.close()
        assertTrue("the Metrics screen still needs profiling", profiling.on)

        metricsScreen.close()
        assertFalse(profiling.on)
        assertEquals(0, sampler.activeLeases)
        assertEquals(listOf(true, false), profiling.changes)
    }

    @Test fun restoresProfilingThatWasAlreadyOn() {
        val profiling = FakeProfiling(on = true)
        val sampler = GameMetricsSampler(profiling)
        sampler.acquire().close()
        assertTrue(profiling.on)
    }

    @Test fun closingALeaseTwiceReleasesItOnce() {
        val profiling = FakeProfiling()
        val sampler = GameMetricsSampler(profiling)
        val first = sampler.acquire()
        val second = sampler.acquire()
        first.close()
        first.close()
        assertEquals(1, sampler.activeLeases)
        assertTrue(profiling.on)
        second.close()
        assertFalse(profiling.on)
    }

    @Test fun reacquiringAfterReleaseRemembersTheStateAgain() {
        val profiling = FakeProfiling()
        val sampler = GameMetricsSampler(profiling)
        sampler.acquire().close()
        profiling.on = true
        sampler.acquire().close()
        assertTrue(profiling.on)
    }

    @Test fun readsFpsFromTheProfilingWindow() {
        assertEquals(59.9, GameMetricsSampler.fpsFrom(FakeProfiling().stats())!!, 0.0001)
        assertNull(GameMetricsSampler.fpsFrom(null))
        assertNull(GameMetricsSampler.fpsFrom(doubleArrayOf(1.0, 2.0)))
        assertNull(GameMetricsSampler.fpsFrom(DoubleArray(10)))
        assertNull(GameMetricsSampler.fpsFrom(DoubleArray(10) { if (it == 4) Double.NaN else 0.0 }))
    }
}
