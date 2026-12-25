package com.omnidroid.lib.saves

import com.omnidroid.lib.library.db.entity.Game

/** Finds and deletes the saves, states and previews that belong to one game only. */
object GameSaveFiles {
    private val SAVE_EXTENSIONS = listOf("srm", "sav")

    /** Returns false when some saves could not be deleted. */
    fun delete(
        storage: CustomSaveStorage,
        game: Game,
        allGames: List<Game>,
    ): Boolean =
        runCatching {
            find(storage, game, allGames).forEach { storage.deleteSave(it) }
            find(storage, game, allGames).isEmpty()
        }.getOrDefault(false)

    private fun find(
        storage: CustomSaveStorage,
        game: Game,
        allGames: List<Game>,
    ): List<String> {
        val folder = storage.getCustomSavesFolderUriString()
        if (!storage.isReachable()) error("The saves folder can't be opened")
        val paths = storage.listAllFiles(null) + if (folder != null) storage.listAllFiles(folder) else emptyList()
        return matching(paths.distinct(), game, allGames)
    }

    /**
     * Picks the paths of [game]. Saves are named after the game file, so files that another game with the
     * same name could own are left out.
     */
    fun matching(
        paths: List<String>,
        game: Game,
        allGames: List<Game>,
    ): List<String> {
        val console = SaveConsoleFolders.forSystemId(game.systemId)
        val stem = game.fileName.substringBeforeLast('.')
        val saveNames = SAVE_EXTENSIONS.map { "$stem.$it" }
        val stateName = Regex(Regex.escape(game.fileName) + """\.(state|slot\d+)(\.metadata|\.jpg)?""")
        val others = allGames.filter { it.id != game.id }
        val sameStem = others.filter { it.fileName.substringBeforeLast('.').equals(stem, ignoreCase = true) }
        val sameName = others.filter { it.fileName.equals(game.fileName, ignoreCase = true) }

        fun isOnlyOwner(
            namesakes: List<Game>,
            scoped: Boolean,
        ) = if (scoped) {
            namesakes.none {
                SaveConsoleFolders.forSystemId(
                    it.systemId,
                ) == console
            }
        } else {
            namesakes.isEmpty()
        }

        return paths.filter { path ->
            val parts = path.trimStart('/').split('/')
            val scope = SaveConsoleFolders.consoleFolderOf(path)
            if (scope != null && scope != console) return@filter false
            val depth = parts.size - if (scope != null) 1 else 0
            val name = parts.last()
            when {
                depth == 1 || (depth == 2 && parts[0] == "saves") ->
                    name in saveNames &&
                        isOnlyOwner(sameStem, scope != null)
                depth == 3 && (parts[0] == "states" || parts[0] == "state-previews") ->
                    stateName.matches(name) && isOnlyOwner(sameName, scope != null)
                else -> false
            }
        }
    }
}
