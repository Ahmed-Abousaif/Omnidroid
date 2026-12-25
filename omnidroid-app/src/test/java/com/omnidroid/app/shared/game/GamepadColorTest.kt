package com.omnidroid.app.shared.game

import androidx.compose.ui.graphics.Color
import com.omnidroid.app.mobile.shared.compose.ui.AccentPreset
import com.omnidroid.touchinput.radial.ConsoleButtonColors
import com.omnidroid.touchinput.radial.DpadLook
import com.omnidroid.touchinput.radial.OmnidroidPadTheme
import com.omnidroid.touchinput.radial.settings.TouchControllerID
import com.omnidroid.touchinput.radial.ui.PadButtonShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamepadColorTest {
    @Test
    fun `saved keys keep their names and order`() {
        assertEquals(listOf("default", "accent", "black", "outline", "solid", "classic"), GamepadColor.keys)
        assertEquals(listOf("round", "rounded_square", "squircle"), GamepadColor.shapeKeys)
        assertEquals(listOf("dial", "arrows"), GamepadColor.dpadKeys)
    }

    @Test
    fun `each new style builds its own theme`() {
        fun theme(key: String) = GamepadColor.padTheme(key, Color.Red, controller = TouchControllerID.SNES)
        assertEquals(OmnidroidPadTheme.outline(), theme(GamepadColor.OUTLINE))
        assertEquals(OmnidroidPadTheme.solid(), theme(GamepadColor.SOLID))
        assertEquals(
            OmnidroidPadTheme.classic(ConsoleButtonColors.forController(TouchControllerID.SNES)),
            theme(GamepadColor.CLASSIC),
        )
    }

    @Test
    fun `shape and D-pad look apply to every style`() {
        GamepadColor.keys.forEach { key ->
            val theme =
                GamepadColor.padTheme(
                    key,
                    Color.Red,
                    shapeKey = GamepadColor.SHAPE_SQUIRCLE,
                    dpadKey = GamepadColor.DPAD_ARROWS,
                )
            assertEquals(PadButtonShape.SQUIRCLE, theme.buttonShape)
            assertEquals(DpadLook.ARROWS, theme.dpadLook)
        }
    }

    @Test
    fun `unset and unknown values keep the default look`() {
        assertEquals(OmnidroidPadTheme.gray(), GamepadColor.padTheme(null, Color.Red))
        assertEquals(OmnidroidPadTheme.gray(), GamepadColor.padTheme("neon", Color.Red, null, "star", "wheel"))
    }

    @Test
    fun `default and unknown values keep the gray pad`() {
        assertNull(GamepadColor.tint(null, null))
        assertNull(GamepadColor.tint(GamepadColor.DEFAULT, "blue"))
        assertNull(GamepadColor.tint(GamepadColor.BLACK, "blue"))
        assertNull(GamepadColor.tint("orange", "blue"))
    }

    @Test
    fun `accent follows the app accent, green when unset`() {
        assertEquals(AccentPreset.BLUE.dark, GamepadColor.tint(GamepadColor.ACCENT, "blue"))
        assertEquals(AccentPreset.GREEN.dark, GamepadColor.tint(GamepadColor.ACCENT, null))
    }

    @Test
    fun `padTheme builds the correct pad theme for each option`() {
        val accentColor = AccentPreset.BLUE.dark
        val onAccentColor = Color.White

        val grayTheme = GamepadColor.padTheme(GamepadColor.DEFAULT, accentColor, onAccentColor)
        assertEquals(OmnidroidPadTheme.gray(), grayTheme)
        assertNull(grayTheme.tint)
        assertFalse(grayTheme.isBlack)

        val accentTheme = GamepadColor.padTheme(GamepadColor.ACCENT, accentColor, onAccentColor)
        assertEquals(OmnidroidPadTheme.accent(accentColor, onAccentColor), accentTheme)
        assertEquals(accentColor, accentTheme.tint)
        assertFalse(accentTheme.isBlack)

        val blackTheme = GamepadColor.padTheme(GamepadColor.BLACK, accentColor, onAccentColor)
        assertEquals(OmnidroidPadTheme.black(), blackTheme)
        assertTrue(blackTheme.isBlack)
    }
}
