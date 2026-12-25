package com.omnidroid.app.testing

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.delete.AndroidDeviceFiles
import com.omnidroid.lib.library.delete.DeletePlan
import com.omnidroid.lib.library.delete.DeleteResult
import com.omnidroid.lib.library.delete.GameFileDeleter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * Deletes only files it made itself, in a new folder that is removed afterwards. The shared storage
 * tests need a folder named [FOLDER], chosen in the app as a games folder, and are skipped without it.
 */
@RunWith(AndroidJUnit4::class)
class DeleteGameFileTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database =
        Room
            .inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    private val files = AndroidDeviceFiles(context)
    private val deleter = GameFileDeleter(database, files)
    private val places = mutableListOf<Place>()

    @After
    fun clean() {
        places.forEach { it.remove() }
        database.close()
    }

    @Test
    fun aDiscGameInAppStorageGoesAndItsNeighborStays() = discGame(appStorage())

    @Test
    fun aTrackOfTwoGamesInAppStorageStays() = sharedTrack(appStorage())

    @Test
    fun aFolderInAppStorageIsNeverDeleted() = folder(appStorage())

    @Test
    fun aDiscGameInSharedStorageGoesAndItsNeighborStays() = sharedStorage().forEach(::discGame)

    @Test
    fun aTrackOfTwoGamesInSharedStorageStays() = sharedStorage().forEach(::sharedTrack)

    @Test
    fun aFolderInSharedStorageIsNeverDeleted() = sharedStorage().forEach(::folder)

    /** The library doesn't record the tracks of a GDI, so they have to be found next to it. */
    private fun discGame(place: Place) {
        val first = place.create("Game (Track 1).bin", "one")
        val second = place.create("Game (Track 2).bin", "two!")
        val neighbor = place.create("Game 2.bin", "other")
        val gdi =
            // Track 3 is listed but not there, which must not stop the rest from being deleted.
            place.create(
                "Game.gdi",
                "3\n1 0 4 2352 \"Game (Track 1).bin\" 0\n2 9 0 2352 \"Game (Track 2).bin\" 0\n" +
                    "3 18 0 2352 \"Game (Track 3).bin\" 0",
            )
        val id = add(gdi, "dreamcast")

        val plan = deleter.plan(id) as DeletePlan.Ready
        assertEquals(setOf(first, second, gdi), plan.files.map { it.uri }.toSet())
        assertEquals("The main file goes last", gdi, plan.files.last().uri)
        assertEquals(3L, plan.files.single { it.uri == first }.size)
        val result = deleter.delete(id, plan.files.map { it.uri }.toSet())

        assertEquals(DeleteResult.Deleted(plan.files.map { it.uri }), result)
        listOf(first, second, gdi).forEach { assertNull(it, files.find(it)) }
        assertNotNull(files.find(neighbor))
    }

    private fun sharedTrack(place: Place) {
        val track = place.create("Shared.bin", "one")
        val cue = place.create("A.cue", "FILE \"Shared.bin\" BINARY")
        val other = place.create("B.cue", "FILE \"Shared.bin\" BINARY")
        val id = add(cue, "psx", track)
        add(other, "psx", track)

        val plan = deleter.plan(id) as DeletePlan.Ready
        assertEquals(listOf(cue), plan.files.map { it.uri })
        assertEquals(listOf("Shared.bin"), plan.kept)
        deleter.delete(id, setOf(cue))

        assertNull(files.find(cue))
        assertNotNull(files.find(track))
        assertNotNull(files.find(other))
    }

    private fun folder(place: Place) {
        val inside = place.create("Inside.bin", "one")

        assertFalse(files.delete(place.address))

        assertNotNull(files.find(inside))
    }

    private fun add(
        uri: String,
        system: String,
        vararg tracks: String,
    ): Int {
        val name = checkNotNull(files.find(uri)).name
        val game =
            Game(
                fileName = name,
                fileUri = uri,
                title = name,
                systemId = system,
                developer = null,
                coverFrontUrl = null,
                lastIndexedAt = 0L,
            )
        val id =
            database
                .gameDao()
                .insert(listOf(game))
                .single()
                .toInt()
        database.dataFileDao().insert(
            tracks.map {
                DataFile(
                    gameId = id,
                    fileName = checkNotNull(files.find(it)).name,
                    fileUri = it,
                    lastIndexedAt = 0L,
                    path = null,
                )
            },
        )
        return id
    }

    private fun appStorage(): Place =
        AppFolder(File(context.cacheDir, "delete-test-${UUID.randomUUID()}")).also(places::add)

    private fun sharedStorage(): List<Place> {
        val chosen =
            context.contentResolver.persistedUriPermissions
                .filter { it.isWritePermission && DocumentsContract.isTreeUri(it.uri) }
                .map { it.uri }
                .filter { DocumentsContract.getTreeDocumentId(it).substringAfter(':') == FOLDER }
        assumeTrue("Choose a folder named $FOLDER as a games folder in the app first", chosen.isNotEmpty())
        return chosen.map { tree -> SharedFolder(tree).also(places::add) }
    }

    private interface Place {
        val address: String

        fun create(
            name: String,
            text: String,
        ): String

        fun remove()
    }

    private class AppFolder(
        private val folder: File,
    ) : Place {
        init {
            check(folder.mkdirs())
        }

        override val address: String = Uri.fromFile(folder).toString()

        override fun create(
            name: String,
            text: String,
        ): String {
            val file = File(folder, name)
            file.writeText(text)
            return Uri.fromFile(file).toString()
        }

        override fun remove() {
            folder.deleteRecursively()
        }
    }

    private inner class SharedFolder(
        tree: Uri,
    ) : Place {
        private val folder =
            make(
                DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)),
                Document.MIME_TYPE_DIR,
                "run-${UUID.randomUUID()}",
            )

        override val address = folder.toString()

        override fun create(
            name: String,
            text: String,
        ): String {
            val file = make(folder, "application/octet-stream", name)
            checkNotNull(context.contentResolver.openOutputStream(file)).use { it.write(text.toByteArray()) }
            assertEquals("Storage changed the name", name, files.find(file.toString())?.name)
            return file.toString()
        }

        override fun remove() {
            DocumentsContract.deleteDocument(context.contentResolver, folder)
        }

        private fun make(
            parent: Uri,
            type: String,
            name: String,
        ) = checkNotNull(DocumentsContract.createDocument(context.contentResolver, parent, type, name))
    }

    private companion object {
        const val FOLDER = "OmnidroidDeleteTest"
    }
}
