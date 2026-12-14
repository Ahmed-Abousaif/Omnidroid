package com.omnidroid.archive

import android.os.ParcelFileDescriptor
import android.os.Process
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Format-neutral extraction helpers. Every entry point takes the [NativeArchiveOpener] of the
 * backend to use, so the same temp-file, seek-fallback, progress and cancellation handling serves
 * every native archive format.
 */
object ArchiveExtractor {
    // Kept as ".7zextract.tmp" so sweepStaleTempFiles still finds files left by older builds.
    const val TEMP_FILE_SUFFIX = ".7zextract.tmp"
    private const val PROGRESS_POLL_INTERVAL_MS = 250L

    fun sweepStaleTempFiles(rootDir: File) {
        if (!rootDir.exists()) return
        rootDir
            .walkTopDown()
            .filter { it.isFile && it.name.endsWith(TEMP_FILE_SUFFIX) }
            .forEach { runCatching { it.delete() } }
    }

    suspend fun <T> withSeekableArchive(
        opener: NativeArchiveOpener,
        openSourceFd: () -> ParcelFileDescriptor?,
        tempDir: File,
        openStreamFallback: (() -> InputStream?)? = null,
        block: suspend (NativeArchive) -> T,
    ): T {
        val opened = openSeekable(opener, openSourceFd, tempDir, openStreamFallback)
        try {
            return opened.archive.use { block(it) }
        } finally {
            opened.tempCopy?.delete()
        }
    }

    fun <T> withSeekableArchiveBlocking(
        opener: NativeArchiveOpener,
        openSourceFd: () -> ParcelFileDescriptor?,
        tempDir: File,
        openStreamFallback: (() -> InputStream?)? = null,
        block: (NativeArchive) -> T,
    ): T {
        val opened = openSeekable(opener, openSourceFd, tempDir, openStreamFallback)
        try {
            return opened.archive.use(block)
        } finally {
            opened.tempCopy?.delete()
        }
    }

    suspend fun extractEntryToFile(
        opener: NativeArchiveOpener,
        openSourceFd: () -> ParcelFileDescriptor?,
        entryName: String,
        destFile: File,
        maxMemoryBytes: Long = NativeArchive.defaultMaxMemoryBytes(),
        openStreamFallback: (() -> InputStream?)? = null,
        onProgress: ((decodedBytes: Long, totalBytes: Long) -> Unit)? = null,
    ) {
        val parentDir = destFile.parentFile ?: throw IOException("Destination has no parent directory: $destFile")
        parentDir.mkdirs()

        withSeekableArchive(opener, openSourceFd, parentDir, openStreamFallback) { archive ->
            val entry =
                findMatchingEntry(archive.entries(), entryName)
                    ?: throw ArchiveException(ArchiveError.IndexOutOfRange)

            extractResolvedEntry(
                archive = archive,
                entry = entry,
                destFile = destFile,
                maxMemoryBytes = maxMemoryBytes,
                onProgress = onProgress,
            )
        }
    }

    fun extractEntryToFileBlocking(
        opener: NativeArchiveOpener,
        openSourceFd: () -> ParcelFileDescriptor?,
        entryName: String,
        destFile: File,
        maxMemoryBytes: Long = NativeArchive.defaultMaxMemoryBytes(),
        openStreamFallback: (() -> InputStream?)? = null,
    ) {
        val parentDir = destFile.parentFile ?: throw IOException("Destination has no parent directory: $destFile")
        parentDir.mkdirs()

        withSeekableArchiveBlocking(opener, openSourceFd, parentDir, openStreamFallback) { archive ->
            val entry =
                findMatchingEntry(archive.entries(), entryName)
                    ?: throw ArchiveException(ArchiveError.IndexOutOfRange)
            val tempFile = createTempOutputFile(parentDir, destFile.name)
            try {
                val err =
                    openWritable(tempFile).use { outPfd ->
                        archive.extract(entry.index, outPfd, maxMemoryBytes)
                    }
                if (err != null) {
                    throw ArchiveException(err)
                }
                promoteTempFile(tempFile, destFile)
            } catch (t: Throwable) {
                tempFile.delete()
                throw t
            }
        }
    }

