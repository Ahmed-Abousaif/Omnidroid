package com.omnidroid.touchinput.radial

import androidx.compose.ui.graphics.Color
import com.omnidroid.touchinput.R
import com.omnidroid.touchinput.radial.settings.TouchControllerID

/** One button's opaque colours. The theme decides how see-through they are. */
data class PadButtonColors(
    val fill: Color,
    val icon: Color,
)

/**
 * The colours of a console's own buttons, found by what is printed on the button, so layouts don't
 * need to know about them. Buttons that aren't listed keep the pad's normal colours.
 */
data class ConsoleButtonColors(
    private val byLabel: Map<String, PadButtonColors> = emptyMap(),
    private val byIcon: Map<Int, PadButtonColors> = emptyMap(),
    private val unlabelled: PadButtonColors? = null,
) {
    fun find(
        label: String?,
        icon: Int?,
    ): PadButtonColors? =
        when {
            label != null -> byLabel[label]
            icon != null -> byIcon[icon]
            else -> unlabelled
        }

    companion object {
        private val Red = PadButtonColors(Color(0xFFD32F2F), Color.White)
        private val Yellow = PadButtonColors(Color(0xFFF9C623), Color.Black)
        private val Green = PadButtonColors(Color(0xFF2E9E4F), Color.White)
        private val Blue = PadButtonColors(Color(0xFF2F6FD6), Color.White)
        private val Magenta = PadButtonColors(Color(0xFF9B2360), Color.White)
        private val Purple = PadButtonColors(Color(0xFF5B4BA8), Color.White)

        /** PlayStation buttons are dark with a coloured symbol. */
        private fun symbol(color: Long) = PadButtonColors(Color(0xFF24262B), Color(color))

        private val playStation =
            ConsoleButtonColors(
                byIcon =
                    mapOf(
                        R.drawable.psx_circle to symbol(0xFFFF6B6B),
                        R.drawable.psx_cross to symbol(0xFF8FB4FF),
                        R.drawable.psx_square to symbol(0xFFF59AD0),
                        R.drawable.psx_triangle to symbol(0xFF4FE0B0),
                    ),
            )

        private val fourColors =
            ConsoleButtonColors(byLabel = mapOf("A" to Red, "B" to Yellow, "X" to Blue, "Y" to Green))

        private val none = ConsoleButtonColors()

        /** Consoles whose real buttons are all black, white or gray have no colours here. */
        fun forController(id: TouchControllerID?): ConsoleButtonColors =
            when (id) {
                TouchControllerID.SNES, TouchControllerID.NINTENDO_3DS -> fourColors
                TouchControllerID.DREAMCAST ->
                    ConsoleButtonColors(byLabel = mapOf("A" to Red, "B" to Blue, "X" to Yellow, "Y" to Green))
                TouchControllerID.NES -> ConsoleButtonColors(byLabel = mapOf("A" to Red, "B" to Red))
                TouchControllerID.GB -> ConsoleButtonColors(byLabel = mapOf("A" to Magenta, "B" to Magenta))
                TouchControllerID.PSX,
                TouchControllerID.PSX_DUALSHOCK,
                TouchControllerID.PS2,
                TouchControllerID.PSP,
                -> playStation
                TouchControllerID.N64 ->
                    ConsoleButtonColors(
                        byLabel = mapOf("A" to Blue, "B" to Green),
                        byIcon =
                            mapOf(
                                R.drawable.button_start to Red,
                                R.drawable.direction_alt_foreground_left to Yellow,
                                R.drawable.direction_alt_foreground_right to Yellow,
                                R.drawable.direction_alt_foreground_up to Yellow,
                                R.drawable.direction_alt_foreground_down to Yellow,
                            ),
                    )
                TouchControllerID.GAMECUBE ->
                    ConsoleButtonColors(byLabel = mapOf("A" to Green, "B" to Red, "Z" to Purple))
                TouchControllerID.ATARI2600 -> ConsoleButtonColors(unlabelled = Red)
                TouchControllerID.ATARI7800 -> ConsoleButtonColors(byLabel = mapOf("1" to Red, "2" to Red))
                TouchControllerID.COLECOVISION ->
                    ConsoleButtonColors(byLabel = mapOf("Red" to Red, "Yellow" to Yellow))
                else -> none
            }
    }
}
