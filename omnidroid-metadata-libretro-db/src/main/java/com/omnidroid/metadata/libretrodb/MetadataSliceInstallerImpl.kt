package com.omnidroid.metadata.libretrodb

import android.content.Context
import android.util.Log
import com.omnidroid.lib.core.GithubCoreDownloader
import com.omnidroid.lib.core.MetadataSliceInstaller
import com.omnidroid.lib.core.SliceCatalog
import com.omnidroid.lib.core.SliceInstallListener
import com.omnidroid.lib.core.SliceSizeStore
import com.omnidroid.lib.core.SyncProgressTracker
import com.omnidroid.lib.library.CoreID
import com.omnidroid.metadata.libretrodb.db.LibretroDatabase
import com.omnidroid.metadata.libretrodb.db.entity.VerifiedManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

class MetadataSliceInstallerImpl(
    private val database: LibretroDatabase,
    private val http: OkHttpClient,
    private val listener: SliceInstallListener,
) : MetadataSliceInstaller {
    private val mutex = Mutex()

    override suspend fun removeSlices(sliceIds: Collection<String>) {
        val distinct = sliceIds.distinct().filter { it.isNotBlank() }
        if (distinct.isEmpty()) return
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val dao = database.sliceDao()
                val db = database.openHelper.writableDatabase
                distinct.forEach { sliceId ->
                    val slice = SliceCatalog.byId(sliceId)
                    val systems =
                        slice?.systems
                            ?: dao
                                .find(sliceId)
                                ?.systems
                                ?.split(',')
                                ?.map { it.trim() }
                                ?.filter { it.isNotEmpty() }
                            ?: emptyList()
                    db.beginTransaction()
                    try {
                        if (systems.isNotEmpty()) {
                            val placeholders = systems.joinToString(",") { "?" }
                            db.execSQL(
                                "DELETE FROM games WHERE system IN ($placeholders)",
                                systems.toTypedArray(),
                            )
                            db.execSQL(
                                "DELETE FROM catalog_seeds WHERE system IN ($placeholders)",
                                systems.toTypedArray(),
                            )
                        }
                        db.execSQL("DELETE FROM installed_slices WHERE sliceId = ?", arrayOf(sliceId))
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }
                }
                // Drop verified manifests for cores that no longer have any installed slices.
                val remainingSourceCores =
                    dao.all().map { it.sourceCore }.toSet()
                SliceCatalog.slices
                    .flatMap { it.cores }
                    .distinct()
                    .filter { it !in remainingSourceCores }
                    .forEach { coreName -> dao.deleteVerified(coreName) }
                database.invalidationTracker.refreshVersionsAsync()
            }
        }
    }

    override suspend fun ensureSlices(
        context: Context,
        coreIDs: List<CoreID>,
        force: Boolean,
    ): Set<String> {
        val installed = mutableSetOf<String>()
        val distinctCores = coreIDs.distinct()
        val dao = database.sliceDao()
        val allExpected = distinctCores.flatMap { SliceCatalog.forCore(it) }.distinctBy { it.id }
        val neededSlices =
            if (force) {
                allExpected
            } else {
                allExpected.filter { slice ->
                    dao.find(slice.id)?.takeIf { it.schemaVersion == SliceCatalog.SCHEMA_VERSION } == null
                }
            }
        val totalNeeded = neededSlices.size
        var installedCount = 0

        val progress = SyncProgressTracker.session()
        try {
            distinctCores.forEach { core ->
                runCatching {
                    installed +=
                        ensureCore(context, core, force) { sliceId ->
                            installedCount++
                            progress.update(
                                stepText = "Installing database: ${SliceCatalog.displayName(sliceId)}",
                                current = installedCount,
                                total = totalNeeded.coerceAtLeast(installedCount),
                                isIndeterminate = false,
                            )
                        }
                }.onFailure {
                    Log.e(TAG, "Slice install failed for ${core.coreName}", it)
                    Timber.w(it, "Slice install failed for %s", core.coreName)
                }
            }
        } finally {
            progress.clear()
        }
        if (installed.isNotEmpty()) {
            listener.onSlicesInstalled(installed)
        }
        return installed
    }

    override suspend fun hasSlices(coreIDs: List<CoreID>): Boolean =
        coreIDs.flatMap { SliceCatalog.forCore(it) }.distinctBy { it.id }.all { slice ->
            database.sliceDao().find(slice.id)?.schemaVersion == SliceCatalog.SCHEMA_VERSION
        }

    private suspend fun ensureCore(
        context: Context,
        core: CoreID,
        force: Boolean = false,
        onSliceInstalling: ((String) -> Unit)? = null,
    ): Set<String> {
        val expected = SliceCatalog.forCore(core)
        if (expected.isEmpty()) return emptySet()
        val dao = database.sliceDao()
        val missing =
            expected.any { slice ->
                dao.find(slice.id)?.takeIf { it.schemaVersion == SliceCatalog.SCHEMA_VERSION } == null
            }
        if (!force && !missing && dao.verified(core.coreName, GithubCoreDownloader.versionFor(core)) != null) {
            return emptySet()
        }
        val bundle = openBundle(context, core)
        if (bundle == null) {
            Log.e(TAG, "No slice source for ${core.coreName}")
            return emptySet()
        }
        val manifest =
            runCatching { SliceManifest.parse(bundle.manifestJson) }.getOrElse {
                Log.e(TAG, "Bad slice manifest for ${core.coreName}", it)
                return emptySet()
            }
        val installed = mutableSetOf<String>()
        var complete = true
        expected.forEach { slice ->
            val entry = manifest.slices.firstOrNull { it.sliceId == slice.id }
            if (entry == null) {
                complete = false
                return@forEach
            }
            val current = dao.find(slice.id)
            if (
                !force &&
                !SliceCatalog.needsInstall(
                    current?.sha256,
                    current?.schemaVersion,
                    entry.sha256,
                    entry.schemaVersion,
                )
            ) {
                if (entry.schemaVersion != SliceCatalog.SCHEMA_VERSION) {
                    complete = false
                }
                return@forEach
            }
            onSliceInstalling?.invoke(slice.id)
            val imported =
                runCatching {
                    import(context, core, slice, entry, bundle)
                }.onFailure {
                    Log.e(TAG, "Failed to install slice ${slice.id}", it)
                    Timber.w(it, "Failed to install slice %s", slice.id)
                }.isSuccess
            if (imported) installed += slice.id else complete = false
        }
        if (complete) {
            mutex.withLock {
                dao.insertVerified(
                    VerifiedManifest(
                        coreName = core.coreName,
                        coresVersion = GithubCoreDownloader.versionFor(core),
                        manifestSha = manifest.manifestSha,
                    ),
                )
            }
        }
        return installed
    }

    private suspend fun import(
        context: Context,
        core: CoreID,
        slice: SliceCatalog.Slice,
        entry: SliceManifestEntry,
        bundle: SliceBundle,
    ) {
        val gzip = bundle.read(entry.file)
        if (gzip.size != entry.size || sha256(gzip) != entry.sha256) {
            error("Slice ${slice.id} checksum or size did not match (got ${gzip.size}, expected ${entry.size})")
        }
        // Its own file for each install: another one may be running, here or in the game's process, and
        // changing a file while it is attached makes Android delete the whole database as corrupt.
        val folder = File(context.cacheDir, "slices").apply { mkdirs() }
        // Left behind when the app was killed during an install.
        val abandoned = System.currentTimeMillis() - 60 * 60_000L
        folder.listFiles()?.filter { it.lastModified() < abandoned }?.forEach { it.delete() }
        val sqlite = File.createTempFile("${slice.id}-", ".sqlite", folder)
        try {
            GZIPInputStream(gzip.inputStream()).use { input ->
                sqlite.outputStream().use { output -> input.copyTo(output) }
            }
            copyIntoDatabase(core, slice, entry, sqlite)
            SliceSizeStore.record(context, slice.id, sqlite.length())
        } finally {
            sqlite.delete()
        }
    }

    private suspend fun copyIntoDatabase(
        core: CoreID,
        slice: SliceCatalog.Slice,
        entry: SliceManifestEntry,
        sqlite: File,
    ) {
        mutex.withLock {
            val db = database.openHelper.writableDatabase
            val path = sqlite.absolutePath.replace("'", "''")
            val systems = slice.systems.joinToString(",") { "'$it'" }
            // ATTACH/DETACH must sit outside the write transaction. DETACH inside an open
            // transaction fails with "database slice is locked", leaving the alias attached
            // so every later slice hits "database slice is already in use".
            runCatching { db.execSQL("DETACH DATABASE slice") }
            db.execSQL("ATTACH DATABASE '$path' AS slice")
            try {
                db.beginTransaction()
                try {
                    db.execSQL("DELETE FROM games WHERE system IN ($systems)")
                    db.execSQL("DELETE FROM catalog_seeds WHERE system IN ($systems)")
                    db.execSQL(
                        """
                        INSERT INTO games (name, system, crc32, serial, code, size, romHash, normalizedName, rawName)
                        SELECT name, system, crc32, serial, code, size, romHash, normalizedName, rawName FROM slice.games
                        """.trimIndent(),
                    )
                    val hasSeeds =
                        db
                            .query(
                                "SELECT 1 FROM slice.sqlite_master WHERE type = 'table' AND name = 'catalog_seeds'",
                            ).use {
                                it.moveToFirst()
                            }
                    if (hasSeeds) {
                        db.execSQL(
                            "INSERT OR REPLACE INTO catalog_seeds (system, lookupKey, payload) SELECT system, lookupKey, payload FROM slice.catalog_seeds WHERE system IN ($systems)",
                        )
                    }
                    db.execSQL(
                        """
                        INSERT OR REPLACE INTO installed_slices
                        (sliceId, sha256, schemaVersion, rows, sourceCore, installedAt, systems)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """.trimIndent(),
                        arrayOf(
                            slice.id,
                            entry.sha256,
                            entry.schemaVersion,
                            entry.rows,
                            core.coreName,
                            System.currentTimeMillis(),
                            slice.systems.joinToString(","),
                        ),
                    )
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            } finally {
                runCatching { db.execSQL("DETACH DATABASE slice") }
            }
            database.invalidationTracker.refreshVersionsAsync()
        }
    }

    private suspend fun openBundle(
        context: Context,
        core: CoreID,
    ): SliceBundle? {
        assetBundle(context, "libretro-db/${core.coreName}")?.let { return it }
        val sharedCore =
            when (core) {
                CoreID.MAME2003PLUS -> CoreID.FBNEO
                CoreID.CITRA -> CoreID.AZAHAR
                else -> null
            }
        if (sharedCore != null) {
            assetBundle(context, "libretro-db/${sharedCore.coreName}")?.let { return it }
        }
        assetBundle(context, "libretro-db/bundled")?.let { return it }
        val bundle = githubBundle(core)
        if (bundle == null && sharedCore != null) {
            return githubBundle(sharedCore)
        }
        return bundle
    }

    private fun assetBundle(
        context: Context,
        directory: String,
    ): SliceBundle? {
        val manifest =
            runCatching {
                context.assets
                    .open("$directory/manifest.json")
                    .bufferedReader()
                    .readText()
            }.getOrNull()
                ?: return null
        return object : SliceBundle {
            override val manifestJson = manifest

            override suspend fun read(fileName: String): ByteArray =
                context.assets.open("$directory/$fileName").use { it.readBytes() }
        }
    }

    private suspend fun githubBundle(core: CoreID): SliceBundle? {
        val revision = GithubCoreDownloader.versionFor(core)
        val base =
            GithubCoreDownloader.BASE_URI
                .buildUpon()
                .appendEncodedPath(
                    "$revision/omnidroid_core_${core.coreName}/src/main/assets/libretro-db/${core.coreName}",
                ).build()
                .toString()
                .trimEnd('/')
        val manifestUrl = "$base/manifest.json"
        val manifest =
            runCatching { httpGet(manifestUrl) }
                .getOrElse {
                    Log.e(TAG, "Slice manifest failed for ${core.coreName}: $manifestUrl", it)
                    return null
                }?.toString(Charsets.UTF_8) ?: return null
        return object : SliceBundle {
            override val manifestJson = manifest

            override suspend fun read(fileName: String): ByteArray =
                httpGet("$base/$fileName")
                    ?: error("Empty slice download for $fileName")
        }
    }

    private suspend fun httpGet(url: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val response =
                http
                    .newCall(
                        Request
                            .Builder()
                            .url(url)
                            .get()
                            .build(),
                    ).execute()
            response.use {
                if (!it.isSuccessful) {
                    Log.e(TAG, "HTTP ${it.code} for $url")
                    return@withContext null
                }
                it.body?.bytes()
            }
        }
}

