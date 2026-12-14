package com.omnidroid.lib.core

import android.net.Uri
import android.os.Build
import android.os.Process
import com.omnidroid.common.files.safeDelete
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.File
import java.io.IOException

/**
 * Installs emulator cores from the OmnidroidCores repository into one folder per release.
 *
 * Moving to a new release never removes a working core first: a core whose contents did not change is
 * moved over without downloading, and any other older copy stays until its replacement is in place.
 */
class GithubCoreDownloader(
    private val directoriesManager: DirectoriesManager,
    private val api: CoreUpdater.CoreManagerApi,
    loadChecksums: () -> CoreChecksums? = { CoreChecksums.load(directoriesManager.context) },
) {
    private val checksums by lazy(loadChecksums)

    suspend fun retrieve(
        coreID: CoreID,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): File =
        downloadMutex.withLock {
            val mainCoresDirectory = directoriesManager.getCoresDirectory()
            findCached(mainCoresDirectory, coreID)?.let { return@withLock it }

            val abi = Build.SUPPORTED_ABIS.first()
            val expected = checksums?.find(abi, coreID.libretroFileName)
            val version = versionFor(coreID)
            val destFile = File(File(mainCoresDirectory, version).apply { mkdirs() }, coreID.libretroFileName)

            if (!reuseOlderCopy(mainCoresDirectory, destFile, expected)) {
                Timber.i("Downloading core $coreID from github")
                // Use raw.githubusercontent.com so downloads work without relying on github.com redirects.
                val uri =
                    BASE_URI
                        .buildUpon()
                        .appendEncodedPath("$version/omnidroid_core_${coreID.coreName}/src/main/jniLibs/")
                        .appendPath(abi)
                        .appendPath(coreID.libretroFileName)
                        .build()
                download(uri, destFile, expected, onProgress)
            }
            deleteOlderCopies(mainCoresDirectory, destFile)
            destFile
        }

    private fun reuseOlderCopy(
        coresDirectory: File,
        destFile: File,
        expected: CoreChecksums.Entry?,
    ): Boolean {
        if (expected == null) return false
        val unchanged = olderCopies(coresDirectory, destFile).firstOrNull { expected.matches(it) } ?: return false
        Timber.i("Core ${destFile.name} did not change since ${unchanged.parentFile?.name}")
        destFile.safeDelete()
        return unchanged.renameTo(destFile)
    }

    private suspend fun download(
        uri: Uri,
        destFile: File,
        expected: CoreChecksums.Entry?,
        onProgress: (Long, Long) -> Unit,
    ) {
        // The library and a running game are separate processes and may install the same core at once.
        val stagedFile = File(destFile.path + ".${Process.myPid()}.part")
        try {
            downloadFile(uri, stagedFile, expected?.size ?: 0L, onProgress)
            if (expected != null && !expected.matches(stagedFile)) {
                throw IOException("${destFile.name} does not match the published core")
            }
            stagedFile.setReadable(true, false)
            stagedFile.setExecutable(true, false)
            check(stagedFile.renameTo(destFile)) { "Could not install ${destFile.name}" }
        } finally {
            stagedFile.safeDelete()
        }
    }

    private suspend fun downloadFile(
        uri: Uri,
        destFile: File,
        expectedSize: Long,
        onProgress: (Long, Long) -> Unit,
    ) {
        val response = api.downloadFile(uri.toString())
        if (!response.isSuccessful) {
            val message = response.errorBody()?.use { it.string() } ?: "Download error"
            Timber.e("Download core response was unsuccessful: HTTP ${response.code()} $message")
            throw IOException(message)
        }
        val caller = currentCoroutineContext()
        val body = response.body() ?: throw IOException("Empty download body")
        body.use { responseBody ->
            val total = responseBody.contentLength().takeIf { it > 0L } ?: expectedSize
            responseBody.byteStream().use { input ->
                destFile.outputStream().use { output ->
                    val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                    var downloaded = 0L
                    while (true) {
                        caller.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                }
            }
        }
        if (destFile.length() == 0L) throw IOException("Downloaded core file was empty")
    }

    private fun olderCopies(
        coresDirectory: File,
        destFile: File,
    ): List<File> =
        coresDirectory
            .listFiles()
            .orEmpty()
            .filter { it.isDirectory && it != destFile.parentFile }
            .map { File(it, destFile.name) }
            .filter { it.isFile }

    /** Removes what [installed] replaces, and releases that hold no core the app could still use. */
    private fun deleteOlderCopies(
        coresDirectory: File,
        installed: File,
    ) {
        olderCopies(coresDirectory, installed).forEach { it.safeDelete() }
        outdatedReleases(coresDirectory)
            .filter { release -> release.list().orEmpty().none { it in coreFileNames } }
            .forEach { it.deleteRecursively() }
    }

    companion object {
        private const val DOWNLOAD_BUFFER_BYTES = 64 * 1024
        private val downloadMutex = Mutex()
        private val coreFileNames = CoreID.values().mapTo(mutableSetOf()) { it.libretroFileName }

        fun findCached(
            coresDirectory: File,
            coreID: CoreID,
        ): File? =
            File(File(coresDirectory, versionFor(coreID)), coreID.libretroFileName)
                .takeIf { it.isFile && it.length() > 0L }

        private val coreRevisions =
            mapOf(
                CoreID.GEARSYSTEM to "82f48903667db8804e1d6898f647ee593a9f25dd",
                CoreID.OPENCDI to "7fc7b350f4fe265623bfe5a5d887fce4bca916d9",
                CoreID.ARMSX3 to "baace9fd38bb18b7b41306cc4f7cad50ce2d3269",
            )

        fun versionFor(coreID: CoreID): String = coreRevisions[coreID] ?: CORES_VERSION

        private fun outdatedReleases(coresDirectory: File): List<File> {
            val current = CoreID.values().mapTo(mutableSetOf(), ::versionFor)
            return coresDirectory.listFiles().orEmpty().filter { it.isDirectory && it.name !in current }
        }

        /** Call once every needed core is current: whatever earlier releases still hold is unused. */
        fun deleteOutdatedReleases(coresDirectory: File) =
            outdatedReleases(coresDirectory).forEach { it.deleteRecursively() }

        // Keep in sync with omnidroid-app versionName / OmnidroidCores git tags, then run
        // scripts/generate_core_checksums.py. A published tag must not be moved afterwards: the app
        // rejects cores that differ from the list it shipped with.
        const val CORES_VERSION = "4.0.0"
        val BASE_URI = Uri.parse("https://raw.githubusercontent.com/Ahmed-Abousaif/OmnidroidCores/")
    }
}
