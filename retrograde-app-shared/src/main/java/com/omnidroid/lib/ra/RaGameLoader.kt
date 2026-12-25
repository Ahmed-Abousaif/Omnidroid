package com.omnidroid.lib.ra

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** A request that the RetroAchievements library or server turned down, with rcheevos' error code. */
class RaApiException(
    val code: Int,
    override val message: String,
    /** The hash of the game that failed to load, when it is known. */
    val gameHash: String? = null,
) : Exception(message)

/** Why the running game has no working achievements. */
enum class RaLoadProblem {
    SIGNED_OUT,
    MODULE_MISSING,
    NO_CONNECTION,
    UNKNOWN_ROM,
    NO_ACHIEVEMENTS,
    FAILED,
    ;

    companion object {
        // Values from rc_error.h and the HTTP results in omni_ra_abi.h.
        private const val HTTP_CLIENT_ERROR = -1
        private const val HTTP_RETRYABLE_CLIENT_ERROR = -2
        private const val INVALID_JSON = -26
        private const val LOGIN_REQUIRED = -28
        private const val NO_GAME_LOADED = -29
        private const val NO_RESPONSE = -32
        private const val ACCESS_DENIED = -33
        private const val INVALID_CREDENTIALS = -34
        private const val EXPIRED_TOKEN = -35

        fun of(error: Throwable?): RaLoadProblem =
            when ((error as? RaApiException)?.code) {
                // Error pages from a proxy or a busy server are not valid JSON.
                HTTP_CLIENT_ERROR, HTTP_RETRYABLE_CLIENT_ERROR, INVALID_JSON, NO_RESPONSE -> NO_CONNECTION
                LOGIN_REQUIRED, ACCESS_DENIED, INVALID_CREDENTIALS, EXPIRED_TOKEN -> SIGNED_OUT
                NO_GAME_LOADED -> UNKNOWN_ROM
                else -> FAILED
            }
    }
}

/** What happened when the running game's achievements were loaded. */
data class RaLoadStatus(
    val consoleId: Int = 0,
    val attempts: Int = 0,
    val loading: Boolean = false,
    val problem: RaLoadProblem? = null,
    /** After a [RaLoadProblem.NO_CONNECTION], whether it is tried again without the player's help. */
    val willRetry: Boolean = false,
    val errorCode: Int? = null,
    val errorMessage: String? = null,
    val gameId: Int = 0,
    val hash: String? = null,
    val achievements: Int = 0,
    val unsupported: Int = 0,
) {
    /** Technical details for a bug report. Always in English. */
    fun describe(): String =
        buildString {
            val result =
                when {
                    problem != null -> problem.name
                    loading -> "LOADING"
                    gameId != 0 -> "LOADED"
                    else -> "NOT STARTED"
                }
            appendLine("Load result: $result")
            errorCode?.let { appendLine("Error code: $it") }
            errorMessage?.let { appendLine("Error: $it") }
            appendLine("Attempts: $attempts")
            appendLine("Console ID: $consoleId")
            appendLine("Game ID: $gameId")
            appendLine("ROM hash: ${hash ?: "unknown"}")
            append("Achievements: $achievements ($unsupported unsupported)")
        }
}

/** Loads the running game's achievements, and keeps trying while the server can't be reached. */
class RaGameLoader(
    private val report: (RaLoadStatus) -> Unit,
    /** Returns once the device is online again after being offline. */
    private val awaitConnectionReturned: suspend () -> Unit,
    private val retryDelaysMs: List<Long> = listOf(5_000L, 15_000L, 60_000L),
) {
    /**
     * Waits for the first frame and maps the memory before loading. While loading, rcheevos turns
     * off every achievement that reads an address it can't read yet.
     *
     * Null when the achievements can't be loaded.
     */
    suspend fun load(
        consoleId: Int,
        awaitFirstFrame: suspend () -> Unit,
        mapMemory: () -> Unit,
        loadGame: suspend () -> Result<RaGameInfo>,
        summary: () -> RaUserGameSummary?,
    ): RaGameInfo? {
        report(RaLoadStatus(consoleId = consoleId, loading = true))
        awaitFirstFrame()
        var attempts = 0
        while (true) {
            attempts++
            mapMemory()
            val result = loadGame()
            val game = result.getOrNull()
            if (game != null) {
                report(loaded(consoleId, attempts, game, summary()))
                return game
            }
            val error = result.exceptionOrNull()
            if (error is CancellationException) throw error
            val problem = RaLoadProblem.of(error)
            val retry = problem == RaLoadProblem.NO_CONNECTION
            report(
                RaLoadStatus(
                    consoleId = consoleId,
                    attempts = attempts,
                    problem = problem,
                    willRetry = retry,
                    errorCode = (error as? RaApiException)?.code,
                    errorMessage = error?.message,
                    hash = (error as? RaApiException)?.gameHash,
                ),
            )
            if (!retry) return null
            val delayMs = retryDelaysMs.getOrNull(attempts - 1)
            if (delayMs == null) {
                awaitConnectionReturned()
            } else {
                withTimeoutOrNull(delayMs) { awaitConnectionReturned() }
            }
        }
    }

    private fun loaded(
        consoleId: Int,
        attempts: Int,
        game: RaGameInfo,
        summary: RaUserGameSummary?,
    ): RaLoadStatus {
        val achievements = summary?.let { it.numCoreAchievements + it.numUnofficialAchievements } ?: 0
        return RaLoadStatus(
            consoleId = consoleId,
            attempts = attempts,
            problem = RaLoadProblem.NO_ACHIEVEMENTS.takeIf { summary != null && achievements == 0 },
            gameId = game.id,
            hash = game.hash,
            achievements = achievements,
            unsupported = summary?.numUnsupportedAchievements ?: 0,
        )
    }
}
