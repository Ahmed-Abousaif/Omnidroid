package com.omnidroid.app.shared.game

import androidx.compose.ui.graphics.Color
import com.omnidroid.app.mobile.shared.compose.ui.AccentPreset
import com.omnidroid.touchinput.radial.ConsoleButtonColors
import com.omnidroid.touchinput.radial.DpadLook
import com.omnidroid.touchinput.radial.OmnidroidPadTheme
import com.omnidroid.touchinput.radial.settings.TouchControllerID
import com.omnidroid.touchinput.radial.ui.PadButtonShape

/**
 * The on-screen gamepad style setting (Settings > Controls > On-screen), saved under its old colour key:
 * - [DEFAULT]: the see-through gray pad.
 * - [ACCENT]: the app's accent colour (Display > Accent color).
 * - [BLACK]: high-contrast outlined black pad.
 * - [OUTLINE]: a border over a light shade.
 * - [SOLID]: nearly opaque, for bright games.
 * - [CLASSIC]: the console's own button colours.
 *
 * The button shape and the D-pad look are separate settings.
 * Pure so it can be unit tested.
 */
object GamepadColor {
    const val DEFAULT = "default"
    const val ACCENT = "accent"
    const val BLACK = "black"
    const val OUTLINE = "outline"
    const val SOLID = "solid"
    const val CLASSIC = "classic"

    const val SHAPE_ROUND = "round"
    const val SHAPE_ROUNDED_SQUARE = "rounded_square"
    const val SHAPE_SQUIRCLE = "squircle"

    const val DPAD_DIAL = "dial"
    const val DPAD_ARROWS = "arrows"

    /** The options in settings order. */
    val keys: List<String> = listOf(DEFAULT, ACCENT, BLACK, OUTLINE, SOLID, CLASSIC)
    val shapeKeys: List<String> = listOf(SHAPE_ROUND, SHAPE_ROUNDED_SQUARE, SHAPE_SQUIRCLE)
    val dpadKeys: List<String> = listOf(DPAD_DIAL, DPAD_ARROWS)

    /** Builds the appropriate pad theme for the saved keys. Unknown values keep the default look. */
    fun padTheme(
        key: String?,
        accent: Color,
        onAccent: Color? = null,
        shapeKey: String? = null,
        dpadKey: String? = null,
        controller: TouchControllerID? = null,
    ): OmnidroidPadTheme =
        when (key) {
            ACCENT -> OmnidroidPadTheme.accent(accent, onAccent)
            BLACK -> OmnidroidPadTheme.black()
            OUTLINE -> OmnidroidPadTheme.outline()
            SOLID -> OmnidroidPadTheme.solid()
            CLASSIC -> OmnidroidPadTheme.classic(ConsoleButtonColors.forController(controller))
            else -> OmnidroidPadTheme.gray()
        }.copy(
            buttonShape = shape(shapeKey),
            dpadLook = if (dpadKey == DPAD_ARROWS) DpadLook.ARROWS else DpadLook.DIAL,
        )

    fun shape(key: String?): PadButtonShape =
        when (key) {
            SHAPE_ROUNDED_SQUARE -> PadButtonShape.ROUNDED_SQUARE
            SHAPE_SQUIRCLE -> PadButtonShape.SQUIRCLE
            else -> PadButtonShape.ROUND
        }

    /** The pad tint for a saved value, or null for the gray or black pad. The game is always dark. */
    fun tint(
        key: String?,
        accentKey: String?,
    ): Color? = if (key == ACCENT) AccentPreset.fromKey(accentKey).dark else null
}
