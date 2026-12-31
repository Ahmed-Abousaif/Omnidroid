package com.omnidroid.lib.library

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.omnidroid.lib.bios.BiosManager
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.metadata.ArcadeResolution
import com.omnidroid.lib.library.metadata.GameMetadata
import com.omnidroid.lib.library.metadata.GameMetadataProvider
import com.omnidroid.lib.library.scan.ByteArraySource
import com.omnidroid.lib.library.scan.ChdFamily
import com.omnidroid.lib.library.scan.MetadataKey
import com.omnidroid.lib.library.scan.RandomAccessBytes
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.storage.BaseStorageFile
import com.omnidroid.lib.storage.DirectoriesManager
import com.omnidroid.lib.storage.RomFiles
import com.omnidroid.lib.storage.StorageFile
import com.omnidroid.lib.storage.StorageListOptions
import com.omnidroid.lib.storage.StorageProvider
import com.omnidroid.lib.storage.StorageProviderRegistry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OmnidroidLibraryChildChdTest {
    private lateinit var context: Context
    private lateinit var database: RetrogradeDatabase
    private lateinit var sliceStamps: SliceStampStore

    private val parent = file("Macross (Japan).chd")
    private val english = file("Macross (English v3).chd")
    private val french = file("Macross (French).chd")
    private val orphan = file("Other (English).chd")
    private val contents =
        mapOf(
            parent.uri to header(sha1 = 1),
            english.uri to header(sha1 = 2, parent = 1),
            french.uri to header(sha1 = 3, parent = 1),
            orphan.uri to header(sha1 = 4, parent = 9),
        )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database =
            Room
                .inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        val prefs = SharedPreferencesHelper.getLegacySharedPreferences(context)
        prefs.edit().clear().commit()
        sliceStamps = SliceStampStore(prefs)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun childrenLeaveTheGameListAndOrphansSayWhy() =
        runBlocking {
            // One the player had added to a console by hand, and never started.
            database.gameDao().insert(listOf(game(parent), game(english)))

            scan(listOf(parent, english, french, orphan))

            assertEquals(listOf(parent.uri.toString()), database.gameDao().selectAllBlocking().map { it.fileUri })
            val unrecognized = database.unrecognizedFileDao().selectAll()
            assertEquals(listOf(orphan.uri.toString()), unrecognized.map { it.fileUri })
            assertTrue(unrecognized.single().reason, "parent" in unrecognized.single().reason)
            assertEquals(listOf(english, french).map { it.uri.toString() }, children().map { it.fileUri })
        }

    @Test
    fun aPlayedChildStaysAGame() =
        runBlocking {
            database.gameDao().insert(listOf(game(parent), game(english).copy(lastPlayedAt = 5L)))

            scan(listOf(parent, english))

            assertEquals(2, database.gameDao().selectAllBlocking().size)
        }

    @Test
    fun oneChildIsOnAtATimeAndRescansKeepIt() =
        runBlocking {
            database.gameDao().insert(listOf(game(parent)))
            scan(listOf(parent, english, french))
            val family = children().map { it.fileUri }
            database.chdFileDao().enableOnly(french.uri.toString(), family)
            database.chdFileDao().enableOnly(english.uri.toString(), family)

            scan(listOf(parent, english, french))
            assertEquals(listOf(english.uri.toString()), children().filter { it.isEnabled }.map { it.fileUri })

            scan(listOf(parent, french))
            assertEquals(listOf(french.uri.toString()), children().map { it.fileUri })
        }

    private fun children() = ChdFamily(database.chdFileDao().selectAll()).childrenOf(parent.uri.toString())

    /** Only what a version 5 header needs to be recognised; hashes are one repeated byte. */
    private fun header(
        sha1: Int,
        parent: Int = 0,
    ) = ByteArray(124).also { bytes ->
        "MComprHD".toByteArray().copyInto(bytes)
        bytes[15] = 5
        bytes[58] = 0x10
        bytes.fill(sha1.toByte(), 84, 104)
        bytes.fill(parent.toByte(), 104, 124)
    }

    private fun game(file: BaseStorageFile) =
        Game(
            fileName = file.name,
            fileUri = file.uri.toString(),
            title = file.extensionlessName,
            systemId = SystemID.PS2.dbname,
            developer = null,
            coverFrontUrl = null,
            lastIndexedAt = 1L,
            fileSize = file.size,
            fileLastModified = file.lastModified,
        )

    private fun file(name: String) =
        BaseStorageFile(
            name = name,
            size = 1000L,
            uri = Uri.parse("content://storage/ps2/${Uri.encode(name)}"),
            lastModified = 500L,
        )

    private suspend fun scan(files: List<BaseStorageFile>) {
        val provider = FakeStorageProvider(files, contents)
        val registry = StorageProviderRegistry(context, setOf(provider))
        val directories = DirectoriesManager(context)
        OmnidroidLibrary(
            database,
            { registry },
            { FakeMetadataProvider },
            BiosManager(directories),
            sliceStamps,
            directories,
        ).indexLibrary()
    }

    private class FakeStorageProvider(
        private val files: List<BaseStorageFile>,
        private val contents: Map<Uri, ByteArray>,
    ) : StorageProvider {
        override val id = "fake"
        override val name = "Fake"
        override val uriSchemes = listOf("content")
        override val prefsFragmentClass = null
        override val enabledByDefault = true

        override fun listBaseStorageFiles(options: StorageListOptions): Flow<List<BaseStorageFile>> = flowOf(files)

        override fun getInputStream(uri: Uri): InputStream? = contents[uri]?.inputStream()

        override fun openRandomAccess(uri: Uri): RandomAccessBytes? = contents[uri]?.let(::ByteArraySource)

        override fun getStorageFile(baseStorageFile: BaseStorageFile): StorageFile? = null

        override fun getGameRomFiles(
            game: Game,
            dataFiles: List<DataFile>,
            allowVirtualFiles: Boolean,
        ): RomFiles = throw UnsupportedOperationException()
    }

    private object FakeMetadataProvider : GameMetadataProvider {
        override val databaseVersion = 1

        override suspend fun sliceStamps(): Map<String, String> = emptyMap()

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
}
