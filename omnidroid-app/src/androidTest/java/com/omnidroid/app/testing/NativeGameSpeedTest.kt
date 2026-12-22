package com.omnidroid.app.testing

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import com.omnidroid.app.shared.game.view.GLRetroGameViewWrapper
import com.omnidroid.lib.savesync.GameSpeed
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.GLRetroViewData
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Counts the frames that the real FCEUmm core runs at each speed, with a generated NES program. */
class NativeGameSpeedTest {
    @get:Rule val compose = createAndroidComposeRule<LibraryStressActivity>()

    @Test
    fun oneAndAHalfSpeedRunsHalfAgainAsManyFrames() =
        runBlocking {
            assertTrue(1.5f in GameSpeed.PRESETS)
            val context = compose.activity
            val core = File(context.filesDir, "workflow-fceumm.so")
            assertTrue("Stage the FCEUmm test core first", core.isFile && core.length() > 0)
            val rom = File(context.cacheDir, "counter.nes").apply { writeBytes(CounterRom.nes()) }
            lateinit var raw: GLRetroView
            lateinit var view: GLRetroGameViewWrapper
            compose.runOnUiThread {
                val data =
                    GLRetroViewData(context).apply {
                        coreFilePath = core.absolutePath
                        gameFilePath = rom.absolutePath
                        rumbleEventsEnabled = false
                    }
                raw = GLRetroView(context, data)
                view = GLRetroGameViewWrapper(raw)
                context.lifecycle.addObserver(raw)
            }
            compose.setContent { AndroidView(factory = { raw }, modifier = Modifier.fillMaxSize()) }
            withTimeout(30_000) {
                view.getGLRetroEvents().filterIsInstance<GLRetroView.GLRetroEvents.FrameRendered>().first()
            }

            suspend fun framesPerSecond(speed: Float): Double {
                compose.runOnUiThread { view.frameSpeed = speed }
                delay(SETTLE_MS)
                val start = SystemClock.elapsedRealtime()
                val before = CounterRom.counterIn(checkNotNull(view.serializeState(true)))
                delay(MEASURE_MS)
                val after = CounterRom.counterIn(checkNotNull(view.serializeState(true)))
                val seconds = (SystemClock.elapsedRealtime() - start) / 1000.0
                return ((after - before) / seconds).also { Log.i(TAG, "${speed}x: $it frames per second") }
            }

            val normal = framesPerSecond(1f)
            assertEquals("The device is too slow for this test", 60.0, normal, 3.0)
            assertEquals(1.5, framesPerSecond(1.5f) / normal, 0.08)
            assertEquals(2.0, framesPerSecond(2f) / normal, 0.1)
        }

    private companion object {
        const val TAG = "NativeGameSpeedTest"
        const val SETTLE_MS = 1_000L
        const val MEASURE_MS = 6_000L
    }
}