    suspend fun extractResolvedEntry(
        archive: NativeArchive,
        entry: ArchiveEntry,
        destFile: File,
        maxMemoryBytes: Long = NativeArchive.defaultMaxMemoryBytes(),
        onProgress: ((decodedBytes: Long, totalBytes: Long) -> Unit)? = null,
    ) {
        val parentDir = destFile.parentFile ?: throw IOException("Destination has no parent directory: $destFile")
        parentDir.mkdirs()
        val tempFile = createTempOutputFile(parentDir, destFile.name)
        try {
            withContext(Dispatchers.IO) {
                coroutineScope {
                    val poller: Job? =
                        onProgress?.let { progressCallback ->
                            launch {
                                var lastReported = -1L
                                while (isActive) {
                                    val decoded = archive.progress()
                                    if (decoded != lastReported) {
                                        lastReported = decoded
                                        progressCallback(decoded, entry.size)
                                    }
                                    delay(PROGRESS_POLL_INTERVAL_MS)
                                }
                            }
                        }

                    val outcomeRef = AtomicReference<Result<ArchiveError?>>()
                    val worker =
                        launch(Dispatchers.IO) {
                            val result =
                                runCatching {
                                    openWritable(tempFile).use { outPfd ->
                                        archive.extract(entry.index, outPfd, maxMemoryBytes)
                                    }
                                }
                            outcomeRef.set(result)
                        }

                    try {
                        val err =
                            suspendCancellableCoroutine<ArchiveError?> { continuation ->
                                continuation.invokeOnCancellation { archive.cancel() }
                                worker.invokeOnCompletion { cause ->
                                    if (!continuation.isActive) return@invokeOnCompletion
                                    val result = outcomeRef.get()
                                    when {
                                        result != null ->
                                            result.fold(
                                                onSuccess = { continuation.resume(it) },
                                                onFailure = { continuation.resumeWithException(it) },
                                            )
                                        cause != null -> continuation.resumeWithException(cause)
                                        else -> continuation.resume(ArchiveError.Cancelled)
                                    }
                                }
                            }
                        if (err == ArchiveError.Cancelled) {
                            throw CancellationException("Archive extraction cancelled")
                        }
                        if (err != null) {
                            throw ArchiveException(err)
                        }
                        onProgress?.invoke(entry.size, entry.size)
                    } finally {
                        archive.cancel()
                        withContext(NonCancellable) {
                            poller?.cancelAndJoin()
                            worker.join()
                        }
                    }
                }
            }
            promoteTempFile(tempFile, destFile)
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    fun findMatchingEntry(
        entries: List<ArchiveEntry>,
        entryName: String,
    ): ArchiveEntry? {
        val normalizedTarget = entryName.replace('\\', '/')
        val simpleTarget = normalizedTarget.substringAfterLast('/')
        return entries.firstOrNull { !it.isDirectory && it.name.replace('\\', '/') == normalizedTarget }
            ?: entries.firstOrNull { !it.isDirectory && it.simpleName == simpleTarget }
    }

    private class OpenedArchive(
        val archive: NativeArchive,
        val tempCopy: File?,
    )

    /**
     * Opens the source directly; if the backend reports it is not seekable (e.g. a streamed
     * content:// URI), copies it to [tempDir] and opens the copy instead.
     */
    private fun openSeekable(
        opener: NativeArchiveOpener,
        openSourceFd: () -> ParcelFileDescriptor?,
        tempDir: File,
        openStreamFallback: (() -> InputStream?)?,
    ): OpenedArchive {
        val primaryPfd = openSourceFd() ?: throw ArchiveException(ArchiveError.IoError)
        try {
            return OpenedArchive(primaryPfd.use { opener.open(it) }, null)
        } catch (e: ArchiveException) {
            if (e.error !is ArchiveError.NotSeekable || openStreamFallback == null) throw e
        }
        val copy = copyStreamToTempFile(openStreamFallback, tempDir)
        try {
            val archive =
                ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY).use { opener.open(it) }
            return OpenedArchive(archive, copy)
        } catch (t: Throwable) {
            copy.delete()
            throw t
        }
    }

    private fun openWritable(file: File): ParcelFileDescriptor =
        ParcelFileDescriptor.open(
            file,
            ParcelFileDescriptor.MODE_CREATE or
                ParcelFileDescriptor.MODE_TRUNCATE or
                ParcelFileDescriptor.MODE_READ_WRITE,
        )

    private fun copyStreamToTempFile(
        openStream: () -> InputStream?,
        tempDir: File,
    ): File {
        tempDir.mkdirs()
        val tempCopy = createTempOutputFile(tempDir, "source.archive")
        try {
            val stream =
                openStream()
                    ?: throw ArchiveException(ArchiveError.IoError)
            stream.use { input ->
                tempCopy.outputStream().use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            return tempCopy
        } catch (t: Throwable) {
            tempCopy.delete()
            throw t
        }
    }

    private fun createTempOutputFile(
        parentDir: File,
        baseName: String,
    ): File {
        val safeBase = baseName.replace('\\', '/').substringAfterLast('/').ifBlank { "entry" }
        return File(parentDir, ".$safeBase.${Process.myPid()}.${System.nanoTime()}$TEMP_FILE_SUFFIX")
    }

    private fun promoteTempFile(
        tempFile: File,
        destFile: File,
    ) {
        if (tempFile.renameTo(destFile)) {
            return
        }
        if (destFile.exists() && destFile.delete() && tempFile.renameTo(destFile)) {
            return
        }
        throw IOException("Failed to rename $tempFile to $destFile")
    }
}
