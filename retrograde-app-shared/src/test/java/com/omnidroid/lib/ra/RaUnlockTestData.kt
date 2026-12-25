package com.omnidroid.lib.ra

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game

internal fun inMemoryDatabase(): RetrogradeDatabase =
    Room
        .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RetrogradeDatabase::class.java)
        .allowMainThreadQueries()
        .build()

internal fun testGame(
    fileUri: String = "content://roms/zelda.gba",
    id: Int = 0,
) = Game(
    id = id,
    fileName = fileUri.substringAfterLast('/'),
    fileUri = fileUri,
    title = "Zelda",
    systemId = "gba",
    developer = null,
    coverFrontUrl = null,
    lastIndexedAt = 1L,
)

internal fun testAchievement(
    id: Int,
    unlocked: Int = 0,
    unlockTime: Long = 0L,
    points: Int = 10,
    category: Int = RaUnlockMerge.CATEGORY_CORE,
) = RaAchievement(
    id = id,
    title = "Achievement $id",
    description = "Do thing $id",
    points = points,
    unlockTime = unlockTime,
    measuredPercent = 0f,
    measuredProgress = "",
    rarity = 0f,
    rarityHardcore = 0f,
    state = if (unlocked != 0) 2 else 1,
    category = category,
    bucket = 0,
    unlocked = unlocked,
    type = 0,
    badgeName = "",
    badgeUrl = "",
    badgeLockedUrl = "",
)

internal fun buckets(vararg achievements: RaAchievement) =
    listOf(RaAchievementBucket(subsetId = 0, bucketType = 0, label = "All", achievements = achievements.toList()))

internal val TEST_RA_GAME =
    RaGameInfo(id = 668, consoleId = 5, title = "Zelda RA", hash = "abc123", badgeName = "", badgeUrl = "b")

internal fun summary(
    core: Int,
    unlocked: Int,
    pointsCore: Int = core * 10,
    pointsUnlocked: Int = unlocked * 10,
) = RaUserGameSummary(
    numCoreAchievements = core,
    numUnofficialAchievements = 0,
    numUnlockedAchievements = unlocked,
    numUnsupportedAchievements = 0,
    pointsCore = pointsCore,
    pointsUnlocked = pointsUnlocked,
    beatenTime = 0L,
    completedTime = 0L,
)

/** Records delayed submissions; answers with [answer]. */
internal class FakeDelayedUnlockEngine(
    private val supported: Boolean = true,
    var answer: (Int) -> Result<Unit> = { Result.success(Unit) },
) : RetroAchievementsEngine by NoopRetroAchievementsEngine() {
    data class Submission(
        val achievementId: Int,
        val gameHash: String,
        val secondsSinceUnlock: Long,
    )

    val submissions = mutableListOf<Submission>()

    override fun supportsDelayedUnlocks(): Boolean = supported

    override suspend fun submitDelayedUnlock(
        achievementId: Int,
        gameHash: String,
        secondsSinceUnlock: Long,
    ): Result<Unit> {
        if (!supported) return Result.failure(RaDelayedUnlockUnsupportedException())
        submissions += Submission(achievementId, gameHash, secondsSinceUnlock)
        return answer(achievementId)
    }
}
