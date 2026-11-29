package com.omnidroid.app.mobile.shared.compose.ui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class ChromeEdgeGapTest {
    private val screens = listOf(780.dp to 360.dp, 360.dp to 780.dp, 1280.dp to 800.dp, 600.dp to 600.dp)
    private val scales = listOf(0.85f, 1.0f, 1.2f)

    @Test
    fun topBarButtonsSitAsFarFromTheTopAsConsoleButtonsFromTheBottom() {
        forEachSpec { spec ->
            val topGap = spec.topBarTopInset + (spec.topBarRowHeight - spec.topBarButtonSize) / 2
            assertEquals(spec.toString(), spec.chromeEdgeGap.value, topGap.value, 0.01f)
        }
    }

    @Test
    fun theLibraryKeepsItsHeight() {
        forEachSpec { spec ->
            // Space above the library plus the console bar below it, before and after the inset.
            val before = spec.topBarRowHeight + spec.consoleBarHeight
            val after = spec.topBarTopInset + spec.topBarRowHeight + (spec.consoleBarHeight - spec.topBarTopInset)
            assertEquals(spec.toString(), before.value, after.value, 0.01f)
            // The console bar still fits its buttons between its paddings.
            val topPadding = spec.chromeEdgeGap - spec.topBarTopInset
            val content = spec.consoleBarHeight - spec.topBarTopInset - topPadding - spec.chromeEdgeGap
            assertEquals(spec.toString(), spec.sidebarButtonSize.value, content.value, 0.01f)
        }
    }

    private fun forEachSpec(check: (AdaptiveLayoutSpec) -> Unit) {
        for ((width, height) in screens) {
            for (scale in scales) check(calculateAdaptiveLayoutSpec(width, height, scale))
        }
    }
}
