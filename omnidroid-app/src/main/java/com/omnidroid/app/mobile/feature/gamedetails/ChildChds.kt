package com.omnidroid.app.mobile.feature.gamedetails

import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.ChdFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.scan.ChdFamily
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The child CHDs of a game's discs, each of which can take the place of its disc. */
class ChildChds(
    private val retrogradeDb: RetrogradeDatabase,
    private val scope: CoroutineScope,
    game: Flow<Game>,
) {
    data class Child(
        val file: ChdFile,
        val discName: String,
        /** Every child of the same disc, of which one at most is on. */
        val family: List<String>,
    )

    /** Empty for a game without child CHDs. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<List<Child>> =
        game
            .distinctUntilChangedBy { it.id to it.fileUri }
            .flatMapLatest { current ->
                retrogradeDb.chdFileDao().observeAll().map { files ->
                    if (files.none { it.parentSha1 != null }) return@map emptyList()
                    val family = ChdFamily(files)
                    val dataFiles = retrogradeDb.dataFileDao().selectDataFilesForGame(current.id)
                    (listOf(current.fileUri to current.fileName) + dataFiles.map { it.fileUri to it.fileName })
                        .distinctBy { it.first }
                        .flatMap { (uri, name) ->
                            val children = family.childrenOf(uri)
                            val uris = children.map { it.fileUri }
                            children.map { Child(it, name, uris) }
                        }.distinctBy { it.file.fileUri }
                }
            }.flowOn(Dispatchers.IO)
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setEnabled(
        child: Child,
        enabled: Boolean,
    ) {
        scope.launch(Dispatchers.IO) {
            retrogradeDb.chdFileDao().enableOnly(child.file.fileUri.takeIf { enabled }, child.family)
        }
    }
}
