package com.omnidroid.app.mobile.feature.game

import com.omnidroid.R
import org.junit.Assert.assertEquals
import org.junit.Test

class PerformanceCounterTest {
    @Test fun eachCounterHasItsOwnPreference() {
        assertEquals(
            mapOf(
                PerformanceCounter.FPS to R.string.pref_key_show_fps,
                PerformanceCounter.CPU_TEMP to R.string.pref_key_show_cpu_temp,
            ),
            PerformanceCounter.entries.associateWith { it.preferenceKeyRes },
        )
    }

    @Test fun countersHaveDistinctTitles() {
        assertEquals(
            PerformanceCounter.entries.size,
            PerformanceCounter.entries
                .map { it.titleRes }
                .toSet()
                .size,
        )
    }
}
