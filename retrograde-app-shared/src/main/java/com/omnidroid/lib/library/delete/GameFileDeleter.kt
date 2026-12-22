package com.omnidroid.lib.library.delete

import com.omnidroid.lib.bios.BiosManager
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import timber.log.Timber
import java.io.IOException

/** What deleting a game would do. */
sealed interface DeletePlan {
    data class Ready(
        /** The main file is last. */
        val files: List<File>,
        /** Names of files that stay, because they are in another folder or another game uses them. */
        val kept: List<String>,
    ) : DeletePlan {
        val totalSize: Long get() = files.sumOf { it.size }
    }

    data class File(
        val uri: String,
        val name: String,
        val size: Long,
    )

    /** The app may read the folder but not change it. */
    data object ReadOnly : DeletePlan

    /** Another game or a console needs the main file. */
    data object Shared : DeletePlan

    /** The files can't be opened right now, so nothing is certain. */
    data object Unreachable : DeletePlan

    /** The game isn't one file, or isn't in the library. */
    data object Unsupported : DeletePlan
}

sealed interface DeleteResult {
    data class Deleted(
        val uris: List<String>,
    ) : DeleteResult

    /** The game stays in the library. [left] names what is still there. */
    data class Partial(
        val left: List<String>,
    ) : DeleteResult

    /** Nothing was deleted: the files are not the ones the player agreed to. */
    data class Changed(
        val plan: DeletePlan,
    ) : DeleteResult
}

/** Permanently deletes the files of a game. The library entry is up to the caller. */
class GameFileDeleter(
    private val database: RetrogradeDatabase,
    private val files: DeviceFiles,
) {
    fun plan(gameId: Int): DeletePlan {
        val game = database.gameDao().selectByIdBlocking(gameId) ?: return DeletePlan.Unsupported
        if (!isSupported(game)) return DeletePlan.Unsupported
        return try {
            plan(game)
        } catch (e: IOException) {
            Timber.w(e, "Unable to check the files of a game")
            DeletePlan.Unreachable
        }
    }

    private fun plan(game: Game): DeletePlan {
        val main = files.find(game.fileUri) ?: return DeletePlan.Unreachable
        if (main.isDirectory) return DeletePlan.Unsupported

        val companions = database.dataFileDao().selectDataFilesForGame(game.id).map { it.fileUri }
        val set =
            GameFileSet.collect(
                main = game.fileUri,
                companions = companions,
                usedByOthers = usedByOthers(game, companions),
                isProtected = ::isFirmware,
                readLines = { uri -> if (files.find(uri) == null) emptyList() else files.readLines(uri) },
                sibling = files::sibling,
            ) ?: return DeletePlan.Shared

        val found =
            set.files
                .mapNotNull { uri ->
                    files
                        .find(
                            uri,
                        )?.let { uri to it }
                }.filterNot { it.second.isDirectory }
        if (found.any { !it.second.canDelete }) return DeletePlan.ReadOnly
        return DeletePlan.Ready(
            files =
                found.map { (uri, info) ->
                    DeletePlan.File(uri, info.name.ifEmpty { GameFileSet.name(uri) }, info.size)
                },
            kept = set.kept.mapNotNull { uri -> files.find(uri)?.name },
        )
    }

    /** Includes hidden and unavailable games: their files may come back into use. */
    private fun usedByOthers(
        game: Game,
        companions: List<String>,
    ): Set<String> {
        val others =
            database
                .gameDao()
                .selectAllBlocking()
                .filter { it.id != game.id }
                .map { it.fileUri } +
                database.dataFileDao().selectForOtherGames(game.id).map { it.fileUri }
        val folders = (companions + game.fileUri).mapNotNullTo(mutableSetOf(), GameFileSet::folder)
        val used = others.mapTo(mutableSetOf(), GameFileSet::key)
        // What a descriptor lists isn't always in the library, such as the tracks of a GDI.
        others.filter { GameFileSet.isDescriptor(it) && GameFileSet.folder(it) in folders }.distinct().forEach { uri ->
            if (files.find(uri) != null) used += GameFileSet.referencedKeys(uri, files.readLines(uri))
        }
        return used
    }

    /** Deletes the game's files if they are all in [confirmed]. Stops before the main file when another one fails. */
    fun delete(
        gameId: Int,
        confirmed: Set<String>,
    ): DeleteResult {
        val plan = plan(gameId)
        if (plan !is DeletePlan.Ready ||
            !confirmed.containsAll(plan.files.map { it.uri })
        ) {
            return DeleteResult.Changed(plan)
        }

        val main = plan.files.last()
        val failed = plan.files.dropLast(1).filterNot(::deleteOne)
        if (failed.isNotEmpty()) return DeleteResult.Partial((failed + main).map { it.name })
        if (!deleteOne(main)) return DeleteResult.Partial(listOf(main.name))
        return DeleteResult.Deleted(plan.files.map { it.uri })
    }

    private fun deleteOne(file: DeletePlan.File): Boolean {
        val deleted =
            runCatching { files.delete(file.uri) }
                .onFailure { Timber.w(it, "Unable to delete a game file") }
                .getOrDefault(false)
        // Some storage reports a failure for a file it did delete, or the other way round.
        return runCatching { files.find(file.uri) == null }.getOrDefault(deleted)
    }

    companion object {
        /** Installed games are folders of files, and their shortcut files are not the game. */
        private val FOLDER_SYSTEMS = setOf(SystemID.PS3, SystemID.PSVITA, SystemID.SWITCH).map { it.dbname }
        private val FOLDER_EXTENSIONS = setOf("rpx", "sfo", "lst")

        /** Arcade system archives that many games load. */
        private val ARCADE_FIRMWARE =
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
            ).map { "$it.zip" }

        fun isSupported(game: Game): Boolean =
            game.id > 0 &&
                game.systemId !in FOLDER_SYSTEMS &&
                game.fileName.substringAfterLast('.', "").lowercase() !in FOLDER_EXTENSIONS

        private fun isFirmware(name: String) = BiosManager.isKnownBiosName(name) || name.lowercase() in ARCADE_FIRMWARE
    }
}
