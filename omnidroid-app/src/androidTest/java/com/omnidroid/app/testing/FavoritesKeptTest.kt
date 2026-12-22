package com.omnidroid.app.testing

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.omnidroid.lib.bios.BiosManager
import com.omnidroid.lib.library.OmnidroidLibrary
import com.omnidroid.lib.library.SliceStampStore
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.metadata.ArcadeResolution
import com.omnidroid.lib.library.metadata.GameMetadata
import com.omnidroid.lib.library.metadata.GameMetadataProvider
import com.omnidroid.lib.library.scan.ByteArraySource
import com.omnidroid.lib.library.scan.MetadataKey
import com.omnidroid.lib.storage.BaseStorageFile
import com.omnidroid.lib.storage.DirectoriesManager
import com.omnidroid.lib.storage.RomFiles
import com.omnidroid.lib.storage.StorageFile
import com.omnidroid.lib.storage.StorageListOptions
import com.omnidroid.lib.storage.StorageProvider
import com.omnidroid.lib.storage.StorageProviderRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import kotlin.random.Random

/** Scans generated files into a database of its own, so the library on the device is left alone. */
@RunWith(AndroidJUnit4::class)
class FavoritesKeptTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val testId = "favorites-test-${UUID.randomUUID()}"
    private val root = File(context.cacheDir, testId).apply { mkdirs() }
    private var database = open()
    private var whileListing: () -> Unit = {}
    private var whileReading: () -> Unit = {}

    /** A scan also removes BIOS files that are gone, so it must not see the real ones. */
    private val ownFolders =
        object : ContextWrapper(context) {
            private fun folder(name: String) = File(root, "app/$name").apply { mkdirs() }

            override fun getApplicationContext() = this

            override fun getFilesDir() = folder("files")

            override fun getCacheDir() = folder("cache")

            override fun getExternalFilesDir(type: String?) = folder("external")
        }

    @After
    fun clean() {
        database.close()
        context.deleteDatabase(testId)
        context.deleteSharedPreferences(testId)
        root.deleteRecursively()
    }

    @Test
    fun favoritesSetDuringARescanSurviveItAndAReopen() {
        val files = (1..COUNT).map { write("games/first/Game $it.sfc", seed = it) }
        scan()
        val ids = files.map { game(it).id }
        // New contents, so that the scan reads and saves every game again.
        files.forEachIndexed { index, file ->
            file.writeBytes(Random(index + 1000).nextBytes(SIZE))
            file.setLastModified(file.lastModified() + 60_000)
        }
        whileListing = once { favorite(ids.filter { it % 2 == 0 }) }
        whileReading = once { favorite(ids.filter { it % 2 == 1 }) }

        scan()

        assertEquals(ids.toSet(), favorites())
        database.close()
        database = open()
        assertEquals("After opening the database again", ids.toSet(), favorites())
    }

    @Test
    fun aGameCopiedToAnotherFolderWithANewDateStaysAFavorite() {
        val old = write("games/first/Game.sfc", seed = 1)
        scan()
        val id = game(old).id
        favorite(listOf(id))

        val copy = File(root, "games/second/Game.sfc")
        old.copyTo(copy.apply { parentFile!!.mkdirs() })
        copy.setLastModified(old.lastModified() + 3_600_000)
        assertTrue(old.delete())
        scan()

        val moved = game(copy)
        assertEquals("The same entry", id, moved.id)
        assertTrue(moved.isFavorite)
        assertEquals(1, runBlocking { database.gameDao().selectAll() }.size)
    }

    private fun open() = Room.databaseBuilder(context, RetrogradeDatabase::class.java, testId).build()

    private fun write(
        path: String,
        seed: Int,
    ) = File(root, path).apply {
        parentFile!!.mkdirs()
        writeBytes(Random(seed).nextBytes(SIZE))
    }

    private fun game(file: File) =
        checkNotNull(runBlocking { database.gameDao().asyncSelectByFileUri(Uri.fromFile(file).toString()) })

    private fun favorite(ids: List<Int>) = runBlocking { ids.forEach { database.gameDao().setFavorite(it, true) } }

    private fun favorites() =
        runBlocking { database.gameDao().selectAll() }.filter { it.isFavorite }.map { it.id }.toSet()

    private fun once(block: () -> Unit): () -> Unit {
        var isDone = false
        return {
            if (!isDone) {
                isDone = true
                block()
            }
        }
    }

    private fun scan() {
        val registry = StorageProviderRegistry(context, setOf(Files()))
        val directories = DirectoriesManager(ownFolders)
        val stamps = SliceStampStore(context.getSharedPreferences(testId, Context.MODE_PRIVATE))
        runBlocking(Dispatchers.IO) {
            OmnidroidLibrary(database, { registry }, { NoTitles }, BiosManager(directories), stamps, directories)
                .indexLibrary(forceDeep = true)
        }
    }

    private inner class Files : StorageProvider {
        override val id = testId
        override val name = "Generated files"
        override val uriSchemes = listOf("file")
        override val prefsFragmentClass = null
        override val enabledByDefault = true

        override fun listBaseStorageFiles(options: StorageListOptions) =
            flow {
                val files = File(root, "games").walkTopDown().filter { it.isFile }.toList()
                emit(
                    files.map {
                        BaseStorageFile(it.name, it.length(), Uri.fromFile(it), it.parent, it.lastModified())
                    },
                )
                whileListing()
            }

        override fun getInputStream(uri: Uri) = File(uri.path!!).inputStream().also { whileReading() }

        override fun openRandomAccess(uri: Uri) = ByteArraySource(File(uri.path!!).readBytes()).also { whileReading() }

        override fun getStorageFile(baseStorageFile: BaseStorageFile): StorageFile? = null

        override fun getGameRomFiles(
            game: Game,
            dataFiles: List<DataFile>,
            allowVirtualFiles: Boolean,
        ): RomFiles = error("No game is started here")
    }

    private object NoTitles : GameMetadataProvider {
        override val databaseVersion = 1

        override suspend fun sliceStamps() = emptyMap<String, String>()

        override suspend fun describe(
            systemId: String,
            fallbackTitle: String,
            key: MetadataKey?,
            fileSize: Long,
        ) = GameMetadata(name = fallbackTitle, system = systemId, romName = null, developer = null)

        override suspend fun resolveArcade(
            setName: String,
            memberCrcs: List<String>,
        ): ArcadeResolution? = null

        override suspend fun findCartridge(crc: String): GameMetadata? = null
    }

    private companion object {
        const val COUNT = 20
        const val SIZE = 32 * 1024
    }
}
