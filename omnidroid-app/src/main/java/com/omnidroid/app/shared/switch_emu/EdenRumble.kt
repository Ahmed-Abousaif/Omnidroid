package com.omnidroid.app.shared.switch_emu

import com.omnidroid.libretrodroid.RumbleEvent
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.yuzu.yuzu_emu.features.input.YuzuInputDevice
import kotlin.math.roundToInt

/** Eden sends player 1's vibration to the device registered on a port of its own. */
object EdenRumble : YuzuInputDevice {
    private const val VIBRATION_PORT = 100
    private const val STEPS = 16f

    private val _events =
        MutableSharedFlow<RumbleEvent>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<RumbleEvent> = _events.asSharedFlow()

    private var lastStep = 0

    override fun getName(): String = "Omnidroid"

    override fun getGUID(): String = "00000000000000000000000000000000"

    override fun getPort(): Int = VIBRATION_PORT

    override fun getSupportsVibration(): Boolean = true

    /** Games update HD rumble hundreds of times a second, so only changes you can feel pass through. */
    override fun vibrate(intensity: Float) {
        val step = (intensity.coerceIn(0f, 1f) * STEPS).roundToInt()
        if (step == lastStep) return
        lastStep = step
        val strength = step / STEPS
        _events.tryEmit(RumbleEvent(port = 0, strengthWeak = strength, strengthStrong = strength))
    }
}
