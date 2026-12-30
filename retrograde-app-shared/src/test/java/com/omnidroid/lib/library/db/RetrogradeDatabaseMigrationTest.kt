package com.omnidroid.lib.library.db

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.omnidroid.lib.library.db.dao.GameSearchDao
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Upgrades a real database through every migration, from the oldest exported schema (8) to the
 * current version, and lets Room validate the result. With destructive fallback limited to
 * downgrades, a gap or a wrong migration here would crash on update instead of wiping data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RetrogradeDatabaseMigrationTest {
    private lateinit var context: Context
    private val dbName = "migration-test.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun `migrations form one unbroken chain up to the current version`() {
        val migrations = RetrogradeDatabase.MIGRATIONS
        assertEquals(7, migrations.first().startVersion)
        migrations.toList().zipWithNext().forEach { (a, b) -> assertEquals(a.endVersion, b.startVersion) }
        assertEquals(25, migrations.last().endVersion)
    }

    @Test
    fun `every version from 8 upgrades to 25 and RA data survives 23 to 24`() =
        runBlocking {
            val helper = openAtVersion8()
            val db = helper.writableDatabase
            RetrogradeDatabase.MIGRATIONS.filter { it.startVersion in 8..22 }.forEach { it.migrate(db) }
            db.version = 23

            db.execSQL(
                "INSERT INTO games (id, fileName, fileUri, title, systemId, lastIndexedAt, isFavorite) " +
                    "VALUES (5, 'zelda.gba', 'content://roms/zelda.gba', 'Zelda', 'gba', 1, 0)",
            )
            insertV23Cache(db, gameId = 5, raGameId = 668, unlocked = 7, updatedAt = 100)
            db.execSQL(
                "INSERT INTO games (id, fileName, fileUri, title, systemId, lastIndexedAt, isFavorite) " +
                    "VALUES (6, 'zelda-rev1.gba', 'content://roms/zelda-rev1.gba', 'Zelda', 'gba', 1, 0)",
            )
            insertV23Cache(db, gameId = 6, raGameId = 668, unlocked = 9, updatedAt = 200)
            helper.close()

            val room =
                Room
                    .databaseBuilder(context, RetrogradeDatabase::class.java, dbName)
                    .addCallback(GameSearchDao.CALLBACK)
                    .addMigrations(*RetrogradeDatabase.MIGRATIONS)
                    .allowMainThreadQueries()
                    .build()
            try {
                // Opening runs 23 -> 25 and Room's schema validation.
                val fromFirstFile = room.raGameCacheDao().getForGame(5, "content://roms/zelda.gba", "alice")
                assertNotNull(fromFirstFile)
                assertEquals("", fromFirstFile!!.username)
                assertEquals(9, fromFirstFile.numUnlockedAchievements) // newest row wins
                assertNotNull(room.raGameCacheDao().getLink("content://roms/zelda-rev1.gba"))

                // The cache no longer cascades from games.
                room.openHelper.writableDatabase.execSQL("DELETE FROM games")
                assertNotNull(room.raGameCacheDao().get("", 668))
                assertEquals(0, room.raUnlockDao().pending("alice").size)
                assertEquals(0, room.chdFileDao().selectAll().size)
            } finally {
                room.close()
            }
        }

    private fun insertV23Cache(
        db: SupportSQLiteDatabase,
        gameId: Int,
        raGameId: Int,
        unlocked: Int,
        updatedAt: Long,
    ) {
        db.execSQL(
            "INSERT INTO ra_game_cache (gameId, raGameId, consoleId, raHash, title, badgeUrl, numCoreAchievements, " +
                "numUnlockedAchievements, pointsCore, pointsUnlocked, beatenTime, completedTime, richPresence, " +
                "achievementsJson, leaderboardsJson, updatedAt) VALUES " +
                "($gameId, $raGameId, 5, 'hash', 'Zelda RA', '', 20, $unlocked, 200, 70, 0, 0, '', '[]', '[]', $updatedAt)",
        )
    }

    /** A database exactly as Room created it at version 8, from the exported schema. */
    private fun openAtVersion8(): SupportSQLiteOpenHelper {
        val schemaFile =
            listOf(
                File("schemas/com.omnidroid.lib.library.db.RetrogradeDatabase/8.json"),
                File("retrograde-app-shared/schemas/com.omnidroid.lib.library.db.RetrogradeDatabase/8.json"),
            ).first { it.isFile }
        val database = Json.parseToJsonElement(schemaFile.readText()).jsonObject.getValue("database").jsonObject
        val statements =
            buildList {
                for (entity in database.getValue("entities").jsonArray) {
                    val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                    add(entity.jsonObject.sql("createSql", table))
                    entity.jsonObject["indices"]?.jsonArray?.forEach { add(it.jsonObject.sql("createSql", table)) }
                }
                database.getValue("setupQueries").jsonArray.forEach { add(it.jsonPrimitive.content) }
            }
        val config =
            SupportSQLiteOpenHelper.Configuration
                .builder(context)
                .name(dbName)
                .callback(
                    object : SupportSQLiteOpenHelper.Callback(8) {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            statements.forEach(db::execSQL)
                            GameSearchDao.MIGRATION.migrate(db)
                        }

                        override fun onUpgrade(
                            db: SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    },
                ).build()
        return FrameworkSQLiteOpenHelperFactory().create(config)
    }

    private fun JsonObject.sql(
        key: String,
        table: String,
    ) = getValue(key).jsonPrimitive.content.replace("\${TABLE_NAME}", table)
}
