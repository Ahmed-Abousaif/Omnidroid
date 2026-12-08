package com.omnidroid.app.shared.game

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameScreenSettingsTest {
    private val area = Rect(0f, 0f, 1200f, 800f)

    @Test
    fun presetsFitTheRequestedAspectOrFillTheAvailableArea() {
        val default = GameScreenSettings()
        assertEquals(Rect(300f, 0f, 900f, 800f), default.placeIn(area, 0.75f).image)
        assertEquals(area, default.copy(preset = GameScreenPreset.FULL_SCREEN).placeIn(area, 0.75f).image)
        for (preset in listOf(GameScreenPreset.FOUR_THREE, GameScreenPreset.SIXTEEN_NINE)) {
            val bounds = default.copy(preset = preset).placeIn(area, 0.75f).image
            assertEquals(checkNotNull(preset.aspect), bounds.width / bounds.height, 0.001f)
            assertEquals(area.intersect(bounds), bounds)
        }
    }

    @Test
    fun bottomMarginCreatesClearanceEvenWithTheImageAtTheTop() {
        val settings = GameScreenSettings(vertical = 0, bottom = 150)
        val placement = settings.placeIn(area, 0.75f)
        assertEquals(Rect(0f, 0f, 1200f, 680f), placement.area)
        assertEquals(Rect(345f, 0f, 855f, 680f), placement.image)
        val disabled = settings.copy(marginsEnabled = false)
        val reopened = checkNotNull(GameScreenSettings.decode(disabled.encode()))
        assertEquals(disabled, reopened)
        assertEquals(area, reopened.placeIn(area, 0.75f).area)
        assertEquals(placement, reopened.copy(marginsEnabled = true).placeIn(area, 0.75f))
    }

    @Test
    fun resizeAndPositionOperateInsideAsymmetricMargins() {
        val placement =
            GameScreenSettings(
                preset = GameScreenPreset.FULL_SCREEN,
                size = 500,
                horizontal = 1000,
                vertical = 0,
                left = 100,
                bottom = 250,
            ).placeIn(area, 1f)
        assertEquals(Rect(120f, 0f, 1200f, 600f), placement.area)
        assertEquals(Rect(660f, 0f, 1200f, 300f), placement.image)
    }

    @Test
    fun touchRegionTracksTheStretchedAndOffsetImage() {
        val settings =
            GameScreenSettings(
                preset = GameScreenPreset.FULL_SCREEN,
                size = 500,
                horizontal = 1000,
                vertical = 0,
            )
        val image = settings.placeIn(area, 2f / 3f).image
        val displayed = image.relativeTo(area).inside(area)
        val lowerScreen = Rect(0f, 0.5f, 1f, 1f).inside(displayed)
        assertEquals(Rect(600f, 200f, 1200f, 400f), lowerScreen)
    }

    @Test
    fun settingsRoundTripAndStoredLimitsKeepTheImageVisible() {
        val settings = GameScreenSettings(GameScreenPreset.SIXTEEN_NINE, 772, 113, 998, 10, 20, 30, 40)
        assertEquals(settings, GameScreenSettings.decode(settings.encode()))
        assertEquals(
            GameScreenSettings(size = 250, horizontal = 0, vertical = 1000, left = 500, top = 250, bottom = 250),
            GameScreenSettings.decode("default|1|-5|1001|800|250|200|350"),
        )
        assertNull(GameScreenSettings.decode("new-mode|1000|500|500|0|0|0|0"))
        assertNull(GameScreenSettings.decode("default|invalid"))
    }

    @Test
    fun legacyPositionIsInheritedAndResetCentersIt() {
        val inherited = GameScreenSettings.fromLegacy(0.12f)
        assertEquals(120, inherited.vertical)
        assertEquals(GameScreenSettings(), GameScreenSettings.fromLegacy(Float.NaN))
        assertEquals(GameScreenSettings(), GameScreenSettings.decode(GameScreenSettings().encode()))
    }
}
