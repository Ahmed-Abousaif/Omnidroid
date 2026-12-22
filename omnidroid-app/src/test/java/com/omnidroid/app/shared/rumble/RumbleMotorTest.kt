package com.omnidroid.app.shared.rumble

import com.omnidroid.libretrodroid.RumbleEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RumbleMotorTest {
    private class FakeOutput(
        private val failing: Boolean = false,
    ) : RumbleMotor.Output {
        val calls = mutableListOf<Int>()

        override fun supportedAmplitude(amplitude: Int) = amplitude

        override fun start(amplitude: Int) {
            calls += amplitude
            if (failing) error("disconnected")
        }

        override fun stop() {
            calls += 0
        }
    }

    private val output = FakeOutput()

    private fun rumbleTest(
        outputs: List<FakeOutput> = listOf(output),
        body: suspend TestScope.(send: (Int, Float) -> Unit) -> Unit,
    ) = runTest {
        val events = Channel<RumbleEvent>(Channel.UNLIMITED)
        val motors = outputs.map { RumbleMotor(it) { currentTime } }
        val job = launch { driveRumble(events.consumeAsFlow(), motors, intensity = 1f) }
        body { port, strength ->
            events.trySend(RumbleEvent(port, strength, strength))
            runCurrent()
        }
        job.cancel()
    }

    @Test
    fun `a single rumble starts and stops at once`() =
        rumbleTest { send ->
            send(0, 1f)
            assertEquals(listOf(FULL), output.calls)
            send(0, 0f)
            assertEquals(listOf(FULL, 0), output.calls)
        }

    @Test
    fun `repeats of the playing strength are ignored until it is about to end`() =
        rumbleTest { send ->
            send(0, 1f)
            advanceTimeBy(400)
            send(0, 1f)
            assertEquals(listOf(FULL), output.calls)
            advanceTimeBy(200)
            send(0, 1f)
            assertEquals(listOf(FULL, FULL), output.calls)
        }

    @Test
    fun `changes that come too soon wait and only the latest is played`() =
        rumbleTest { send ->
            send(0, 1f)
            advanceTimeBy(10)
            send(0, 0.2f)
            advanceTimeBy(10)
            send(0, 0.5f)
            assertEquals(listOf(FULL), output.calls)
            advanceTimeBy(31)
            assertEquals(listOf(FULL, HALF), output.calls)
        }

    @Test
    fun `a stop goes through at once and drops the waiting change`() =
        rumbleTest { send ->
            send(0, 1f)
            advanceTimeBy(10)
            send(0, 0.5f)
            send(0, 0f)
            assertEquals(listOf(FULL, 0), output.calls)
            advanceTimeBy(1_000)
            assertEquals(listOf(FULL, 0), output.calls)
        }

    @Test
    fun `strength changing every frame restarts at most 20 times a second`() =
        rumbleTest { send ->
            repeat(600) { frame ->
                send(0, if (frame % 2 == 0) 1f else 0.5f)
                advanceTimeBy(16)
            }
            assertTrue("${output.calls.size} starts", output.calls.size in 150..193)
        }

    @Test
    fun `ports are independent and unknown or failing ones are harmless`() {
        val broken = FakeOutput(failing = true)
        rumbleTest(listOf(broken, output)) { send ->
            send(0, 1f)
            send(3, 1f)
            send(1, 1f)
            assertEquals(listOf(FULL), broken.calls)
            assertEquals(listOf(FULL), output.calls)
        }
    }

    private companion object {
        // Both motors at full strength add up to 0.99.
        const val FULL = 252
        const val HALF = 126
    }
}
