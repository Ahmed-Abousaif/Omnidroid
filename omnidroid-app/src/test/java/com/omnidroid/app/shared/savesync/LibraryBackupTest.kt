package com.omnidroid.app.shared.savesync

import androidx.room.Room
import com.omnidroid.app.mobile.feature.gamedetails.PlayTimeStore
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.db.entity.GameSession
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class LibraryBackupTest {
    private val context = RuntimeEnvironment.getApplication()
    private val databases = mutableListOf<RetrogradeDatabase>()

    private fun database() =
        Room
            .inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
            .also { databases += it }

    private fun game(
        id: Int,
        name: String,
    ) = Game(
        id = id,
        fileName = name,
        fileUri = "content://games/$id/$name",
        title = name,
        systemId = "gba",
        developer = null,
        coverFrontUrl = null,
        lastIndexedAt = 0L,
    )

    @After
    fun close() = databases.forEach { it.close() }

    @Test
    fun `a new installation gets everything back once its games are found`() =
        runBlocking {
            val old = database()
            old.gameDao().insert(
                listOf(
                    game(1, "a.gba").copy(isFavorite = true, customName = "My A", lastPlayedAt = 9L),
                    game(2, "b.gba"),
                ),
            )
            old.gameSessionDao().insert(GameSession(gameId = 1, durationMs = 60_000L, playedAt = 9L, xpEarned = 3L, streakDay = 1))
            PlayTimeStore(context).add(1, 60_000L, commit = true)
            val files = mutableMapOf<String, ByteArray>()
            LibraryBackup(context, old).export { path, open -> files[path] = open().readBytes() }
            assertEquals(setOf("library.json"), files.keys)
            assertFalse("Games without anything to keep are left out", files.getValue("library.json").decodeToString().contains("b.gba"))

            val new = database()
            val restore = LibraryBackup(context, new)
            files.forEach { (path, bytes) -> assertTrue(restore.accept(path, bytes.inputStream())) }
            restore.applyWaiting()

            new.gameDao().insert(listOf(game(7, "a.gba")))
            repeat(2) { restore.applyWaiting() }

            val game = new.gameDao().selectById(7)!!
            assertTrue(game.isFavorite)
            assertEquals("My A", game.customName)
            assertEquals(9L, game.lastPlayedAt)
            assertEquals(1, new.gameSessionDao().observeAll().first().size)
            assertEquals(60_000L, PlayTimeStore(context).get(7))
        }

    @Test
    fun `a deleted game gets its history back when its file returns`() =
        runBlocking {
            val database = database()
            val backup = LibraryBackup(context, database)
            val deleted = game(41, "gone.gba").copy(isFavorite = true, lastPlayedAt = 5L)
            database.gameDao().insert(listOf(deleted, game(42, "plain.gba")))
            val session = GameSession(gameId = 41, durationMs = 1_000L, playedAt = 5L, xpEarned = 1L, streakDay = 1)
            database.gameSessionDao().insert(session)
            PlayTimeStore(context).add(41, 1_000L, commit = true)

            repeat(2) { backup.keepForLater(deleted) }
            backup.keepForLater(game(42, "plain.gba"))
            database.gameDao().delete(listOf(deleted))
            backup.applyWaiting()
            // Restoring a backup in the meantime must not forget it.
            backup.accept("library.json", "[]".byteInputStream())
            database.gameDao().insert(listOf(game(43, "gone.gba")))
            backup.applyWaiting()

            val restored = database.gameDao().selectById(43)!!
            assertTrue(restored.isFavorite)
            assertEquals(5L, restored.lastPlayedAt)
            assertEquals(1_000L, PlayTimeStore(context).get(43))
            assertEquals(1, database.gameSessionDao().selectAll().size)
        }

    @Test
    fun `saves are not mistaken for the library`() {
        assertFalse(LibraryBackup(context, database()).accept("saves/library.json", "".byteInputStream()))
    }
}
