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

    @Test
    fun gridAndLandscapeListZoomButNotTheConsoleView() {
        assertTrue(libraryCanZoom(LibraryLayout.GRID, portrait = true))
        assertTrue(libraryCanZoom(LibraryLayout.GRID, portrait = false))
        assertTrue(libraryCanZoom(LibraryLayout.LIST, portrait = false))
        assertFalse(libraryCanZoom(LibraryLayout.LIST, portrait = true))
        assertFalse(libraryCanZoom(LibraryLayout.CONSOLE, portrait = false))
    }

    @Test
    fun theControlsDriveTheListZoomOnlyInTheLandscapeList() {
        val state = LibraryViewModel.UiState(zoomDensity = 2, listZoom = 1, layout = LibraryLayout.LIST)
        assertEquals(1, state.activeZoom(portrait = false))
        assertEquals(LibraryViewModel.MAX_LIST_ZOOM, activeZoomMax(LibraryLayout.LIST, portrait = false))
        assertEquals(2, state.activeZoom(portrait = true))
        assertEquals(LibraryViewModel.MAX_ZOOM_DENSITY, activeZoomMax(LibraryLayout.LIST, portrait = true))
        assertEquals(2, state.copy(layout = LibraryLayout.GRID).activeZoom(portrait = false))
        assertEquals(LibraryViewModel.MAX_ZOOM_DENSITY, activeZoomMax(LibraryLayout.GRID, portrait = false))
    }
}
