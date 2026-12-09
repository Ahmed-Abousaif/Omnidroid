package com.omnidroid.archive

import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.Closeable

/**
 * An opened archive backed by a native decoder. Each backend (7z, ...) implements this so that
 * [ArchiveExtractor] and the library scanner can treat every format the same way.
 *
 * Implementations must be safe to [cancel] and query [progress] from another thread while
 * [extract] is running.
 */
interface NativeArchive : Closeable {
    fun entries(): List<ArchiveEntry>

    /** Decodes entry [index] into [outFd]. Returns null on success. */
    fun extract(
        index: Int,
        outFd: ParcelFileDescriptor,
        maxMemoryBytes: Long = defaultMaxMemoryBytes(),
    ): ArchiveError?

    /** Bytes decoded so far by the running [extract]. */
    fun progress(): Long

    fun cancel()

    companion object {
        const val DEFAULT_MAX_MEMORY_BYTES_64: Long = 256L * 1024L * 1024L
        const val DEFAULT_MAX_MEMORY_BYTES_32: Long = 128L * 1024L * 1024L

        fun defaultMaxMemoryBytes(): Long =
            if (Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) {
                DEFAULT_MAX_MEMORY_BYTES_64
            } else {
                DEFAULT_MAX_MEMORY_BYTES_32
            }
    }
}

/** Opens an archive from a seekable descriptor. Throws [ArchiveException] on failure. */
fun interface NativeArchiveOpener {
    fun open(archiveFd: ParcelFileDescriptor): NativeArchive
}
