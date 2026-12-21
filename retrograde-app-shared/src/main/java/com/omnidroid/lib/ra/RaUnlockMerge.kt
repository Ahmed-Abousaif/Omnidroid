package com.omnidroid.lib.ra

import com.omnidroid.lib.library.db.entity.RaGameCache
import com.omnidroid.lib.library.db.entity.RaUnlock
import kotlinx.serialization.json.Json

/**
 * Rules for combining RetroAchievements state from the server, the stored cache and unlocks
 * recorded on this device:
 * - an unlock is never taken back (unlocked flags are OR-ed),
 * - the earliest unlock time wins,
 * - an empty achievement list or a missing summary is "no new information", not zero.
 */
object RaUnlockMerge {
    const val UNLOCKED_SOFTCORE = 1
    const val UNLOCKED_HARDCORE = 2
    const val CATEGORY_CORE = 1
    private const val STATE_UNLOCKED = 2

    private val json = Json { ignoreUnknownKeys = true }

    fun decodeAchievements(raw: String): List<RaAchievementBucket> =
        runCatching { json.decodeFromString<List<RaAchievementBucket>>(raw) }.getOrDefault(emptyList())

    fun encodeAchievements(buckets: List<RaAchievementBucket>): String = json.encodeToString(buckets)

    fun decodeLeaderboards(raw: String): List<RaLeaderboardBucket> =
        runCatching { json.decodeFromString<List<RaLeaderboardBucket>>(raw) }.getOrDefault(emptyList())

    /** The incoming list decides which achievements exist; the stored list can only add unlocks. */
    fun mergeAchievements(
        stored: List<RaAchievementBucket>,
        incoming: List<RaAchievementBucket>,
    ): List<RaAchievementBucket> {
        if (incoming.none { it.achievements.isNotEmpty() }) return stored
        val storedById = stored.flatMap { it.achievements }.associateBy { it.id }
        return incoming.map { bucket ->
            bucket.copy(
                achievements =
                    bucket.achievements.map { ach ->
                        val old = storedById[ach.id]
                        if (old == null) ach else withUnlock(ach, old.unlocked, old.unlockTime)
                    },
            )
        }
    }

    /** Merges a freshly built cache row into the stored one. */
    fun mergeCache(
        stored: RaGameCache?,
        incoming: RaGameCache,
        incomingHasSummary: Boolean,
    ): RaGameCache {
        val incomingAchievements = decodeAchievements(incoming.achievementsJson)
        val hasAchievements = incomingAchievements.any { it.achievements.isNotEmpty() }
        val hasInfo = incomingHasSummary || hasAchievements
        if (stored == null) {
            return if (hasInfo) recount(incoming, incomingAchievements, incomingHasSummary) else incoming
        }
        val merged = mergeAchievements(decodeAchievements(stored.achievementsJson), incomingAchievements)
        val leaderboardsJson =
            if (decodeLeaderboards(incoming.leaderboardsJson).any { it.leaderboards.isNotEmpty() }) {
                incoming.leaderboardsJson
            } else {
                stored.leaderboardsJson
            }
        val base =
            stored.copy(
                consoleId = incoming.consoleId.takeIf { it != 0 } ?: stored.consoleId,
                raHash = incoming.raHash.ifBlank { stored.raHash },
                title = incoming.title.ifBlank { stored.title },
                badgeUrl = incoming.badgeUrl.ifBlank { stored.badgeUrl },
                richPresence = incoming.richPresence.ifBlank { stored.richPresence },
                leaderboardsJson = leaderboardsJson,
                achievementsJson = encodeAchievements(merged),
                beatenTime = earliest(stored.beatenTime, incoming.beatenTime),
                completedTime = earliest(stored.completedTime, incoming.completedTime),
                updatedAt = maxOf(stored.updatedAt, incoming.updatedAt),
            )
        if (!hasInfo) return base
        val numCore =
            if (incomingHasSummary && incoming.numCoreAchievements > 0) {
                incoming.numCoreAchievements
            } else {
                stored.numCoreAchievements
            }
        val pointsCore =
            if (incomingHasSummary && incoming.pointsCore > 0) incoming.pointsCore else stored.pointsCore
        val withTotals = base.copy(numCoreAchievements = numCore, pointsCore = pointsCore)
        val counted = countCoreUnlocks(merged)
        return withTotals.copy(
            numUnlockedAchievements =
                maxOf(
                    if (incomingHasSummary) incoming.numUnlockedAchievements else 0,
                    counted?.first ?: stored.numUnlockedAchievements,
                ),
            pointsUnlocked =
                maxOf(
                    if (incomingHasSummary) incoming.pointsUnlocked else 0,
                    counted?.second ?: stored.pointsUnlocked,
                ),
        )
    }

