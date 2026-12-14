package com.omnidroid.app.shared.ps3

import com.omnidroid.libretrodroid.RumbleEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class Ps3RumbleTest {
    private val scope = CoroutineScope(Dispatchers.Default)
    private val events = LinkedBlockingQueue<RumbleEvent>()
    private val rumble = Ps3Rumble(ports = 2)

    @After
    fun stop() = scope.cancel()

    @Test
    fun motorRunsUntilTheGameStopsItAndRestsWhilePaused() {
        scope.launch { rumble.events.collect(events::add) }
        // Both controllers start still.
        repeat(2) { assertEquals(0f, next().strengthStrong) }

        rumble.set(port = 1, large = 255, small = 0)
        // A second vibration follows by itself before the first one ends.
        repeat(2) { next().let { assertTrue(it.port == 1 && it.strengthStrong == 1f && it.strengthWeak == 0f) } }

        rumble.pause(true)
        assertEquals(0f, next().strengthStrong)
        assertEquals("A paused game stays still", null, events.poll(1_200, TimeUnit.MILLISECONDS))
        rumble.pause(false)
        assertEquals(1f, next().strengthStrong)

        rumble.set(port = 1, large = 0, small = 1)
        assertEquals(1f, next().strengthWeak)
        rumble.set(port = 9, large = 255, small = 1)
        rumble.stop()
        assertEquals(0f, next().strengthWeak)
        assertEquals(null, events.poll(1_200, TimeUnit.MILLISECONDS))
    }

    private fun next(): RumbleEvent = events.poll(1_000, TimeUnit.MILLISECONDS) ?: error("No vibration")
}
