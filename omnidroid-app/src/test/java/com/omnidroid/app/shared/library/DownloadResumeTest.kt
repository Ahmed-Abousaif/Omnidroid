package com.omnidroid.app.shared.library

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.res.Resources
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.room.Room
import androidx.work.Configuration
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.omnidroid.app.shared.covers.CoverCacheStore
import com.omnidroid.app.shared.metadata.CatalogClient
import com.omnidroid.app.shared.metadata.MetadataRepository
import com.omnidroid.app.shared.metadata.MetadataSettings
import com.omnidroid.lib.core.CoreDownloadProgress
import com.omnidroid.lib.core.CoreUpdater
import com.omnidroid.lib.core.CoresSelection
import com.omnidroid.lib.core.MetadataSliceInstaller
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.CatalogLookup
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.db.entity.GameIdentity
import com.omnidroid.lib.library.metadata.ArcadeResolution
import com.omnidroid.lib.library.metadata.GameMetadata
import com.omnidroid.lib.library.metadata.GameMetadataProvider
import com.omnidroid.lib.library.metadata.catalog.CatalogArtwork
import com.omnidroid.lib.library.metadata.catalog.CatalogGame
import com.omnidroid.lib.library.metadata.catalog.CatalogKeys
import com.omnidroid.lib.library.metadata.catalog.CatalogResolution
import com.omnidroid.lib.library.scan.MetadataKey
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.ByteArrayOutputStream
import java.io.IOException

