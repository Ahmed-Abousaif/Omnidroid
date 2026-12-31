package com.omnidroid.lib.game

import android.content.Context
import android.os.ParcelFileDescriptor
import com.omnidroid.lib.library.scan.DiscSets
import com.omnidroid.lib.storage.RomFiles
import java.io.File

/**
 * Emulators load the discs of a game from an `.m3u` playlist, which lets the player change discs. This
 * writes one for games whose discs were grouped by name and puts it first, as the file to open.
 */
object DiscPlaylist {
    private const val FOLDER = "disc-playlists"

    fun addTo(
        context: Context,
        files: RomFiles,
    ): RomFiles =
        when (files) {
            is RomFiles.Standard -> addTo(context, files)
            is RomFiles.Virtual -> addTo(context, files)
        }

    private fun addTo(
        context: Context,
        files: RomFiles.Standard,
    ): RomFiles {
        val discs = discs(files.files) { it.name } ?: return files
        val folder = File(context.cacheDir, FOLDER).apply { mkdirs() }.canonicalFile
        // Relative, because some emulators put the playlist's folder in front of every entry.
        val entries = discs.map { it.canonicalFile.relativeTo(folder).path }
        return RomFiles.Standard(listOf(write(folder, discs.first().name, entries)) + files.files)
    }

    private fun addTo(
        context: Context,
        files: RomFiles.Virtual,
    ): RomFiles {
        val discs = discs(files.files) { File(it.filePath).name } ?: return files
        val first = File(discs.first().filePath)
        val folder = File(context.cacheDir, FOLDER).apply { mkdirs() }
        val playlist = write(folder, first.name, discs.map { File(it.filePath).name })
        val entry =
            RomFiles.Virtual.Entry(
                "${first.parent.orEmpty().replace('\\', '/')}/${playlist.name}",
                ParcelFileDescriptor.open(playlist, ParcelFileDescriptor.MODE_READ_ONLY),
            )
        return RomFiles.Virtual(listOf(entry) + files.files)
    }

    /** A copy of [playlist] that lists [discs] where they are now, for discs moved from beside it. */
    fun redirect(
        context: Context,
        playlist: File,
        discs: List<File>,
    ): File {
        val folder = File(context.cacheDir, FOLDER).apply { mkdirs() }.canonicalFile
        val byName = discs.associateBy { it.name.lowercase() }
        val lines =
            playlist.readLines().map { line ->
                // A label can follow the file name after a bar.
                val entry = line.trim().substringBefore('|')
                val disc = byName[entry.replace('\\', '/').substringAfterLast('/').lowercase()]
                if (disc == null) line else disc.canonicalFile.relativeTo(folder).path + line.trim().removePrefix(entry)
            }
        return File(folder, playlist.name).apply { writeText(lines.joinToString("\n", postfix = "\n")) }
    }

    private fun <T> discs(
        files: List<T>,
        name: (T) -> String,
    ): List<T>? {
        val first = files.firstOrNull()?.let { DiscSets.parse(name(it)) } ?: return null
        val extension = name(files.first()).substringAfterLast('.')
        return files
            .filter { name(it).substringAfterLast('.').equals(extension, ignoreCase = true) }
            .mapNotNull { file -> DiscSets.parse(name(file))?.takeIf { it.title.equals(first.title, true) }?.let { it.number to file } }
            .sortedBy { it.first }
            .map { it.second }
            .takeIf { it.size > 1 }
    }

    private fun write(
        folder: File,
        firstDisc: String,
        entries: List<String>,
    ): File =
        File(folder, "${DiscSets.titleWithoutDisc(firstDisc)}.m3u").apply { writeText(entries.joinToString("\n", postfix = "\n")) }
}
