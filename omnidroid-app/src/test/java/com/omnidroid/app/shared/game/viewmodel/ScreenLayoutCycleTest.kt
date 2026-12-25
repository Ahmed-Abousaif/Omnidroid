package com.omnidroid.app.shared.game.viewmodel

import com.omnidroid.app.shared.game.viewmodel.ScreenLayoutCycle.LandscapeState
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_DUAL_LANDSCAPE
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_DUAL_PORTRAIT
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_SINGLE
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_SWAP_BOTTOM
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_SWAP_TOP
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_LANDSCAPE
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_LANDSCAPE_SWAPPED
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_PORTRAIT
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_PORTRAIT_SWAPPED
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_SINGLE_BOTTOM
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_SINGLE_TOP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenLayoutCycleTest {
    private fun melonCycle(start: String?, isLandscape: Boolean, steps: Int = 4): List<String> {
        var layout = start
        return List(steps) {
            ScreenLayoutCycle.nextMelonDsDs(layout, isLandscape).also { layout = it }
        }
    }

    private fun citraCycle(
        start: Pair<String?, String?>,
        isLandscape: Boolean,
        steps: Int = 4,
    ): List<Pair<String, String>> {
        var state = start
        return List(steps) {
            ScreenLayoutCycle.nextCitra(state.first, state.second, isLandscape).also { state = it }
        }
    }

    @Test
    fun melonDsTogglesDualAndTopInLandscape() {
        assertEquals(
            listOf(MELONDSDS_SINGLE_TOP, MELONDSDS_DUAL_LANDSCAPE, MELONDSDS_SINGLE_TOP, MELONDSDS_DUAL_LANDSCAPE),
            melonCycle(MELONDSDS_DUAL_LANDSCAPE, isLandscape = true),
        )
    }

    @Test
    fun melonDsTogglesDualAndTopInPortrait() {
        assertEquals(
            listOf(MELONDSDS_SINGLE_TOP, MELONDSDS_DUAL_PORTRAIT, MELONDSDS_SINGLE_TOP, MELONDSDS_DUAL_PORTRAIT),
            melonCycle(MELONDSDS_DUAL_PORTRAIT, isLandscape = false),
        )
    }

    @Test
    fun melonDsTopOnlyReturnsToDualForCurrentOrientation() {
        val top = MELONDSDS_SINGLE_TOP
        assertEquals(MELONDSDS_DUAL_LANDSCAPE, ScreenLayoutCycle.nextMelonDsDs(top, isLandscape = true))
        assertEquals(MELONDSDS_DUAL_PORTRAIT, ScreenLayoutCycle.nextMelonDsDs(top, isLandscape = false))
    }

    @Test
    fun melonDsAnyOtherLayoutGoesToTopOnly() {
        listOf(
            null,
            "hybrid-top",
            MELONDSDS_SINGLE_BOTTOM,
            MELONDSDS_DUAL_PORTRAIT_SWAPPED,
            MELONDSDS_DUAL_LANDSCAPE_SWAPPED,
        ).forEach { layout ->
            assertEquals(MELONDSDS_SINGLE_TOP, ScreenLayoutCycle.nextMelonDsDs(layout, isLandscape = true))
            assertEquals(MELONDSDS_SINGLE_TOP, ScreenLayoutCycle.nextMelonDsDs(layout, isLandscape = false))
        }
    }

    @Test
    fun citraTogglesDualAndTopInLandscape() {
        assertEquals(
            listOf(
                CITRA_SINGLE to CITRA_SWAP_TOP,
                CITRA_DUAL_LANDSCAPE to CITRA_SWAP_TOP,
                CITRA_SINGLE to CITRA_SWAP_TOP,
                CITRA_DUAL_LANDSCAPE to CITRA_SWAP_TOP,
            ),
            citraCycle(CITRA_DUAL_LANDSCAPE to CITRA_SWAP_TOP, isLandscape = true),
        )
    }

    @Test
    fun citraTogglesDualAndTopInPortraitFromUnsetPrefs() {
        assertEquals(
            listOf(
                CITRA_SINGLE to CITRA_SWAP_TOP,
                CITRA_DUAL_PORTRAIT to CITRA_SWAP_TOP,
                CITRA_SINGLE to CITRA_SWAP_TOP,
                CITRA_DUAL_PORTRAIT to CITRA_SWAP_TOP,
            ),
            citraCycle(null to null, isLandscape = false),
        )
    }

    @Test
    fun citraLegacyStatesLeaveViaTheTwoStateCycle() {
        // Bottom only -> unswapped dual; swapped dual -> top only.
        assertEquals(
            CITRA_DUAL_LANDSCAPE to CITRA_SWAP_TOP,
            ScreenLayoutCycle.nextCitra(CITRA_SINGLE, CITRA_SWAP_BOTTOM, isLandscape = true),
        )
        assertEquals(
            CITRA_SINGLE to CITRA_SWAP_TOP,
            ScreenLayoutCycle.nextCitra(CITRA_DUAL_PORTRAIT, CITRA_SWAP_BOTTOM, isLandscape = false),
        )
    }

    @Test
    fun melonDsMigratesLegacyLayoutsToUnswappedDual() {
        val legacyLayouts =
            listOf(MELONDSDS_SINGLE_BOTTOM, MELONDSDS_DUAL_PORTRAIT_SWAPPED, MELONDSDS_DUAL_LANDSCAPE_SWAPPED)
        legacyLayouts.forEach { legacy ->
            assertEquals(MELONDSDS_DUAL_LANDSCAPE, ScreenLayoutCycle.migrateMelonDsDs(legacy, isLandscape = true))
            assertEquals(MELONDSDS_DUAL_PORTRAIT, ScreenLayoutCycle.migrateMelonDsDs(legacy, isLandscape = false))
        }
    }

    @Test
    fun melonDsKeepsLayoutsTheSwitcherStillProduces() {
        listOf(null, MELONDSDS_SINGLE_TOP, MELONDSDS_DUAL_PORTRAIT, MELONDSDS_DUAL_LANDSCAPE, "hybrid-top").forEach {
            assertNull(ScreenLayoutCycle.migrateMelonDsDs(it, isLandscape = true))
        }
    }

    @Test
    fun citraMigratesBottomOnlyAndSwappedDual() {
        assertEquals(
            CITRA_DUAL_LANDSCAPE to CITRA_SWAP_TOP,
            ScreenLayoutCycle.migrateCitra(CITRA_SINGLE, CITRA_SWAP_BOTTOM, isLandscape = true),
        )
        assertEquals(
            CITRA_DUAL_PORTRAIT to CITRA_SWAP_TOP,
            ScreenLayoutCycle.migrateCitra(CITRA_SINGLE, CITRA_SWAP_BOTTOM, isLandscape = false),
        )
        assertEquals(
            CITRA_DUAL_PORTRAIT to CITRA_SWAP_TOP,
            ScreenLayoutCycle.migrateCitra(CITRA_DUAL_PORTRAIT, CITRA_SWAP_BOTTOM, isLandscape = false),
        )
    }

    @Test
    fun citraKeepsStatesTheSwitcherStillProduces() {
        assertNull(ScreenLayoutCycle.migrateCitra(CITRA_SINGLE, CITRA_SWAP_TOP, isLandscape = true))
        assertNull(ScreenLayoutCycle.migrateCitra(CITRA_DUAL_LANDSCAPE, CITRA_SWAP_TOP, isLandscape = true))
        assertNull(ScreenLayoutCycle.migrateCitra(null, null, isLandscape = false))
    }

    @Test
    fun landscapeCyclesBigTopBigBottomTopOnly() {
        assertEquals(LandscapeState.BIG_BOTTOM, ScreenLayoutCycle.nextLandscape(LandscapeState.BIG_TOP))
        assertEquals(LandscapeState.TOP_ONLY, ScreenLayoutCycle.nextLandscape(LandscapeState.BIG_BOTTOM))
        assertEquals(LandscapeState.BIG_TOP, ScreenLayoutCycle.nextLandscape(LandscapeState.TOP_ONLY))
        assertEquals(LandscapeState.TOP_ONLY, ScreenLayoutCycle.nextLandscape(LandscapeState.OTHER))
    }

    @Test
    fun landscapeStateComesFromTheLayoutAndTheBigScreen() {
        for ((large, state) in listOf(
            LargeScreen.TOP to LandscapeState.BIG_TOP,
            LargeScreen.BOTTOM to LandscapeState.BIG_BOTTOM,
        )) {
            for (layout in listOf(null, MELONDSDS_DUAL_LANDSCAPE, "right-left")) {
                assertEquals(state, ScreenLayoutCycle.melonDsDsLandscapeState(layout, large))
            }
            val topOnly = ScreenLayoutCycle.melonDsDsLandscapeState(MELONDSDS_SINGLE_TOP, large)
            assertEquals(LandscapeState.TOP_ONLY, topOnly)
            assertEquals(LandscapeState.OTHER, ScreenLayoutCycle.melonDsDsLandscapeState("bottom", large))
            assertEquals(state, ScreenLayoutCycle.citraLandscapeState(CITRA_DUAL_LANDSCAPE, CITRA_SWAP_TOP, large))
            assertEquals(LandscapeState.TOP_ONLY, ScreenLayoutCycle.citraLandscapeState(CITRA_SINGLE, null, large))
            val bottomOnly = ScreenLayoutCycle.citraLandscapeState(CITRA_SINGLE, CITRA_SWAP_BOTTOM, large)
            assertEquals(LandscapeState.OTHER, bottomOnly)
        }
    }
}
