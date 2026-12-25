package com.omnidroid.lib.library

import com.omnidroid.lib.R
import com.omnidroid.lib.controller.ControllerConfig
import com.omnidroid.touchinput.radial.sensors.TILT_CONFIGURATION_ANALOG_LEFT
import com.omnidroid.touchinput.radial.sensors.TILT_CONFIGURATION_ANALOG_RIGHT
import com.omnidroid.touchinput.radial.sensors.TILT_CONFIGURATION_CROSS
import com.omnidroid.touchinput.radial.sensors.TILT_CONFIGURATION_DISABLED
import com.omnidroid.touchinput.radial.sensors.TILT_CONFIGURATION_L1_R1
import com.omnidroid.touchinput.radial.sensors.TILT_CONFIGURATION_L2_R2
import com.omnidroid.touchinput.radial.sensors.TILT_CONFIGURATION_L_R
import com.omnidroid.touchinput.radial.settings.TouchControllerID

// TODO PADS... Make sure the ids are correct.
object ControllerConfigs {
    val ATARI_2600 =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.ATARI2600,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val NES =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.NES,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
            nintendoFaceButtons = true,
        )

    val SNES =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.SNES,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_L_R,
                ),
            nintendoFaceButtons = true,
        )

    val SMS =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.SMS,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val GENESIS_6 =
        ControllerConfig(
            "default_6",
            R.string.controller_genesis_6,
            TouchControllerID.GENESIS_6,
            mergeDPADAndLeftStickEvents = true,
            libretroDescriptor = "MD Joypad 6 Button",
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val GENESIS_3 =
        ControllerConfig(
            "default_3",
            R.string.controller_genesis_3,
            TouchControllerID.GENESIS_3,
            mergeDPADAndLeftStickEvents = true,
            libretroDescriptor = "MD Joypad 3 Button",
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val GG =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.GG,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val GB =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.GB,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
            nintendoFaceButtons = true,
        )

    val GBA =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.GBA,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_L_R,
                ),
            nintendoFaceButtons = true,
        )

    val N64 =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.N64,
            allowTouchRotation = true,
            hasAnalogStick = true,
            libretroId = 1,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_L_R,
                ),
        )

    val PSX_STANDARD =
        ControllerConfig(
            "standard",
            R.string.controller_standard,
            TouchControllerID.PSX,
            mergeDPADAndLeftStickEvents = true,
            libretroDescriptor = "standard",
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_L1_R1,
                    TILT_CONFIGURATION_L2_R2,
                ),
        )

    val PSX_DUALSHOCK =
        ControllerConfig(
            "dualshock",
            R.string.controller_dualshock,
            TouchControllerID.PSX_DUALSHOCK,
            allowTouchRotation = true,
            hasAnalogStick = true,
            libretroDescriptor = "dualshock",
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_ANALOG_RIGHT,
                    TILT_CONFIGURATION_L1_R1,
                    TILT_CONFIGURATION_L2_R2,
                ),
        )

    val PSP =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.PSP,
            allowTouchRotation = true,
            hasAnalogStick = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_L_R,
                ),
        )

    val FB_NEO_4 =
        ControllerConfig(
            "default_4",
            R.string.controller_arcade_4,
            TouchControllerID.ARCADE_4,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val FB_NEO_6 =
        ControllerConfig(
            "default_6",
            R.string.controller_arcade_6,
            TouchControllerID.ARCADE_6,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val MAME_2003_4 =
        ControllerConfig(
            "default_4",
            R.string.controller_arcade_4,
            TouchControllerID.ARCADE_4,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val MAME_2003_6 =
        ControllerConfig(
            "default_6",
            R.string.controller_arcade_6,
            TouchControllerID.ARCADE_6,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val MELONDS =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.MELONDS,
            mergeDPADAndLeftStickEvents = true,
            allowTouchOverlay = false,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_L_R,
                ),
            nintendoFaceButtons = true,
        )

    val LYNX =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.LYNX,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val ATARI7800 =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.ATARI7800,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val PCE =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.PCE,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_L_R,
                ),
        )

    val NGP =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.NGP,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val ATARI5200 =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.ATARI5200,
            libretroId = 257,
            mergeDPADAndLeftStickEvents = false,
            hasAnalogStick = true,
        )

    val ATARI800 =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.ATARI800,
            libretroId = 1,
            mergeDPADAndLeftStickEvents = true,
            hasAnalogStick = false,
        )

    val SATURN =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.SATURN,
            libretroId = 1,
            mergeDPADAndLeftStickEvents = true,
            hasAnalogStick = false,
        )

    val THREE_DO =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.THREE_DO,
            libretroId = 1,
            mergeDPADAndLeftStickEvents = true,
            hasAnalogStick = false,
        )

    val CDI =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.CDI,
            libretroId = 1,
            hasAnalogStick = true,
        )

    val COLECOVISION =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.COLECOVISION,
            libretroId = 1,
            mergeDPADAndLeftStickEvents = false,
            hasAnalogStick = true,
        )

    val C64 =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.C64,
            libretroId = 1,
            mergeDPADAndLeftStickEvents = true,
            hasAnalogStick = false,
        )

    val MSX =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.MSX,
            libretroId = 257,
            mergeDPADAndLeftStickEvents = true,
            hasAnalogStick = false,
        )

    val APPLE2 =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.APPLE2,
            libretroId = 1,
            mergeDPADAndLeftStickEvents = true,
            hasAnalogStick = false,
        )

    val JAGUAR =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.JAGUAR,
            libretroId = 1,
            mergeDPADAndLeftStickEvents = false,
            hasAnalogStick = true,
        )

    val DOS_AUTO =
        ControllerConfig(
            "auto",
            R.string.controller_dos_auto,
            TouchControllerID.DOS,
            allowTouchRotation = true,
            hasAnalogStick = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_ANALOG_RIGHT,
                    TILT_CONFIGURATION_L1_R1,
                    TILT_CONFIGURATION_L2_R2,
                ),
        )

    val WS_LANDSCAPE =
        ControllerConfig(
            "landscape",
            R.string.controller_landscape,
            TouchControllerID.WS_LANDSCAPE,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val WS_PORTRAIT =
        ControllerConfig(
            "portrait",
            R.string.controller_portrait,
            TouchControllerID.WS_PORTRAIT,
            mergeDPADAndLeftStickEvents = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                ),
        )

    val NINTENDO_3DS =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.NINTENDO_3DS,
            allowTouchOverlay = false,
            hasAnalogStick = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_L_R,
                ),
            nintendoFaceButtons = true,
        )

    val PS2_DUALSHOCK2 =
        ControllerConfig(
            "dualshock2",
            R.string.controller_dualshock2,
            TouchControllerID.PS2,
            allowTouchRotation = true,
            hasAnalogStick = true,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_ANALOG_RIGHT,
                    TILT_CONFIGURATION_L1_R1,
                    TILT_CONFIGURATION_L2_R2,
                ),
        )

    val PS3_DUALSHOCK3 =
        PS2_DUALSHOCK2.copy(
            name = "dualshock3",
            displayName = R.string.controller_dualshock3,
        )

    /** Two sticks, face buttons, L/R, Start and Select; the screen itself is the front touch panel. */
    val PSVITA =
        PS2_DUALSHOCK2.copy(
            name = "psvita",
            displayName = R.string.controller_psvita,
        )

    val GAMECUBE =
        ControllerConfig(
            "gamecube",
            R.string.controller_gamecube,
            TouchControllerID.GAMECUBE,
            allowTouchRotation = true,
            hasAnalogStick = true,
            libretroDescriptor = "GameCube Controller",
            libretroId = 1,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_ANALOG_RIGHT,
                    TILT_CONFIGURATION_L_R,
                ),
            nintendoFaceButtons = true,
        )

    val WII_CLASSIC =
        ControllerConfig(
            "wii_classic",
            R.string.controller_wii_classic,
            TouchControllerID.WII_CLASSIC,
            allowTouchRotation = true,
            hasAnalogStick = true,
            libretroDescriptor = "WiiMote + Classic Controller",
            libretroId = 1025,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_ANALOG_RIGHT,
                    TILT_CONFIGURATION_L1_R1,
                    TILT_CONFIGURATION_L2_R2,
                ),
            nintendoFaceButtons = true,
        )

    val WII_REMOTE =
        ControllerConfig(
            "wii_remote",
            R.string.controller_wii_remote,
            TouchControllerID.WII_REMOTE,
            allowTouchRotation = true,
            hasAnalogStick = true,
            libretroDescriptor = "WiiMote + Nunchuk",
            libretroId = 769,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_L_R,
                ),
        )

    val WII_SIDEWAYS =
        ControllerConfig(
            "wii_sideways",
            R.string.controller_wii_sideways,
            TouchControllerID.WII_SIDEWAYS,
            allowTouchRotation = true,
            hasAnalogStick = true,
            libretroDescriptor = "WiiMote (sideways)",
            libretroId = 513,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_ANALOG_RIGHT,
                ),
        )

    val DREAMCAST =
        ControllerConfig(
            "default",
            R.string.controller_default,
            TouchControllerID.DREAMCAST,
            allowTouchRotation = true,
            hasAnalogStick = true,
            libretroDescriptor = "Controller",
            libretroId = 1,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_L_R,
                ),
        )

    val WII_U_GAMEPAD =
        ControllerConfig(
            "wii_u_gamepad",
            R.string.controller_wii_u_gamepad,
            TouchControllerID.WII_U_GAMEPAD,
            allowTouchRotation = true,
            hasAnalogStick = true,
            libretroDescriptor = "Wii U GamePad",
            libretroId = 1,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_ANALOG_RIGHT,
                    TILT_CONFIGURATION_L1_R1,
                    TILT_CONFIGURATION_L2_R2,
                ),
            nintendoFaceButtons = true,
        )

    val SWITCH_PRO =
        ControllerConfig(
            "switch_pro",
            R.string.controller_switch_pro,
            TouchControllerID.SWITCH_PRO,
            allowTouchRotation = true,
            hasAnalogStick = true,
            libretroDescriptor = "Nintendo Switch Pro Controller",
            libretroId = 1,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_ANALOG_RIGHT,
                    TILT_CONFIGURATION_L1_R1,
                    TILT_CONFIGURATION_L2_R2,
                ),
            nintendoFaceButtons = true,
        )

    val WII_U_PRO =
        ControllerConfig(
            "wii_u_pro",
            R.string.controller_wii_u_pro,
            TouchControllerID.WII_U_PRO,
            allowTouchRotation = true,
            hasAnalogStick = true,
            libretroDescriptor = "Wii U Pro Controller",
            libretroId = 257,
            tiltConfigurations =
                listOf(
                    TILT_CONFIGURATION_DISABLED,
                    TILT_CONFIGURATION_CROSS,
                    TILT_CONFIGURATION_ANALOG_LEFT,
                    TILT_CONFIGURATION_ANALOG_RIGHT,
                    TILT_CONFIGURATION_L1_R1,
                    TILT_CONFIGURATION_L2_R2,
                ),
            nintendoFaceButtons = true,
        )
}
