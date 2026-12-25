package com.omnidroid.app.shared.game.view

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.omnidroid.app.shared.game.GameScreenPreset
import com.omnidroid.app.shared.game.GameScreenSettings
import com.omnidroid.app.shared.game.GameViewport
import com.omnidroid.app.shared.game.placeIn
import com.omnidroid.app.shared.game.relativeTo
import org.junit.Assert.assertEquals
import org.junit.Test

class GameScreenCaptureTest {
    private val portrait = IntSize(1080, 2400)
    private val host = Rect(0f, 0f, 1080f, 2400f)

    private fun crop(
        settings: GameScreenSettings,
        aspect: Float,
    ) = pictureCrop(settings.placeIn(host, aspect).image.relativeTo(host), portrait)

    @Test
    fun cropFollowsThePictureWhereverItIs() {
        assertEquals(IntRect(0, 0, 1080, 720), crop(GameScreenSettings(vertical = 0), 3f / 2f))
        assertEquals(IntRect(0, 840, 1080, 1560), crop(GameScreenSettings(), 3f / 2f))
        assertEquals(IntRect(0, 1680, 1080, 2400), crop(GameScreenSettings(vertical = 1000), 3f / 2f))
        assertEquals(
            IntRect(0, 0, 1080, 2400),
            crop(GameScreenSettings(preset = GameScreenPreset.FULL_SCREEN), 3f / 2f),
        )
    }

    @Test
    fun unknownBoundsKeepTheWholeSurface() {
        assertEquals(IntRect(0, 0, 1080, 2400), pictureCrop(null, portrait))
        assertEquals(IntRect(0, 0, 1080, 2400), pictureCrop(Rect.Zero, portrait))
    }

    @Test
    fun boundsOutsideTheSurfaceAreLimitedToIt() {
        assertEquals(IntRect(0, 0, 1080, 2400), pictureCrop(Rect(-0.5f, -0.1f, 1.5f, 1.2f), portrait))
    }

    @Test
    fun smallCapturesGiveThePictureTheRequestedSize() {
        // The picture is 1080x720 of a 1080x2400 surface.
        val bounds = Rect(0f, 0f, 1f, 0.3f)
        assertEquals(600, captureResolution(bounds, portrait, 270))
        assertEquals(270, captureResolution(null, portrait, 270))
        assertEquals(2400, captureResolution(bounds, portrait, null))
        assertEquals(2400, captureResolution(Rect(0.4f, 0.4f, 0.5f, 0.41f), portrait, 960))
    }

    @Test
    fun boundsTheEngineCannotGiveYetFallBackToTheViewport() {
        val viewport = GameViewport(Rect(0f, 0f, 1f, 0.5f), false, IntSize(2, 2))
        assertEquals(viewport.bounds, Rect(0f, 0f, 0f, 0f).visibleIn(viewport))
        assertEquals(viewport.bounds, Rect(Float.NaN, 0f, 1f, 1f).visibleIn(viewport))
        assertEquals(Rect(0.1f, 0f, 0.9f, 0.5f), Rect(0.1f, 0f, 0.9f, 0.6f).visibleIn(viewport))
    }
}
