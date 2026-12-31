package com.omnidroid.app.shared.game.viewmodel

import android.view.KeyEvent.KEYCODE_BUTTON_A
import android.view.KeyEvent.KEYCODE_BUTTON_B
import android.view.KeyEvent.KEYCODE_BUTTON_L2
import android.view.KeyEvent.KEYCODE_BUTTON_START
import android.view.KeyEvent.KEYCODE_BUTTON_X
import android.view.KeyEvent.KEYCODE_BUTTON_Y
import android.view.KeyEvent.KEYCODE_UNKNOWN
import com.omnidroid.lib.library.ControllerConfigs
import org.junit.Assert.assertEquals
import org.junit.Test

class GamepadKeyMapTest {
    /** The default gamepad bindings: Android positions to RetroPad positions. */
    private val positional =
        mapOf(
            KEYCODE_BUTTON_A to KEYCODE_BUTTON_B,
            KEYCODE_BUTTON_B to KEYCODE_BUTTON_A,
            KEYCODE_BUTTON_X to KEYCODE_BUTTON_Y,
            KEYCODE_BUTTON_Y to KEYCODE_BUTTON_X,
        )

    @Test
    fun byPositionTheBottomButtonIsRetroPadB() {
        val map = GamepadKeyMap.build(positional, matchButtonLabels = false)
        assertEquals(KEYCODE_BUTTON_B, map.map(KEYCODE_BUTTON_A))
        assertEquals(KEYCODE_BUTTON_A, map.map(KEYCODE_BUTTON_B))
        assertEquals(KEYCODE_BUTTON_Y, map.map(KEYCODE_BUTTON_X))
        assertEquals(KEYCODE_BUTTON_X, map.map(KEYCODE_BUTTON_Y))
    }

    @Test
    fun byLabelTheButtonPrintedAPressesA() {
        val map = GamepadKeyMap.build(positional, matchButtonLabels = true)
        assertEquals(KEYCODE_BUTTON_A, map.map(KEYCODE_BUTTON_A))
        assertEquals(KEYCODE_BUTTON_B, map.map(KEYCODE_BUTTON_B))
        assertEquals(KEYCODE_BUTTON_X, map.map(KEYCODE_BUTTON_X))
        assertEquals(KEYCODE_BUTTON_Y, map.map(KEYCODE_BUTTON_Y))
    }

    @Test
    fun gameCubeFollowsTheLabelsOnlyWhenTheOptionIsOn() {
        // Dolphin binds GameCube A, B, X and Y to the RetroPad buttons of the same name.
        val byLabel = gameCubeKeyMap(matchButtonLabels = true)
        assertEquals(KEYCODE_BUTTON_A, byLabel.map(KEYCODE_BUTTON_A))
        assertEquals(KEYCODE_BUTTON_B, byLabel.map(KEYCODE_BUTTON_B))
        assertEquals(KEYCODE_BUTTON_X, byLabel.map(KEYCODE_BUTTON_X))
        assertEquals(KEYCODE_BUTTON_Y, byLabel.map(KEYCODE_BUTTON_Y))
        val byPosition = gameCubeKeyMap(matchButtonLabels = false)
        assertEquals(KEYCODE_BUTTON_B, byPosition.map(KEYCODE_BUTTON_A))
        assertEquals(KEYCODE_BUTTON_A, byPosition.map(KEYCODE_BUTTON_B))
    }

    /** A GameCube port's key map, gated the way GameViewModelInput.rebuildRoutes gates it. */
    private fun gameCubeKeyMap(matchButtonLabels: Boolean) =
        GamepadKeyMap.build(
            positional,
            matchButtonLabels = matchButtonLabels && ControllerConfigs.GAMECUBE.nintendoFaceButtons,
        )

    @Test
    fun labelSwapOnlyTouchesFaceButtonsAndKeepsCustomBindings() {
        val custom = positional + (KEYCODE_BUTTON_START to KEYCODE_BUTTON_A) + (KEYCODE_BUTTON_L2 to KEYCODE_UNKNOWN)
        val map = GamepadKeyMap.build(custom, matchButtonLabels = true)
        // A custom binding to a face button follows the same swap as the defaults.
        assertEquals(KEYCODE_BUTTON_B, map.map(KEYCODE_BUTTON_START))
        assertEquals(KEYCODE_UNKNOWN, map.map(KEYCODE_BUTTON_L2))
    }

    @Test
    fun unboundAndOutOfRangeKeysPassThrough() {
        val map = GamepadKeyMap.build(emptyMap(), matchButtonLabels = false)
        assertEquals(KEYCODE_BUTTON_START, map.map(KEYCODE_BUTTON_START))
        assertEquals(10_000, map.map(10_000))
        assertEquals(-1, map.map(-1))
    }
}
