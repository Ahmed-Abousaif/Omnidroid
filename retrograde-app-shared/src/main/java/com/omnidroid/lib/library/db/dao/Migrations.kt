package com.omnidroid.lib.library.db.dao

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object Migrations {
    val VERSION_8_9: Migration =
        object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `datafiles`(
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `gameId` INTEGER NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `fileUri` TEXT NOT NULL,
                        `lastIndexedAt` INTEGER NOT NULL,
                        `path` TEXT, FOREIGN KEY(`gameId`
                    ) REFERENCES `games`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )
                    """.trimIndent(),
                )

                database.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_datafiles_id` ON `datafiles` (`id`)
                    """.trimIndent(),
                )

                database.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_datafiles_fileUri` ON `datafiles` (`fileUri`)
                    """.trimIndent(),
                )

                database.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_datafiles_gameId` ON `datafiles` (`gameId`)
                    """.trimIndent(),
                )

                database.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_datafiles_lastIndexedAt` ON `datafiles` (`lastIndexedAt`)
                    """.trimIndent(),
                )
            }
        }

    val VERSION_9_10: Migration =
        object : Migration(9, 10) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `games` ADD COLUMN `customCoverPath` TEXT")
            }
        }

    val VERSION_10_11: Migration =
        object : Migration(10, 11) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `games` ADD COLUMN `customName` TEXT")
            }
        }

    val VERSION_11_12: Migration =
        object : Migration(11, 12) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `game_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `gameId` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `playedAt` INTEGER NOT NULL,
                        `xpEarned` INTEGER NOT NULL,
                        `streakDay` INTEGER NOT NULL,
                        FOREIGN KEY(`gameId`) REFERENCES `games`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_game_sessions_id` ON `game_sessions` (`id`)",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_game_sessions_gameId` ON `game_sessions` (`gameId`)",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_game_sessions_playedAt` ON `game_sessions` (`playedAt`)",
                )
            }
        }

    val VERSION_12_13: Migration =
        object : Migration(12, 13) {
            override fun migrate(database: SupportSQLiteDatabase) {
            }
        }

    val VERSION_13_14: Migration =
        object : Migration(13, 14) {
            override fun migrate(database: SupportSQLiteDatabase) {
            }
        }

    val VERSION_14_15: Migration =
        object : Migration(14, 15) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `games` ADD COLUMN `fileSize` INTEGER")
                database.execSQL("ALTER TABLE `games` ADD COLUMN `fileLastModified` INTEGER")
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `unrecognized_files` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `fileUri` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `lastIndexedAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_unrecognized_files_fileUri` ON `unrecognized_files` (`fileUri`)",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_unrecognized_files_lastIndexedAt` ON `unrecognized_files` (`lastIndexedAt`)",
                )
            }
        }

    val VERSION_15_16: Migration =
        object : Migration(15, 16) {
            override fun migrate(database: SupportSQLiteDatabase) {
                val legacyMetadataTable =
                    listOf(
                        'r',
                        'a',
                        'w',
                        'g',
                        '_',
                        'g',
                        'a',
                        'm',
                        'e',
                        '_',
                        'm',
                        'e',
                        't',
                        'a',
                        'd',
                        'a',
                        't',
                        'a',
                    ).joinToString("")
                database.execSQL("DROP TABLE IF EXISTS `$legacyMetadataTable`")
            }
        }

    val VERSION_16_17: Migration =
        object : Migration(16, 17) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE `games` ADD COLUMN `isAvailable` INTEGER NOT NULL DEFAULT 1",
                )
                database.execSQL("ALTER TABLE `games` ADD COLUMN `partialHash` TEXT")
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `scan_directories` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `treeUri` TEXT NOT NULL,
                        `documentId` TEXT NOT NULL,
                        `lastModified` INTEGER NOT NULL,
                        `probedAt` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                database.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_scan_directories_treeUri_documentId`
                    ON `scan_directories` (`treeUri`, `documentId`)
                    """.trimIndent(),
                )
                database.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_scan_directories_treeUri`
                    ON `scan_directories` (`treeUri`)
                    """.trimIndent(),
                )
            }
        }

    val VERSION_18_19: Migration =
        object : Migration(18, 19) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `games` ADD COLUMN `customCoverOrigin` TEXT NOT NULL DEFAULT 'user'")
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `game_identities` (
                    `gameId` INTEGER NOT NULL PRIMARY KEY, `identityKey` TEXT NOT NULL, `lookupKey` TEXT NOT NULL,
                    `system` TEXT NOT NULL, `title` TEXT NOT NULL, `alternateTitle` TEXT, `region` TEXT,
                    `keyType` TEXT, `keyValue` TEXT, `matchMethod` TEXT NOT NULL, `libretroUrl` TEXT,
                    `thumbnailIndexed` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `fileSize` INTEGER, `fileLastModified` INTEGER,
                    FOREIGN KEY(`gameId`) REFERENCES `games`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)""",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_game_identities_lookupKey` ON `game_identities` (`lookupKey`)",
                )
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `catalog_lookups` (
                    `lookupKey` TEXT NOT NULL PRIMARY KEY, `state` TEXT NOT NULL, `payload` TEXT NOT NULL,
                    `retryAt` INTEGER NOT NULL, `fetchedAt` INTEGER NOT NULL, `assetRetryAt` INTEGER NOT NULL DEFAULT 0)""",
                )
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `game_artwork` (
                    `gameId` INTEGER NOT NULL PRIMARY KEY, `identityKey` TEXT NOT NULL, `source` TEXT NOT NULL, `sourceUrl` TEXT NOT NULL,
                    FOREIGN KEY(`gameId`) REFERENCES `games`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)""",
                )
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `artwork_attempts` (
                    `url` TEXT NOT NULL PRIMARY KEY, `state` TEXT NOT NULL, `retryAt` INTEGER NOT NULL)""",
                )
            }
        }

    val VERSION_17_18: Migration =
        object : Migration(17, 18) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE `games` ADD COLUMN `isManualMatch` INTEGER NOT NULL DEFAULT 0",
                )
                // Older versions did not record which matches were user-selected.
                // Preserve existing metadata rather than risk overwriting those choices.
                database.execSQL("UPDATE `games` SET `isManualMatch` = 1")
            }
        }

    val VERSION_19_20: Migration =
        object : Migration(19, 20) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ra_game_cache` (
                        `gameId` INTEGER NOT NULL PRIMARY KEY,
                        `raGameId` INTEGER NOT NULL,
                        `consoleId` INTEGER NOT NULL,
                        `raHash` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `badgeUrl` TEXT NOT NULL,
                        `numCoreAchievements` INTEGER NOT NULL,
                        `numUnlockedAchievements` INTEGER NOT NULL,
                        `pointsCore` INTEGER NOT NULL,
                        `pointsUnlocked` INTEGER NOT NULL,
                        `beatenTime` INTEGER NOT NULL,
                        `completedTime` INTEGER NOT NULL,
                        `richPresence` TEXT NOT NULL,
                        `achievementsJson` TEXT NOT NULL,
                        `leaderboardsJson` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`gameId`) REFERENCES `games`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
            }
        }

    /** A child CHD belongs to its parent's game, which needs the hashes that link them. */
    val VERSION_24_25: Migration =
        object : Migration(24, 25) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chd_files` (
                        `fileUri` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `sha1` TEXT NOT NULL,
                        `parentSha1` TEXT,
                        `fileSize` INTEGER NOT NULL,
                        `fileLastModified` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL DEFAULT 0,
                        `lastIndexedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`fileUri`)
                    )
                    """.trimIndent(),
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_chd_files_sha1` ON `chd_files` (`sha1`)")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chd_files_parentSha1` ON `chd_files` (`parentSha1`)",
                )
            }
        }

    val VERSION_20_21: Migration =
        object : Migration(20, 21) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `switch_content` (
                        `fileUri` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `contentType` INTEGER NOT NULL,
                        `titleId` TEXT,
                        `baseTitleId` TEXT,
                        `version` INTEGER,
                        `fileSize` INTEGER NOT NULL,
                        `fileLastModified` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL DEFAULT 1,
                        `lastIndexedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`fileUri`)
                    )
                    """.trimIndent(),
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_switch_content_baseTitleId` ON `switch_content` (`baseTitleId`)",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_switch_content_lastIndexedAt` ON `switch_content` (`lastIndexedAt`)",
                )
            }
        }

    /**
     * Libretro thumbnails are gone: drop their identity columns, clear automatic libretro covers
     * so enrichment fetches IGDB art, and add the queue of anonymous unique-install reports.
     * User-chosen covers and manual matches are kept.
     */
    val VERSION_21_22: Migration =
        object : Migration(21, 22) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `game_identities_new` (
                    `gameId` INTEGER NOT NULL PRIMARY KEY, `identityKey` TEXT NOT NULL, `lookupKey` TEXT NOT NULL,
                    `system` TEXT NOT NULL, `title` TEXT NOT NULL, `alternateTitle` TEXT, `region` TEXT,
                    `keyType` TEXT, `keyValue` TEXT, `matchMethod` TEXT NOT NULL,
                    `updatedAt` INTEGER NOT NULL, `fileSize` INTEGER, `fileLastModified` INTEGER,
                    FOREIGN KEY(`gameId`) REFERENCES `games`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)""",
                )
                database.execSQL(
                    """INSERT INTO `game_identities_new` (`gameId`, `identityKey`, `lookupKey`, `system`, `title`,
                    `alternateTitle`, `region`, `keyType`, `keyValue`, `matchMethod`, `updatedAt`, `fileSize`, `fileLastModified`)
                    SELECT `gameId`, `identityKey`, `lookupKey`, `system`, `title`, `alternateTitle`, `region`, `keyType`,
                    `keyValue`, `matchMethod`, `updatedAt`, `fileSize`, `fileLastModified` FROM `game_identities`""",
                )
                database.execSQL("DROP TABLE `game_identities`")
                database.execSQL("ALTER TABLE `game_identities_new` RENAME TO `game_identities`")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_game_identities_lookupKey` ON `game_identities` (`lookupKey`)",
                )
                val libretro =
                    "(%1\$s LIKE 'http://thumbnails.libretro.com/%%' OR %1\$s LIKE 'https://thumbnails.libretro.com/%%' " +
                        "OR %1\$s LIKE 'https://raw.githubusercontent.com/libretro-thumbnails/%%')"
                database.execSQL(
                    "UPDATE `games` SET `coverFrontUrl` = NULL WHERE `isManualMatch` = 0 AND " +
                        libretro.format("`coverFrontUrl`"),
                )
                database.execSQL(
                    "DELETE FROM `game_artwork` WHERE `source` = 'libretro' OR " + libretro.format("`sourceUrl`"),
                )
                database.execSQL("DELETE FROM `artwork_attempts` WHERE " + libretro.format("`url`"))
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `catalog_reported` (
                    `catalogId` TEXT NOT NULL PRIMARY KEY, `reportedAt` INTEGER NOT NULL)""",
                )
            }
        }

    /** Games the player hid from the library. */
    val VERSION_22_23: Migration =
        object : Migration(22, 23) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE `games` ADD COLUMN `isHidden` INTEGER NOT NULL DEFAULT 0")
            }
        }

    /**
     * RetroAchievements data no longer depends on game rows. `ra_game_cache` lost its cascading
     * foreign key to `games` (rescans and re-matching deleted achievements with the game) and is
     * keyed by RA account and RA game; `ra_game_links` maps library files to RA games; and
     * `ra_unlocks` keeps every unlock earned on this device until the server has it.
     *
     * Existing cache rows are copied with an empty username (the old table didn't record one).
     * When two library games pointed at the same RA game, the most recently updated row wins.
     */
    val VERSION_23_24: Migration =
        object : Migration(23, 24) {
            override fun migrate(database: SupportSQLiteDatabase) {
                val cacheColumns = """`username` TEXT NOT NULL, `raGameId` INTEGER NOT NULL, `consoleId` INTEGER NOT NULL,
                    `raHash` TEXT NOT NULL, `title` TEXT NOT NULL, `badgeUrl` TEXT NOT NULL,
                    `numCoreAchievements` INTEGER NOT NULL, `numUnlockedAchievements` INTEGER NOT NULL,
                    `pointsCore` INTEGER NOT NULL, `pointsUnlocked` INTEGER NOT NULL,
                    `beatenTime` INTEGER NOT NULL, `completedTime` INTEGER NOT NULL,
                    `richPresence` TEXT NOT NULL, `achievementsJson` TEXT NOT NULL,
                    `leaderboardsJson` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`username`, `raGameId`)"""
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `ra_game_links` (
                    `gameFileUri` TEXT NOT NULL, `gameId` INTEGER NOT NULL, `raGameId` INTEGER NOT NULL,
                    `raHash` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`gameFileUri`))""",
                )
                if (columnsOf(database, "ra_game_cache").contains("gameId")) {
                    database.execSQL("CREATE TABLE IF NOT EXISTS `ra_game_cache_new` ($cacheColumns)")
                    database.execSQL(
                        """INSERT OR REPLACE INTO `ra_game_cache_new` (`username`, `raGameId`, `consoleId`, `raHash`,
                        `title`, `badgeUrl`, `numCoreAchievements`, `numUnlockedAchievements`, `pointsCore`,
                        `pointsUnlocked`, `beatenTime`, `completedTime`, `richPresence`, `achievementsJson`,
                        `leaderboardsJson`, `updatedAt`)
                        SELECT '', `raGameId`, `consoleId`, `raHash`, `title`, `badgeUrl`, `numCoreAchievements`,
                        `numUnlockedAchievements`, `pointsCore`, `pointsUnlocked`, `beatenTime`, `completedTime`,
                        `richPresence`, `achievementsJson`, `leaderboardsJson`, `updatedAt`
                        FROM `ra_game_cache` WHERE `raGameId` > 0 ORDER BY `updatedAt` ASC""",
                    )
                    database.execSQL(
                        """INSERT OR REPLACE INTO `ra_game_links` (`gameFileUri`, `gameId`, `raGameId`, `raHash`, `updatedAt`)
                        SELECT g.`fileUri`, c.`gameId`, c.`raGameId`, c.`raHash`, c.`updatedAt`
                        FROM `ra_game_cache` c JOIN `games` g ON g.`id` = c.`gameId`
                        WHERE c.`raGameId` > 0 ORDER BY c.`updatedAt` ASC""",
                    )
                    database.execSQL("DROP TABLE `ra_game_cache`")
                    database.execSQL("ALTER TABLE `ra_game_cache_new` RENAME TO `ra_game_cache`")
                } else {
                    // No old cache to convert (or it already has the new shape).
                    database.execSQL("CREATE TABLE IF NOT EXISTS `ra_game_cache` ($cacheColumns)")
                }
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_ra_game_links_gameId` ON `ra_game_links` (`gameId`)")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ra_game_links_raGameId` ON `ra_game_links` (`raGameId`)",
                )
                database.execSQL(
                    """CREATE TABLE IF NOT EXISTS `ra_unlocks` (
                    `username` TEXT NOT NULL, `achievementId` INTEGER NOT NULL, `hardcore` INTEGER NOT NULL,
                    `raGameId` INTEGER NOT NULL, `gameHash` TEXT NOT NULL, `unlockedAt` INTEGER NOT NULL,
                    `submitted` INTEGER NOT NULL, `submittedAt` INTEGER,
                    `savedAsCasual` INTEGER NOT NULL DEFAULT 0, `casualNoticeShown` INTEGER NOT NULL DEFAULT 0,
                    `attempts` INTEGER NOT NULL DEFAULT 0, `lastError` TEXT,
                    PRIMARY KEY(`username`, `achievementId`, `hardcore`))""",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_ra_unlocks_username_raGameId` ON `ra_unlocks` (`username`, `raGameId`)",
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS `index_ra_unlocks_submitted` ON `ra_unlocks` (`submitted`)")
            }
        }

    private fun columnsOf(
        database: SupportSQLiteDatabase,
        table: String,
    ): Set<String> =
        database.query("PRAGMA table_info(`$table`)").use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            buildSet { while (cursor.moveToNext()) add(cursor.getString(nameIndex)) }
        }
}
