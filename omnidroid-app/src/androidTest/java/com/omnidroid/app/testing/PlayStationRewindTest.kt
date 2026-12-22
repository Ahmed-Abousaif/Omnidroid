package com.omnidroid.app.testing

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import com.omnidroid.app.shared.game.rewind.GameRewindController
import com.omnidroid.app.shared.game.rewind.RewindMemory
import com.omnidroid.app.shared.game.view.GLRetroGameViewWrapper
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.ra.HardcorePolicy
import com.omnidroid.lib.ra.NoopRetroAchievementsEngine
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.GLRetroViewData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** Rewinds a generated program on the real PCSX ReARMed core, with the limits that games get. */
class PlayStationRewindTest {
    @get:Rule val compose = createAndroidComposeRule<LibraryStressActivity>()

    @Test
    fun rewindsWithinTheMemoryAndTimeLimits() =
        runBlocking {
            val context = compose.activity
            val core = File(context.filesDir, "workflow-pcsx_rearmed.so")
            assertTrue("Stage the PCSX ReARMed test core first", core.isFile && core.length() > 0)
            val program = File(context.cacheDir, "counter.exe").apply { writeBytes(CounterRom.psx()) }
            val config =
                checkNotNull(
                    GameSystem
                        .findById(SystemID.PSX.dbname)
                        .systemCoreConfigs
                        .first { it.coreID == CoreID.PCSX_REARMED }
                        .rewind,
                )
            val captured = CopyOnWriteArrayList<Int>()
            lateinit var raw: GLRetroView
            lateinit var view: IRetroGameView
            compose.runOnUiThread {
                val data =
                    GLRetroViewData(context).apply {
                        coreFilePath = core.absolutePath
                        gameFilePath = program.absolutePath
                        rumbleEventsEnabled = false
                    }
                raw = GLRetroView(context, data)
                val native = GLRetroGameViewWrapper(raw)
                view =
                    object : IRetroGameView by native {
                        override fun serializeState(useEmulationThread: Boolean): ByteArray? {
                            val start = SystemClock.elapsedRealtime()
                            val state = native.serializeState(useEmulationThread) ?: return null
                            Log.i(TAG, "${state.size} bytes in ${SystemClock.elapsedRealtime() - start} ms")
                            captured += CounterRom.counterIn(state)
                            return state
                        }
                    }
                context.lifecycle.addObserver(raw)
            }
            val engine = NoopRetroAchievementsEngine()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val lock = Mutex()
            val rewind =
                GameRewindController(
                    config = config,
                    memoryLimitBytes = RewindMemory.limitBytes(config, context),
                    enabled = { true },
                    awaitReady = {
                        view.getGLRetroEvents().filterIsInstance<GLRetroView.GLRetroEvents.FrameRendered>().first()
                    },
                    getView = { view },
                    policy = HardcorePolicy(engine),
                    achievements = engine,
                    scope = scope,
                    sessionLock = lock,
                )
            try {
                compose.setContent { AndroidView(factory = { raw }, modifier = Modifier.fillMaxSize()) }
                compose.runOnUiThread { rewind.onResume(context) }
                withTimeout(60_000) {
                    while (rewind.state.value.snapshots < 10 && rewind.state.value.stopped == null) delay(100)
                }
                assertNull("Rewind gave up", rewind.state.value.stopped)
                compose.runOnUiThread { rewind.onPause(context) }
                lock.withLock { /* Wait for any capture already on the emulation thread. */ }

                val snapshots = rewind.state.value.snapshots
                val newest = captured.last()
                val expected = captured[captured.size - 5]
                assertTrue("The program isn't running", expected in 1 until newest)
                assertTrue(rewind.rewind(5))
                assertEquals(snapshots - 5, rewind.state.value.snapshots)
                // The program goes on from the restored state, so it is a little past it by now.
                val restored = CounterRom.counterIn(checkNotNull(view.serializeState(true)))
                assertTrue("$restored is not between $expected and $newest", restored in expected until newest)
            } finally {
                compose.runOnUiThread { rewind.onPause(context) }
                scope.cancel()
            }
        }

    private companion object {
        const val TAG = "PlayStationRewindTest"
    }
}
