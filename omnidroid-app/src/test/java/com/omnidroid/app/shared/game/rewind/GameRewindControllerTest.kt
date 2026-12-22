package com.omnidroid.app.shared.game.rewind

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.lib.library.RewindConfig
import com.omnidroid.lib.ra.HardcorePolicy
import com.omnidroid.lib.ra.NoopRetroAchievementsEngine
import com.omnidroid.lib.ra.RetroAchievementsEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class GameRewindControllerTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val owner =
        object : LifecycleOwner {
            override val lifecycle: Lifecycle get() = error("Not used")
        }
    private val engine =
        object : RetroAchievementsEngine by NoopRetroAchievementsEngine() {
            override fun isModuleLoaded() = true

            override fun serializeProgress(): ByteArray? = null
        }
    private val policy = HardcorePolicy(engine)
    private val restored = mutableListOf<ByteArray>()
    private var enabled = true

    @After
    fun tearDown() = scope.cancel()

    private fun controller(
        config: RewindConfig? = RewindConfig(intervalMs = 5),
        memoryLimitBytes: Long = 1_000_000,
        serialize: () -> ByteArray?,
    ): GameRewindController {
        val view =
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(IRetroGameView::class.java)) { _, method, arguments ->
                when (method.name) {
                    "serializeState" -> serialize()
                    "unserializeState" -> restored.add(arguments[0] as ByteArray)
                    else -> error("Unexpected ${method.name}")
                }
            } as IRetroGameView
        return GameRewindController(
            config,
            memoryLimitBytes,
            { enabled },
            { },
            { view },
            policy,
            engine,
            scope,
            Mutex(),
        )
    }

    private fun GameRewindController.await(condition: (GameRewindController.State) -> Boolean) =
        runBlocking { withTimeout(10_000) { state.first(condition) } }

    @Test
    fun `an unsupported console says so`() {
        val rewind = controller(config = null) { byteArrayOf(1) }
        assertFalse(rewind.supported)
        assertEquals(RewindUnavailable.NOT_SUPPORTED, rewind.unavailableReason())
    }

    @Test
    fun `reasons follow the state of the game`() {
        val rewind = controller { byteArrayOf(1) }
        val on = GameRewindController.State(enabled = true)
        assertEquals(RewindUnavailable.TURNED_OFF, rewind.unavailableReason(on.copy(enabled = false), hardcore = false))
        assertEquals(RewindUnavailable.RECORDING, rewind.unavailableReason(on, hardcore = false))
        assertNull(rewind.unavailableReason(on.copy(snapshots = 1), hardcore = false))
        assertEquals(RewindUnavailable.HARDCORE, rewind.unavailableReason(on.copy(snapshots = 1), hardcore = true))
    }

    @Test
    fun `failed captures are retried and rewind then works`() {
        var calls = 0
        val rewind =
            controller {
                calls++
                if (calls <= 3) null else ByteArray(100) { calls.toByte() }
            }
        rewind.onResume(owner)
        rewind.await { it.snapshots >= 3 }
        rewind.onPause(owner)
        assertTrue(runBlocking { rewind.rewind(2) })
        val state = restored.single()
        assertArrayEquals(ByteArray(100) { state[0] }, state)
    }

    @Test
    fun `a core that never saves stops recording until the game is resumed`() {
        var works = false
        val rewind = controller { if (works) byteArrayOf(1) else throw IllegalStateException("No state") }
        rewind.onResume(owner)
        rewind.await { it.stopped == RewindUnavailable.CAPTURE_FAILED }
        assertEquals(RewindUnavailable.CAPTURE_FAILED, rewind.unavailableReason())
        assertFalse(rewind.acceptsGamepadHold())

        works = true
        rewind.onPause(owner)
        rewind.onResume(owner)
        rewind.await { it.snapshots > 0 }
        assertNull(rewind.unavailableReason())
    }

    @Test
    fun `a state that is too big stays off after resuming`() {
        var calls = 0
        val rewind =
            controller(memoryLimitBytes = 300) {
                calls++
                ByteArray(101)
            }
        rewind.onResume(owner)
        rewind.await { it.stopped == RewindUnavailable.LOW_MEMORY }
        rewind.onPause(owner)
        rewind.onResume(owner)
        Thread.sleep(100)
        assertEquals(1, calls)
        assertEquals(RewindUnavailable.LOW_MEMORY, rewind.unavailableReason())
    }

    @Test
    fun `running out of memory turns rewind off instead of crashing`() {
        val rewind = controller { throw OutOfMemoryError("Test") }
        rewind.onResume(owner)
        rewind.await { it.stopped == RewindUnavailable.LOW_MEMORY }
    }
}
