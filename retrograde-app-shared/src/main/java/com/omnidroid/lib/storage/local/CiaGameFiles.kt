package com.omnidroid.lib.storage.local

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.RequiresApi
import com.omnidroid.lib.library.scan.CiaContent
import com.omnidroid.lib.storage.RomFiles
import timber.log.Timber
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** A CIA the emulator cannot start, with the reason to show the player. */
class CiaNotPlayableException(
    val kind: Reason,
) : IOException("CIA cannot be played: $kind") {
    enum class Reason { INVALID, ENCRYPTED, NOT_A_GAME }
}

/**
 * Turns a 3DS CIA into the file the emulator boots: its content 0, an NCCH (CXI). The emulators do not
 * open CIA files, and copying a whole game first is slow, so where the emulator reads through the
 * libretro VFS it gets a read-only view of that byte range of the CIA. Elsewhere, and on Android
 * versions without proxy file descriptors, content 0 is extracted into the game cache.
 */
object CiaGameFiles {
    const val CACHE_SUBFOLDER = "cia-games"
    private const val COPY_BUFFER_BYTES = 256 * 1024

    fun isCia(fileName: String): Boolean = fileName.endsWith(".cia", ignoreCase = true)

    /**
     * Replaces the CIA in [files], its first and only file, with content 0. [allowVirtualFiles] is whether the
     * emulator reads games through the libretro VFS.
     */
    fun prepare(
        context: Context,
        files: RomFiles,
        allowVirtualFiles: Boolean,
        checkActive: () -> Unit = {},
        onProgress: ((Long, Long) -> Unit)? = null,
    ): RomFiles {
        val source = Source.open(files) ?: throw CiaNotPlayableException(CiaNotPlayableException.Reason.INVALID)
        var handedOver = false
        try {
            val info =
                CiaContent.read(ChannelBytes(source.channel, Closeable {}))
                    ?: throw CiaNotPlayableException(CiaNotPlayableException.Reason.INVALID)
            if (info.kind != CiaContent.Kind.GAME) {
                throw CiaNotPlayableException(CiaNotPlayableException.Reason.NOT_A_GAME)
            }
            if (info.encrypted) throw CiaNotPlayableException(CiaNotPlayableException.Reason.ENCRYPTED)
            val main = info.mainContent ?: throw CiaNotPlayableException(CiaNotPlayableException.Reason.INVALID)
            val offset = main.offset!!
            val bootName = CiaContent.bootName(source.name)

            if (allowVirtualFiles && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val view = runCatching { RangeView.open(context, source, offset, main.size) }
                view.exceptionOrNull()?.let { Timber.w(it, "No proxy file for $bootName; extracting it instead") }
                view.getOrNull()?.let { descriptor ->
                    handedOver = true
                    val path = "${StorageAccessFrameworkProvider.VIRTUAL_FILE_PATH}/$bootName"
                    return RomFiles.Virtual(listOf(RomFiles.Virtual.Entry(path, descriptor)))
                }
            }

            val copy = cacheFile(context, info.titleIdHex, bootName)
            if (!GameFileCache.isUsable(copy, main.size, source.lastModified)) {
                GameFileCache.reserveSpace(context, copy.parentFile!!, main.size, setOf(copy))
                GameFileCache.replace(copy) { partial ->
                    copyRange(source.channel, offset, main.size, partial, checkActive, onProgress)
                }
            }
            GameFileCache.markPlayed(listOf(copy))
            return RomFiles.Standard(listOf(copy))
        } finally {
            if (!handedOver) source.close()
        }
    }

    internal fun cacheFile(
        context: Context,
        titleIdHex: String,
        bootName: String,
    ): File = File(File(context.cacheDir, CACHE_SUBFOLDER), "$titleIdHex/$bootName")

    internal fun copyRange(
        channel: FileChannel,
        offset: Long,
        size: Long,
        destination: File,
        checkActive: () -> Unit = {},
        onProgress: ((Long, Long) -> Unit)? = null,
    ) {
        destination.outputStream().use { output ->
            val out = output.channel
            var copied = 0L
            val buffer = ByteBuffer.allocate(COPY_BUFFER_BYTES)
            while (copied < size) {
                checkActive()
                buffer.clear()
                buffer.limit(minOf(COPY_BUFFER_BYTES.toLong(), size - copied).toInt())
                val read = channel.read(buffer, offset + copied)
                if (read <= 0) throw IOException("The CIA ended after $copied of $size bytes")
                buffer.flip()
                while (buffer.hasRemaining()) out.write(buffer)
                copied += read
                onProgress?.invoke(copied, size)
            }
        }
    }

    /** The CIA as an open channel, whether the provider gave a file or a descriptor. */
    private class Source(
        val name: String,
        val channel: FileChannel,
        val lastModified: Long,
        private val closeable: Closeable,
    ) : Closeable {
        override fun close() {
            runCatching { channel.close() }
            runCatching { closeable.close() }
        }

        companion object {
            /** 3DS games have no data files, so only the first file, the CIA, is kept. */
            fun open(files: RomFiles): Source? =
                when (files) {
                    is RomFiles.Standard -> {
                        val file = files.files.firstOrNull()?.takeIf { it.isFile }
                        file?.let {
                            val stream = FileInputStream(it)
                            Source(it.name, stream.channel, it.lastModified(), stream)
                        }
                    }
                    is RomFiles.Virtual -> {
                        files.files.drop(1).forEach { runCatching { it.fd.close() } }
                        files.files.firstOrNull()?.let { entry ->
                            val stream = FileInputStream(entry.fd.fileDescriptor)
                            // A document's date is not known here; the copy is checked by size only.
                            Source(entry.filePath, stream.channel, 0L, entry.fd)
                        }
                    }
                }
        }
    }

    /** A read-only, seekable descriptor over one byte range of the CIA, served by the system. */
    @RequiresApi(Build.VERSION_CODES.O)
    private object RangeView {
        private val handler: Handler by lazy {
            val thread = HandlerThread("cia-range-view").apply { start() }
            Handler(thread.looper)
        }

        fun open(
            context: Context,
            source: Source,
            offset: Long,
            size: Long,
        ): ParcelFileDescriptor {
            val storage = context.getSystemService(StorageManager::class.java)
            val callback =
                object : ProxyFileDescriptorCallback() {
                    override fun onGetSize(): Long = size

                    override fun onRead(
                        position: Long,
                        length: Int,
                        data: ByteArray,
                    ): Int {
                        if (position >= size) return 0
                        val wanted = minOf(length.toLong(), size - position).toInt()
                        val buffer = ByteBuffer.wrap(data, 0, wanted)
                        try {
                            while (buffer.hasRemaining()) {
                                val read = source.channel.read(buffer, offset + position + buffer.position())
                                if (read < 0) break
                            }
                        } catch (error: IOException) {
                            Timber.e(error, "Could not read the CIA")
                            throw ErrnoException("onRead", OsConstants.EIO)
                        }
                        return buffer.position()
                    }

                    override fun onRelease() {
                        source.close()
                    }
                }
            return storage.openProxyFileDescriptor(ParcelFileDescriptor.MODE_READ_ONLY, callback, handler)
        }
    }
}
