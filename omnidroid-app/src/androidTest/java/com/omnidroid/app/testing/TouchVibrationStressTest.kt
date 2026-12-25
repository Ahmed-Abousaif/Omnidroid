package com.omnidroid.app.testing

import android.content.Context
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.omnidroid.app.mobile.feature.settings.SettingsManager
import com.omnidroid.app.shared.input.InputDeviceManager
import com.omnidroid.app.shared.rumble.RumbleManager
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.libretrodroid.RumbleEvent
import gg.padkit.PadKit
import gg.padkit.config.HapticFeedbackType
import gg.padkit.controls.ControlButton
import gg.padkit.ids.Id
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Presses a touch button many times per second while a game keeps changing its rumble, and records
 * memory, threads and open files. Only runs when asked for, with `-e vibrationStressSeconds 180`.
 */
class TouchVibrationStressTest {
    private class Sample(
        val second: Long,
        val pssKb: Int,
        val threads: Int,
        val openFiles: Int,
        val systemThreads: Int,
    )

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun rapidPressesDoNotLeak() {
        val arguments = InstrumentationRegistry.getArguments()
        val seconds = arguments.getString("vibrationStressSeconds")?.toLong() ?: 0
        val pressesPerSecond = arguments.getString("vibrationStressRate")?.toInt() ?: 18
        assumeTrue("Pass vibrationStressSeconds to run this test", seconds > 0)
        assertTrue("Use at least 60 seconds", seconds >= 60)

        val received = AtomicInteger()
        val samples = mutableListOf<Sample>()
        val systemServer = shell("pidof system_server").trim()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        var sent = 0

        ActivityScenario.launch(LibraryStressActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    PadKit(
                        onInputEvents = { received.addAndGet(it.size) },
                        hapticFeedbackType = HapticFeedbackType.PRESS_RELEASE,
                    ) {
                        ControlButton(modifier = Modifier.fillMaxSize(), id = Id.Key(0))
                    }
                }
            }
            instrumentation.waitForIdleSync()
            try {
                scope.launch { rumble() }
                val start = SystemClock.uptimeMillis()
                scope.launch(Dispatchers.IO) {
                    while (true) {
                        val sample = sample((SystemClock.uptimeMillis() - start) / 1000, systemServer)
                        synchronized(samples) { samples += sample }
                        delay(SAMPLE_INTERVAL_MS)
                    }
                }
                sent = pressRepeatedly(start, seconds, pressesPerSecond)
            } finally {
                scope.cancel()
                context.deleteSharedPreferences(PREFERENCES)
            }
        }

        val recorded = synchronized(samples) { samples.toList() }
        val report = File(context.getExternalFilesDir(null), "vibration-stress.csv")
        report.writeText(
            recorded.joinToString("\n", "second,pss_kb,threads,open_files,system_server_threads\n", "\n") {
                "${it.second},${it.pssKb},${it.threads},${it.openFiles},${it.systemThreads}"
            },
        )
        Log.i(TAG, "Sent $sent presses, received ${received.get()} events. Report: $report\n${report.readText()}")

        assertEquals("system_server restarted", systemServer, shell("pidof system_server").trim())
        // Each press is a press event and a release event.
        assertTrue("Only ${received.get()} events for $sent presses", received.get() >= sent * 2 * 0.9)
        assertGrowth("Memory (KB)", recorded, MAX_PSS_GROWTH_KB) { it.pssKb }
        assertGrowth("Threads", recorded, MAX_THREAD_GROWTH) { it.threads }
        assertGrowth("Open files", recorded, MAX_OPEN_FILE_GROWTH) { it.openFiles }
    }

    private fun pressRepeatedly(
        start: Long,
        seconds: Long,
        pressesPerSecond: Int,
    ): Int {
        val metrics = context.resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val y = metrics.heightPixels / 2f
        var presses = 0
        while (SystemClock.uptimeMillis() - start < seconds * 1000) {
            // Timed from the start, so slow steps don't lower the rate.
            sleepUntil(start + presses * 1000L / pressesPerSecond)
            val downTime = SystemClock.uptimeMillis()
            inject(MotionEvent.ACTION_DOWN, downTime, x, y)
            sleepUntil(downTime + 500L / pressesPerSecond)
            inject(MotionEvent.ACTION_UP, downTime, x, y)
            presses++
        }
        return presses
    }

    private fun sleepUntil(time: Long) {
        val wait = time - SystemClock.uptimeMillis()
        if (wait > 0) SystemClock.sleep(wait)
    }

    private fun inject(
        action: Int,
        downTime: Long,
        x: Float,
        y: Float,
    ) {
        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        instrumentation.uiAutomation.injectInputEvent(event, true)
        event.recycle()
    }

    /** A new strength every frame, with a stop now and then. */
    private suspend fun rumble() {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        preferences
            .edit()
            .putBoolean(context.getString(com.omnidroid.R.string.pref_key_enable_rumble), true)
            .putBoolean(context.getString(com.omnidroid.R.string.pref_key_enable_device_rumble), true)
            .commit()
        val events =
            flow {
                var frame = 0
                while (true) {
                    val strength = if (frame % 20 == 0) 0f else 0.3f + frame % 7 * 0.1f
                    emit(RumbleEvent(0, strength, strength))
                    frame++
                    delay(FRAME_MS)
                }
            }
        RumbleManager(context, SettingsManager(context) { preferences }, InputDeviceManager(context) { preferences })
            .collectAndProcessRumbleEvents(
                SystemCoreConfig(CoreID.SNES9X, hashMapOf(), rumbleSupported = true),
                events,
            )
    }

    private fun sample(
        second: Long,
        systemServer: String,
    ): Sample {
        Runtime.getRuntime().gc()
        val memory = Debug.MemoryInfo().also(Debug::getMemoryInfo)
        return Sample(
            second = second,
            pssKb = memory.totalPss,
            threads = File("/proc/self/task").list().orEmpty().size,
            openFiles = File("/proc/self/fd").list().orEmpty().size,
            systemThreads = shell("ps -T -p $systemServer").lines().count { it.isNotBlank() } - 1,
        )
    }

    /** Compares the end with the first samples after the warm-up. */
    private fun assertGrowth(
        name: String,
        samples: List<Sample>,
        limit: Int,
        value: (Sample) -> Int,
    ) {
        val warm = samples.filter { it.second >= WARM_UP_SECONDS }
        assertTrue("Only ${warm.size} samples after the warm-up", warm.size >= 3)
        val before = warm.take(3).map(value).sorted()[1]
        val after = warm.takeLast(3).map(value).sorted()[1]
        assertTrue("$name grew from $before to $after", after - before <= limit)
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor
            .AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader()
            .use { it.readText() }

    private companion object {
        const val TAG = "VibrationStress"
        const val PREFERENCES = "vibration_stress_test"
        const val FRAME_MS = 16L
        const val SAMPLE_INTERVAL_MS = 5_000L
        const val WARM_UP_SECONDS = 20
        const val MAX_PSS_GROWTH_KB = 40 * 1024
        const val MAX_THREAD_GROWTH = 8
        const val MAX_OPEN_FILE_GROWTH = 16
    }
}
