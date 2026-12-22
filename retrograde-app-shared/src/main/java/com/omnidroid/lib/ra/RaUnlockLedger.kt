package com.omnidroid.lib.ra

import com.omnidroid.lib.library.db.entity.RaGameCache
import com.omnidroid.lib.library.db.entity.RaGameCacheDao
import com.omnidroid.lib.library.db.entity.RaGameLink
import com.omnidroid.lib.library.db.entity.RaUnlock
import com.omnidroid.lib.library.db.entity.RaUnlockDao
import kotlinx.serialization.json.Json
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Keeps RetroAchievements unlocks on this device, independent of the library's game rows:
 * records each unlock when it triggers, marks it submitted when the server accepts it, merges
 * new engine state into the cache without losing anything, and resubmits unlocks a previous
 * session never got to the server (as Casual, never Hardcore).
 */
class RaUnlockLedger(
    private val cacheDao: RaGameCacheDao,
    private val unlockDao: RaUnlockDao,
    private val engine: RetroAchievementsEngine,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val json = Json { encodeDefaults = true }

    /** Unlocks triggered in this process; the engine itself is still retrying those. */
    private val liveUnlocks: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun nowSeconds() = nowMillis() / 1000L

    suspend fun recordTriggered(
        username: String,
        achievementId: Int,
        hardcore: Boolean,
        raGameId: Int,
        gameHash: String,
    ) {
        val user = normalize(username)
        if (user.isEmpty() || achievementId <= 0 || achievementId >= RA_SERVER_WARNING_ID) return
        liveUnlocks += key(user, achievementId, hardcore)
        unlockDao.recordTriggered(
            RaUnlock(
                username = user,
                achievementId = achievementId,
                hardcore = hardcore,
                raGameId = raGameId,
                gameHash = gameHash,
                unlockedAt = nowSeconds(),
            ),
        )
    }

    suspend fun onAwardResult(
        result: RaAwardResult,
        raGameIdHint: Int,
    ) {
        val user = normalize(result.username)
        if (user.isEmpty()) return
        if (result.accepted) {
            unlockDao.markAccepted(
                username = user,
                achievementId = result.achievementId,
                acceptedHardcore = result.hardcore,
                gameHash = result.gameHash,
                raGameId = raGameIdHint,
                nowSeconds = nowSeconds(),
            )
        } else if (result.httpStatus == 200) {
            // A definite "no" from the server; network failures are retried and don't count.
            unlockDao.markAttemptFailed(user, result.achievementId, result.hardcore, result.error)
        }
    }

    /**
     * Writes the engine's current view of a game, merged into what is stored. When [fromServerLoad]
     * the engine state came straight from the server (a fresh game load), so unlocks it shows settle
     * matching local rows from earlier sessions.
     */
    suspend fun persistGameCache(
        username: String?,
        gameId: Int,
        gameFileUri: String,
        gameInfo: RaGameInfo,
        summary: RaUserGameSummary?,
        achievements: List<RaAchievementBucket>,
        leaderboards: List<RaLeaderboardBucket>,
        richPresence: String,
        fromServerLoad: Boolean,
    ): RaGameCache? {
        val user = normalize(username)
        if (gameInfo.id <= 0) return null
        val now = nowMillis()
        val incoming =
            RaGameCache(
                username = user,
                raGameId = gameInfo.id,
                consoleId = gameInfo.consoleId,
                raHash = gameInfo.hash,
                title = gameInfo.title,
                badgeUrl = gameInfo.badgeUrl,
                numCoreAchievements = summary?.numCoreAchievements ?: 0,
                numUnlockedAchievements = summary?.numUnlockedAchievements ?: 0,
                pointsCore = summary?.pointsCore ?: 0,
                pointsUnlocked = summary?.pointsUnlocked ?: 0,
                beatenTime = summary?.beatenTime ?: 0L,
                completedTime = summary?.completedTime ?: 0L,
                richPresence = richPresence,
                achievementsJson = json.encodeToString(achievements),
                leaderboardsJson = json.encodeToString(leaderboards),
                updatedAt = now,
            )
        val link =
            RaGameLink(
                gameFileUri = gameFileUri,
                gameId = gameId,
                raGameId = gameInfo.id,
                raHash = gameInfo.hash,
                updatedAt = now,
            )
        val hasSummary = summary != null && (summary.numCoreAchievements > 0 || summary.numUnlockedAchievements > 0)
        val merged =
            cacheDao.mergeAndUpsert(incoming, link) { stored, fresh ->
                RaUnlockMerge.mergeCache(stored, fresh, hasSummary)
            }
        if (fromServerLoad && user.isNotEmpty()) settleFromServer(user, gameInfo, achievements)
        return merged
    }

    private suspend fun settleFromServer(
        user: String,
        gameInfo: RaGameInfo,
        achievements: List<RaAchievementBucket>,
    ) {
        val serverFlags = achievements.flatMap { it.achievements }.associate { it.id to it.unlocked }
        for (row in unlockDao.forGame(user, gameInfo.id)) {
            if (row.submitted || key(user, row.achievementId, row.hardcore) in liveUnlocks) continue
            val flags = serverFlags[row.achievementId] ?: continue
            if (flags == 0) continue
            unlockDao.markAccepted(
                username = user,
                achievementId = row.achievementId,
                acceptedHardcore = (flags and RaUnlockMerge.UNLOCKED_HARDCORE) != 0,
                gameHash = row.gameHash.ifBlank { gameInfo.hash },
                raGameId = gameInfo.id,
                nowSeconds = nowSeconds(),
                unlockedAtSeconds = row.unlockedAt,
            )
        }
    }

    data class ResubmitOutcome(
        val submitted: Int = 0,
        val failed: Int = 0,
        /** The module can't resubmit (pre-1.1 `libomnidroid_ra.so`); unlocks stay pending. */
        val unsupported: Boolean = false,
    )

    /** Sends unlocks from earlier sessions that the server never accepted. Always as Casual. */
    suspend fun resubmitPending(username: String?): ResubmitOutcome {
        val user = normalize(username)
        if (user.isEmpty()) return ResubmitOutcome()
        val pending =
            unlockDao
                .pending(user)
                .filter { key(user, it.achievementId, it.hardcore) !in liveUnlocks }
                // One request per achievement: a Casual acceptance also settles the Hardcore row.
                .distinctBy { it.achievementId }
        if (pending.isEmpty()) return ResubmitOutcome()
        if (!engine.supportsDelayedUnlocks()) return ResubmitOutcome(unsupported = true)
        var submitted = 0
        var failed = 0
        for (row in pending) {
            val seconds = (nowSeconds() - row.unlockedAt).coerceAtLeast(0L)
            val result = engine.submitDelayedUnlock(row.achievementId, row.gameHash, seconds)
            if (result.isSuccess) {
                unlockDao.markAccepted(
                    username = user,
                    achievementId = row.achievementId,
                    acceptedHardcore = false,
                    gameHash = row.gameHash,
                    raGameId = row.raGameId,
                    nowSeconds = nowSeconds(),
                    unlockedAtSeconds = row.unlockedAt,
                )
                submitted++
            } else {
                val err = result.exceptionOrNull()
                if (err is RaDelayedUnlockUnsupportedException) {
                    return ResubmitOutcome(submitted, failed, unsupported = true)
                }
                unlockDao.markAttemptFailed(user, row.achievementId, row.hardcore, err?.message)
                failed++
            }
        }
        return ResubmitOutcome(submitted, failed)
    }

    /**
     * How many Hardcore unlocks were saved as Casual since the player was last told, marking them
     * told. The caller shows "Earned offline, saved as Casual" once when this is above zero.
     */
    suspend fun takeCasualSaveNotice(username: String?): Int {
        val user = normalize(username)
        if (user.isEmpty()) return 0
        val count = unlockDao.unannouncedCasualSaves(user).size
        if (count > 0) unlockDao.markCasualNoticeShown(user)
        return count
    }

    companion object {
        fun normalize(username: String?): String = username?.trim()?.lowercase(Locale.ROOT).orEmpty()

        private fun key(
            user: String,
            achievementId: Int,
            hardcore: Boolean,
        ) = "$user:$achievementId:$hardcore"
    }
}
