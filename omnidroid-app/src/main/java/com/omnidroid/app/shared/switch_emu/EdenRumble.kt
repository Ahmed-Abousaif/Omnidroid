// Retain the established switch_emu package for existing imports.
@file:Suppress("ktlint:standard:package-name")

package com.omnidroid.app.shared.switch_emu

import com.omnidroid.libretrodroid.RumbleEvent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlin.math.roundToInt

/** Player 1's vibration from the Eden engine (host rumble callback). */
object EdenRumble {
    private const val STEPS = 16f

    private val _events =
        MutableSharedFlow<RumbleEvent>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<RumbleEvent> = _events.asSharedFlow()

    private var lastWeak = 0
    private var lastStrong = 0

    /** Games update HD rumble hundreds of times a second, so only changes you can feel pass through. */
    fun onHostRumble(
        port: Int,
        large: Int,
        small: Int,
    ) {
        val weak = (large.coerceIn(0, 255) / 255f * STEPS).roundToInt()
        val strong = (small.coerceIn(0, 255) / 255f * STEPS).roundToInt()
        if (weak == lastWeak && strong == lastStrong) return
        lastWeak = weak
        lastStrong = strong
        _events.tryEmit(RumbleEvent(port = port, strengthWeak = weak / STEPS, strengthStrong = strong / STEPS))
    }
}
