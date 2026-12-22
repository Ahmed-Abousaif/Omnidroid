package com.omnidroid.app.testing

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import com.omnidroid.app.shared.game.rewind.GameRewindController
import com.omnidroid.app.shared.game.view.GLRetroGameViewWrapper
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.lib.library.RewindConfig
import com.omnidroid.lib.ra.HardcorePolicy
import com.omnidroid.lib.ra.NoopRetroAchievementsEngine
import com.omnidroid.lib.ra.RetroAchievementsEngine
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.GLRetroViewData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** Runs an original generated NES program through the real x86_64 FCEUmm and GL engine. */
class NativeRewindTest {
    @get:Rule val compose = createAndroidComposeRule<LibraryStressActivity>()

    @Test fun capturesAndRestoresNativeStatesAndBlocksHardcoreRewind() = runBlocking {
        val context = compose.activity
        val core = File(context.filesDir, "workflow-fceumm.so")
        assertTrue("Stage the local x86_64 FCEUmm test core first", core.isFile && core.length() > 0)
        lateinit var raw: GLRetroView
        lateinit var target: IRetroGameView
        val captured = CopyOnWriteArrayList<ByteArray>()
        val restored = CopyOnWriteArrayList<ByteArray>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val engine = object : RetroAchievementsEngine by NoopRetroAchievementsEngine() {
            override fun isModuleLoaded() = true
        }
        val policy = HardcorePolicy(engine)
        val lock = Mutex()
        val rom = File(context.cacheDir, "workflow-rewind.nes").apply { writeBytes(fixtureRom()) }
        compose.runOnUiThread {
            raw = GLRetroView(context, GLRetroViewData(context).apply {
                coreFilePath = core.absolutePath
                gameFilePath = rom.absolutePath
                rumbleEventsEnabled = false
            })
            val native = GLRetroGameViewWrapper(raw)
            target = object : IRetroGameView by native {
                override fun serializeState(useEmulationThread: Boolean): ByteArray? =
                    native.serializeState(useEmulationThread)?.also { captured += it.copyOf() }
                override fun unserializeState(state: ByteArray, useEmulationThread: Boolean): Boolean =
                    native.unserializeState(state, useEmulationThread).also { if (it) restored += state.copyOf() }
            }
            context.lifecycle.addObserver(raw)
        }
        val rewind = GameRewindController(RewindConfig(), 48L * 1024 * 1024, { true }, {
            target.getGLRetroEvents().filterIsInstance<GLRetroView.GLRetroEvents.FrameRendered>().first(); Unit
        }, { target }, policy, engine, scope, lock)
        try {
            compose.setContent { AndroidView(factory = { raw }, modifier = Modifier.fillMaxSize()) }
            compose.runOnUiThread { rewind.onResume(context) }
            withTimeout(30_000) { while (rewind.state.value.snapshots < 6) delay(100) }
            compose.runOnUiThread { rewind.onPause(context) }
            lock.withLock { /* Wait for any capture already on the emulation thread. */ }
            val before = rewind.state.value.snapshots
            val expected = captured[captured.size - 4]
            assertTrue(rewind.rewind(4))
            assertEquals(before - 4, rewind.state.value.snapshots)
            assertArrayEquals(expected, restored.last())
            policy.updateSession(moduleLoaded = true, loggedIn = true, raEnabled = true,
                hardcoreRequested = true, coreSupported = true, gameLoaded = true)
            val count = restored.size
            assertFalse(rewind.rewind(1))
            assertEquals(count, restored.size)
            assertEquals(0, rewind.state.value.snapshots)
        } finally { compose.runOnUiThread { rewind.onPause(context) }; scope.cancel() }
    }

    private fun fixtureRom(): ByteArray {
        // NROM-128. Increment zero-page RAM and change the backdrop on every vertical blank.
        val program = intArrayOf(0x78,0xd8,0xa2,0xff,0x9a,0xa9,0,0x8d,0,0x20,0x8d,1,0x20,
            0x2c,2,0x20,0x10,0xfb,0xe6,0,0xa9,0x3f,0x8d,6,0x20,0xa9,0,0x8d,6,0x20,
            0xa5,0,0x29,0x3f,0x8d,7,0x20,0x4c,0x0d,0x80)
        val rom = ByteArray(16 + 16384 + 8192)
        byteArrayOf(0x4e,0x45,0x53,0x1a,1,1).copyInto(rom)
        program.forEachIndexed { index, value -> rom[16 + index] = value.toByte() }
        for (offset in listOf(0x3ffa,0x3ffc,0x3ffe)) { rom[16 + offset] = 0; rom[16 + offset + 1] = 0x80.toByte() }
        return rom
    }
}
