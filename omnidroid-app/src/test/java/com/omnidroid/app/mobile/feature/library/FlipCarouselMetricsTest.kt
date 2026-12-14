package com.omnidroid.app.mobile.feature.library

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlipCarouselMetricsTest {
    @Test
    fun `portrait uses the full cover width and reserves space for game actions`() {
        val metrics = FlipCarouselMetrics(maxWidth = 400.dp, maxHeight = 720.dp, portrait = true)

        assertEquals(272f, metrics.cardWidth.value, 0.01f)
        assertEquals(40.dp, metrics.actionHeight)
    }

    @Test
    fun `short portrait keeps the cover and game actions within the viewport`() {
        val metrics = FlipCarouselMetrics(maxWidth = 320.dp, maxHeight = 365.dp, portrait = true)

        assertTrue(metrics.cardHeight + metrics.actionGap + metrics.actionHeight <= 365.dp)
    }

    @Test
    fun `landscape keeps the spread width without reserving space below it`() {
        val metrics = FlipCarouselMetrics(maxWidth = 1000.dp, maxHeight = 400.dp, portrait = false)

        assertEquals(230f, metrics.cardWidth.value, 0.01f)
        assertEquals(0.dp, metrics.actionHeight)
    }
}
