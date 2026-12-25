package com.omnidroid.lib.library.db

import androidx.room.Room
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Each choice touches its own columns, so none of them can undo another. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class GameChoicesTest {
    private val database =
        Room
            .inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), RetrogradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    private val dao = database.gameDao()

    @After
    fun close() = database.close()

    @Test
    fun `a favorite set during an icon extraction is kept`() =
        runBlocking {
            insert()
            val listed = dao.selectBySystemMissingCustomCover("switch").single()
            dao.setFavorite(listed.id, true)
            assertEquals(1, dao.setEmbeddedCover(listed.id, "/icon.jpg"))

            val saved = dao.selectById(1)!!
            assertTrue(saved.isFavorite)
            assertEquals("/icon.jpg", saved.customCoverPath)
            assertEquals("embedded", saved.customCoverOrigin)
        }

    @Test
    fun `an extracted icon never replaces a cover the player picked`() =
        runBlocking {
            insert()
            dao.setCustomCover(1, "/mine.jpg")
            assertEquals(0, dao.setEmbeddedCover(1, "/icon.jpg"))
            assertEquals("/mine.jpg", dao.selectById(1)!!.customCoverPath)
            assertEquals("user", dao.selectById(1)!!.customCoverOrigin)
        }

    @Test
    fun `cover, name and developer changes keep the favorite`() =
        runBlocking {
            insert()
            dao.setFavorite(1, true)
            dao.setCustomCover(1, "/mine.jpg")
            dao.setCustomName(1, "Mine")
            dao.fillDeveloper(1, "First")
            dao.fillDeveloper(1, "Second")

            val saved = dao.selectById(1)!!
            assertTrue(saved.isFavorite)
            assertEquals("Mine", saved.customName)
            assertEquals("First", saved.developer)

            dao.removeCustomCover(1)
            dao.setCustomName(1, null)
            dao.setDeveloper(1, "Second")
            val cleared = dao.selectById(1)!!
            assertTrue(cleared.isFavorite)
            assertNull(cleared.customCoverPath)
            assertNull(cleared.customName)
            assertEquals("Second", cleared.developer)
        }

    private fun insert() =
        dao.insert(
            listOf(
                Game(
                    id = 1,
                    fileName = "a.nsp",
                    fileUri = "content://games/a.nsp",
                    title = "A",
                    systemId = "switch",
                    developer = null,
                    coverFrontUrl = null,
                    lastIndexedAt = 0L,
                ),
            ),
        )
}
