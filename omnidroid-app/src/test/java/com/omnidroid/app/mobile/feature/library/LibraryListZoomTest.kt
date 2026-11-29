package com.omnidroid.app.mobile.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryListZoomTest {
    @Test
    fun landscapeListZoomsBetweenOneAndTwoColumns() {
        assertEquals(1, libraryListLanes(listZoom = 0, portrait = false))
        assertEquals(2, libraryListLanes(listZoom = LibraryViewModel.MAX_LIST_ZOOM, portrait = false))
    }

    @Test
    fun portraitListStaysOneColumn() {
        assertEquals(1, libraryListLanes(listZoom = LibraryViewModel.MAX_LIST_ZOOM, portrait = true))
    }

    @Test
    fun onlyTheLandscapeListUsesTheListZoom() {
        assertTrue(usesListZoom(LibraryLayout.LIST, portrait = false))
        assertFalse(usesListZoom(LibraryLayout.LIST, portrait = true))
        assertFalse(usesListZoom(LibraryLayout.GRID, portrait = false))
        assertFalse(usesListZoom(LibraryLayout.CONSOLE, portrait = false))
    }
}
