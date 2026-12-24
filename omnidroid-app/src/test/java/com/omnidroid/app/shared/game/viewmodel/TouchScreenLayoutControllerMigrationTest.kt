package com.omnidroid.app.shared.game.viewmodel

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_DUAL_LANDSCAPE
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_DUAL_PORTRAIT
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_LAYOUT_KEY
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_SINGLE
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_SWAP_BOTTOM
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_SWAP_KEY
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_SWAP_TOP
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_LANDSCAPE
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_PORTRAIT
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_PORTRAIT_SWAPPED
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_LAYOUT_KEY
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_SINGLE_BOTTOM
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_SINGLE_TOP
import com.omnidroid.lib.core.CoreVariable
import com.omnidroid.lib.core.CoreVariablesManager
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.SystemID
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager.Orientation
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager.Orientation.LANDSCAPE
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager.Orientation.PORTRAIT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE)
class TouchScreenLayoutControllerMigrationTest {
    private lateinit var prefs: SharedPreferences

    @Before
    fun setUp() {
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("layout-test", Context.MODE_PRIVATE)
        prefs.edit(commit = true) { clear() }
    }

    private fun ds() = TouchScreenLayoutController(prefs, SystemID.NDS, CoreID.MELONDS_DS)

    private fun threeDs() = TouchScreenLayoutController(prefs, SystemID.NINTENDO_3DS, CoreID.AZAHAR)

    private fun key(
        name: String,
        system: SystemID,
    ) = CoreVariablesManager.computeSharedPreferenceKey(name, system.dbname)

    private fun setDsLayout(layout: String) =
        prefs.edit(commit = true) { putString(key(MELONDSDS_LAYOUT_KEY, SystemID.NDS), layout) }

    private fun dsLayout() = prefs.getString(key(MELONDSDS_LAYOUT_KEY, SystemID.NDS), null)

    @Test
    fun melonDsBottomOnlyMigratesToDualAtGameStart() {
        setDsLayout(MELONDSDS_SINGLE_BOTTOM)
        val variables = ds().onOrientationChanged(Orientation.LANDSCAPE)
        assertEquals(listOf(CoreVariable(MELONDSDS_LAYOUT_KEY, MELONDSDS_DUAL_LANDSCAPE)), variables)
        assertEquals(MELONDSDS_DUAL_LANDSCAPE, dsLayout())
    }

    @Test
    fun melonDsSwappedDualMigratesOnceThenCoreOptionChoicesStay() {
        setDsLayout(MELONDSDS_DUAL_PORTRAIT_SWAPPED)
        ds().onOrientationChanged(Orientation.PORTRAIT)
        assertEquals(MELONDSDS_DUAL_PORTRAIT, dsLayout())

        // Bottom only picked later in the core options survives the next game start and rotation.
        setDsLayout(MELONDSDS_SINGLE_BOTTOM)
        assertTrue(ds().onOrientationChanged(Orientation.LANDSCAPE).isEmpty())
        assertEquals(MELONDSDS_SINGLE_BOTTOM, dsLayout())
    }

    @Test
    fun melonDsButtonTogglesDualAndTopAcrossRotation() {
        val controller = ds()
        controller.onOrientationChanged(Orientation.PORTRAIT)
        assertEquals(listOf(CoreVariable(MELONDSDS_LAYOUT_KEY, MELONDSDS_SINGLE_TOP)), controller.cycle(PORTRAIT))
        assertTrue(controller.isSingleScreen())
        assertNull(controller.getTouchScreenRegion(Orientation.PORTRAIT))
        // Top only stays top only when rotating.
        assertTrue(controller.onOrientationChanged(Orientation.LANDSCAPE).isEmpty())
        assertEquals(listOf(CoreVariable(MELONDSDS_LAYOUT_KEY, MELONDSDS_DUAL_LANDSCAPE)), controller.cycle(LANDSCAPE))
        assertEquals(TouchScreenRegion.FULL, controller.getTouchScreenRegion(Orientation.LANDSCAPE))
        assertEquals(8f / 3f, controller.getAspectRatio(Orientation.LANDSCAPE))
        // Dual follows rotation.
        assertEquals(
            listOf(CoreVariable(MELONDSDS_LAYOUT_KEY, MELONDSDS_DUAL_PORTRAIT)),
            controller.onOrientationChanged(Orientation.PORTRAIT),
        )
    }

    @Test
    fun citraBottomOnlyMigratesToDualAtGameStart() {
        prefs.edit(commit = true) {
            putString(key(CITRA_LAYOUT_KEY, SystemID.NINTENDO_3DS), CITRA_SINGLE)
            putString(key(CITRA_SWAP_KEY, SystemID.NINTENDO_3DS), CITRA_SWAP_BOTTOM)
        }
        val controller = threeDs()
        val variables = controller.onOrientationChanged(Orientation.PORTRAIT)
        assertEquals(
            setOf(CoreVariable(CITRA_LAYOUT_KEY, CITRA_DUAL_PORTRAIT), CoreVariable(CITRA_SWAP_KEY, CITRA_SWAP_TOP)),
            variables.toSet(),
        )
        assertEquals(TouchScreenRegion.FULL, controller.getTouchScreenRegion(Orientation.PORTRAIT))
    }

    @Test
    fun citraSwappedDualMigratesAndFollowsOrientation() {
        prefs.edit(commit = true) {
            putString(key(CITRA_LAYOUT_KEY, SystemID.NINTENDO_3DS), CITRA_DUAL_PORTRAIT)
            putString(key(CITRA_SWAP_KEY, SystemID.NINTENDO_3DS), CITRA_SWAP_BOTTOM)
        }
        val variables = threeDs().onOrientationChanged(Orientation.LANDSCAPE)
        // One value per key: the orientation fix wins over the migrated layout.
        assertEquals(
            setOf(CoreVariable(CITRA_LAYOUT_KEY, CITRA_DUAL_LANDSCAPE), CoreVariable(CITRA_SWAP_KEY, CITRA_SWAP_TOP)),
            variables.toSet(),
        )
        assertEquals(2, variables.size)
    }

    @Test
    fun citraButtonCyclesBigScreensAndTop() {
        val controller = threeDs()
        controller.onOrientationChanged(Orientation.LANDSCAPE)
        // Big top to big bottom keeps the core's own layout.
        assertEquals(
            listOf(CoreVariable(CITRA_LAYOUT_KEY, CITRA_DUAL_LANDSCAPE), CoreVariable(CITRA_SWAP_KEY, CITRA_SWAP_TOP)),
            controller.cycle(Orientation.LANDSCAPE),
        )
        assertEquals(
            listOf(CoreVariable(CITRA_LAYOUT_KEY, CITRA_SINGLE), CoreVariable(CITRA_SWAP_KEY, CITRA_SWAP_TOP)),
            controller.cycle(Orientation.LANDSCAPE),
        )
        assertNull(controller.getTouchScreenRegion(Orientation.LANDSCAPE))
        assertEquals(
            listOf(CoreVariable(CITRA_LAYOUT_KEY, CITRA_DUAL_LANDSCAPE), CoreVariable(CITRA_SWAP_KEY, CITRA_SWAP_TOP)),
            controller.cycle(Orientation.LANDSCAPE),
        )
        assertEquals(TouchScreenRegion.FULL, controller.getTouchScreenRegion(Orientation.LANDSCAPE))
    }
}
