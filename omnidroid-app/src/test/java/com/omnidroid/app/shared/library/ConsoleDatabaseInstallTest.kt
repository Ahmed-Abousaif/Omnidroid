package com.omnidroid.app.shared.library

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.omnidroid.lib.core.SyncProgressTracker
import com.omnidroid.lib.library.CoreID
import com.omnidroid.metadata.libretrodb.MetadataSliceInstallerImpl
import com.omnidroid.metadata.libretrodb.db.LibretroDBManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class ConsoleDatabaseInstallTest {
    @Test
    fun aDatabaseThatFailsToDownloadLeavesNoProgressBehind() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Application>()
            val shown = mutableListOf<String>()
            val http =
                serving { path ->
                    SyncProgressTracker.progress.value?.let { shown += it.displayMessage }
                    manifest("s", 1).toByteArray().takeIf { path.endsWith("/azahar/manifest.json") }
                }
            val database = LibretroDBManager(context).dbInstance
            try {
                val installer = MetadataSliceInstallerImpl(database, http) {}
                val installed = installer.ensureSlices(context, listOf(CoreID.AZAHAR, CoreID.MELONDS_DS, CoreID.MGBA))
                assertEquals(emptySet<String>(), installed)
                assertEquals(setOf("Installing database: Nintendo 3DS (1/3)"), shown.toSet())
                assertNull(SyncProgressTracker.progress.value)
            } finally {
                database.close()
                SyncProgressTracker.clear()
            }
        }

    @Test
    fun installsRunningAtOnceKeepTheDatabaseIntact() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Application>()
            val file = slice(context)
            val http =
                serving { path ->
                    if (path.endsWith("/manifest.json")) manifest(sha256(file), file.size).toByteArray() else file
                }
            val database = LibretroDBManager(context).dbInstance
            try {
                val installer = MetadataSliceInstallerImpl(database, http) {}
                val installs =
                    List(12) {
                        async(Dispatchers.IO) { installer.ensureSlices(context, listOf(CoreID.AZAHAR), force = true) }
                    }
                assertEquals(List(12) { setOf("3ds") }, installs.awaitAll())
                assertEquals(ROWS, database.sliceDao().find("3ds")?.rows)
                database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM games").use {
                    it.moveToFirst()
                    assertEquals(ROWS, it.getInt(0))
                }
            } finally {
                database.close()
            }
        }

    /** A console database as published: gzipped SQLite with the columns the app copies. */
    private fun slice(context: Application): ByteArray {
        val file = context.getDatabasePath("published.sqlite").apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE games (name, system, crc32, serial, code, size, romHash, normalizedName, rawName)")
            db.execSQL(
                "WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < $ROWS) " +
                    "INSERT INTO games (name, system) SELECT 'Game ' || i, '3ds' FROM n",
            )
        }
        val gzip = ByteArrayOutputStream()
        GZIPOutputStream(gzip).use { it.write(file.readBytes()) }
        return gzip.toByteArray()
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest
            .getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun manifest(
        sha: String,
        size: Int,
    ): String {
        val slice =
            """{"sliceId":"3ds","systems":["3ds"],"file":"3ds.sqlite.gz","sha256":"$sha","size":$size,"rows":$ROWS}"""
        return """{"schemaVersion":4,"manifestSha":"m","slices":[$slice]}"""
    }

    /** Answers with what [body] gives for a path, or refuses like an overloaded server. */
    private fun serving(body: (String) -> ByteArray?) =
        OkHttpClient
            .Builder()
            .addInterceptor { chain ->
                val answer = body(chain.request().url.encodedPath)
                Response
                    .Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(if (answer == null) 429 else 200)
                    .message("")
                    .body((answer ?: ByteArray(0)).toResponseBody())
                    .build()
            }.build()

    private companion object {
        const val ROWS = 3000
    }
}
