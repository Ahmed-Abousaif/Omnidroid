package com.omnidroid.app.shared.ps3

import com.omnidroid.libretrodroid.RumbleEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transformLatest

/** Turns the motor changes of a PS3 game into vibrations. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class Ps3Rumble(
    ports: Int = PORTS,
) {
    private data class Motors(
        val large: Int = 0,
        val small: Int = 0,
    ) {
        val running get() = large > 0 || small > 0
    }

    private val motors = List(ports) { MutableStateFlow(Motors()) }
    private val paused = MutableStateFlow(false)

    /** A motor runs until the game stops it, but a vibration ends by itself, so it is repeated meanwhile. */
    val events: Flow<RumbleEvent> =
        motors
            .mapIndexed { port, state ->
                combine(state, paused) { motors, paused -> if (paused) Motors() else motors }
                    .distinctUntilChanged()
                    .transformLatest { current ->
                        // The small motor of a DualShock 3 only turns on and off.
                        val weak = if (current.small > 0) 1f else 0f
                        do {
                            emit(RumbleEvent(port, strengthWeak = weak, strengthStrong = current.large / 255f))
                            delay(REPEAT_MS)
                        } while (current.running)
                    }
            }.merge()

    fun set(
        port: Int,
        large: Int,
        small: Int,
    ) {
        motors.getOrNull(port)?.value = Motors(large, small)
    }

    fun pause(value: Boolean) {
        paused.value = value
    }

    fun stop() = motors.forEach { it.value = Motors() }

    companion object {
        private const val PORTS = 7

        /** Shorter than RumbleManager's longest vibration. */
        private const val REPEAT_MS = 900L

        /** The engine has one game at a time. */
        val current = Ps3Rumble()
    }
}
