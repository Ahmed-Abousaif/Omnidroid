package com.omnidroid.lib.ra

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RaGameLoaderTest {
    private val game = RaGameInfo(id = 7, consoleId = 3, title = "Game", hash = "abc", badgeName = "", badgeUrl = "")
    private val offline = Result.failure<RaGameInfo>(RaApiException(-32, "No response"))
    private val reports = mutableListOf<RaLoadStatus>()
    private val steps = mutableListOf<String>()

    private fun summary(
        core: Int = 10,
        unsupported: Int = 0,
    ) = RaUserGameSummary(core, 0, 0, unsupported, 0, 0, 0L, 0L)

    private suspend fun load(
        results: List<Result<RaGameInfo>>,
        retryDelaysMs: List<Long> = listOf(1L, 1L, 1L),
        awaitFirstFrame: suspend () -> Unit = {},
        awaitConnectionReturned: suspend () -> Unit = { awaitCancellation() },
        summary: RaUserGameSummary? = summary(),
    ): RaGameInfo? {
        val remaining = ArrayDeque(results)
        return withTimeout(10_000) {
            RaGameLoader(reports::add, awaitConnectionReturned, retryDelaysMs).load(
                consoleId = 3,
                awaitFirstFrame = awaitFirstFrame,
                mapMemory = { steps += "map" },
                loadGame = {
                    steps += "load"
                    remaining.removeFirst()
                },
                summary = { summary },
            )
        }
    }

    @Test
    fun `the game is loaded only after its first frame, with its memory mapped`() =
        runBlocking {
            val frame = CompletableDeferred<Unit>()
            val loading = async { load(listOf(Result.success(game)), awaitFirstFrame = { frame.await() }) }
            repeat(10) { yield() }
            assertEquals(emptyList<String>(), steps)
            assertTrue(reports.single().loading)

            frame.complete(Unit)
            assertEquals(game, loading.await())
            assertEquals(listOf("map", "load"), steps)
        }

    @Test
    fun `a loaded game reports its hash and how many achievements can't work`() =
        runBlocking {
            load(listOf(Result.success(game)), summary = summary(core = 10, unsupported = 4))
            val status = reports.last()
            assertNull(status.problem)
            assertEquals("abc", status.hash)
            assertEquals(10, status.achievements)
            assertEquals(4, status.unsupported)
            assertTrue(status.describe().contains("Achievements: 10 (4 unsupported)"))
        }

    @Test
    fun `network failures are retried with the memory mapped again`() =
        runBlocking {
            assertEquals(game, load(listOf(offline, offline, Result.success(game))))
            assertEquals(listOf("map", "load", "map", "load", "map", "load"), steps)
            assertTrue(reports[1].willRetry)
            assertEquals(RaLoadProblem.NO_CONNECTION, reports[1].problem)
            assertEquals(3, reports.last().attempts)
        }

    @Test
    fun `after the timed retries it waits for the connection to return`() =
        runBlocking {
            var returns = 0
            val loaded =
                load(
                    listOf(offline, offline, Result.success(game)),
                    retryDelaysMs = emptyList(),
                    awaitConnectionReturned = { returns++ },
                )
            assertEquals(game, loaded)
            assertEquals(2, returns)
        }

    @Test
    fun `an unknown ROM is not retried and keeps its hash`() =
        runBlocking {
            assertNull(load(listOf(Result.failure(RaApiException(-29, "Unknown game", gameHash = "f00")))))
            val status = reports.last()
            assertEquals(RaLoadProblem.UNKNOWN_ROM, status.problem)
            assertEquals("f00", status.hash)
            assertFalse(status.willRetry)
            assertEquals(listOf("map", "load"), steps)
        }

    @Test
    fun `a game without achievements says so`() =
        runBlocking {
            assertEquals(game, load(listOf(Result.success(game)), summary = summary(core = 0)))
            assertEquals(RaLoadProblem.NO_ACHIEVEMENTS, reports.last().problem)
        }

    @Test
    fun `each error code maps to its problem`() {
        fun problem(code: Int) = RaLoadProblem.of(RaApiException(code, ""))
        listOf(-1, -2, -26, -32).forEach { assertEquals(RaLoadProblem.NO_CONNECTION, problem(it)) }
        listOf(-28, -33, -34, -35).forEach { assertEquals(RaLoadProblem.SIGNED_OUT, problem(it)) }
        assertEquals(RaLoadProblem.UNKNOWN_ROM, problem(-29))
        assertEquals(RaLoadProblem.FAILED, problem(-27))
        assertEquals(RaLoadProblem.FAILED, RaLoadProblem.of(IllegalStateException()))
    }
}
