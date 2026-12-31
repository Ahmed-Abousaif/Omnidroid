/*
 * RetrogradeDatabase.kt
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

package com.omnidroid.lib.library.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import com.omnidroid.lib.library.db.dao.CatalogDao
import com.omnidroid.lib.library.db.dao.ChdFileDao
import com.omnidroid.lib.library.db.dao.DataFileDao
import com.omnidroid.lib.library.db.dao.GameDao
import com.omnidroid.lib.library.db.dao.GameSearchDao
import com.omnidroid.lib.library.db.dao.GameSessionDao
import com.omnidroid.lib.library.db.dao.Migrations
import com.omnidroid.lib.library.db.dao.ScanDirectoryDao
import com.omnidroid.lib.library.db.dao.SwitchContentDao
import com.omnidroid.lib.library.db.dao.UnrecognizedFileDao
import com.omnidroid.lib.library.db.entity.ArtworkAttempt
import com.omnidroid.lib.library.db.entity.CatalogLookup
import com.omnidroid.lib.library.db.entity.CatalogReported
import com.omnidroid.lib.library.db.entity.ChdFile
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.db.entity.GameArtwork
import com.omnidroid.lib.library.db.entity.GameIdentity
import com.omnidroid.lib.library.db.entity.GameSession
import com.omnidroid.lib.library.db.entity.RaGameCache
import com.omnidroid.lib.library.db.entity.RaGameCacheDao
import com.omnidroid.lib.library.db.entity.RaGameLink
import com.omnidroid.lib.library.db.entity.RaUnlock
import com.omnidroid.lib.library.db.entity.RaUnlockDao
import com.omnidroid.lib.library.db.entity.ScanDirectory
import com.omnidroid.lib.library.db.entity.SwitchContentFile
import com.omnidroid.lib.library.db.entity.UnrecognizedFile

@Database(
    entities = [
        Game::class,
        DataFile::class,
        GameSession::class,
        UnrecognizedFile::class,
        ScanDirectory::class,
        GameIdentity::class,
        CatalogLookup::class,
        GameArtwork::class,
        ArtworkAttempt::class,
        CatalogReported::class,
        RaGameCache::class,
        RaGameLink::class,
        RaUnlock::class,
        SwitchContentFile::class,
        ChdFile::class,
    ],
    version = 25,
    exportSchema = true,
)
abstract class RetrogradeDatabase : RoomDatabase() {
    companion object {
        const val DB_NAME = "retrograde"

        /** Every migration, oldest first. Shared by the app and the migration test. */
        val MIGRATIONS: Array<Migration> =
            arrayOf(
                GameSearchDao.MIGRATION,
                Migrations.VERSION_8_9,
                Migrations.VERSION_9_10,
                Migrations.VERSION_10_11,
                Migrations.VERSION_11_12,
                Migrations.VERSION_12_13,
                Migrations.VERSION_13_14,
                Migrations.VERSION_14_15,
                Migrations.VERSION_15_16,
                Migrations.VERSION_16_17,
                Migrations.VERSION_17_18,
                Migrations.VERSION_18_19,
                Migrations.VERSION_19_20,
                Migrations.VERSION_20_21,
                Migrations.VERSION_21_22,
                Migrations.VERSION_22_23,
                Migrations.VERSION_23_24,
                Migrations.VERSION_24_25,
            )
    }

    abstract fun gameDao(): GameDao

    abstract fun dataFileDao(): DataFileDao

    abstract fun gameSessionDao(): GameSessionDao

    abstract fun unrecognizedFileDao(): UnrecognizedFileDao

    abstract fun scanDirectoryDao(): ScanDirectoryDao

    abstract fun catalogDao(): CatalogDao

    abstract fun raGameCacheDao(): RaGameCacheDao

    abstract fun raUnlockDao(): RaUnlockDao

    abstract fun switchContentDao(): SwitchContentDao

    abstract fun chdFileDao(): ChdFileDao

    fun gameSearchDao() = GameSearchDao(gameSearchDaoInternal())

    protected abstract fun gameSearchDaoInternal(): GameSearchDao.Internal
}