private const val TAG = "OmnidroidSlices"

private interface SliceBundle {
    val manifestJson: String

    suspend fun read(fileName: String): ByteArray
}

internal data class SliceManifest(
    val schemaVersion: Int,
    val manifestSha: String,
    val slices: List<SliceManifestEntry>,
) {
    companion object {
        fun parse(json: String): SliceManifest {
            val root = JSONObject(json)
            val slices = root.getJSONArray("slices")
            return SliceManifest(
                schemaVersion = root.getInt("schemaVersion"),
                manifestSha = root.optString("manifestSha"),
                slices =
                    List(slices.length()) { index ->
                        val item = slices.getJSONObject(index)
                        val systems = item.getJSONArray("systems")
                        SliceManifestEntry(
                            sliceId = item.getString("sliceId"),
                            systems = List(systems.length()) { systems.getString(it) },
                            file = item.getString("file"),
                            sha256 = item.getString("sha256"),
                            size = item.getInt("size"),
                            rows = item.getInt("rows"),
                            schemaVersion = root.getInt("schemaVersion"),
                        )
                    },
            )
        }
    }
}

internal data class SliceManifestEntry(
    val sliceId: String,
    val systems: List<String>,
    val file: String,
    val sha256: String,
    val size: Int,
    val rows: Int,
    val schemaVersion: Int,
)

private fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
        "%02x".format(it)
    }
