package com.omnidroid.lib.ra

import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.RaUnlock
import com.omnidroid.lib.library.db.entity.RaUnlockDao
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Reproduces the ways unlocks were lost (cascade delete, whole-row replace, offline unlocks
 * never saved) and checks the ledger keeps them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class RaUnlockLedgerTest {
    private lateinit var db: RetrogradeDatabase
    private var now = 1_900_000_000_000L
    private val user = "Alice"

    @Before
    fun setUp() {
        db = inMemoryDatabase()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun ledger(engine: RetroAchievementsEngine = FakeDelayedUnlockEngine()) =
        RaUnlockLedger(db.raGameCacheDao(), db.raUnlockDao(), engine) { now }

    private fun insertGame(fileUri: String = "content://roms/zelda.gba"): com.omnidroid.lib.library.db.entity.Game {
        val id = db.gameDao().insert(listOf(testGame(fileUri))).single().toInt()
        return testGame(fileUri, id)
    }

    private suspend fun RaUnlockLedger.persist(
        game: com.omnidroid.lib.library.db.entity.Game,
        achievements: List<RaAchievementBucket>,
        summary: RaUserGameSummary?,
        fromServerLoad: Boolean = false,
    ) = persistGameCache(
        username = user,
        gameId = game.id,
        gameFileUri = game.fileUri,
        gameInfo = TEST_RA_GAME,
        summary = summary,
        achievements = achievements,
        leaderboards = emptyList(),
        richPresence = "",
        fromServerLoad = fromServerLoad,
    )

    // Cause 1: the cache had ON DELETE CASCADE to games.

    @Test
    fun `achievements survive deleting and re-adding the game`() =
        runBlocking {
            val game = insertGame()
            ledger().persist(game, buckets(testAchievement(1, unlocked = 2, unlockTime = 100)), summary(3, 1))
            ledger().recordTriggered(user, 2, hardcore = false, raGameId = TEST_RA_GAME.id, gameHash = "abc123")

            // A rescan with the folder unreachable marks the game unavailable and deletes it.
            db.gameDao().markUnavailable(listOf(game.id))
            db.gameDao().deleteUnavailable()
            assertNull(db.gameDao().selectById(game.id))

            val readded = insertGame()
            assertTrue(readded.id != game.id)
            val cache = db.raGameCacheDao().getForGame(readded.id, readded.fileUri, "alice")
            assertNotNull(cache)
            assertEquals(1, cache!!.numUnlockedAchievements)
            assertEquals(1, db.raUnlockDao().forGame("alice", TEST_RA_GAME.id).size)
        }

    @Test
    fun `deleting games by system keeps achievements`() =
        runBlocking {
            val game = insertGame()
            ledger().persist(game, buckets(testAchievement(1, unlocked = 1, unlockTime = 100)), summary(3, 1))
            db.gameDao().deleteBySystemIds(listOf("gba"))
            assertEquals(1, db.raGameCacheDao().get("alice", TEST_RA_GAME.id)!!.numUnlockedAchievements)
        }

    // Cause 3: persistGameCache replaced the row with whatever the engine had.

    @Test
    fun `an empty load does not wipe stored unlocks`() =
        runBlocking {
            val game = insertGame()
            ledger().persist(game, buckets(testAchievement(1, unlocked = 2, unlockTime = 100)), summary(3, 1))
            // Offline / server error: no summary, no achievements.
            ledger().persist(game, emptyList(), summary = null)

            val cache = db.raGameCacheDao().get("alice", TEST_RA_GAME.id)!!
            assertEquals(1, cache.numUnlockedAchievements)
            assertEquals(3, cache.numCoreAchievements)
            val ach = RaUnlockMerge.decodeAchievements(cache.achievementsJson).flatMap { it.achievements }.single()
            assertEquals(2, ach.unlocked)
        }

    @Test
    fun `a partial load never un-unlocks and keeps the earliest time`() =
        runBlocking {
            val game = insertGame()
            ledger().persist(
                game,
                buckets(testAchievement(1, unlocked = 1, unlockTime = 200), testAchievement(2)),
                summary(2, 1),
            )
            ledger().persist(
                game,
                buckets(testAchievement(1, unlocked = 0), testAchievement(2, unlocked = 1, unlockTime = 300)),
                summary = null,
            )

            val cache = db.raGameCacheDao().get("alice", TEST_RA_GAME.id)!!
            val byId = RaUnlockMerge.decodeAchievements(cache.achievementsJson).flatMap { it.achievements }.associateBy { it.id }
            assertEquals(1, byId.getValue(1).unlocked)
            assertEquals(200L, byId.getValue(1).unlockTime)
            assertEquals(1, byId.getValue(2).unlocked)
            assertEquals(2, cache.numUnlockedAchievements)
            assertEquals(20, cache.pointsUnlocked)
        }

    @Test
    fun `cache is kept per account`() =
        runBlocking {
            val game = insertGame()
            ledger().persist(game, buckets(testAchievement(1, unlocked = 1, unlockTime = 1)), summary(1, 1))
            ledger().persistGameCache(
                username = "Bob",
                gameId = game.id,
                gameFileUri = game.fileUri,
                gameInfo = TEST_RA_GAME,
                summary = summary(1, 0),
                achievements = buckets(testAchievement(1)),
                leaderboards = emptyList(),
                richPresence = "",
                fromServerLoad = true,
            )
            assertEquals(1, db.raGameCacheDao().getForGame(game.id, game.fileUri, "alice")!!.numUnlockedAchievements)
            assertEquals(0, db.raGameCacheDao().getForGame(game.id, game.fileUri, "bob")!!.numUnlockedAchievements)
        }

    // Cause 4: unlocks earned while disconnected only lived in the engine's memory.

    @Test
    fun `pending unlock from an earlier session is resubmitted as Casual`() =
        runBlocking {
            ledger().recordTriggered(user, 7, hardcore = true, raGameId = TEST_RA_GAME.id, gameHash = "abc123")
            now += 90_000L

            // The game process died; a new process starts with a fresh ledger.
            val engine = FakeDelayedUnlockEngine()
            val outcome = ledger(engine).resubmitPending(user)

            assertEquals(1, outcome.submitted)
            assertEquals(listOf(FakeDelayedUnlockEngine.Submission(7, "abc123", 90L)), engine.submissions)
            val row = db.raUnlockDao().get("alice", 7, hardcore = true)!!
            assertTrue(row.submitted)
            assertTrue(row.savedAsCasual)
            assertEquals(1, ledger(engine).takeCasualSaveNotice(user))
            assertEquals(0, ledger(engine).takeCasualSaveNotice(user))
            assertTrue(db.raUnlockDao().pending("alice").isEmpty())
        }

    @Test
    fun `unlocks from this session are left to the engine`() =
        runBlocking {
            val engine = FakeDelayedUnlockEngine()
            val ledger = ledger(engine)
            ledger.recordTriggered(user, 7, hardcore = true, raGameId = TEST_RA_GAME.id, gameHash = "abc123")
            assertEquals(0, ledger.resubmitPending(user).submitted)
            assertTrue(engine.submissions.isEmpty())
        }

    @Test
    fun `old modules keep unlocks pending`() =
        runBlocking {
            ledger().recordTriggered(user, 7, hardcore = false, raGameId = TEST_RA_GAME.id, gameHash = "abc123")
            val outcome = ledger(FakeDelayedUnlockEngine(supported = false)).resubmitPending(user)
            assertTrue(outcome.unsupported)
            assertEquals(1, db.raUnlockDao().pending("alice").size)
        }

    @Test
    fun `rejected resubmissions give up after the attempt limit`() =
        runBlocking {
            ledger().recordTriggered(user, 7, hardcore = false, raGameId = TEST_RA_GAME.id, gameHash = "abc123")
            val engine = FakeDelayedUnlockEngine(answer = { Result.failure(IllegalStateException("nope")) })
            repeat(RaUnlockDao.MAX_ATTEMPTS) { ledger(engine).resubmitPending(user) }
            assertEquals(RaUnlockDao.MAX_ATTEMPTS, engine.submissions.size)
            assertTrue(db.raUnlockDao().pending("alice").isEmpty())
            assertFalse(db.raUnlockDao().get("alice", 7, false)!!.submitted)
            ledger(engine).resubmitPending(user)
            assertEquals(RaUnlockDao.MAX_ATTEMPTS, engine.submissions.size)
        }

    @Test
    fun `server acceptance seen on the HTTP bridge marks the unlock submitted`() =
        runBlocking {
            val ledger = ledger()
            ledger.recordTriggered(user, 7, hardcore = true, raGameId = TEST_RA_GAME.id, gameHash = "abc123")
            ledger.onAwardResult(RaAwardResult("Alice", 7, hardcore = true, gameHash = "abc123", accepted = true), 0)
            val row = db.raUnlockDao().get("alice", 7, true)!!
            assertTrue(row.submitted)
            assertFalse(row.savedAsCasual)
            assertEquals(0, ledger.takeCasualSaveNotice(user))
        }

    @Test
    fun `network failures do not count as attempts`() =
        runBlocking {
            val ledger = ledger()
            ledger.recordTriggered(user, 7, hardcore = true, raGameId = TEST_RA_GAME.id, gameHash = "abc123")
            ledger.onAwardResult(RaAwardResult("alice", 7, true, "abc123", accepted = false, error = "HTTP -2", httpStatus = -2), 0)
            assertEquals(0, db.raUnlockDao().get("alice", 7, true)!!.attempts)
            ledger.onAwardResult(RaAwardResult("alice", 7, true, "abc123", accepted = false, error = "Bad", httpStatus = 200), 0)
            assertEquals(1, db.raUnlockDao().get("alice", 7, true)!!.attempts)
        }

    @Test
    fun `a later server load that shows the unlock settles the pending row`() =
        runBlocking {
            val game = insertGame()
            ledger().recordTriggered(user, 1, hardcore = true, raGameId = TEST_RA_GAME.id, gameHash = "abc123")

            // New process: the server only has it as Casual (e.g. another client resubmitted it).
            ledger().persist(game, buckets(testAchievement(1, unlocked = 1, unlockTime = 5)), summary(1, 1), fromServerLoad = true)

            val row = db.raUnlockDao().get("alice", 1, true)!!
            assertTrue(row.submitted)
            assertTrue(row.savedAsCasual)
        }

    // DAO rules.

    @Test
    fun `recording an unlock twice keeps the earliest time and the submitted state`() =
        runBlocking {
            val dao = db.raUnlockDao()
            dao.recordTriggered(RaUnlock("alice", 3, false, 0, "", unlockedAt = 500))
            dao.markAccepted("alice", 3, acceptedHardcore = false, gameHash = "h", raGameId = 9, nowSeconds = 600)
            dao.recordTriggered(RaUnlock("alice", 3, false, 9, "h", unlockedAt = 400))
            val row = dao.get("alice", 3, false)!!
            assertEquals(400L, row.unlockedAt)
            assertTrue(row.submitted)
            assertEquals(9, row.raGameId)
        }

    @Test
    fun `a Hardcore acceptance settles a pending Casual row`() =
        runBlocking {
            val dao = db.raUnlockDao()
            dao.recordTriggered(RaUnlock("alice", 3, false, 9, "h", unlockedAt = 500))
            dao.markAccepted("alice", 3, acceptedHardcore = true, gameHash = "h", raGameId = 9, nowSeconds = 600)
            assertTrue(dao.get("alice", 3, false)!!.submitted)
            assertFalse(dao.get("alice", 3, false)!!.savedAsCasual)
        }

    @Test
    fun `logging out keeps data and other accounts are separate`() =
        runBlocking {
            ledger().recordTriggered("alice", 3, false, 9, "h")
            ledger().recordTriggered("bob", 3, false, 9, "h")
            assertEquals(1, db.raUnlockDao().pending("alice").size)
            assertEquals(1, db.raUnlockDao().pending("bob").size)
            assertEquals(0, ledger().resubmitPending(null).submitted)
        }
}
