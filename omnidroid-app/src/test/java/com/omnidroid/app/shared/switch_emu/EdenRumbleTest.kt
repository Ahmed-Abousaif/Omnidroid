// Retain the established switch_emu package for existing imports.
@file:Suppress("ktlint:standard:package-name")

package com.omnidroid.app.shared.switch_emu

import com.omnidroid.libretrodroid.RumbleEvent
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class EdenRumbleTest {
    @Test fun onlyFeltChangesReachTheGame() =
        runBlocking {
            val events = async(start = CoroutineStart.UNDISPATCHED) { EdenRumble.events.take(2).toList() }
            EdenRumble.onHostRumble(0, 255, 0)
            EdenRumble.onHostRumble(0, 254, 1) // Same 1/16 steps as the last event.
            EdenRumble.onHostRumble(0, 0, 0)
            yield()
            assertEquals(
                listOf(
                    RumbleEvent(port = 0, strengthWeak = 1f, strengthStrong = 0f),
                    RumbleEvent(port = 0, strengthWeak = 0f, strengthStrong = 0f),
                ),
                events.await(),
            )
        }
}
