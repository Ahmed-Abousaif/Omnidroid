package com.omnidroid.app.shared.game.rewind

import android.app.ActivityManager
import android.content.Context
import androidx.annotation.StringRes
import com.omnidroid.R
import com.omnidroid.lib.library.RewindConfig

/** Why the player can't rewind right now. */
enum class RewindUnavailable(
    @get:StringRes val messageRes: Int,
) {
    NOT_SUPPORTED(R.string.rewind_off_not_supported),
    HARDCORE(R.string.ra_hardcore_blocked_rewind),
    TURNED_OFF(R.string.rewind_off_setting),
    LOW_MEMORY(R.string.rewind_off_low_memory),
    TOO_SLOW(R.string.rewind_off_too_slow),
    CAPTURE_FAILED(R.string.rewind_off_failed),
    RECORDING(R.string.rewind_off_recording),
}

/** Decides when to try the next snapshot, and when to give up. */
internal class RewindCaptureGuard(
    private val intervalMs: Long,
) {
    private var failures = 0
    private var slowCaptures = 0

    /** Waits longer after each failure, since some cores can't save a state while starting up. */
    val nextDelayMs: Long get() = intervalMs shl failures.coerceAtMost(MAX_BACKOFF_SHIFT)

    fun onFailed(): RewindUnavailable? {
        failures++
        return RewindUnavailable.CAPTURE_FAILED.takeIf { failures >= MAX_FAILURES }
    }

    /** [elapsedMs] includes waiting for the current frame to end. */
    fun onCaptured(elapsedMs: Long): RewindUnavailable? {
        failures = 0
        slowCaptures = if (elapsedMs > SLOW_CAPTURE_MS) slowCaptures + 1 else 0
        return RewindUnavailable.TOO_SLOW.takeIf { slowCaptures >= MAX_SLOW_CAPTURES }
    }

    companion object {
        const val MAX_FAILURES = 5
        const val MAX_SLOW_CAPTURES = 5

        /** Up to one frame of waiting, plus about two frames that the game would visibly miss. */
        const val SLOW_CAPTURE_MS = 50L
        private const val MAX_BACKOFF_SHIFT = 3
    }
}

internal object RewindMemory {
    fun limitBytes(
        config: RewindConfig,
        context: Context,
    ): Long {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        return limitBytes(config, Runtime.getRuntime().maxMemory(), activityManager?.isLowRamDevice == true)
    }

    /** At most an eighth of the memory the app may use, or a sixteenth on low-memory phones. */
    fun limitBytes(
        config: RewindConfig,
        appMemoryBytes: Long,
        lowRamDevice: Boolean,
    ): Long = minOf(config.memoryLimitMb * 1024L * 1024L, appMemoryBytes / if (lowRamDevice) 16 else 8)
}
