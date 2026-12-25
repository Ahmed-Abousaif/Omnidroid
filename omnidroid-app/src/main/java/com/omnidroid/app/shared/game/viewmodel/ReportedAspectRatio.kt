package com.omnidroid.app.shared.game.viewmodel

import androidx.compose.ui.geometry.Rect
import com.omnidroid.lib.library.SystemID
import kotlin.math.abs

/** Which shape the game area takes: the fixed one of the system, or the one the running core reports. */
internal object ReportedAspectRatio {
    /** Smaller differences are rounding, and must not lay the screen out again. */
    private const val TOLERANCE = 0.001f

    /** Arcade games come in many shapes, and Neo Geo Pocket games are nearly square. */
    private val SYSTEMS = setOf(SystemID.FBNEO, SystemID.MAME2003PLUS, SystemID.NGP, SystemID.NGC)

    fun isUsedBy(system: SystemID) = system in SYSTEMS

    /** [reported] is null until the core has drawn a frame. */
    fun choose(
        system: SystemID,
        fixed: Float,
        reported: Float?,
    ): Float = reported?.takeIf { isUsedBy(system) && isValid(it) } ?: fixed

    /** The ratio to keep after measuring [measured] while [current] was in use. */
    fun update(
        current: Float?,
        measured: Float,
    ): Float? =
        when {
            !isValid(measured) -> current
            current != null && abs(measured - current) <= current * TOLERANCE -> current
            else -> measured
        }

    /**
     * The ratio of a picture the renderer fitted into its viewport. [bounds] are fractions of a surface
     * of [width] by [height] pixels. Rotation is already part of them, so the result is never inverted.
     */
    fun ofPicture(
        bounds: Rect,
        width: Int,
        height: Int,
    ): Float? = (bounds.width * width / (bounds.height * height)).takeIf(::isValid)

    private fun isValid(ratio: Float) = ratio.isFinite() && ratio > 0f
}