    /** What screens show: the cache with this device's unlocks laid over it. */
    data class Display(
        val buckets: List<RaAchievementBucket>,
        /** Unlocked here but not yet accepted by the server. */
        val pendingIds: Set<Int>,
        val numUnlocked: Int,
        val pointsUnlocked: Int,
    )

    fun display(
        buckets: List<RaAchievementBucket>,
        unlocks: List<RaUnlock>,
        cachedNumUnlocked: Int = 0,
        cachedPointsUnlocked: Int = 0,
    ): Display {
        val byId = unlocks.groupBy { it.achievementId }
        val pending = HashSet<Int>()
        val overlaid =
            buckets.map { bucket ->
                bucket.copy(
                    achievements =
                        bucket.achievements.map { ach ->
                            val rows = byId[ach.id] ?: return@map ach
                            if (rows.any { !it.submitted }) pending += ach.id
                            rows.fold(ach) { acc, row -> withUnlock(acc, unlockFlag(row), row.unlockedAt) }
                        },
                )
            }
        val counted = countCoreUnlocks(overlaid)
        return Display(
            buckets = overlaid,
            pendingIds = pending,
            numUnlocked = maxOf(cachedNumUnlocked, counted?.first ?: 0),
            pointsUnlocked = maxOf(cachedPointsUnlocked, counted?.second ?: 0),
        )
    }

    /** How the server holds (or will hold) a recorded unlock. Delayed Hardcore unlocks end up Casual. */
    fun unlockFlag(row: RaUnlock): Int = if (row.hardcore && !row.savedAsCasual) UNLOCKED_HARDCORE else UNLOCKED_SOFTCORE

    private fun withUnlock(
        ach: RaAchievement,
        flag: Int,
        time: Long,
    ): RaAchievement {
        if (flag == 0) return ach
        val unlocked = ach.unlocked or flag
        val newlyUnlocked = ach.unlocked == 0
        return ach.copy(
            unlocked = unlocked,
            unlockTime = earliest(ach.unlockTime, time),
            state = if (newlyUnlocked) STATE_UNLOCKED else ach.state,
            measuredPercent = if (newlyUnlocked) 100f else ach.measuredPercent,
        )
    }

    private fun recount(
        incoming: RaGameCache,
        achievements: List<RaAchievementBucket>,
        hasSummary: Boolean,
    ): RaGameCache {
        val counted = countCoreUnlocks(achievements) ?: return incoming
        return incoming.copy(
            numUnlockedAchievements =
                maxOf(if (hasSummary) incoming.numUnlockedAchievements else 0, counted.first),
            pointsUnlocked = maxOf(if (hasSummary) incoming.pointsUnlocked else 0, counted.second),
        )
    }

    /** (unlocked count, unlocked points) over core achievements, or null if the list is empty. */
    private fun countCoreUnlocks(buckets: List<RaAchievementBucket>): Pair<Int, Int>? {
        val core =
            buckets
                .flatMap { it.achievements }
                .distinctBy { it.id }
                .filter { it.category == CATEGORY_CORE && it.id < RA_SERVER_WARNING_ID }
        if (core.isEmpty()) return null
        val unlocked = core.filter { it.unlocked != 0 }
        return unlocked.size to unlocked.sumOf { it.points }
    }

    /** The earlier of two times, ignoring zero ("never"). */
    fun earliest(
        a: Long,
        b: Long,
    ): Long =
        when {
            a <= 0L -> maxOf(b, 0L)
            b <= 0L -> a
            else -> minOf(a, b)
        }
}
