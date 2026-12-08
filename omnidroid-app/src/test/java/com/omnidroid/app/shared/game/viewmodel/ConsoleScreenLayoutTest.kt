package com.omnidroid.app.shared.game.viewmodel

import androidx.compose.ui.geometry.Rect
import com.omnidroid.lib.library.CoreID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConsoleScreenLayoutTest {
    @Test
    fun supportedCoresUseTheirNativeBottomScreenAspectRatio() {
        val layouts =
            mapOf(
                CoreID.MELONDS_DS to 4f / 3f,
                CoreID.CITRA to 4f / 3f,
                CoreID.AZAHAR to 4f / 3f,
                CoreID.CEMU to 16f / 9f,
            )

        layouts.forEach { (core, aspect) ->
            val layout = checkNotNull(ConsoleScreenLayout.forCore(core))
            val region = layout.touchRegion
            val croppedAspect = layout.frameAspect * (region.right - region.left) / (region.bottom - region.top)
            assertEquals(core.name, aspect, croppedAspect, 0.0001f)
            assertEquals(core.name, aspect, layout.screenAspect, 0.0001f)
        }
        assertNull(ConsoleScreenLayout.forCore(CoreID.MGBA))
    }

    @Test
    fun bottomScreenUsesTheAppliedViewportIncludingItsOffset() {
        val frame = Rect(100f, 50f, 500f, 530f)
        val layout = checkNotNull(ConsoleScreenLayout.forCore(CoreID.CITRA))
        assertEquals(Rect(140f, 290f, 460f, 530f), layout.bottomScreenIn(frame))
    }

    @Test
    fun desktopUsesTheNormalCombinedLayoutsForTheGameWindowOrientation() {
        fun options(
            core: CoreID,
            landscape: Boolean,
        ) = checkNotNull(ConsoleScreenLayout.forDesktop(core, landscape)).options.associate { it.key to it.value }

        assertEquals("left-right", options(CoreID.MELONDS_DS, true)["melonds_screen_layout1"])
        assertEquals("top-bottom", options(CoreID.MELONDS_DS, false)["melonds_screen_layout1"])
        for (core in listOf(CoreID.CITRA, CoreID.AZAHAR)) {
            assertEquals("Side by Side", options(core, true)["citra_layout_option"])
            assertEquals("Default Top-Bottom Screen", options(core, false)["citra_layout_option"])
        }
        assertEquals("side_by_side", options(CoreID.CEMU, true)["cemu_screen_view"])
        assertEquals("stacked", options(CoreID.CEMU, true)["cemu_dual_screen_layout"])
        assertEquals("side_by_side", options(CoreID.CEMU, false)["cemu_dual_screen_layout"])
        assertNull(ConsoleScreenLayout.forDesktop(CoreID.MGBA, true))
    }
}
