package com.omnidroid.app.shared.rumble

import android.os.SystemClock
import com.omnidroid.libretrodroid.RumbleEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Decides which strength changes reach one vibrator. Games can change strength every frame, and each
 * restart is a system call. Stops always go through at once; starts are at most one per
 * [MIN_RESTART_INTERVAL_MS], and repeats of the strength already playing are ignored.
 *
 * Not thread-safe: [driveRumble] calls it from one serial dispatcher.
 */
internal class RumbleMotor(
    private val output: Output,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    interface Output {
        /** The strength the hardware would really play, or 0 for none. */
        fun supportedAmplitude(amplitude: Int): Int

        fun start(amplitude: Int)

        fun stop()
    }

    private var playing = 0
    private var startedAt: Long? = null

    /** Applies [requested] now and returns 0, or returns how many milliseconds to wait before asking again. */
    fun update(requested: Int): Long {
        val amplitude = output.supportedAmplitude(requested)
        if (amplitude == 0) {
            playing = 0
            output.stop()
            return 0
        }

        val elapsed = startedAt?.let { clock() - it }?.takeIf { it >= 0 } ?: Long.MAX_VALUE
        // Late in the vibration a repeat restarts it, so a game that keeps asking never gets a gap.
        if (amplitude == playing && elapsed < REFRESH_AFTER_MS) return 0
        if (elapsed < MIN_RESTART_INTERVAL_MS) return MIN_RESTART_INTERVAL_MS - elapsed

        playing = amplitude
        startedAt = clock()
        output.start(amplitude)
        return 0
    }

    companion object {
        const val MIN_RESTART_INTERVAL_MS = 50L
        const val REFRESH_AFTER_MS = RumbleManager.MAX_RUMBLE_DURATION_MS / 2
    }
}

/** Sends [events] to [motors] by port. A change that comes too soon waits, and only the latest one is kept. */
internal suspend fun driveRumble(
    events: Flow<RumbleEvent>,
    motors: List<RumbleMotor>,
    intensity: Float,
) = coroutineScope {
    val waiting = arrayOfNulls<Job>(motors.size)
    events.collect { event ->
        val motor = motors.getOrNull(event.port) ?: return@collect
        waiting[event.port]?.cancel()
        val amplitude = computeAmplitude(event, intensity)
        val wait = motor.tryUpdate(amplitude)
        if (wait > 0) {
            waiting[event.port] =
                launch {
                    delay(wait)
                    motor.tryUpdate(amplitude)
                }
        }
    }
}

/** A controller can disconnect at any moment, and its vibrator then throws. */
private fun RumbleMotor.tryUpdate(amplitude: Int): Long = runCatching { update(amplitude) }.getOrDefault(0)

private fun computeAmplitude(
    event: RumbleEvent,
    intensity: Float,
): Int {
    val strength = event.strengthStrong * 0.66f + event.strengthWeak * 0.33f
    return (intensity * strength * RumbleManager.MAX_AMPLITUDE).roundToInt()
}
