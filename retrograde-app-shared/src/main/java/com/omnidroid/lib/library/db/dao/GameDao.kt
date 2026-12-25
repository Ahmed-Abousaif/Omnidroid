/*
 * GameDao.kt
 *
 * Copyright (C) 2017 Retrograde Project
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.omnidroid.lib.library.db.dao

import com.omnidroid.lib.library.db.entity.GameSession
import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Update
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.sqlite.db.SupportSQLiteQuery
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.flow.Flow

@Dao
interface GameDao {
    @Query("SELECT * FROM games WHERE id = :id")
    suspend fun selectById(id: Int): Game?

    @Query("SELECT * FROM games WHERE id = :id")
    fun selectByIdBlocking(id: Int): Game?

    @Query("SELECT * FROM games WHERE id = :id")
    fun observeById(id: Int): Flow<Game?>

    @Query("SELECT * FROM games")
    suspend fun selectAll(): List<Game>

    @Query("SELECT * FROM games")
    fun selectAllBlocking(): List<Game>

    @Query("SELECT * FROM games ORDER BY title ASC, id DESC LIMIT :limit OFFSET :offset")
    fun selectPage(
        offset: Int,
        limit: Int,
    ): List<Game>

    @Query("SELECT COUNT(*) FROM games")
    fun countAll(): Int

    @Query("SELECT * FROM games WHERE isAvailable = 0")
    fun selectUnavailable(): List<Game>

    @Query("UPDATE games SET isAvailable = 0 WHERE isAvailable = 1")
    fun markAllUnavailable()

    @Query("UPDATE games SET isAvailable = 0 WHERE id IN (:ids)")
    fun markUnavailable(ids: List<Int>)

    @Query("UPDATE games SET isAvailable = 1 WHERE id IN (:ids)")
    fun markAvailable(ids: List<Int>)

    @Query("DELETE FROM games WHERE isAvailable = 0")
    fun deleteUnavailable()

    @Query("SELECT COUNT(*) FROM games WHERE isAvailable = 0")
    fun countUnavailable(): Int

    @Query("SELECT * FROM games WHERE fileUri = :fileUri")
    fun selectByFileUri(fileUri: String): Game?

    @Query("SELECT * FROM games WHERE fileUri = :fileUri")
    suspend fun asyncSelectByFileUri(fileUri: String): Game?

    @Query("SELECT * FROM games WHERE fileName = :fileName")
    suspend fun selectByFileName(fileName: String): List<Game>

    @Query("SELECT * FROM games WHERE lastIndexedAt < :lastIndexedAt")
    fun selectByLastIndexedAtLessThan(lastIndexedAt: Long): List<Game>

    @Query(
        """
        SELECT * FROM games WHERE lastPlayedAt IS NOT NULL AND isFavorite = 0 AND isHidden = 0 ORDER BY lastPlayedAt DESC LIMIT :limit
        """,
    )
    fun selectFirstUnfavoriteRecents(limit: Int): Flow<List<Game>>

    @Query("SELECT * FROM games WHERE isFavorite = 1 AND isHidden = 0 ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun selectFirstFavoritesRecents(limit: Int): Flow<List<Game>>

    @Query("SELECT * FROM games WHERE lastPlayedAt IS NOT NULL AND isHidden = 0 ORDER BY lastPlayedAt DESC LIMIT :limit")
    suspend fun asyncSelectFirstRecents(limit: Int): List<Game>

    @Query("SELECT * FROM games WHERE isFavorite = 1 AND isHidden = 0 ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun selectFirstFavorites(limit: Int): Flow<List<Game>>

    @Query("SELECT * FROM games WHERE lastPlayedAt IS NULL AND isHidden = 0 LIMIT :limit")
    fun selectFirstNotPlayed(limit: Int): Flow<List<Game>>

    @Query("SELECT * FROM games WHERE lastPlayedAt IS NOT NULL AND isHidden = 0 ORDER BY lastPlayedAt DESC LIMIT 1")
    fun selectLastPlayed(): Flow<List<Game>>

    @Query("SELECT * FROM games WHERE isHidden = 1 ORDER BY title ASC")
    fun observeHidden(): Flow<List<Game>>

    @Query("UPDATE games SET isHidden = :hidden WHERE id = :id")
    suspend fun setHidden(
        id: Int,
        hidden: Boolean,
    )

    // Player choices are written one column at a time, so a slow writer holding an older copy of the
    // row can't undo a newer choice.

    @Query("UPDATE games SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(
        id: Int,
        favorite: Boolean,
    )

    @Query("UPDATE games SET isFavorite = 1 WHERE id = :id")
    fun markFavorite(id: Int)

    @Query("UPDATE games SET customCoverPath = :path, customCoverOrigin = 'user' WHERE id = :id")
    suspend fun setCustomCover(
        id: Int,
        path: String,
    ): Int

    @Query("UPDATE games SET customCoverPath = NULL WHERE id = :id")
    suspend fun removeCustomCover(id: Int)

    /** Saves a cover found in the game file, unless the player picked one in the meantime. */
    @Query(
        "UPDATE games SET customCoverPath = :path, customCoverOrigin = 'embedded' " +
            "WHERE id = :id AND customCoverPath IS NULL",
    )
    suspend fun setEmbeddedCover(
        id: Int,
        path: String,
    ): Int

    @Query("UPDATE games SET customName = :name WHERE id = :id")
    suspend fun setCustomName(
        id: Int,
        name: String?,
    )

    @Query("UPDATE games SET developer = :developer WHERE id = :id")
    suspend fun setDeveloper(
        id: Int,
        developer: String,
    )

    @Query("UPDATE games SET developer = :developer WHERE id = :id AND (developer IS NULL OR TRIM(developer) = '')")
    suspend fun fillDeveloper(
        id: Int,
        developer: String,
    )

    @RawQuery(observedEntities = [Game::class, GameSession::class])
    fun selectPagedRaw(query: SupportSQLiteQuery): PagingSource<Int, Game>

    @Query("SELECT * FROM games WHERE isAvailable = 1 AND isHidden = 0 ORDER BY RANDOM() LIMIT 1")
    suspend fun selectRandom(): Game?

    @Query("SELECT * FROM games WHERE isFavorite = 1 AND isAvailable = 1 AND isHidden = 0 ORDER BY RANDOM() LIMIT 1")
    suspend fun selectRandomFavorite(): Game?

    @Query("SELECT * FROM games WHERE systemId IN (:systemIds) AND isAvailable = 1 AND isHidden = 0 ORDER BY RANDOM() LIMIT 1")
    suspend fun selectRandomBySystems(systemIds: List<String>): Game?

    @Query("SELECT DISTINCT systemId FROM games ORDER BY systemId ASC")
    suspend fun selectSystems(): List<String>

    @Query("SELECT * FROM games WHERE systemId = :systemId AND customCoverPath IS NULL")
    suspend fun selectBySystemMissingCustomCover(systemId: String): List<Game>

    @Query("SELECT count(*) count, systemId systemId FROM games WHERE isHidden = 0 GROUP BY systemId")
    fun selectSystemsWithCount(): Flow<List<SystemCount>>

    @Query("SELECT * FROM games WHERE systemId IN (:systemIds)")
    suspend fun selectBySystemIds(systemIds: List<String>): List<Game>

    @Query("DELETE FROM games WHERE systemId IN (:systemIds)")
    suspend fun deleteBySystemIds(systemIds: List<String>): Int

    @Insert
    fun insert(games: List<Game>): List<Long>

    @Delete
    fun delete(games: List<Game>)

    @Query("DELETE FROM games WHERE id = :id AND isManualMatch = 0")
    fun deleteAutomaticMatch(id: Int): Int

    /** Sets a user cover unless the game's cover was set or matched by hand. Returns 0 when nothing changed. */
    @Query(
        "UPDATE games SET customCoverPath = :path, customCoverOrigin = 'user' WHERE id = :id AND isManualMatch = 0 " +
            "AND (customCoverPath IS NULL OR customCoverOrigin = 'embedded')",
    )
    suspend fun setCoverIfAutomatic(
        id: Int,
        path: String,
    ): Int

    @Update
    suspend fun update(game: Game)

    @Query("UPDATE games SET lastPlayedAt = :lastPlayedAt WHERE id = :id")
    suspend fun updateLastPlayedAt(
        id: Int,
        lastPlayedAt: Long,
    )

    @Update
    fun update(games: List<Game>)

    @Query("SELECT * FROM game_artwork WHERE gameId = :gameId")
    fun selectedArtwork(gameId: Int): com.omnidroid.lib.library.db.entity.GameArtwork?

    /** Merge scan results with the latest user choices, not the scan's older snapshot. */
    @Transaction
    fun updateFromScan(scanned: Game) {
        val current = selectByIdBlocking(scanned.id) ?: return
        val selected = selectedArtwork(scanned.id)
        val keepSelected =
            selected != null &&
                selected.sourceUrl == current.coverFrontUrl &&
                current.systemId == scanned.systemId &&
                current.fileSize == scanned.fileSize &&
                current.fileLastModified == scanned.fileLastModified
        update(
            listOf(
                scanned.copy(
                    title = if (current.isManualMatch) current.title else scanned.title,
                    developer = if (current.isManualMatch) current.developer else scanned.developer,
                    coverFrontUrl =
                        if (current.isManualMatch ||
                            keepSelected
                        ) {
                            current.coverFrontUrl
                        } else {
                            scanned.coverFrontUrl
                        },
                    systemId = if (current.isManualMatch) current.systemId else scanned.systemId,
                    isManualMatch = current.isManualMatch,
                    customName = current.customName,
                    customCoverPath = current.customCoverPath,
                    customCoverOrigin = current.customCoverOrigin,
                    isFavorite = current.isFavorite,
                    isHidden = current.isHidden,
                    lastPlayedAt = current.lastPlayedAt,
                ),
            ),
        )
    }
}

