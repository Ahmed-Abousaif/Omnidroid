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
import com.omnidroid.lib.library.scan.MetadataKey
import com.omnidroid.lib.library.scan.RandomAccessBytes
import com.omnidroid.lib.library.scan.SwitchContent
import com.omnidroid.lib.library.scan.SwitchContentTest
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
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OmnidroidLibrarySwitchContentTest {
    private lateinit var context: Context
    private lateinit var database: RetrogradeDatabase
    private lateinit var sliceStamps: SliceStampStore

    private val base = file("Nine Sols.nsp")
    private val update = file("Nine Sols Update.nsp")
    private val dlc = file("Onimusha DLC [0100AAAA0000F001].nsp")
    private val compressedDlc = file("Nine Sols DLC.nsz")
    private val contents =
        mapOf(
            base.uri to ticket("0100B5000F2CE000"),
            update.uri to ticket("0100B5000F2CE800"),
            compressedDlc.uri to ticket("0100B5000F2CF001"),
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
    fun updatesAndDlcLeaveTheGameList() =
        runBlocking {
            // An earlier version listed the update as a game of its own.
            database.gameDao().insert(
                listOf(
                    Game(
                        fileName = update.name,
                        fileUri = update.uri.toString(),
                        title = "Nine Sols",
                        systemId = SystemID.SWITCH.dbname,
                        developer = null,
                        coverFrontUrl = null,
                        lastIndexedAt = 1L,
                        fileSize = update.size,
                        fileLastModified = update.lastModified,
                    ),
                ),
            )

            scan(listOf(base, update, dlc, compressedDlc))

            val games = database.gameDao().selectAllBlocking()
            assertEquals(listOf(base.uri.toString()), games.map { it.fileUri })
            val dao = database.switchContentDao()
            assertEquals("0100B5000F2CE000", dao.selectByUri(base.uri.toString())?.titleId)
            assertEquals(
                listOf(update.uri.toString(), compressedDlc.uri.toString()),
                dao.selectAddons("0100B5000F2CE000").map { it.fileUri },
            )
            assertEquals(SwitchContent.Kind.DLC, dao.selectByUri(dlc.uri.toString())?.kind)
        }

    @Test
    fun rescanKeepsTogglesAndDropsDeletedFiles() =
        runBlocking {
            scan(listOf(base, update, dlc))
            database.switchContentDao().setEnabled(update.uri.toString(), false)

            scan(listOf(base, update))

            val dao = database.switchContentDao()
            assertFalse(dao.selectByUri(update.uri.toString())!!.isEnabled)
            assertEquals(null, dao.selectByUri(dlc.uri.toString()))
            assertEquals(1, database.gameDao().selectAllBlocking().size)
        }

    private fun ticket(titleId: String) =
        SwitchContentTest.pfs0(listOf("${titleId}0000000000000004.tik" to ByteArray(4)))

    private fun file(name: String) =
        BaseStorageFile(
            name = name,
            size = 1000L,
            uri = Uri.parse("content://storage/switch/${Uri.encode(name)}"),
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
        ) = GameMetadata(name = fallbackTitle, system = systemId, romName = null, developer = null, thumbnail = null)

        override suspend fun resolveArcade(
            setName: String,
            memberCrcs: List<String>,
        ): ArcadeResolution? = null

        override suspend fun findCartridge(crc: String): GameMetadata? = null
    }
}