/** Runs the real workers with WorkManager's test driver, which decides when the network is back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class DownloadResumeTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private enum class Net { NONE, MOBILE, WIFI }

    private lateinit var context: Context
    private lateinit var database: RetrogradeDatabase
    private lateinit var settings: MetadataSettings
    private var coverCode = 200
    private var dropsAtCover = 0
    private var coverRequests = 0
    private var hasSlices = true
    private var coreDownloads = 0
    private var onCoreDownload: () -> Unit = {}

    @Before
    fun setUp() {
        context = AppContext(RuntimeEnvironment.getApplication())
        connect(Net.WIFI)
        database =
            Room
                .inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        settings = MetadataSettings(context)
        // Preferences are shared by all tests in this process.
        setWifiOnly(true)
        settings.cursor = 0
        settings.coversLeft = false
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration
                .Builder()
                .setWorkerFactory(
                    object : WorkerFactory() {
                        override fun createWorker(
                            appContext: Context,
                            workerClassName: String,
                            workerParameters: WorkerParameters,
                        ): ListenableWorker =
                            ArtworkEnrichmentWork(appContext, workerParameters, database, repository(), settings)
                    },
                ).build(),
        )
    }

    @After
    fun tearDown() {
        WorkManagerTestInitHelper.closeWorkDatabase()
        database.close()
    }

    @Test
    fun `covers continue where they stopped when the network is back`() {
        addGames(3)
        dropsAtCover = 2
        ArtworkEnrichmentWork.schedule(context, reset = true)
        val first = artwork().single()

        run(first)

        assertEquals(WorkInfo.State.SUCCEEDED, state(first))
        assertEquals(0, settings.cursor)
        assertNotNull(cover(1))
        assertNull(cover(2))
        val next = artwork().single { it.id != first.id }
        assertEquals("Waits for the network instead of a growing delay", WorkInfo.State.ENQUEUED, next.state)
        assertEquals(0, next.runAttemptCount)

        // The process may be gone by now: everything the new work needs is saved.
        connect(Net.WIFI)
        dropsAtCover = 0
        forgetFailures()
        run(next)

        listOf(1, 2, 3).forEach { assertNotNull("Cover $it", cover(it)) }
    }

    @Test
    fun `a server error keeps the growing delay`() {
        addGames(1)
        coverCode = 503
        ArtworkEnrichmentWork.schedule(context, reset = true)
        val work = artwork().single()

        run(work)

        val after = artwork().single()
        assertEquals(work.id, after.id)
        assertEquals(WorkInfo.State.ENQUEUED, after.state)
        assertEquals(1, after.runAttemptCount)
    }

    @Test
    fun `a cover that does not exist is not tried again`() {
        addGames(1)
        coverCode = 404
        ArtworkEnrichmentWork.schedule(context, reset = true)

        run(artwork().single())

        assertEquals(WorkInfo.State.SUCCEEDED, artwork().single().state)
        assertEquals(1, coverRequests)
    }

    @Test
    fun `covers wait for Wi-Fi unless mobile data is allowed`() {
        ArtworkEnrichmentWork.schedule(context)
        assertEquals(NetworkType.UNMETERED, artwork().single().constraints.requiredNetworkType)

        setWifiOnly(false)
        ArtworkEnrichmentWork.schedule(context)
        val waiting = artwork().single { !it.state.isFinished }
        assertEquals(NetworkType.CONNECTED, waiting.constraints.requiredNetworkType)
    }

    @Test
    fun `on mobile data covers wait for Wi-Fi`() {
        assertEquals(WaitingFor.WIFI, waitingFor(hasWork = true, isAllowed = false, isOnline = true))
        assertEquals(WaitingFor.INTERNET, waitingFor(hasWork = true, isAllowed = false, isOnline = false))
        assertNull(waitingFor(hasWork = true, isAllowed = true, isOnline = true))
        assertNull(waitingFor(hasWork = false, isAllowed = false, isOnline = false))
    }

    @Test
    fun `an emulator download that lost the network waits for it`() {
        addGames(1)
        onCoreDownload = {
            connect(Net.NONE)
            throw IOException("No network")
        }

        assertEquals(ListenableWorker.Result.success(), runBlocking { coreWork().doWork() })

        assertEquals(1, coreDownloads)
        val waiting = deferred().single()
        assertEquals(WorkInfo.State.ENQUEUED, waiting.state)
        assertEquals(NetworkType.UNMETERED, waiting.constraints.requiredNetworkType)
    }

    @Test
    fun `an emulator server error is retried first and then continues in the background`() {
        addGames(1)
        onCoreDownload = { throw IOException("Server error") }

        assertEquals(ListenableWorker.Result.retry(), runBlocking { coreWork().doWork() })
        assertEquals(0, deferred().size)
        assertEquals(ListenableWorker.Result.success(), runBlocking { coreWork(attempt = 2).doWork() })
        assertEquals(1, deferred().size)
        assertEquals(ListenableWorker.Result.retry(), runBlocking { coreWork(attempt = 5, isDeferred = true).doWork() })
        assertEquals(3, coreDownloads)
    }

    @Test
    fun `title data waits for any network`() {
        addGames(1)
        hasSlices = false
        onCoreDownload = { connect(Net.NONE) }

        assertEquals(ListenableWorker.Result.success(), runBlocking { coreWork().doWork() })
        assertEquals(NetworkType.CONNECTED, deferred().single().constraints.requiredNetworkType)

        hasSlices = true
        connect(Net.WIFI)
        onCoreDownload = {}
        runBlocking { coreWork().doWork() }
        assertEquals(WorkInfo.State.CANCELLED, deferred().single().state)
    }

    private fun artwork(): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(ArtworkEnrichmentWork.NAME).get()

    private fun deferred(): List<WorkInfo> =
        WorkManager
            .getInstance(context)
            .getWorkInfosForUniqueWork(LibraryIndexScheduler.DEFERRED_CORE_UPDATE_WORK_ID)
            .get()

    private fun state(work: WorkInfo) = artwork().single { it.id == work.id }.state

    private fun cover(id: Int) = runBlocking { database.gameDao().selectById(id)?.coverFrontUrl }

    /** Lets the work start, and waits until it is done or queued again. */
    private fun run(work: WorkInfo) {
        val driver = WorkManagerTestInitHelper.getTestDriver(context)!!
        driver.setInitialDelayMet(work.id)
        driver.setAllConstraintsMet(work.id)
        val end = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < end) {
            val now = artwork().single { it.id == work.id }
            if (now.state.isFinished ||
                (now.state == WorkInfo.State.ENQUEUED && now.runAttemptCount > work.runAttemptCount)
            ) {
                return
            }
            Thread.sleep(20)
        }
        error("The work did not finish: ${artwork()}")
    }

    /** A failed address is left alone for a minute. */
    private fun forgetFailures() = runBlocking { database.catalogDao().clearArtworkAttempts() }

    private fun setWifiOnly(value: Boolean) {
        SharedPreferencesHelper
            .getSharedPreferences(context)
            .edit()
            .putBoolean(context.getString(com.omnidroid.lib.R.string.pref_key_background_wifi_only), value)
            .commit()
    }

    private fun connect(net: Net) {
        val manager = shadowOf(context.getSystemService(ConnectivityManager::class.java))
        val network = context.getSystemService(ConnectivityManager::class.java).allNetworks.first()
        val capabilities = ShadowNetworkCapabilities.newInstance()
        if (net != Net.NONE) shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (net == Net.WIFI) {
            shadowOf(capabilities).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        } else {
            shadowOf(capabilities).removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        }
        manager.setNetworkCapabilities(network, capabilities)
        context.getSystemService(ConnectivityManager::class.java).activeNetwork?.let {
            manager.setNetworkCapabilities(it, capabilities)
        }
    }

    /** Games the catalog already knows, so only their covers are left to download. */
    private fun addGames(count: Int) =
        runBlocking {
            (1..count).forEach { id ->
                val title = "Game $id"
                database.gameDao().insert(
                    listOf(
                        Game(
                            id = id,
                            fileName = "$title.gba",
                            fileUri = "file:///$id.gba",
                            title = title,
                            systemId = "gba",
                            developer = null,
                            coverFrontUrl = null,
                            lastIndexedAt = 1L,
                        ),
                    ),
                )
                val key = CatalogKeys.lookup("gba", title)
                database.catalogDao().putIdentity(
                    GameIdentity(
                        gameId = id,
                        identityKey = CatalogKeys.fingerprint("gba", title, null, null),
                        lookupKey = key,
                        system = "gba",
                        title = title,
                        alternateTitle = null,
                        region = null,
                        keyType = null,
                        keyValue = null,
                        matchMethod = "filename",
                        updatedAt = 1L,
                    ),
                )
                val url = "https://images.igdb.com/igdb/image/upload/t_cover_big/co$id.jpg"
                val match =
                    CatalogGame(
                        provider = "igdb",
                        providerGameId = "$id",
                        title = title,
                        sourceUrl = "https://www.igdb.com/games/$id",
                        assets =
                            listOf(
                                CatalogArtwork(kind = "cover", url = url, imageId = "co$id", provider = "igdb"),
                            ),
                        detailsComplete = true,
                    )
                val payload = Json { encodeDefaults = true }.encodeToString(CatalogResolution(key, "matched", match))
                database.catalogDao().putLookup(CatalogLookup(key, "matched", payload, 0, 1L))
            }
        }

    /** A new repository and cover cache each time, like after the process was gone. */
    private fun repository(): MetadataRepository {
        val covers =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    coverRequests++
                    if (dropsAtCover == coverRequests) {
                        connect(Net.NONE)
                        throw IOException("Connection lost")
                    }
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(coverCode)
                        .message("test")
                        .body(PNG.toResponseBody(null))
                        .build()
                }.build()
        val api = OkHttpClient.Builder().addInterceptor { throw IOException("Not needed") }.build()
        val store = CoverCacheStore(context, covers)
        return MetadataRepository(
            context,
            database,
            NoTitles,
            CatalogClient(settings, api, "https://catalog.test"),
            settings,
        ) { store }
    }

    private fun coreWork(
        attempt: Int = 0,
        isDeferred: Boolean = false,
    ): CoreUpdateWork =
        TestListenableWorkerBuilder<CoreUpdateWork>(context)
            .setRunAttemptCount(attempt)
            .setInputData(Data.Builder().putBoolean(LibraryIndexScheduler.KEY_DEFERRED, isDeferred).build())
            .setWorkerFactory(
                object : WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: WorkerParameters,
                    ): ListenableWorker =
                        CoreUpdateWork(
                            appContext,
                            workerParameters,
                            database,
                            cores,
                            CoresSelection { SharedPreferencesHelper.getSharedPreferences(context) },
                            slices,
                            DirectoriesManager(context),
                        )
                },
            ).build()

    private val cores =
        object : CoreUpdater {
            override suspend fun downloadCores(
                context: Context,
                coreIDs: List<CoreID>,
                onProgress: (CoreDownloadProgress) -> Unit,
            ) {
                coreDownloads++
                onCoreDownload()
            }

            override suspend fun uninstallCores(
                context: Context,
                coreIDs: List<CoreID>,
            ) = Unit

            override suspend fun refreshAssets(
                context: Context,
                coreIDs: List<CoreID>,
            ) = Unit

            override suspend fun removeAssets(
                context: Context,
                coreIDs: List<CoreID>,
            ) = Unit
        }

    private val slices =
        object : MetadataSliceInstaller {
            override suspend fun ensureSlices(
                context: Context,
                coreIDs: List<CoreID>,
                force: Boolean,
            ) = emptySet<String>()

            override suspend fun hasSlices(coreIDs: List<CoreID>) = hasSlices

            override suspend fun removeSlices(sliceIds: Collection<String>) = Unit
        }

    private object NoTitles : GameMetadataProvider {
        override val databaseVersion = 1

        override suspend fun sliceStamps() = emptyMap<String, String>()

        override suspend fun describe(
            systemId: String,
            fallbackTitle: String,
            key: MetadataKey?,
            fileSize: Long,
        ) = GameMetadata(name = null, system = systemId, romName = null, developer = null)

        override suspend fun resolveArcade(
            setName: String,
            memberCrcs: List<String>,
        ): ArcadeResolution? = null

        override suspend fun findCartridge(crc: String): GameMetadata? = null
    }

    /** These tests run without the app's resources, so every text is just its id. */
    private inner class AppContext(
        base: Context,
    ) : ContextWrapper(base) {
        private val files = temporary.newFolder()
        private val texts =
            @Suppress("DEPRECATION")
            object : Resources(base.assets, base.resources.displayMetrics, base.resources.configuration) {
                override fun getText(id: Int): CharSequence = "text$id"

                override fun getString(id: Int): String = "text$id"

                override fun getString(
                    id: Int,
                    vararg formatArgs: Any?,
                ): String = "text$id"

                override fun getBoolean(id: Int): Boolean = false
            }

        override fun getApplicationContext(): Context = this

        override fun getResources(): Resources = texts

        override fun getFilesDir() = files

        // Robolectric has no folder for native libraries.
        override fun getApplicationInfo() =
            ApplicationInfo(super.getApplicationInfo()).apply { nativeLibraryDir = files.path }
    }

    private companion object {
        val PNG: ByteArray by lazy {
            val bitmap = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
            ByteArrayOutputStream()
                .also {
                    bitmap.compress(
                        android.graphics.Bitmap.CompressFormat.PNG,
                        100,
                        it,
                    )
                }.toByteArray()
        }
    }
}
