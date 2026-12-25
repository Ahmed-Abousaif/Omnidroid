package com.omnidroid.lib.library.db.entity

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * One achievement unlock earned on this device, kept until the RetroAchievements server has
 * accepted it and afterwards as a local record, so it can never be forgotten.
 *
 * [hardcore] is the mode the unlock was earned in. A Hardcore unlock that missed the server is
 * resubmitted later as Casual (delayed unlocks are never sent as Hardcore); [savedAsCasual] records
 * that, and [casualNoticeShown] that the player was told.
 */
@Entity(
    tableName = "ra_unlocks",
    primaryKeys = ["username", "achievementId", "hardcore"],
    indices = [Index("username", "raGameId"), Index("submitted")],
)
data class RaUnlock(
    /** Lower-case RA username. */
    val username: String,
    val achievementId: Int,
    val hardcore: Boolean,
    val raGameId: Int,
    val gameHash: String,
    /** Unix seconds. */
    val unlockedAt: Long,
    val submitted: Boolean = false,
    val submittedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val savedAsCasual: Boolean = false,
    @ColumnInfo(defaultValue = "0") val casualNoticeShown: Boolean = false,
    @ColumnInfo(defaultValue = "0") val attempts: Int = 0,
    val lastError: String? = null,
)

@Dao
abstract class RaUnlockDao {
    @Query("SELECT * FROM ra_unlocks WHERE username = :username AND achievementId = :achievementId AND hardcore = :hardcore")
    abstract suspend fun get(
        username: String,
        achievementId: Int,
        hardcore: Boolean,
    ): RaUnlock?

    @Query("SELECT * FROM ra_unlocks WHERE username = :username AND raGameId = :raGameId")
    abstract suspend fun forGame(
        username: String,
        raGameId: Int,
    ): List<RaUnlock>

    @Query("SELECT * FROM ra_unlocks WHERE (:username IS NULL OR username = :username) AND raGameId = :raGameId")
    abstract fun observeForGame(
        username: String?,
        raGameId: Int,
    ): Flow<List<RaUnlock>>

    @Query("SELECT * FROM ra_unlocks WHERE (:username IS NULL OR username = :username)")
    abstract fun observeAll(username: String?): Flow<List<RaUnlock>>

    @Query(
        "SELECT * FROM ra_unlocks WHERE username = :username AND submitted = 0 AND attempts < :maxAttempts " +
            "ORDER BY unlockedAt",
    )
    abstract suspend fun pending(
        username: String,
        maxAttempts: Int = MAX_ATTEMPTS,
    ): List<RaUnlock>

    @Query("SELECT * FROM ra_unlocks WHERE username = :username AND savedAsCasual = 1 AND casualNoticeShown = 0")
    abstract suspend fun unannouncedCasualSaves(username: String): List<RaUnlock>

    @Query("UPDATE ra_unlocks SET casualNoticeShown = 1 WHERE username = :username AND savedAsCasual = 1")
    abstract suspend fun markCasualNoticeShown(username: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(unlock: RaUnlock)

    /**
     * Records an unlock the moment it triggers, before the engine submits it. An existing row is
     * kept (its submitted state and earliest time win); only a missing game id is filled in.
     */
    @Transaction
    open suspend fun recordTriggered(unlock: RaUnlock) {
        val existing = get(unlock.username, unlock.achievementId, unlock.hardcore)
        if (existing == null) {
            upsert(unlock)
            return
        }
        upsert(
            existing.copy(
                raGameId = existing.raGameId.takeIf { it != 0 } ?: unlock.raGameId,
                gameHash = existing.gameHash.ifBlank { unlock.gameHash },
                unlockedAt = minOf(existing.unlockedAt, unlock.unlockedAt),
            ),
        )
    }

    /**
     * The server accepted an award for [achievementId]. [acceptedHardcore] is the mode it was sent
     * in. Accepting a Casual award settles a Hardcore row too (as [RaUnlock.savedAsCasual]), and a
     * later Hardcore acceptance clears that flag again.
     */
    @Transaction
    open suspend fun markAccepted(
        username: String,
        achievementId: Int,
        acceptedHardcore: Boolean,
        gameHash: String,
        raGameId: Int,
        nowSeconds: Long,
        unlockedAtSeconds: Long = nowSeconds,
    ) {
        val sameMode = get(username, achievementId, acceptedHardcore)
        if (sameMode == null) {
            upsert(
                RaUnlock(
                    username = username,
                    achievementId = achievementId,
                    hardcore = acceptedHardcore,
                    raGameId = raGameId,
                    gameHash = gameHash,
                    unlockedAt = unlockedAtSeconds,
                    submitted = true,
                    submittedAt = nowSeconds,
                ),
            )
        } else {
            upsert(
                sameMode.copy(
                    submitted = true,
                    submittedAt = sameMode.submittedAt ?: nowSeconds,
                    savedAsCasual = false,
                    lastError = null,
                ),
            )
        }
        val otherRow = get(username, achievementId, hardcore = !acceptedHardcore)
        if (otherRow != null && !otherRow.submitted) {
            // A Hardcore unlock on the server covers Casual; a Casual one settles a delayed
            // Hardcore unlock, which is never sent as Hardcore.
            upsert(
                otherRow.copy(
                    submitted = true,
                    submittedAt = nowSeconds,
                    savedAsCasual = !acceptedHardcore,
                    lastError = null,
                ),
            )
        }
    }

    @Query(
        "UPDATE ra_unlocks SET attempts = attempts + 1, lastError = :error " +
            "WHERE username = :username AND achievementId = :achievementId AND hardcore = :hardcore",
    )
    abstract suspend fun markAttemptFailed(
        username: String,
        achievementId: Int,
        hardcore: Boolean,
        error: String?,
    )

    companion object {
        /** After this many rejected resubmissions an unlock stays local only. */
        const val MAX_ATTEMPTS = 5
    }
}
