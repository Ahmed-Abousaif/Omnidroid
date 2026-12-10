package com.omnidroid.lib.controller

import com.omnidroid.touchinput.radial.sensors.TiltConfiguration
import com.omnidroid.touchinput.radial.settings.TouchControllerID
import java.io.Serializable

data class ControllerConfig(
    val name: String,
    val displayName: Int,
    val touchControllerID: TouchControllerID,
    val allowTouchRotation: Boolean = false,
    val allowTouchOverlay: Boolean = true,
    val allowDpadDiagonalsToggle: Boolean = true,
    val mergeDPADAndLeftStickEvents: Boolean = false,
    val hasAnalogStick: Boolean = false,
    val libretroDescriptor: String? = null,
    val libretroId: Int? = null,
    val tiltConfigurations: List<TiltConfiguration> = emptyList(),
    /**
     * The real controller prints Nintendo labels on its face buttons (A on the right, B at the bottom).
     * Only these systems honour a gamepad's "match button labels" preference; elsewhere (PlayStation
     * symbols, Sega's A/B/C row) a label has nothing to match, so face buttons always map by position.
     */
    val nintendoFaceButtons: Boolean = false,
) : Serializable {
    val allowDpadAsAnalog: Boolean
        get() = !hasAnalogStick

    fun getTouchControllerConfig(): TouchControllerID.Config {
        return TouchControllerID.getConfig(touchControllerID)
    }
}
