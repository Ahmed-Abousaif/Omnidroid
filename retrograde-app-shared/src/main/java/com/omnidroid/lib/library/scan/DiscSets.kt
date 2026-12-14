package com.omnidroid.lib.library.scan

import com.omnidroid.lib.storage.BaseStorageFile
import com.omnidroid.lib.storage.GroupedStorageFiles

/** Finds the discs of one game by their names, such as `Game (Disc 1).chd` and `Game (Disc 2).chd`. */
object DiscSets {
    data class Disc(
        val title: String,
        val number: Int,
        /** What follows the disc number, such as a revision. */
        val suffix: String,
    )

    private val marker =
        Regex("""[\s_.-]*[(\[](?:disc|disk|cd)[\s_.-]*([1-9]|[a-d])(?:\s*(?:of|/)\s*\d)?[)\]]""", RegexOption.IGNORE_CASE)

    private val extensions =
        setOf("cue", "chd", "iso", "pbp", "ccd", "mds", "gdi", "cdi", "gcm", "gcz", "ciso", "rvz", "wbfs")

    fun parse(fileName: String): Disc? {
        if (fileName.substringAfterLast('.', "").lowercase() !in extensions) return null
        val name = fileName.substringBeforeLast('.')
        val match = marker.find(name) ?: return null
        val value = match.groupValues[1].single().lowercaseChar()
        val number = if (value.isDigit()) value.digitToInt() else value - 'a' + 1
        return Disc(name.substring(0, match.range.first), number, name.substring(match.range.last + 1))
    }

    /** [fileName] without the disc number, as a title for the whole game. */
    fun titleWithoutDisc(fileName: String): String {
        val name = fileName.substringBeforeLast('.')
        return marker.replaceFirst(name, "").trim().ifEmpty { name }
    }

    /** Complete sets in [groups], each starting with disc 1. Discs of a set are in the same folder. */
    fun find(groups: List<GroupedStorageFiles>): List<List<GroupedStorageFiles>> =
        groups
            .mapNotNull { group -> parse(group.primaryFile.name)?.let { it to group } }
            .groupBy { (disc, group) -> Triple(group.primaryFile.folder(), disc.title.lowercase(), group.primaryFile.extension) }
            .values
            .flatMap { discs ->
                // Regions or revisions written after the disc number make separate sets.
                val sameGame = discs.map { it.first.number }.let { it.size == it.distinct().size }
                if (sameGame) listOf(discs) else discs.groupBy { it.first.suffix.lowercase() }.values
            }.map { discs -> discs.sortedBy { it.first.number } }
            .filter { discs -> discs.size > 1 && discs.map { it.first.number } == (1..discs.size).toList() }
            .map { discs -> discs.map { it.second } }

    private fun BaseStorageFile.folder() = (path ?: uri.toString()).substringBeforeLast('/')
}
