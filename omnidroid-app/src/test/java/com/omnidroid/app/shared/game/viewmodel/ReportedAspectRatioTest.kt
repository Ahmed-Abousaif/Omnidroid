package com.omnidroid.app.shared.game.viewmodel

import androidx.compose.ui.geometry.Rect
import com.omnidroid.app.shared.game.GameScreenPreset
import com.omnidroid.app.shared.game.GameScreenSettings
import com.omnidroid.app.shared.game.placeIn
import com.omnidroid.lib.library.SystemID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReportedAspectRatioTest {
    private val fixed = 4f / 3f

    @Test
    fun arcadeAndNeoGeoPocketFollowTheCore() {
        listOf(SystemID.FBNEO, SystemID.MAME2003PLUS, SystemID.NGP, SystemID.NGC).forEach {
            assertEquals(it.name, 3f / 4f, ReportedAspectRatio.choose(it, fixed, 3f / 4f), 0f)
        }
    }

    @Test
    fun theFixedRatioIsKeptUntilTheCoreReportsAUsableOne() {
        listOf(null, 0f, -1f, Float.NaN, Float.POSITIVE_INFINITY).forEach {
            assertEquals(fixed, ReportedAspectRatio.choose(SystemID.FBNEO, fixed, it), 0f)
        }
    }

    @Test
    fun otherSystemsKeepTheirFixedRatio() {
        val others = SystemID.entries.filterNot(ReportedAspectRatio::isUsedBy)
        assertEquals(SystemID.entries.size - 4, others.size)
        listOf(SystemID.NDS, SystemID.NINTENDO_3DS, SystemID.WII_U).forEach {
            assertEquals(it.name, fixed, ReportedAspectRatio.choose(it, fixed, 3f / 4f), 0f)
        }
    }

    @Test
    fun roundingIsIgnoredAndRealChangesAreFollowed() {
        assertEquals(3f / 4f, ReportedAspectRatio.update(null, 3f / 4f))
        assertEquals(0.75f, ReportedAspectRatio.update(0.75f, 0.75001f))
        assertEquals(fixed, ReportedAspectRatio.update(0.75f, fixed))
        assertEquals(0.75f, ReportedAspectRatio.update(0.75f, Float.NaN))
        assertNull(ReportedAspectRatio.update(null, 0f))
    }

    @Test
    fun anEmptyPictureHasNoRatio() {
        assertNull(ReportedAspectRatio.ofPicture(Rect.Zero, 1080, 2400))
        assertNull(ReportedAspectRatio.ofPicture(Rect(0f, 0f, 1f, 1f), 0, 0))
    }

    @Test
    fun aVerticalGameFillsThePortraitArea() {
        // The renderer fitted a 3:4 game into the 4:3 box of a 1080 x 2400 screen.
        val drawn = fit(3f / 4f, boxWidth = 1080f, boxHeight = 810f, screenWidth = 1080, screenHeight = 2400)
        val aspect = checkNotNull(ReportedAspectRatio.ofPicture(drawn, 1080, 2400))
        assertEquals(3f / 4f, aspect, 0.0001f)

        val area = Rect(0f, 0f, 1080f, 1440f)
        val image = GameScreenSettings().placeIn(area, aspect).image
        assertEquals(1080f, image.width, 0.5f)
        assertEquals(1440f, image.height, 0.5f)
    }

    @Test
    fun theSameRatioIsMeasuredInLandscape() {
        val drawn = fit(20f / 19f, boxWidth = 1440f, boxHeight = 1080f, screenWidth = 2400, screenHeight = 1080)
        assertEquals(20f / 19f, checkNotNull(ReportedAspectRatio.ofPicture(drawn, 2400, 1080)), 0.0001f)
    }

    @Test
    fun presetsIgnoreTheReportedRatio() {
        val area = Rect(0f, 0f, 1080f, 1440f)
        GameScreenPreset.entries.filter { it != GameScreenPreset.DEFAULT }.forEach { preset ->
            val settings = GameScreenSettings(preset)
            assertEquals(settings.placeIn(area, fixed), settings.placeIn(area, 3f / 4f))
        }
    }

    /** What the renderer returns for a picture centred in a box at the top left of the screen. */
    private fun fit(
        aspect: Float,
        boxWidth: Float,
        boxHeight: Float,
        screenWidth: Int,
        screenHeight: Int,
    ): Rect {
        val width = minOf(boxWidth, boxHeight * aspect)
        val height = minOf(boxHeight, boxWidth / aspect)
        val left = (boxWidth - width) / 2
        val top = (boxHeight - height) / 2
        return Rect(
            left / screenWidth,
            top / screenHeight,
            (left + width) / screenWidth,
            (top + height) / screenHeight,
        )
    }
}
