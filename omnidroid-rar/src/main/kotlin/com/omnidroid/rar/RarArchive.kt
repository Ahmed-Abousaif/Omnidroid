package com.omnidroid.rar

import android.os.ParcelFileDescriptor
import com.omnidroid.archive.ArchiveEntry
import com.omnidroid.archive.ArchiveError
import com.omnidroid.archive.ArchiveException
import com.omnidroid.archive.NativeArchive
import com.omnidroid.archive.NativeArchiveOpener
import java.util.concurrent.atomic.AtomicBoolean

/**
 * RAR (v1.5-v4) and RAR5 archives, decoded by a vendored subset of libarchive.
 *
 * Differences from 7z worth knowing:
 * - Entries never carry a CRC ([ArchiveEntry.hasCrc] is false), so scanning hashes the data.
 * - Archives are read forward only: extracting entry N decodes past entries 0..N-1 in solid
 *   archives, and listing a solid archive decodes it once.
 * - RAR4 solid archives list only up to their first entry; multi-volume sets and encrypted
 *   entries are rejected.
 * - [extract] ignores maxMemoryBytes: libarchive sizes its own window and fails cleanly with
 *   [ArchiveError.MemoryLimitExceeded] when it cannot allocate it.
 */
class RarArchive private constructor(
    private val handle: Long,
) : NativeArchive {
    private val closed = AtomicBoolean(false)

    override fun entries(): List<ArchiveEntry> {
        checkOpen()
        val names = RarNative.entryNames(handle)
        val info = RarNative.entryInfo(handle)
        val count = minOf(names.size, info.size / 2)
        return List(count) { i ->
            ArchiveEntry(
                index = i,
                name = names[i],
                size = info[i * 2],
                flags = info[i * 2 + 1],
            )
        }
    }

    override fun extract(
        index: Int,
        outFd: ParcelFileDescriptor,
        maxMemoryBytes: Long,
    ): ArchiveError? {
        if (closed.get()) return ArchiveError.Cancelled
        return ArchiveError.fromCode(RarNative.extract(handle, index, outFd.fd))
    }

    override fun progress(): Long = if (closed.get()) 0L else RarNative.progress(handle)

    override fun cancel() {
        if (!closed.get()) {
            RarNative.cancel(handle)
        }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            RarNative.close(handle)
        }
    }

    private fun checkOpen() {
        check(!closed.get()) { "RarArchive is already closed" }
    }

    companion object : NativeArchiveOpener {
        override fun open(archiveFd: ParcelFileDescriptor): RarArchive {
            val result = RarNative.open(archiveFd.fd)
            if (result <= 0L) {
                val err = ArchiveError.fromCode(result.toInt()) ?: ArchiveError.IoError
                throw ArchiveException(err)
            }
            return RarArchive(result)
        }
    }
}
