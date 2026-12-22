package com.omnidroid.app.shared.metadata

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.omnidroid.app.shared.covers.CoverCacheStore
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.db.entity.GameArtwork
import com.omnidroid.lib.library.db.entity.GameIdentity
import com.omnidroid.lib.library.metadata.ArcadeResolution
import com.omnidroid.lib.library.metadata.GameMetadata
import com.omnidroid.lib.library.metadata.GameMetadataProvider
import com.omnidroid.lib.library.metadata.catalog.CatalogKeys
import com.omnidroid.lib.library.scan.MetadataKey
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE)
class TitleRecheckTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database =
        Room
            .inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    private var installed = mapOf("nes" to "1")
    private var described = 0

    /** Knows "Mega Man 2 (USA)" as "Mega Man II", and nothing else. */
    private val titles =
        object : GameMetadataProvider {
            override val databaseVersion = 1

            override suspend fun sliceStamps() = installed

            override suspend fun describe(
                systemId: String,
                fallbackTitle: String,
                key: MetadataKey?,
                fileSize: Long,
            ): GameMetadata {
                described++
                val isKnown = fallbackTitle.startsWith("Mega Man 2")
                return GameMetadata(
                    name = if (isKnown) "Mega Man II (USA)" else fallbackTitle,
                    system = systemId,
                    romName = null,
                    developer = null,
                    matchMethod = if (isKnown) "local_title" else "filename",
                )
            }

            override suspend fun resolveArcade(
                setName: String,
                memberCrcs: List<String>,
            ): ArcadeResolution? = null

            override suspend fun findCartridge(crc: String): GameMetadata? = null
        }
    private val settings = MetadataSettings(context)
    private val repository =
        MetadataRepository(
            context,
            database,
            titles,
            CatalogClient(settings, OkHttpClient(), "https://catalog.test"),
            settings,
        ) { CoverCacheStore(context) }

    /** Preferences are shared by all tests in this process. */
    @Before
    fun setUp() {
        settings.recheckedSystems = emptySet()
    }

    @After
    fun tearDown() = database.close()

    private fun add(
        id: Int,
        file: String,
        method: String = "local_title",
        change: (Game) -> Game = { it },
    ) = runBlocking {
        val game =
            Game(
                id = id,
                fileName = "$file (USA).nes",
                fileUri = "file:///$id.nes",
                title = "Mega Man",
                systemId = "nes",
                developer = null,
                coverFrontUrl = COVER,
                lastIndexedAt = 1L,
            )
        database.gameDao().insert(listOf(change(game)))
        val identity =
            GameIdentity(
                gameId = id,
                identityKey = CatalogKeys.fingerprint("nes", "Mega Man", null, null),
                lookupKey = CatalogKeys.lookup("nes", "Mega Man"),
                system = "nes",
                title = "Mega Man",
                alternateTitle = file.takeIf { it != "Mega Man" },
                region = null,
                keyType = null,
                keyValue = null,
                matchMethod = method,
                updatedAt = 1L,
            )
        database.catalogDao().putIdentity(identity)
        database.catalogDao().putManualArtwork(GameArtwork(id, identity.identityKey, "igdb", COVER))
    }

    private fun game(id: Int) = runBlocking { database.gameDao().selectById(id)!! }

    private fun recheck() = runBlocking { repository.recheckTitles() }

    @Test
    fun `a wrong title and its cover are corrected`() =
        runBlocking {
            add(1, "Mega Man")
            add(2, "Mega Man 2")
            add(3, "Mega Man Homebrew")
            recheck()

            assertEquals("Mega Man", game(1).title)
            assertEquals(COVER, game(1).coverFrontUrl)
            assertEquals("Mega Man II (USA)", game(2).title)
            assertNull(game(2).coverFrontUrl)
            assertNull(database.catalogDao().artwork(2))
            assertEquals(CatalogKeys.lookup("nes", "Mega Man II"), database.catalogDao().identity(2)!!.lookupKey)
            assertEquals("Mega Man Homebrew", game(3).title)
            assertEquals("filename", database.catalogDao().identity(3)!!.matchMethod)
        }

    @Test
    fun `choices made by hand and exact matches are left alone`() {
        add(1, "Mega Man 2") { it.copy(isManualMatch = true) }
        add(2, "Mega Man 2") { it.copy(customCoverPath = "/cover.png", customCoverOrigin = "user") }
        add(3, "Mega Man 2", method = "key:CRC")
        recheck()

        listOf(1, 2, 3).forEach {
            assertEquals("Mega Man", game(it).title)
            assertEquals(COVER, game(it).coverFrontUrl)
        }
        assertEquals(0, described)
    }

    @Test
    fun `it runs once, after the title data is installed`() {
        add(1, "Mega Man 2")
        installed = emptyMap()
        recheck()
        assertEquals("Mega Man", game(1).title)

        installed = mapOf("nes" to "1")
        recheck()
        recheck()
        assertEquals(1, described)
        assertNotNull(runBlocking { database.catalogDao().identity(1) })
    }

    private companion object {
        const val COVER = "https://images.igdb.com/igdb/image/upload/t_cover_big/co1.jpg"
    }
}
