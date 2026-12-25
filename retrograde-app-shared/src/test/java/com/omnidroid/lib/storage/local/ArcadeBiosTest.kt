package com.omnidroid.lib.storage.local

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.test.core.app.ApplicationProvider
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.storage.DirectoriesManager
import com.omnidroid.lib.storage.RomFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.CancellationException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class ArcadeBiosTest {
    @get:Rule val temporary = TemporaryFolder()
    private val library by lazy { temporary.newFolder("library") }
    private val cache by lazy { temporary.newFolder("cache") }

    private val context: Context by lazy {
        val base = ApplicationProvider.getApplicationContext<Context>()

        @Suppress("DEPRECATION")
        val resources =
            object : Resources(base.assets, base.resources.displayMetrics, base.resources.configuration) {
                override fun getText(id: Int): CharSequence = "storage"

                override fun getString(id: Int) = "storage"
            }
        object : ContextWrapper(base) {
            override fun getCacheDir() = cache

            override fun getResources() = resources
        }
    }

    @Before
    fun setUp() {
        FolderProvider.root = library
        FolderProvider.listings = 0
        FolderProvider.unreadable = emptySet()
        Robolectric.buildContentProvider(FolderProvider::class.java).create(AUTHORITY)
    }

    private fun write(
        path: String,
        content: String = path,
    ) = File(library, path).apply {
        parentFile!!.mkdirs()
        writeText(content)
        setLastModified(1_600_000_000_000L)
    }

    private fun game(
        path: String,
        system: String = "fbneo",
        fileName: String = path.substringAfterLast('/'),
    ): Game {
        val tree = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "primary:")
        return Game(
            id = 1,
            fileName = fileName,
            fileUri = DocumentsContract.buildDocumentUriUsingTree(tree, "primary:$path").toString(),
            title = path,
            systemId = system,
            developer = null,
            coverFrontUrl = null,
            lastIndexedAt = 0,
        )
    }

    private fun open(game: Game): List<File> =
        (StorageAccessFrameworkProvider(context).getGameRomFiles(game, emptyList(), false) as RomFiles.Standard).files

    private fun names(files: List<File>) = files.map { it.name }

    @Test
    fun biosBesideACopiedGameIsCopiedUnderItsLowercaseName() {
        write("arcade/mslug.zip")
        write("arcade/NeoGeo.ZIP", "bios")
        write("arcade/kof98.zip")

        val files = open(game("arcade/mslug.zip"))

        assertEquals(listOf("mslug.zip", "neogeo.zip"), names(files))
        assertEquals(listOf("arcade/mslug.zip", "bios"), files.map { it.readText() })
        val cached = files.first().parentFile!!.list()!!
        assertEquals(setOf("mslug.zip", "neogeo.zip"), cached.toSet())
        assertEquals(files.first().lastModified(), files.last().lastModified())
        assertEquals(1, FolderProvider.listings)
    }

    @Test
    fun biosIsFoundAtTheTopOfTheStorage() {
        write("mslug.zip")
        write("neogeo.zip")

        assertEquals(listOf("mslug.zip", "neogeo.zip"), names(open(game("mslug.zip"))))
    }

    @Test
    fun biosAddedOrReplacedLaterIsPickedUp() {
        write("arcade/mslug.zip")
        assertEquals(listOf("mslug.zip"), names(open(game("arcade/mslug.zip"))))

        write("arcade/neogeo.zip", "old")
        assertEquals("old", open(game("arcade/mslug.zip")).last().readText())

        write("arcade/neogeo.zip", "newer")
        assertEquals("newer", open(game("arcade/mslug.zip")).last().readText())
    }

    @Test
    fun unreadableBiosDoesNotStopTheGame() {
        write("arcade/puzzle.zip")
        write("arcade/neogeo.zip")
        write("arcade/pgm.zip")
        FolderProvider.unreadable = setOf("primary:arcade/neogeo.zip")

        assertEquals(listOf("puzzle.zip", "pgm.zip"), names(open(game("arcade/puzzle.zip"))))

        FolderProvider.unreadable = setOf("primary:arcade")
        assertEquals("puzzle.zip", open(game("arcade/puzzle.zip")).first().name)
    }

    @Test
    fun otherSystemsDoNotListTheFolder() {
        write("snes/game.zip")
        write("snes/neogeo.zip")

        assertEquals(listOf("game.zip"), names(open(game("snes/game.zip", system = "snes"))))
        assertEquals(0, FolderProvider.listings)
    }

    @Test
    fun biosOpenedAsAGameIsNotCopiedOverItself() {
        write("arcade/NEOGEO.zip", "bios")

        val files = open(game("arcade/NEOGEO.zip", fileName = "neogeo.zip"))

        assertEquals(listOf("neogeo.zip"), names(files))
        assertEquals("bios", files.single().readText())
    }

    @Test
    fun localGameCopiedUnderItsSetNameGetsItsBios() {
        val renamed = write("arcade/Metal Slug.zip", "game")
        write("arcade/NEOGEO.zip", "bios")
        val provider = LocalStorageProvider(context, DirectoriesManager(context))
        val address = renamed.toURI().toString()
        val copied = game("arcade/Metal Slug.zip", fileName = "mslug.zip").copy(fileUri = address)

        val files = (provider.getGameRomFiles(copied, emptyList(), false) as RomFiles.Standard).files
        assertEquals(listOf("mslug.zip", "neogeo.zip"), names(files))
        assertEquals(listOf("game", "bios"), files.map { it.readText() })

        val inPlace = copied.copy(fileName = "Metal Slug.zip")
        val original = (provider.getGameRomFiles(inPlace, emptyList(), false) as RomFiles.Standard).files
        assertEquals(listOf(renamed), original)
    }

    @Test
    fun cancellingWhileTheBiosIsCopiedStopsTheLaunch() {
        val copy = File(cache, "mslug.zip").apply { writeText("game") }
        val source = ArcadeBios.Source("neogeo.zip", 4, 0) { "bios".byteInputStream() }

        val result =
            runCatching {
                ArcadeBios.copyBeside(context, copy, { throw CancellationException() }) { listOf(source) }
            }

        assertTrue(result.exceptionOrNull() is CancellationException)
        assertEquals(listOf("mslug.zip"), cache.list()!!.toList())
    }

    @Test
    fun onlyKnownArchivesAreBios() {
        assertTrue(ArcadeBios.isBios("NeoGeo.zip"))
        assertFalse(ArcadeBios.isBios("mslug.zip"))
        assertFalse(ArcadeBios.isBios("neogeo.7z"))
    }

    /** Serves [root] the way Android serves device storage: document IDs are paths. */
    class FolderProvider : ContentProvider() {
        override fun onCreate() = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val id = DocumentsContract.getDocumentId(uri)
            if (id in unreadable) throw SecurityException("No access to $id")
            val listing = uri.lastPathSegment == "children"
            if (listing) listings++
            val files = if (listing) file(id).listFiles().orEmpty().sortedBy { it.name } else listOf(file(id))
            val columns = projection ?: arrayOf(Document.COLUMN_DOCUMENT_ID)
            return MatrixCursor(columns).apply {
                files.forEach { file -> addRow(columns.map { value(file, it) }) }
            }
        }

        private fun file(id: String) = File(root, id.substringAfter(':'))

        private fun value(
            file: File,
            column: String,
        ): Any? =
            when (column) {
                Document.COLUMN_DOCUMENT_ID -> "primary:" + file.relativeTo(root).path.replace('\\', '/')
                Document.COLUMN_DISPLAY_NAME -> file.name
                Document.COLUMN_SIZE -> file.length()
                Document.COLUMN_LAST_MODIFIED -> file.lastModified()
                else -> null
            }

        override fun openFile(
            uri: Uri,
            mode: String,
        ): ParcelFileDescriptor {
            val id = DocumentsContract.getDocumentId(uri)
            if (id in unreadable) throw FileNotFoundException(id)
            return ParcelFileDescriptor.open(file(id), ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun getType(uri: Uri): String = "application/zip"

        override fun insert(
            uri: Uri,
            values: ContentValues?,
        ): Uri? = throw IOException("read-only")

        override fun delete(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<out String>?,
        ) = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ) = 0

        companion object {
            lateinit var root: File
            var listings = 0
            var unreadable = emptySet<String>()
        }
    }

    private companion object {
        const val AUTHORITY = "com.android.externalstorage.documents"
    }
}
