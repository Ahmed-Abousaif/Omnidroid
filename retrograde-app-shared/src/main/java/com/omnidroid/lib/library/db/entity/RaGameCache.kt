package com.omnidroid.lib.library.db.entity

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * The last RetroAchievements state seen for one RA game and one RA account.
 *
 * Keyed by `(username, raGameId)` and deliberately **not** linked to `games` by a foreign key:
 * rescans and re-matching delete and recreate game rows, and achievements must survive that.
 * [RaGameLink] maps library files to RA games.
 *
 * [username] is stored lower-case. Rows migrated from before version 24 have an empty username
 * because the old table did not record the account.
 */
@Entity(
    tableName = "ra_game_cache",
    primaryKeys = ["username", "raGameId"],
)
data class RaGameCache(
    val username: String,
    val raGameId: Int,
    val consoleId: Int,
    val raHash: String,
    val title: String,
    val badgeUrl: String,
    val numCoreAchievements: Int,
    val numUnlockedAchievements: Int,
    val pointsCore: Int,
    val pointsUnlocked: Int,
    val beatenTime: Long,
    val completedTime: Long,
    val richPresence: String,
    val achievementsJson: String,
    val leaderboardsJson: String,
    val updatedAt: Long,
)

/**
 * Which RA game a library file was identified as. Keyed by the file's URI, which survives a game
 * row being deleted and re-added; [gameId] is only the last row id seen, kept as a fallback.
 */
@Entity(
    tableName = "ra_game_links",
    indices = [Index("gameId"), Index("raGameId")],
)
data class RaGameLink(
    @PrimaryKey val gameFileUri: String,
    val gameId: Int,
    val raGameId: Int,
    val raHash: String,
    val updatedAt: Long,
)

@Dao
abstract class RaGameCacheDao {
    /**
     * The cache row for a library game, for [username] (lower-case) or, when signed out, any
     * account. Rows from before accounts were recorded (`username = ''`) count for every account,
     * but a row for the account itself wins.
     */
    @Query(
        """
        SELECT c.* FROM ra_game_cache c
        JOIN ra_game_links l ON l.raGameId = c.raGameId
        WHERE (l.gameFileUri = :fileUri OR l.gameId = :gameId)
          AND (:username IS NULL OR c.username = :username OR c.username = '')
        ORDER BY (l.gameFileUri = :fileUri) DESC, (c.username = :username) DESC, c.updatedAt DESC
        LIMIT 1
        """,
    )
    abstract fun observeForGame(
        gameId: Int,
        fileUri: String,
        username: String?,
    ): Flow<RaGameCache?>

    @Query(
        """
        SELECT c.* FROM ra_game_cache c
        JOIN ra_game_links l ON l.raGameId = c.raGameId
        WHERE (l.gameFileUri = :fileUri OR l.gameId = :gameId)
          AND (:username IS NULL OR c.username = :username OR c.username = '')
        ORDER BY (l.gameFileUri = :fileUri) DESC, (c.username = :username) DESC, c.updatedAt DESC
        LIMIT 1
        """,
    )
    abstract suspend fun getForGame(
        gameId: Int,
        fileUri: String,
        username: String?,
    ): RaGameCache?

    @Query("SELECT * FROM ra_game_cache ORDER BY updatedAt DESC")
    abstract fun observeAll(): Flow<List<RaGameCache>>

    @Query("SELECT * FROM ra_game_cache WHERE username = :username AND raGameId = :raGameId LIMIT 1")
    abstract suspend fun get(
        username: String,
        raGameId: Int,
    ): RaGameCache?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsert(entry: RaGameCache)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertLink(link: RaGameLink)

    @Query("SELECT * FROM ra_game_links")
    abstract fun observeLinks(): Flow<List<RaGameLink>>

    @Query("SELECT * FROM ra_game_links WHERE gameFileUri = :fileUri LIMIT 1")
    abstract suspend fun getLink(fileUri: String): RaGameLink?

    /** Writes [merge] applied to the stored row, so the read and the write cannot interleave. */
    @Transaction
    open suspend fun mergeAndUpsert(
        incoming: RaGameCache,
        link: RaGameLink,
        merge: (stored: RaGameCache?, incoming: RaGameCache) -> RaGameCache,
    ): RaGameCache {
        val merged = merge(get(incoming.username, incoming.raGameId), incoming)
        upsert(merged)
        upsertLink(link)
        return merged
    }
}
