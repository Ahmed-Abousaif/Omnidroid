package com.omnidroid.app.shared.ra

import com.omnidroid.R
import com.omnidroid.lib.ra.RaLoadProblem
import com.omnidroid.lib.ra.RaLoadStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class RaLoadMessagesTest {
    @Test
    fun `every problem has its own message`() {
        val messages = RaLoadProblem.entries.map { RaLoadStatus(problem = it).messageRes() }
        assertFalse(null in messages)
        assertEquals(messages.size, messages.toSet().size)
    }

    @Test
    fun `a lost connection says whether it is tried again`() {
        val offline = RaLoadStatus(problem = RaLoadProblem.NO_CONNECTION)
        assertEquals(R.string.ra_load_sign_in_offline, offline.messageRes())
        assertEquals(R.string.ra_load_retrying, offline.copy(willRetry = true).messageRes())
    }

    @Test
    fun `a working game has no message`() {
        assertNull(RaLoadStatus(gameId = 1, achievements = 5).messageRes())
        assertEquals(R.string.ra_load_loading, RaLoadStatus(loading = true).messageRes())
    }

    @Test
    fun `only coming back online counts as a return`() =
        runBlocking {
            val online = MutableStateFlow(true)
            val returned = async { online.awaitReturn() }
            repeat(10) { yield() }
            assertFalse(returned.isCompleted)
            online.value = false
            repeat(10) { yield() }
            assertFalse(returned.isCompleted)
            online.value = true
            withTimeout(5_000) { returned.await() }
        }
}
