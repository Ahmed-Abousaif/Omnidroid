package com.omnidroid.app.mobile.feature.library

import com.omnidroid.app.mobile.shared.compose.ui.GameCardInfoStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryInfoStyleTest {
    @Test
    fun namesShowOnlyAtTheLargestZoom() {
        assertEquals(GameCardInfoStyle.OVERLAY, libraryInfoStyle(zoomDensity = 0, portrait = true))
        assertEquals(GameCardInfoStyle.BELOW, libraryInfoStyle(zoomDensity = 0, portrait = false))
    }

    @Test
    fun middleAndSmallestZoomShowCoversOnly() {
        for (portrait in listOf(true, false)) {
            assertEquals(GameCardInfoStyle.MINIMAL, libraryInfoStyle(zoomDensity = 1, portrait = portrait))
            assertEquals(GameCardInfoStyle.MINIMAL, libraryInfoStyle(zoomDensity = 2, portrait = portrait))
        }
    }
}
