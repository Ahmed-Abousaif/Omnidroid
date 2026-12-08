package com.omnidroid.app.shared.game

import android.app.Application
import android.content.Context
import com.omnidroid.lib.library.SystemID
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager.Orientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE)
class GameScreenPreferencesTest {
    @Test
    fun profilesAreIndependentAcrossConsolesAndOrientationsAndResetPersists() {
        val store = RuntimeEnvironment.getApplication().getSharedPreferences("screen-test", Context.MODE_PRIVATE)
        val ds = GameScreenPreferences(store, SystemID.NDS)
        val landscape = GameScreenSettings(preset = GameScreenPreset.FOUR_THREE)
        val portrait = GameScreenSettings(vertical = 0, bottom = 125)
        assertNull(ds.read(Orientation.PORTRAIT))
        ds.save(Orientation.PORTRAIT, portrait)
        ds.save(Orientation.LANDSCAPE, landscape)

        val reopened = GameScreenPreferences(store, SystemID.NDS)
        assertEquals(portrait, reopened.read(Orientation.PORTRAIT))
        assertEquals(landscape, reopened.read(Orientation.LANDSCAPE))
        assertNull(GameScreenPreferences(store, SystemID.NINTENDO_3DS).read(Orientation.PORTRAIT))

        reopened.save(Orientation.PORTRAIT, GameScreenSettings())
        assertEquals(GameScreenSettings(), ds.read(Orientation.PORTRAIT))
        assertEquals(landscape, ds.read(Orientation.LANDSCAPE))
    }
}
