package com.omnidroid.app.shared.report

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.omnidroid.BuildConfig
import com.omnidroid.app.shared.gamecrash.GameFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.Serializable
import timber.log.Timber
import java.util.concurrent.TimeUnit

/**
 * Everything the player sends when reporting a problem, and nothing else: [preview] shows every field.
 * It has no account, device identifier or file, and the website deletes it after 90 days.
 */
@Serializable
data class ProblemReport(
    val app: String,
    val device: String,
    val android: String,
    val cpu: String,
    val memoryMb: Long,
    val log: String,
    val kind: String? = null,
    val system: String? = null,
    val game: String? = null,
    val message: String? = null,
    val note: String? = null,
) {
    fun preview(): String =
        listOfNotNull(
            "Omnidroid $app",
            "$device, Android $android, $cpu, $memoryMb MB memory",
            listOfNotNull(game, system).joinToString(", ").ifEmpty { null },
            listOfNotNull(kind, message).joinToString(": ").ifEmpty { null },
            "",
            log,
        ).joinToString("\n")

    companion object {
        const val MAX_NOTE_LENGTH = 2_000

        /** The website refuses requests over 64 KB, and escaping can lengthen the text. */
        private const val MAX_LOG_LENGTH = 18_000
        private const val MAX_CRASH_LENGTH = 14_000

        suspend fun create(
            context: Context,
            failure: GameFailure?,
        ): ProblemReport {
            val memory = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
            return ProblemReport(
                app = "${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR}, ${BuildConfig.BUILD_TYPE})",
                device = "${Build.MANUFACTURER} ${Build.MODEL}",
                android = Build.VERSION.RELEASE,
                cpu = listOfNotNull(Build.SUPPORTED_ABIS.firstOrNull(), Build.HARDWARE).joinToString(" "),
                memoryMb = memory.totalMem shr 20,
                log = readLog(),
                kind = failure?.kind?.name?.lowercase(),
                system = failure?.game?.systemId,
                game = failure?.game?.displayName?.take(200),
                message =
                    failure?.let { listOfNotNull(it.message, it.detail).joinToString(" ") }
                        ?.let(LogScrubber::scrub)?.take(1_000)?.ifBlank { null },
            )
        }

        /**
         * Android lets an app read its own log, which includes the game process that just crashed. Crashes
         * have a log of their own, so what came after one can't push its stack trace out.
         */
        private suspend fun readLog(): String =
            listOf(
                logcat("-b", "crash", "-t", "150").takeLastLines(MAX_CRASH_LENGTH),
                logcat("-b", "main,system", "-t", "1000", "StrictMode:S").takeLastLines(MAX_LOG_LENGTH),
            ).filter { it.isNotBlank() }.joinToString("\n")

        private suspend fun logcat(vararg options: String): String =
            runCatching {
                runInterruptible(Dispatchers.IO) {
                    val process =
                        ProcessBuilder("logcat", "-d", "-v", "time", *options).redirectErrorStream(true).start()
                    try {
                        LogScrubber.scrub(process.inputStream.bufferedReader().readText())
                    } finally {
                        if (!process.waitFor(1, TimeUnit.SECONDS)) process.destroy()
                    }
                }
            }.onFailure { Timber.w(it, "Cannot read the log") }.getOrDefault("")
    }
}

/** At most [max] characters from the end, without starting in the middle of a line. */
internal fun String.takeLastLines(max: Int): String =
    if (length <= max) this else takeLast(max).substringAfter('\n')

/** Removes what could identify the player or open their files. Game names in paths go too. */
internal object LogScrubber {
    private val rules =
        listOf(
            Regex("""(?:content|file)://[^\s,;"')\]}]+""") to "<file>",
            // Names may contain spaces and brackets, so a path ends at a quote, a colon or the line's end.
            // Install paths (/data/app) only name the engine a crash happened in.
            Regex("""/(?:storage|sdcard|mnt|data(?!/app/))/[^\n"':,;=]*""") to "<path>",
            Regex("""(https?://[^\s?"']+)\?[^\s"']*""") to "$1?<removed>",
            Regex("""[\w.+-]+@[\w-]+\.[\w.-]+""") to "<email>",
            Regex("""(?i)\b(bearer|basic)\s+[\w.+/=~-]{8,}""") to "$1 <removed>",
            Regex("""(?i)\b(\w*(?:token|password|secret|api_?key|user(?:name)?))(["']?\s*[=:]\s*["']?)[^\s"',;&]+""") to
                "$1$2<removed>",
            Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""") to "<address>",
            Regex("""\b(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}\b""") to "<address>",
        )

    fun scrub(text: String): String = rules.fold(text) { current, (rule, replacement) -> rule.replace(current, replacement) }
}
