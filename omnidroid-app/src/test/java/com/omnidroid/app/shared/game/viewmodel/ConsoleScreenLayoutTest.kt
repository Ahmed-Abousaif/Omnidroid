package com.omnidroid.app.shared.game.viewmodel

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
    fun mainScreenIsTheNonTouchScreenAtItsNativeAspectRatio() {
        val layouts =
            mapOf(
                CoreID.MELONDS_DS to 4f / 3f,
                CoreID.CITRA to 5f / 3f,
                CoreID.AZAHAR to 5f / 3f,
                CoreID.CEMU to 16f / 9f,
            )

        layouts.forEach { (core, aspect) ->
            val layout = checkNotNull(ConsoleScreenLayout.forCore(core))
            assertEquals(core.name, aspect, layout.mainScreenAspect, 0.0001f)
            assertEquals(core.name, 0f, layout.mainRegion.top, 0f)
            assertEquals(core.name, layout.mainRegion.bottom, layout.touchRegion.top, 0.0001f)
        }
    }

    @Test
    fun desktopUsesTheNormalCombinedLayoutsForTheGameWindowOrientation() {
        fun options(
            core: CoreID,
            landscape: Boolean,
        ) = checkNotNull(ConsoleScreenLayout.forDesktop(core, landscape)).options.associate { it.key to it.value }

        assertEquals("left-right", options(CoreID.MELONDS_DS, true)["melonds_screen_layout1"])
        assertEquals("top-bottom", options(CoreID.MELONDS_DS, false)["melonds_screen_layout1"])
        assertEquals("Side by Side", options(CoreID.CITRA, true)["citra_layout_option"])
        assertEquals("Default Top-Bottom Screen", options(CoreID.CITRA, false)["citra_layout_option"])
        assertEquals("side_by_side", options(CoreID.AZAHAR, true)["citra_layout_option"])
        assertEquals("default", options(CoreID.AZAHAR, false)["citra_layout_option"])
        assertEquals("side_by_side", options(CoreID.CEMU, true)["cemu_screen_view"])
        assertEquals("stacked", options(CoreID.CEMU, true)["cemu_dual_screen_layout"])
        assertEquals("side_by_side", options(CoreID.CEMU, false)["cemu_dual_screen_layout"])
        assertNull(ConsoleScreenLayout.forDesktop(CoreID.MGBA, true))
    }
}
