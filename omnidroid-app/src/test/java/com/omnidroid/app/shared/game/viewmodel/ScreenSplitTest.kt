package com.omnidroid.app.shared.game.viewmodel

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.omnidroid.lib.core.CoreVariablesManager
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.SystemID
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager.Orientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class ScreenSplitTest {
    private lateinit var prefs: SharedPreferences
    private val top = TouchScreenRegion(0f, 0f, 1f, 0.5f)
    private val bottom = TouchScreenRegion(0f, 0.5f, 1f, 1f)
    private val left = TouchScreenRegion(0f, 0f, 0.5f, 1f)
    private val right = TouchScreenRegion(0.5f, 0f, 1f, 1f)

    @Before
    fun setUp() {
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("split-test", Context.MODE_PRIVATE)
        prefs.edit(commit = true) { clear() }
    }

    private fun set(
        system: SystemID,
        name: String,
        value: String,
    ) = prefs.edit(commit = true) {
        putString(CoreVariablesManager.computeSharedPreferenceKey(name, system.dbname), value)
    }

    private fun dsSplit(layout: String): DualScreenSplit? {
        set(SystemID.NDS, TouchScreenLayoutController.MELONDSDS_LAYOUT_KEY, layout)
        return TouchScreenLayoutController(prefs, SystemID.NDS, CoreID.MELONDS_DS).getScreenSplit(Orientation.PORTRAIT)
    }

    @Test
    fun dsLayoutsSayWhichScreenTakesTouches() {
        assertEquals(DualScreenSplit(main = top, touch = bottom), dsSplit("top-bottom"))
        assertEquals(DualScreenSplit(main = bottom, touch = top), dsSplit("bottom-top"))
        assertEquals(DualScreenSplit(main = left, touch = right), dsSplit("left-right"))
        assertEquals(DualScreenSplit(main = right, touch = left), dsSplit("right-left"))
        listOf("top", "bottom", "hybrid-top").forEach { assertNull(it, dsSplit(it)) }
    }

    @Test
    fun dsSplitFollowsRotation() {
        val controller = TouchScreenLayoutController(prefs, SystemID.NDS, CoreID.MELONDS_DS)
        controller.onOrientationChanged(Orientation.PORTRAIT)
        assertTrue(checkNotNull(controller.getScreenSplit(Orientation.PORTRAIT)).stacked)
        controller.onOrientationChanged(Orientation.LANDSCAPE)
        assertFalse(checkNotNull(controller.getScreenSplit(Orientation.LANDSCAPE)).stacked)
    }

    @Test
    fun threeDsHasASplitOnlyWithTheTopScreenFirst() {
        for (core in listOf(CoreID.CITRA, CoreID.AZAHAR)) {
            prefs.edit(commit = true) { clear() }
            val controller = TouchScreenLayoutController(prefs, SystemID.NINTENDO_3DS, core)
            assertNull(controller.getScreenSplit(Orientation.PORTRAIT))
            controller.onOrientationChanged(Orientation.PORTRAIT)
            assertEquals(
                TouchScreenRegion(0.1f, 0.5f, 0.9f, 1f),
                checkNotNull(controller.getScreenSplit(Orientation.PORTRAIT)).touch,
            )
            set(SystemID.NINTENDO_3DS, TouchScreenLayoutController.CITRA_SWAP_KEY, "Bottom")
            assertNull(controller.getScreenSplit(Orientation.PORTRAIT))
            set(SystemID.NINTENDO_3DS, TouchScreenLayoutController.CITRA_SWAP_KEY, "Top")
            set(SystemID.NINTENDO_3DS, TouchScreenLayoutController.CITRA_LAYOUT_KEY, "Single Screen Only")
            assertNull(controller.getScreenSplit(Orientation.PORTRAIT))
        }
    }

    @Test
    fun landscapeCyclesTheBigScreenThenTopOnly() {
        val consoles =
            listOf(
                SystemID.NDS to CoreID.MELONDS_DS,
                SystemID.NINTENDO_3DS to CoreID.CITRA,
                SystemID.NINTENDO_3DS to CoreID.AZAHAR,
            )
        for ((system, core) in consoles) {
            prefs.edit(commit = true) { clear() }
            val controller = TouchScreenLayoutController(prefs, system, core)
            controller.onOrientationChanged(Orientation.LANDSCAPE)

            fun largeScreen() = controller.getScreenSplit(Orientation.LANDSCAPE)?.largeScreen
            assertEquals(LargeScreen.TOP, largeScreen())
            controller.cycle(Orientation.LANDSCAPE)
            assertEquals(LargeScreen.BOTTOM, largeScreen())
            controller.onOrientationChanged(Orientation.PORTRAIT)
            assertNull(checkNotNull(controller.getScreenSplit(Orientation.PORTRAIT)).largeScreen)
            controller.onOrientationChanged(Orientation.LANDSCAPE)
            assertEquals(LargeScreen.BOTTOM, largeScreen())
            controller.cycle(Orientation.LANDSCAPE)
            assertTrue(controller.isSingleScreen())
            assertNull(controller.getScreenSplit(Orientation.LANDSCAPE))
            controller.cycle(Orientation.LANDSCAPE)
            assertEquals(LargeScreen.TOP, largeScreen())
        }
    }

    @Test
    fun wiiUHasASplitOnlyInTheDualView() {
        val controller = TouchScreenLayoutController(prefs, SystemID.WII_U, CoreID.CEMU)
        assertNull(controller.getScreenSplit(Orientation.LANDSCAPE))
        set(SystemID.WII_U, TouchScreenLayoutController.CEMU_VIEW_KEY, "side_by_side")
        for (orientation in Orientation.entries) {
            val split = checkNotNull(controller.getScreenSplit(orientation))
            assertEquals(orientation == Orientation.LANDSCAPE, split.stacked)
            assertEquals(controller.getTouchScreenRegion(orientation), split.touch)
            assertNull(split.largeScreen)
        }
    }

    @Test
    fun coresWithOneScreenHaveNoSplit() {
        val controller = TouchScreenLayoutController(prefs, SystemID.GBA, CoreID.MGBA)
        assertNull(controller.getScreenSplit(Orientation.PORTRAIT))
    }
}
