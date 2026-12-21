package com.omnidroid.lib.ra

import com.omnidroid.lib.library.db.entity.RaGameCache
import com.omnidroid.lib.library.db.entity.RaUnlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RaUnlockMergeTest {
    private fun cache(
        achievements: List<RaAchievementBucket>,
        core: Int = 0,
        unlocked: Int = 0,
        title: String = "Zelda",
        beaten: Long = 0L,
    ) = RaGameCache(
        username = "alice",
        raGameId = 1,
        consoleId = 5,
        raHash = "h",
        title = title,
        badgeUrl = "",
        numCoreAchievements = core,
        numUnlockedAchievements = unlocked,
        pointsCore = core * 10,
        pointsUnlocked = unlocked * 10,
        beatenTime = beaten,
        completedTime = 0L,
        richPresence = "",
        achievementsJson = RaUnlockMerge.encodeAchievements(achievements),
        leaderboardsJson = "[]",
        updatedAt = 1L,
    )

    @Test
    fun `unlocks are OR-ed and the earliest time wins`() {
        val merged =
            RaUnlockMerge
                .mergeAchievements(
                    stored = buckets(testAchievement(1, unlocked = 1, unlockTime = 50)),
                    incoming = buckets(testAchievement(1, unlocked = 2, unlockTime = 80)),
                ).single()
                .achievements
                .single()
        assertEquals(3, merged.unlocked)
        assertEquals(50L, merged.unlockTime)
    }

    @Test
    fun `an empty incoming list keeps the stored one`() {
        val stored = buckets(testAchievement(1, unlocked = 1, unlockTime = 50))
        assertEquals(stored, RaUnlockMerge.mergeAchievements(stored, emptyList()))
    }

    @Test
    fun `no summary and no achievements is no new information`() {
        val stored = cache(buckets(testAchievement(1, unlocked = 1, unlockTime = 5)), core = 4, unlocked = 1, beaten = 9)
        val merged = RaUnlockMerge.mergeCache(stored, cache(emptyList(), title = ""), incomingHasSummary = false)
        assertEquals(4, merged.numCoreAchievements)
        assertEquals(1, merged.numUnlockedAchievements)
        assertEquals("Zelda", merged.title)
        assertEquals(9L, merged.beatenTime)
    }

    @Test
    fun `server counts higher than local are kept`() {
        val stored = cache(buckets(testAchievement(1)), core = 4, unlocked = 0)
        val incoming = cache(buckets(testAchievement(1)), core = 4, unlocked = 3)
        assertEquals(3, RaUnlockMerge.mergeCache(stored, incoming, incomingHasSummary = true).numUnlockedAchievements)
    }

    @Test
    fun `unofficial achievements and warnings do not count`() {
        val incoming =
            cache(
                buckets(
                    testAchievement(1, unlocked = 1),
                    testAchievement(2, unlocked = 1, category = 2),
                ),
            )
        assertEquals(1, RaUnlockMerge.mergeCache(null, incoming, incomingHasSummary = false).numUnlockedAchievements)
    }

    @Test
    fun `display lays local unlocks over the cache and flags pending ones`() {
        val unlocks =
            listOf(
                RaUnlock("alice", 1, hardcore = true, raGameId = 1, gameHash = "h", unlockedAt = 70),
                RaUnlock(
                    "alice",
                    2,
                    hardcore = true,
                    raGameId = 1,
                    gameHash = "h",
                    unlockedAt = 60,
                    submitted = true,
                    savedAsCasual = true,
                ),
            )
        val display = RaUnlockMerge.display(buckets(testAchievement(1), testAchievement(2), testAchievement(3)), unlocks)
        val byId = display.buckets.single().achievements.associateBy { it.id }
        assertEquals(RaUnlockMerge.UNLOCKED_HARDCORE, byId.getValue(1).unlocked)
        assertEquals(RaUnlockMerge.UNLOCKED_SOFTCORE, byId.getValue(2).unlocked)
        assertEquals(0, byId.getValue(3).unlocked)
        assertEquals(setOf(1), display.pendingIds)
        assertEquals(2, display.numUnlocked)
        assertEquals(20, display.pointsUnlocked)
    }

    @Test
    fun `earliest ignores zero`() {
        assertEquals(5L, RaUnlockMerge.earliest(0L, 5L))
        assertEquals(5L, RaUnlockMerge.earliest(5L, 0L))
        assertEquals(3L, RaUnlockMerge.earliest(5L, 3L))
        assertEquals(0L, RaUnlockMerge.earliest(0L, 0L))
    }

    @Test
    fun `award requests and answers are recognised`() {
        val award =
            RaAwardRequests.parseRequest(
                "https://retroachievements.org/dorequest.php",
                "r=awardachievement&u=Alice&t=tok&a=123&h=1&m=abc&v=sig",
            )
        assertEquals(RaAwardRequests.Award("Alice", 123, true, "abc"), award)
        assertNull(RaAwardRequests.parseRequest("https://retroachievements.org/dorequest.php", "r=login2&u=Alice"))

        assertTrue(RaAwardRequests.parseResponse(200, """{"Success":true,"Score":5}""".toByteArray()).first)
        assertTrue(
            RaAwardRequests
                .parseResponse(200, """{"Success":false,"Error":"User already has this achievement unlocked in hardcore mode."}""".toByteArray())
                .first,
        )
        assertEquals(false to "Bad token", RaAwardRequests.parseResponse(200, """{"Success":false,"Error":"Bad token"}""".toByteArray()))
        assertEquals(false, RaAwardRequests.parseResponse(503, ByteArray(0)).first)
    }
}
