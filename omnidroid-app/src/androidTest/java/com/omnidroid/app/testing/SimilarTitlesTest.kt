package com.omnidroid.app.testing

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.omnidroid.metadata.libretrodb.LibretroDBMetadataProvider
import com.omnidroid.metadata.libretrodb.db.LibretroDBManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Reads the title database that the app downloaded. Skipped until a NES game was scanned while online. */
@RunWith(AndroidJUnit4::class)
class SimilarTitlesTest {
    private val manager = LibretroDBManager(ApplicationProvider.getApplicationContext<Context>())
    private val titles = LibretroDBMetadataProvider(manager)

    @Before
    fun checkTitles() {
        val hasTitles = runBlocking { "nes" in titles.sliceStamps() }
        assumeTrue("Scan a NES game while online first", hasTitles)
    }

    @After
    fun close() = manager.dbInstance.close()

    @Test
    fun gamesOfOneSeriesKeepTheirOwnTitles() {
        listOf(
            "Mega Man" to "Mega Man",
            "Mega Man 2" to "Mega Man 2",
            "Mega Man 3" to "Mega Man 3",
            "Megaman 2" to "Mega Man 2",
            "Super Mario Bros" to "Super Mario Bros.",
            "Super Mario Bros 2" to "Super Mario Bros. 2",
            "Super Mario Bros 3" to "Super Mario Bros. 3",
        ).forEach { (file, title) -> assertEquals(file, title to "local_title", find(file)) }
    }

    @Test
    fun aGameTheDatabaseDoesNotKnowKeepsItsFileName() {
        listOf("Mega Man 7", "Super Mario Bros Zorblat Quest").forEach { file ->
            assertEquals(file to "filename", find(file))
        }
    }

    private fun find(file: String) =
        runBlocking { titles.describe("nes", file, key = null, fileSize = 0L) }
            .let { it.name?.substringBefore(" (") to it.matchMethod }
}
