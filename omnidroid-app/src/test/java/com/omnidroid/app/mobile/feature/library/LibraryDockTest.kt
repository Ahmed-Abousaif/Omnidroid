package com.omnidroid.app.mobile.feature.library

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryDockTest {
    @Test
    fun `the rail scrolls only as far as it takes to show the chosen console`() {
        assertEquals("in view already", 40, scrollToShow(now = 40, top = 60, bottom = 160, view = 300))
        assertEquals("below the edge", 200, scrollToShow(now = 40, top = 400, bottom = 500, view = 300))
        assertEquals("above it", 0, scrollToShow(now = 200, top = 0, bottom = 100, view = 300))
    }

    @Test
    fun `positions far down the rail add up from rounded sizes`() {
        // At this density 4.dp is 10.5 px, which the layout rounds to 11, and 14.dp is 36.75 px.
        val (top, bottom) = Density(2.625f).railSpan(index = 40, button = 48.dp, spacing = 4.dp, fade = 14.dp)
        assertEquals(40 * (126 + 11), top)
        assertEquals(top + 126 + 2 * 37, bottom)
    }
}
