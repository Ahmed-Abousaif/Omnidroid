package com.omnidroid.app.shared.game

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import com.omnidroid.app.shared.game.viewmodel.ConsoleScreenLayout
import com.omnidroid.app.shared.game.viewmodel.DualScreenSplit
import com.omnidroid.lib.library.CoreID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameScreenGapTest {
    private val portrait = Rect(0f, 0f, 1000f, 2000f)
    private val landscape = Rect(0f, 0f, 2000f, 1000f)
    private val dsStacked = split(CoreID.MELONDS_DS, isLandscape = false)
    private val dsSideBySide = split(CoreID.MELONDS_DS, isLandscape = true)

    private fun split(
        core: CoreID,
        isLandscape: Boolean,
    ): DualScreenSplit = checkNotNull(ConsoleScreenLayout.forDesktop(core, isLandscape)).split

    private fun assertRect(
        expected: Rect,
        actual: Rect,
    ) = assertArrayEquals(
        floatArrayOf(expected.left, expected.top, expected.right, expected.bottom),
        floatArrayOf(actual.left, actual.top, actual.right, actual.bottom),
        0.01f,
    )

    @Test
    fun withoutAGapThePictureStaysExactlyWhereItWas() {
        for (preset in GameScreenPreset.entries) {
            for (position in listOf(0, 370, 1000)) {
                val settings = GameScreenSettings(preset, 730, position, position, 10, 20, 30, 40)
                val today = settings.placeIn(portrait, 2f / 3f)
                assertEquals(today.image, settings.placeIn(portrait, 2f / 3f, dsStacked).image)
                assertEquals(today, settings.copy(gap = 300).placeIn(portrait, 2f / 3f))
            }
        }
    }

    @Test
    fun theLowerScreenMovesAwayAndThePairStaysCentered() {
        val placement = GameScreenSettings(gap = 100).placeIn(portrait, 2f / 3f, dsStacked)
        assertRect(Rect(0f, 150f, 1000f, 1850f), placement.image)
        assertRect(Rect(0f, 150f, 1000f, 900f), placement.parts[0].bounds)
        assertRect(Rect(0f, 1100f, 1000f, 1850f), placement.parts[1].bounds)
        assertEquals(listOf(false, true), placement.parts.map { it.isTouchScreen })
    }

    @Test
    fun thePairReachesBothEndsOfTheArea() {
        val settings = GameScreenSettings(gap = 100)
        assertRect(
            Rect(0f, 0f, 1000f, 1700f),
            settings.copy(vertical = 0).placeIn(portrait, 2f / 3f, dsStacked).image,
        )
        assertRect(
            Rect(0f, 300f, 1000f, 2000f),
            settings.copy(vertical = 1000).placeIn(portrait, 2f / 3f, dsStacked).image,
        )
    }

    @Test
    fun screensShrinkOnlyWhenTheGapDoesNotFit() {
        val fits = GameScreenSettings(gap = 250).placeIn(portrait, 2f / 3f, dsStacked)
        assertRect(portrait, fits.image)
        assertEquals(1000f, fits.parts[0].bounds.width, 0.01f)

        val largest = GameScreenSettings(gap = GameScreenSettings.MAX_GAP).placeIn(portrait, 2f / 3f, dsStacked)
        assertEquals(2000f, largest.image.height, 0.01f)
        for (part in largest.parts) assertEquals(4f / 3f, part.bounds.width / part.bounds.height, 0.001f)
        assertEquals(1000f, largest.parts[1].bounds.top - largest.parts[0].bounds.bottom, 0.01f)
    }

    @Test
    fun sideBySideScreensMoveApartHorizontally() {
        val placement = GameScreenSettings(gap = 100).placeIn(landscape, 8f / 3f, dsSideBySide)
        assertEquals(2000f, placement.image.width, 0.01f)
        assertEquals(200f, placement.parts[1].bounds.left - placement.parts[0].bounds.right, 0.01f)
        assertEquals(placement.parts[0].bounds.top, placement.parts[1].bounds.top, 0.01f)
        for (part in placement.parts) assertEquals(4f / 3f, part.bounds.width / part.bounds.height, 0.001f)
    }

    @Test
    fun fullScreenKeepsItsWidthAndGivesUpHeightForTheGap() {
        val settings = GameScreenSettings(preset = GameScreenPreset.FULL_SCREEN, gap = 100)
        val placement = settings.placeIn(portrait, 2f / 3f, dsStacked)
        assertRect(portrait, placement.image)
        assertRect(Rect(0f, 0f, 1000f, 900f), placement.parts[0].bounds)
        assertRect(Rect(0f, 1100f, 1000f, 2000f), placement.parts[1].bounds)
    }

    @Test
    fun everyLayoutKeepsBothScreensInsideTheAreaAndTheGapEmpty() {
        val cores = listOf(CoreID.MELONDS_DS, CoreID.CITRA, CoreID.AZAHAR, CoreID.CEMU)
        for (core in cores) {
            for (isLandscape in listOf(false, true)) {
                val area = if (isLandscape) landscape else portrait
                val layout = checkNotNull(ConsoleScreenLayout.forDesktop(core, isLandscape))
                for (split in listOf(layout.split, layout.split.swapped())) {
                    for (gap in listOf(1, 120, GameScreenSettings.MAX_GAP)) {
                        val name = "$core $isLandscape $gap"
                        val placement = GameScreenSettings(gap = gap).placeIn(area, layout.frameAspect, split)
                        val (main, touch) = placement.parts.map { it.bounds }
                        val expected = (if (split.stacked) area.height else area.width) * gap / 1000f
                        val actual =
                            if (split.stacked) {
                                maxOf(touch.top - main.bottom, main.top - touch.bottom)
                            } else {
                                maxOf(touch.left - main.right, main.left - touch.right)
                            }
                        assertEquals(name, expected, actual, 0.01f)
                        val allowed = placement.area.inflate(0.01f)
                        for (corner in listOf(main.topLeft, main.bottomRight, touch.topLeft, touch.bottomRight)) {
                            assertTrue(name, corner.x in allowed.left..allowed.right)
                            assertTrue(name, corner.y in allowed.top..allowed.bottom)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun touchScreenIsTheThreeDsBottomScreenWithoutItsBorders() {
        val stacked = split(CoreID.AZAHAR, isLandscape = false)
        val placement = GameScreenSettings(gap = 100).placeIn(portrait, 5f / 6f, stacked)
        val touch = placement.parts.single { it.isTouchScreen }.bounds
        assertRect(Rect(100f, 1100f, 900f, 1700f), touch)
        assertFalse(touch.contains(placement.image.center))
    }

    @Test
    fun rendererGetsSourceAndPlaceOfEachScreen() {
        val placement = GameScreenSettings(gap = 100).placeIn(portrait, 2f / 3f, dsStacked)
        val parts = placement.parts.map { it.copy(bounds = it.bounds.relativeTo(portrait)) }
        val viewport = GameViewport(placement.image.relativeTo(portrait), true, IntSize(2, 2), parts)
        assertArrayEquals(
            floatArrayOf(0f, 0f, 1f, 0.5f, 0f, 0.075f, 1f, 0.375f, 0f, 0.5f, 1f, 0.5f, 0f, 0.55f, 1f, 0.375f),
            viewport.screenPartValues(),
            0.0001f,
        )
        assertEquals(0, viewport.copy(parts = emptyList()).screenPartValues().size)
    }

    @Test
    fun draggingMovesThePictureAsFarAsTheFinger() {
        val settings = GameScreenSettings(gap = 100)
        val before = settings.placeIn(portrait, 2f / 3f, dsStacked)
        val moved = settings.movedBy(80f, 60f, before)
        // The picture is as wide as the area, so only the vertical part of the drag counts.
        assertEquals(settings.copy(vertical = 700), moved)
        assertEquals(before.image.top + 60f, moved.placeIn(portrait, 2f / 3f, dsStacked).image.top, 0.5f)
        assertEquals(1000, settings.movedBy(0f, 5000f, before).vertical)
        assertEquals(0, settings.movedBy(0f, -5000f, before).vertical)
    }

    @Test
    fun oldSettingsLoadWithoutAGapAndAreWrittenTheSameWay() {
        val withMargins = "4:3|900|100|200|10|20|30|40|false"
        val old = checkNotNull(GameScreenSettings.decode(withMargins))
        assertEquals(0, old.gap)
        assertEquals(withMargins, old.encode())
        assertEquals(0, checkNotNull(GameScreenSettings.decode("default|1000|500|500|0|0|0|0")).gap)

        val withGap = old.copy(gap = 125)
        assertEquals(withGap, GameScreenSettings.decode(withGap.encode()))
        assertEquals(GameScreenSettings.MAX_GAP, checkNotNull(GameScreenSettings.decode("$withMargins|9000")).gap)
        assertEquals(0, checkNotNull(GameScreenSettings.decode("$withMargins|-5")).gap)
    }
}
