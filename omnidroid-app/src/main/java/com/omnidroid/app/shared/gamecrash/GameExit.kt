package com.omnidroid.app.shared.gamecrash

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.delay

/** Why the game process ended without reporting a result. */
data class GameExit(
    val kind: Kind,
    val endedAt: Long,
    val detail: String? = null,
) {
    enum class Kind { CRASHED, FROZEN, OUT_OF_MEMORY, CLOSED }

    companion object {
        private const val ATTEMPTS = 10
        private const val RETRY_DELAY_MS = 100L

        /** Android 11+ records why each process ended, shortly after it does. Older versions can't tell. */
        suspend fun find(
            context: Context,
            pid: Int,
        ): GameExit {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                repeat(ATTEMPTS) {
                    known(context, pid)?.let { return it }
                    delay(RETRY_DELAY_MS)
                }
            }
            return GameExit(Kind.CRASHED, System.currentTimeMillis())
        }

        /** What Android has recorded by now, if anything. */
        fun known(
            context: Context,
            pid: Int,
        ): GameExit? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            return runCatching { manager.getHistoricalProcessExitReasons(context.packageName, pid, 1) }
                .getOrNull()
                ?.firstOrNull()
                ?.toGameExit()
        }

        @RequiresApi(Build.VERSION_CODES.R)
        private fun ApplicationExitInfo.toGameExit() =
            GameExit(
                kind = kindOf(reason, status),
                endedAt = timestamp,
                detail = listOfNotNull(reasonName(reason), status.takeIf { it != 0 }?.toString(), description)
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
            )

        @RequiresApi(Build.VERSION_CODES.R)
        internal fun kindOf(
            reason: Int,
            status: Int,
        ): Kind =
            when (reason) {
                ApplicationExitInfo.REASON_LOW_MEMORY -> Kind.OUT_OF_MEMORY
                ApplicationExitInfo.REASON_ANR -> Kind.FROZEN
                // The user or the system closed the app; nothing went wrong in the game.
                ApplicationExitInfo.REASON_USER_REQUESTED,
                ApplicationExitInfo.REASON_USER_STOPPED,
                ApplicationExitInfo.REASON_PERMISSION_CHANGE,
                -> Kind.CLOSED
                ApplicationExitInfo.REASON_EXIT_SELF -> if (status == 0) Kind.CLOSED else Kind.CRASHED
                else -> Kind.CRASHED
            }

        @RequiresApi(Build.VERSION_CODES.R)
        private fun reasonName(reason: Int): String =
            when (reason) {
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
                ApplicationExitInfo.REASON_CRASH -> "Crash"
                ApplicationExitInfo.REASON_ANR -> "Not responding"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "Low memory"
                ApplicationExitInfo.REASON_SIGNALED -> "Stopped by signal"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Excessive resource use"
                else -> "Exit reason $reason"
            }
    }
}