data class SystemCount(
    val systemId: String,
    val count: Int,
)

enum class GameOrder(
    internal val sql: String,
) {
    TITLE("title ASC, id DESC"),
    RECENTLY_PLAYED("lastPlayedAt IS NULL, lastPlayedAt DESC, title ASC, id DESC"),
    FAVORITES_FIRST("isFavorite DESC, title ASC, id DESC"),
    CONSOLE("systemId ASC, title ASC, id DESC"),

    /** IDs grow as games are added. */
    RECENTLY_ADDED("id DESC"),
    MOST_PLAYED(
        "(SELECT COALESCE(SUM(durationMs), 0) FROM game_sessions WHERE gameId = games.id) DESC, title ASC, id DESC",
    ),
}

/**
 * Paged games, optionally narrowed to systems, favorites and a title search.
 * [systemOrder] ranks systems for [GameOrder.CONSOLE]; unlisted systems follow by id.
 */
fun GameDao.selectPaged(
    systemIds: List<String>? = null,
    favoritesOnly: Boolean = false,
    query: String = "",
    order: GameOrder = GameOrder.TITLE,
    systemOrder: List<String> = emptyList(),
): PagingSource<Int, Game> {
    val conditions = mutableListOf("isHidden = 0")
    val args = mutableListOf<Any>()
    if (favoritesOnly) conditions += "isFavorite = 1"
    if (systemIds != null) {
        conditions += "systemId IN (${systemIds.joinToString(",") { "?" }})"
        args.addAll(systemIds)
    }
    if (query.isNotEmpty()) {
        conditions += "(title LIKE '%' || ? || '%' OR customName LIKE '%' || ? || '%')"
        args += query
        args += query
    }
    val where = " WHERE " + conditions.joinToString(" AND ")
    val orderBy =
        if (order == GameOrder.CONSOLE && systemOrder.isNotEmpty()) {
            args.addAll(systemOrder)
            val ranks = systemOrder.indices.joinToString(" ") { "WHEN ? THEN $it" }
            "CASE systemId $ranks ELSE ${systemOrder.size} END, ${order.sql}"
        } else {
            order.sql
        }
    return selectPagedRaw(SimpleSQLiteQuery("SELECT * FROM games$where ORDER BY $orderBy", args.toTypedArray()))
}
