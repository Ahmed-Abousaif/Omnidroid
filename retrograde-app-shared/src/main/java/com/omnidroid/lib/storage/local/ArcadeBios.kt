package com.omnidroid.lib.storage.local

import android.content.Context
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.library.db.entity.Game
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.cancellation.CancellationException

/**
 * Arcade system archives that many games load, such as `neogeo.zip`. FBNeo looks for them in the folder
 * of the game it opens, so a game copied to the cache needs them copied next to it.
 */
internal object ArcadeBios {
    private val FILE_NAMES =
        setOf(
            "neogeo",
            "neocdz",
            "pgm",
            "qsound",
            "skns",
            "nmk004",
            "decocass",
            "isgsm",
            "midssio",
            "ym2608",
            "cchip",
            "bubsys",
            "naomi",
            "naomi2",
            "naomigd",
            "awbios",
            "hikaru",
            "stvbios",
            "coh1000c",
            "coh3002c",
            "namcoc69",
            "namcoc70",
            "namcoc75",
        ).mapTo(mutableSetOf()) { "$it.zip" }

    /** A BIOS archive in the folder of the original game. Pass 0 for a size or date that is not known. */
    class Source(
        val name: String,
        val size: Long,
        val lastModified: Long,
        val open: () -> InputStream?,
    )

    fun isBios(fileName: String): Boolean = fileName.lowercase() in FILE_NAMES

    fun isUsedBy(game: Game): Boolean = game.systemId == SystemID.FBNEO.dbname

    /**
     * Copies what [findSources] returns next to [gameCopy], under the lowercase names FBNeo asks for, and
     * returns the copies. Most games need no BIOS, so one that can't be found or copied is only logged.
     */
    fun copyBeside(
        context: Context,
        gameCopy: File,
        checkActive: () -> Unit = {},
        findSources: () -> List<Source>,
    ): List<File> {
        val folder = gameCopy.parentFile ?: return emptyList()
        val sources =
            attempt("find arcade BIOS files", findSources)
                .orEmpty()
                .filter { isBios(it.name) && !it.name.equals(gameCopy.name, ignoreCase = true) }
                .distinctBy { it.name.lowercase() }
        val copies = sources.map { File(folder, it.name.lowercase()) }
        val keep = copies.toSet() + gameCopy
        sources.zip(copies).forEach { (source, copy) ->
            if (GameFileCache.isUsable(copy, source.size, source.lastModified)) return@forEach
            attempt("copy ${copy.name}") {
                GameFileCache.reserveSpace(context, folder, source.size, keep)
                val input = source.open() ?: throw IOException("Cannot open ${source.name}")
                GameFileCache.copy(input, copy, source.size, checkActive)
            }
        }
        return copies.filter { it.isFile }
    }

    /** Storage providers fail in many ways, but a cancelled launch must still stop. */
    private fun <T> attempt(
        what: String,
        action: () -> T,
    ): T? =
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.w(e, "Unable to $what")
            null
        }
}
