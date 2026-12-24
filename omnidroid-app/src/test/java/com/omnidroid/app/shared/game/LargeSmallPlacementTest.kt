package com.omnidroid.app.shared.game

import androidx.compose.ui.geometry.Rect
import com.omnidroid.app.shared.game.viewmodel.ConsoleScreenLayout
import com.omnidroid.app.shared.game.viewmodel.DualScreenSplit
import com.omnidroid.app.shared.game.viewmodel.LargeScreen
import com.omnidroid.lib.library.CoreID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LargeSmallPlacementTest {
    private val phone = Rect(0f, 0f, 2400f, 1080f)

    private fun split(
        core: CoreID,
        large: LargeScreen?,
    ): DualScreenSplit {
        val layout = checkNotNull(ConsoleScreenLayout.forDesktop(core, isLandscape = true))
        return layout.split.copy(largeScreen = large)
    }

    private fun assertRect(
        expected: Rect,
        actual: Rect,
    ) = assertArrayEquals(
        floatArrayOf(expected.left, expected.top, expected.right, expected.bottom),
        floatArrayOf(actual.left, actual.top, actual.right, actual.bottom),
        0.1f,
    )

    @Test
    fun theBigScreenFillsTheHeightAndTheSmallOneIsAtItsTopRight() {
        val placement =
            GameScreenSettings(smallScreen = 500).placeIn(phone, 8f / 3f, split(CoreID.MELONDS_DS, LargeScreen.TOP))
        assertTrue(placement.bigAndSmall)
        assertRect(Rect(120f, 0f, 2280f, 1080f), placement.image)
        assertRect(Rect(120f, 0f, 1560f, 1080f), placement.parts[0].bounds)
        assertRect(Rect(1560f, 0f, 2280f, 540f), placement.parts[1].bounds)
        assertRect(Rect(0f, 0f, 0.5f, 1f), placement.parts[0].source)
        assertEquals(listOf(false, true), placement.parts.map { it.isTouchScreen })
    }

    @Test
    fun theTouchScreenCanBeTheBigOne() {
        val placement = GameScreenSettings().placeIn(phone, 8f / 3f, split(CoreID.MELONDS_DS, LargeScreen.BOTTOM))
        assertRect(Rect(0.5f, 0f, 1f, 1f), placement.parts[0].source)
        assertEquals(listOf(true, false), placement.parts.map { it.isTouchScreen })
    }

    @Test
    fun screensDoNotShowTheEdgeOfTheOtherOne() {
        for (large in LargeScreen.entries) {
            val parts = GameScreenSettings().placeIn(phone, 3f, split(CoreID.AZAHAR, large)).parts
            val (touch, main) = parts.sortedByDescending { it.isTouchScreen }.map { it.source }
            assertEquals(0f, main.left, 0f)
            assertEquals(1f, touch.right, 0f)
            assertEquals(5f / 9f - 0.5f / 512f, main.right, 0.00001f)
            assertEquals(5f / 9f + 0.5f / 512f, touch.left, 0.00001f)
        }
    }

    @Test
    fun threeDsScreensKeepTheirOwnShapes() {
        for (large in LargeScreen.entries) {
            for (preset in GameScreenPreset.entries) {
                val placement = GameScreenSettings(preset, gap = 100).placeIn(phone, 3f, split(CoreID.AZAHAR, large))
                for (part in placement.parts) {
                    val shape = if (part.isTouchScreen) 4f / 3f else 5f / 3f
                    assertEquals(shape, part.bounds.width / part.bounds.height, 0.001f)
                }
            }
        }
    }

    @Test
    fun aGapThatDoesNotFitShrinksBothScreens() {
        val split = split(CoreID.MELONDS_DS, LargeScreen.TOP)
        val without = GameScreenSettings().placeIn(phone, 8f / 3f, split)
        val placement = GameScreenSettings(gap = 500).placeIn(phone, 8f / 3f, split)
        val (big, small) = placement.parts.map { it.bounds }
        assertEquals(1200f, small.left - big.right, 0.1f)
        assertRect(Rect(0f, placement.image.top, 2400f, placement.image.bottom), placement.image)
        assertEquals(small.right, placement.image.right, 0.1f)
        assertTrue(big.height < without.image.height)
        assertEquals(0.333f, small.height / big.height, 0.001f)
    }

    @Test
    fun fullSizeSmallScreenIsPlainSideBySide() {
        val split = split(CoreID.AZAHAR, LargeScreen.TOP)
        val placement = GameScreenSettings(smallScreen = 1000).placeIn(phone, 3f, split)
        val sideBySide = GameScreenSettings().placeIn(phone, 3f, split.copy(largeScreen = null))
        assertFalse(sideBySide.bigAndSmall)
        assertRect(sideBySide.image, placement.image)
        placement.parts.zip(sideBySide.parts).forEach { (a, b) -> assertRect(b.bounds, a.bounds) }
    }

    @Test
    fun settingsAreStoredOnlyWhenChangedAndOldOnesStillLoad() {
        for (settings in listOf(
            GameScreenSettings(),
            GameScreenSettings(gap = 40),
            GameScreenSettings(smallScreen = 450),
            GameScreenSettings(gap = 40, smallScreen = 450),
        )) {
            assertEquals(settings, GameScreenSettings.decode(settings.encode()))
        }
        assertEquals("default|1000|500|500|0|0|0|0|false", GameScreenSettings().encode())
        for (newerFields in listOf("", "|false", "|false|40")) {
            val old = checkNotNull(GameScreenSettings.decode("default|900|500|500|0|0|0|0$newerFields"))
            assertEquals(GameScreenSettings.DEFAULT_SMALL_SCREEN, old.smallScreen)
        }
        val tooBig = checkNotNull(GameScreenSettings.decode("default|900|500|500|0|0|0|0|false|0|5000"))
        assertEquals(GameScreenSettings.MAX_SMALL_SCREEN, tooBig.smallScreen)
    }
}
