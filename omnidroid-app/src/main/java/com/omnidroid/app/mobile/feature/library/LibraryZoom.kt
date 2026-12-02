package com.omnidroid.app.mobile.feature.library

/*
 * The grid and the landscape list zoom separately; these pick which zoom the pinch, the slider and
 * L2/R2 drive for the current layout.
 */

/** True where the list has its own zoom: in landscape, between one and two columns. */
internal fun usesListZoom(
    layout: LibraryLayout,
    portrait: Boolean,
): Boolean = layout == LibraryLayout.LIST && !portrait

/** Whether the layout zooms at all: the grid always, the list only in landscape, the console view never. */
internal fun libraryCanZoom(
    layout: LibraryLayout,
    portrait: Boolean,
): Boolean = layout == LibraryLayout.GRID || usesListZoom(layout, portrait)

/** The zoom step the controls show and change for the current layout. */
internal fun LibraryViewModel.UiState.activeZoom(portrait: Boolean): Int =
    if (usesListZoom(layout, portrait)) listZoom else zoomDensity

/** The largest zoom step for the current layout. */
internal fun activeZoomMax(
    layout: LibraryLayout,
    portrait: Boolean,
): Int = if (usesListZoom(layout, portrait)) LibraryViewModel.MAX_LIST_ZOOM else LibraryViewModel.MAX_ZOOM_DENSITY

/** Columns of the list: two when zoomed out in landscape, otherwise one. */
internal fun libraryListLanes(
    listZoom: Int,
    portrait: Boolean,
): Int = if (!portrait && listZoom >= 1) 2 else 1
