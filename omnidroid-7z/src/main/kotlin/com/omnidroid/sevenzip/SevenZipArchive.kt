package com.omnidroid.sevenzip

import android.os.ParcelFileDescriptor
import com.omnidroid.archive.ArchiveEntry
import com.omnidroid.archive.ArchiveError
import com.omnidroid.archive.ArchiveException
import com.omnidroid.archive.NativeArchive
import com.omnidroid.archive.NativeArchiveOpener
import java.util.concurrent.atomic.AtomicBoolean

class SevenZipArchive private constructor(
    private val handle: Long,
) : NativeArchive {
    private val closed = AtomicBoolean(false)

    override fun entries(): List<ArchiveEntry> {
        checkOpen()
        val names = SevenZipNative.entryNames(handle)
        val info = SevenZipNative.entryInfo(handle)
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
        val rc = SevenZipNative.extract(handle, index, outFd.fd, maxMemoryBytes)
        return ArchiveError.fromCode(rc)
    }

    override fun progress(): Long = if (closed.get()) 0L else SevenZipNative.progress(handle)

    override fun cancel() {
        if (!closed.get()) {
            SevenZipNative.cancel(handle)
        }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            SevenZipNative.close(handle)
        }
    }

    private fun checkOpen() {
        check(!closed.get()) { "SevenZipArchive is already closed" }
    }

    companion object : NativeArchiveOpener {
        override fun open(archiveFd: ParcelFileDescriptor): SevenZipArchive {
            val result = SevenZipNative.open(archiveFd.fd)
            if (result <= 0L) {
                val err = ArchiveError.fromCode(result.toInt()) ?: ArchiveError.IoError
                throw ArchiveException(err)
            }
            return SevenZipArchive(result)
        }
    }
}
