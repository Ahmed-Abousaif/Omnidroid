package com.omnidroid.app.mobile.feature.library

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryDockTest {
    @Test
    fun `the rail scrolls only as far as it takes to show the chosen console`() {
        assertEquals("in view already", 40, scrollToShow(now = 40, top = 60, bottom = 160, view = 300))
        assertEquals("below the edge", 200, scrollToShow(now = 40, top = 400, bottom = 500, view = 300))
        assertEquals("above it", 0, scrollToShow(now = 200, top = 0, bottom = 100, view = 300))
    }
}
