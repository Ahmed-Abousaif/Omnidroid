package com.omnidroid.app.testing

import androidx.test.platform.app.InstrumentationRegistry
import com.omnidroid.app.shared.ra.awaitConnectionReturned
import com.omnidroid.lib.ra.RaGameLoader
import com.omnidroid.lib.ra.RaLoadProblem
import com.omnidroid.lib.ra.RaLoadStatus
import com.omnidroid.ra.NativeRetroAchievementsEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Parts of loading achievements that need Android or the real module, but no account. */
class AchievementLoadTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    /** The real module turns the load down before contacting the server, since nobody is signed in. */
    @Test
    fun theRealModuleReportsBeingSignedOut() =
        runBlocking {
            val module = File(context.filesDir, "workflow-omnidroid_ra.so")
            assertTrue("Stage the RetroAchievements test module first", module.isFile && module.length() > 0)
            val rom = File(context.cacheDir, "signed-out.nes").apply { writeBytes(ByteArray(16 + 16384 + 8192)) }
            val engine = NativeRetroAchievementsEngine(OkHttpClient())
            engine.loadModule(module.absolutePath).getOrThrow()
            try {
                val reports = mutableListOf<RaLoadStatus>()
                val game =
                    withTimeout(30_000) {
                        RaGameLoader(reports::add, { awaitCancellation() }).load(
                            consoleId = NES,
                            awaitFirstFrame = {},
                            mapMemory = {},
                            loadGame = { engine.identifyAndLoadGame(consoleId = NES, filePath = rom.absolutePath) },
                            summary = { null },
                        )
                    }
                assertNull(game)
                assertEquals(reports.last().describe(), RaLoadProblem.SIGNED_OUT, reports.last().problem)
            } finally {
                engine.unloadModule()
            }
        }

    /** Turns airplane mode on and off, so run it with adb over USB or on an emulator, not over Wi-Fi. */
    @Test
    fun waitsUntilTheConnectionReturns() =
        runBlocking {
            val returned = async(Dispatchers.IO) { context.awaitConnectionReturned() }
            try {
                delay(3_000)
                assertFalse("Being online already is not a return", returned.isCompleted)
                airplaneMode("enable")
                delay(5_000)
                assertFalse(returned.isCompleted)
                airplaneMode("disable")
                withTimeout(90_000) { returned.await() }
            } finally {
                airplaneMode("disable")
                returned.cancel()
            }
        }

    /** Needs Android 11 or later. */
    private fun airplaneMode(change: String) {
        instrumentation.uiAutomation.executeShellCommand("cmd connectivity airplane-mode $change").close()
    }

    private companion object {
        const val NES = 7
    }
}
