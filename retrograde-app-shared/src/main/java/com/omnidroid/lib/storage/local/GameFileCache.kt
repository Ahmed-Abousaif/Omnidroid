package com.omnidroid.lib.storage.local

import android.content.Context
import com.omnidroid.lib.storage.cache.CacheCleaner
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.InputStream

/** The device cannot hold the game's working copy; [requiredBytes] is how much more space it needs. */
class NotEnoughSpaceException(
    val requiredBytes: Long,
) : IOException("Not enough free space: $requiredBytes more bytes are needed")

/**
 * Rules shared by every copy of a game kept in the cache. Copies are written to a temporary file and
 * renamed when complete, so an interrupted copy is never mistaken for the game. A copy's modification
 * time is the last time it was played, which is what [CacheCleaner] goes by.
 */
internal object GameFileCache {
    const val PARTIAL_SUFFIX = ".part"
    private const val COPY_BUFFER_BYTES = 256 * 1024
    private const val SPACE_MARGIN_BYTES = 64L * 1024 * 1024

    /**
     * Whether [copy] still stands for its source. A copy of the wrong size is a leftover from an
     * interrupted copy or belongs to an older file. Pass 0 for what is not known.
     */
    fun isUsable(
        copy: File,
        sourceSize: Long,
        sourceModified: Long,
        now: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!copy.isFile || copy.length() == 0L) return false
        if (sourceSize > 0L && copy.length() != sourceSize) return false
        // A date in the future comes from a wrong clock, and would force a new copy on every launch.
        return sourceModified !in (copy.lastModified() + 1)..now
    }

    /** Makes room for [bytes] by dropping other games' copies, or throws [NotEnoughSpaceException]. */
    fun reserveSpace(
        context: Context,
        directory: File,
        bytes: Long,
        keep: Set<File> = emptySet(),
    ) {
        if (bytes <= 0L) return
        val wanted = bytes + SPACE_MARGIN_BYTES
        if (directory.usableSpace >= wanted) return
        CacheCleaner.freeSpace(context, wanted - directory.usableSpace, keep)
        val missing = wanted - directory.usableSpace
        if (missing > 0L) throw NotEnoughSpaceException(missing)
    }

    /** Writes [destination] through a temporary file and checks that all [expectedSize] bytes arrived. */
    fun copy(
        source: InputStream,
        destination: File,
        expectedSize: Long,
        checkActive: () -> Unit = {},
        onBytes: (Long) -> Unit = {},
    ) {
        replace(destination) { partial ->
            var copied = 0L
            source.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    while (true) {
                        checkActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        onBytes(copied)
                    }
                }
            }
            if (expectedSize > 0L && copied != expectedSize) {
                throw IOException("Copied $copied of $expectedSize bytes of ${destination.name}")
            }
        }
    }

    /** Runs [write] on a temporary file that replaces [destination] only when it succeeds. */
    fun replace(
        destination: File,
        write: (File) -> Unit,
    ) {
        destination.parentFile?.mkdirs()
        val partial = File(destination.path + PARTIAL_SUFFIX)
        partial.delete()
        try {
            write(partial)
            if (!partial.isFile) throw IOException("Nothing was written for ${destination.name}")
            if (!partial.renameTo(destination)) {
                destination.delete()
                if (!partial.renameTo(destination)) throw IOException("Could not save ${destination.name}")
            }
        } finally {
            partial.delete()
        }
    }

    /** Gives all of a game's copies the same fresh date, which also protects them from the next cleanup. */
    fun markPlayed(
        files: List<File>,
        now: Long = System.currentTimeMillis(),
    ) {
        files.forEach { file ->
            if (!file.setLastModified(now)) Timber.w("Could not update the date of ${file.name}")
        }
    }
}
