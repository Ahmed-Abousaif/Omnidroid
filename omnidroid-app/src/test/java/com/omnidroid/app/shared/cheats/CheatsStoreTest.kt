package com.omnidroid.app.shared.cheats

import com.omnidroid.lib.library.db.entity.Game
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class CheatsStoreTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun game(
        uri: String,
        system: String = "nes",
    ) = Game(
        fileName = "Same.zip",
        fileUri = uri,
        title = "Same",
        systemId = system,
        developer = null,
        coverFrontUrl = null,
        lastIndexedAt = 0L,
    )

    @Test fun twoRomsWithTheSameNameDoNotShareCodes() {
        val directory = temporary.newFolder()
        val first = game("content://roms/first/Same.zip")
        val second = game("content://roms/second/Same.zip")
        val store = CheatsStore(directory)
        store.save(first, listOf(Cheat("Lives", "ABCD:01", true)))
        assertTrue(store.load(second).isEmpty())
        assertTrue(store.load(game(first.fileUri, "gba")).isEmpty())
        assertEquals(listOf(Cheat("Lives", "ABCD:01", true)), CheatsStore(directory).load(first))
    }

    @Test fun corruptStorageIsReportedAndPreservedForRecovery() {
        val directory = temporary.newFolder()
        val store = CheatsStore(directory)
        val game = game("content://roms/Same.zip")
        store.save(game, listOf(Cheat("Lives", "ABCD:01")))
        val file = directory.listFiles()!!.single { it.extension == "json" }
        file.writeText("interrupted or corrupt JSON")
        assertTrue(runCatching { store.load(game) }.isFailure)
        assertEquals("interrupted or corrupt JSON", file.readText())
    }

    @Test fun menuWritesAndGameReadsAcrossStoreInstancesRemainAtomic() {
        val directory = temporary.newFolder()
        val game = game("content://roms/concurrent.nes")
        val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
        try {
            val jobs = (1..32).map { index ->
                pool.submit<List<Cheat>> {
                    CheatsStore(directory).save(game, listOf(Cheat("Writer $index", "ABCD:01")))
                    CheatsStore(directory).load(game)
                }
            }
            jobs.forEach { assertEquals(1, it.get(30, java.util.concurrent.TimeUnit.SECONDS).size) }
            assertEquals(1, CheatsStore(directory).load(game).size)
        } finally { pool.shutdownNow() }
    }

    @Test fun savingAnEmptyListPersistsThePlayersDeletionAcrossRestart() {
        val directory = temporary.newFolder()
        val game = game("content://roms/Same.zip")
        CheatsStore(directory).save(game, listOf(Cheat("Lives", "ABCD:01", true)))
        CheatsStore(directory).save(game, emptyList())
        assertTrue(CheatsStore(directory).load(game).isEmpty())
    }
}
