package com.omnidroid.lib.storage.local

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.omnidroid.chd.ChdNative
import com.omnidroid.chd.ChdProgress
import com.omnidroid.lib.game.DiscPlaylist
import com.omnidroid.lib.library.db.entity.ChdFile
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.scan.ChdFamily
import com.omnidroid.lib.storage.RomFiles
import java.io.File
import java.io.IOException

/** The child CHD enabled for a game, or one of its parents, could not be used. */
class ChildChdException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/**
 * Discs replaced by one of their child CHDs. Most emulators can't follow a child to its parent, so the two
 * are joined into one CHD in the cache. It keeps the parent's file name, and so the saves named after it.
 */
object JoinedChds {
    const val CACHE_SUBFOLDER = "joined-chds"

    private class Disc(
        val uri: String,
        val name: String,
    )

    /**
     * The files of [game] with its enabled child CHDs in place, or null when it has none. [provide] gives
     * the files that are used as they are; it is not asked for a replaced disc, which may be large.
     */
    suspend fun prepare(
        context: Context,
        game: Game,
        dataFiles: List<DataFile>,
        family: ChdFamily,
        checkActive: () -> Unit,
        onProgress: (Long, Long) -> Unit,
        provide: suspend (Game, List<DataFile>) -> RomFiles,
    ): RomFiles? {
        val discs = listOf(Disc(game.fileUri, game.fileName)) + dataFiles.map { Disc(it.fileUri, it.fileName) }
        val chains = discs.mapNotNull { disc -> family.enabledChain(disc.uri)?.let { disc.uri to it } }.toMap()
        if (chains.isEmpty()) return null

        val files = mutableMapOf<String, File>()
        val plain = discs.filter { it.uri !in chains }
        plain.firstOrNull()?.let { first ->
            val others = dataFiles.filter { it.fileUri !in chains && it.fileUri != first.uri }
            val provided = provide(game.copy(fileUri = first.uri, fileName = first.name), others)
            val copies = (provided as RomFiles.Standard).files
            (listOf(first.uri) + others.map { it.fileUri }).zip(copies).toMap(files)
        }
        val folder = File(context.cacheDir, "$CACHE_SUBFOLDER/${game.systemId}")
        discs.filter { it.uri in chains }.forEach { disc ->
            val chain = chains.getValue(disc.uri)
            val keep = files.values.toSet()
            files[disc.uri] = join(context, folder, disc.name, chain, keep, checkActive, onProgress)
        }
        GameFileCache.markPlayed(files.values.filter { it.startsWith(context.cacheDir) })

        val ordered = discs.mapNotNull { files[it.uri] }.distinct()
        val first = ordered.first()
        if (!first.extension.startsWith("m3u", ignoreCase = true)) return RomFiles.Standard(ordered)
        val rest = ordered.drop(1)
        return RomFiles.Standard(listOf(DiscPlaylist.redirect(context, first, rest)) + rest)
    }

    private fun join(
        context: Context,
        folder: File,
        name: String,
        chain: List<ChdFile>,
        keep: Set<File>,
        checkActive: () -> Unit,
        onProgress: (Long, Long) -> Unit,
    ): File {
        // The child's hash covers the whole disc, so a joined file under it is never out of date.
        val target = File(File(folder, chain.first().sha1), name)
        if (GameFileCache.isUsable(target, 0L, 0L)) return target
        target.parentFile!!.mkdirs()
        val expectedSize = chain.sumOf { it.fileSize }
        GameFileCache.reserveSpace(context, target.parentFile!!, expectedSize, keep)
        GameFileCache.replace(target) { partial ->
            val sources = mutableListOf<ParcelFileDescriptor>()
            try {
                chain.forEach { sources += open(context, it) }
                val progress =
                    ChdProgress { done, total ->
                        checkActive()
                        onProgress(done, total)
                        true
                    }
                val mode =
                    ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or
                        ParcelFileDescriptor.MODE_READ_WRITE
                val result =
                    ParcelFileDescriptor.open(partial, mode).use { output ->
                        ChdNative.flatten(sources.map { it.fd }.toIntArray(), output.fd, progress)
                    }
                when (result) {
                    ChdNative.FLATTEN_OK -> Unit
                    ChdNative.FLATTEN_NO_SPACE -> throw NotEnoughSpaceException(expectedSize)
                    else -> throw ChildChdException("Could not join ${chain.first().fileName}: $result")
                }
            } finally {
                sources.forEach { runCatching { it.close() } }
            }
        }
        return target
    }

    private fun open(
        context: Context,
        file: ChdFile,
    ): ParcelFileDescriptor {
        val opened =
            try {
                context.contentResolver.openFileDescriptor(Uri.parse(file.fileUri), "r")
            } catch (error: IOException) {
                throw ChildChdException("Could not open ${file.fileName}", error)
            } catch (error: SecurityException) {
                throw ChildChdException("Not allowed to open ${file.fileName}", error)
            }
        return opened ?: throw ChildChdException("Could not open ${file.fileName}")
    }
}
