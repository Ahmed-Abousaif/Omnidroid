package com.omnidroid.lib.library.db

import android.content.Context
import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.omnidroid.lib.library.db.dao.GameOrder
import com.omnidroid.lib.library.db.dao.selectPaged
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.db.entity.GameSession
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class GameListTest {
    private lateinit var db: RetrogradeDatabase

    @Before
    fun setup() {
        db =
            Room
                .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RetrogradeDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        db.gameDao().insert(listOf(game(1, "Alpha"), game(2, "Bravo"), game(3, "Charlie")))
    }

    @After
    fun close() = db.close()

    @Test
    fun sortsByTimePlayedAndByWhenGamesWereAdded() =
        runBlocking {
            listOf(2 to 60_000L, 3 to 40_000L, 3 to 50_000L).forEach { (id, time) ->
                db.gameSessionDao().insert(
                    GameSession(gameId = id, durationMs = time, playedAt = 1, xpEarned = 0, streakDay = 0),
                )
            }
            assertEquals(listOf("Charlie", "Bravo", "Alpha"), titles(GameOrder.MOST_PLAYED))
            db.gameDao().insert(listOf(game(4, "Aardvark")))
            assertEquals(listOf("Aardvark", "Charlie", "Bravo", "Alpha"), titles(GameOrder.RECENTLY_ADDED))
        }

    @Test
    fun hiddenGamesStayHiddenAfterAScanUntilShownAgain() =
        runBlocking {
            val dao = db.gameDao()
            dao.setHidden(2, true)
            dao.updateFromScan(game(2, "Bravo").copy(lastIndexedAt = 9))
            assertEquals(listOf("Alpha", "Charlie"), titles(GameOrder.TITLE))
            assertEquals(listOf("Bravo"), dao.observeHidden().first().map { it.title })
            dao.setHidden(2, false)
            assertEquals(listOf("Alpha", "Bravo", "Charlie"), titles(GameOrder.TITLE))
            assertTrue(dao.observeHidden().first().isEmpty())
        }

    private suspend fun titles(order: GameOrder): List<String> {
        val page = db.gameDao().selectPaged(order = order).load(PagingSource.LoadParams.Refresh(null, 20, false))
        return (page as PagingSource.LoadResult.Page).data.map { it.title }
    }

    private fun game(
        id: Int,
        title: String,
    ) = Game(
        id = id,
        fileName = "$title.nes",
        fileUri = "content://rom/$id",
        title = title,
        systemId = "nes",
        developer = null,
        coverFrontUrl = null,
        lastIndexedAt = 1,
    )
}
