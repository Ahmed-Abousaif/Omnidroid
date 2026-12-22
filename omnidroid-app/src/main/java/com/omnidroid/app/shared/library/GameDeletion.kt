package com.omnidroid.app.shared.library

import android.content.Context
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.omnidroid.R
import com.omnidroid.app.shared.GameShortcut
import com.omnidroid.app.shared.covers.CoverUtils
import com.omnidroid.app.shared.covers.CustomCoverManager
import com.omnidroid.app.shared.game.GameProcessLock
import com.omnidroid.app.shared.savesync.LibraryBackup
import com.omnidroid.app.shared.savesync.SaveBackupWork
import com.omnidroid.app.shared.savesync.SaveSyncWork
import com.omnidroid.lib.library.OmnidroidLibrary
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.delete.AndroidDeviceFiles
import com.omnidroid.lib.library.delete.DeletePlan
import com.omnidroid.lib.library.delete.DeleteResult
import com.omnidroid.lib.library.delete.GameFileDeleter
import com.omnidroid.lib.saves.CustomSaveStorage
import com.omnidroid.lib.saves.GameSaveFiles
import com.omnidroid.lib.storage.local.GameCacheUtils
import com.omnidroid.lib.storage.local.LocalStorageProvider
import com.omnidroid.lib.storage.local.StorageAccessFrameworkProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

/** Deletes a game's files from the device, then its library entry and everything kept for it. */
class GameDeletion
    internal constructor(
        private val context: Context,
        private val database: RetrogradeDatabase,
        private val library: OmnidroidLibrary,
        private val saves: CustomSaveStorage,
        private val isGameRunning: () -> Boolean,
        private val isLibraryInUse: () -> Boolean,
    ) {
        @Inject
        constructor(
            @ApplicationContext context: Context,
            database: RetrogradeDatabase,
            library: OmnidroidLibrary,
            saves: CustomSaveStorage,
        ) : this(
            context,
            database,
            library,
            saves,
            isGameRunning = { GameProcessLock.isHeldByAnotherProcess(context) },
            isLibraryInUse = { isFileWorkRunning(context) },
        )

        sealed interface Outcome {
            data class Deleted(
                val savesLeft: Boolean,
            ) : Outcome

            data class Partial(
                val left: List<String>,
            ) : Outcome

            data class Changed(
                val plan: DeletePlan,
            ) : Outcome

            data object GameRunning : Outcome

            /** A scan, sync or backup is using the files. */
            data object Busy : Outcome
        }

        private val deleter = GameFileDeleter(database, AndroidDeviceFiles(context))

        suspend fun plan(game: Game): DeletePlan = withContext(Dispatchers.IO) { deleter.plan(game.id) }

        /** Deletes only files in [confirmed], which are addresses from [plan]. */
        suspend fun delete(
            game: Game,
            confirmed: Set<String>,
            withSaves: Boolean,
        ): Outcome =
            withContext(Dispatchers.IO) {
                if (isGameRunning()) return@withContext Outcome.GameRunning
                if (isLibraryInUse()) return@withContext Outcome.Busy
                library.betweenScans { deleteNow(game.id, confirmed, withSaves) } ?: Outcome.Busy
            }

        private suspend fun deleteNow(
            gameId: Int,
            confirmed: Set<String>,
            withSaves: Boolean,
        ): Outcome {
            val game = database.gameDao().selectById(gameId) ?: return Outcome.Changed(DeletePlan.Unsupported)
            val dataFiles = database.dataFileDao().selectDataFilesForGame(gameId)
            return when (val result = deleter.delete(gameId, confirmed)) {
                is DeleteResult.Changed -> Outcome.Changed(result.plan)
                is DeleteResult.Partial -> Outcome.Partial(result.left)
                is DeleteResult.Deleted -> {
                    // Find the saves first: afterwards nothing says which ones were this game's.
                    val savesLeft = withSaves && !GameSaveFiles.delete(saves, game, database.gameDao().selectAll())
                    runCatching { LibraryBackup(context, database).keepForLater(game) }
                        .onFailure { Timber.e(it, "Unable to keep the play time of a deleted game") }
                    database.gameDao().delete(listOf(game))
                    result.uris.forEach { database.unrecognizedFileDao().deleteByUri(it) }
                    cleanUp(game, dataFiles)
                    Outcome.Deleted(savesLeft)
                }
            }
        }

        private fun cleanUp(
            game: Game,
            dataFiles: List<DataFile>,
        ) {
            attempt { CustomCoverManager(context).deleteCustomCover(game.id, game.customCoverPath) }
            attempt { CoverUtils.coverCache(context).clearGame(game.id) }
            attempt {
                CACHE_FOLDERS.forEach { folder ->
                    GameCacheUtils.getCacheFileForGame(folder, context, game).delete()
                    dataFiles.forEach { GameCacheUtils.getDataFileForGame(folder, context, game, it).delete() }
                }
            }
            // Android doesn't let an app remove a pinned icon, only turn it off.
            attempt {
                ShortcutManagerCompat.disableShortcuts(
                    context,
                    listOf(GameShortcut.id(game.id)),
                    context.getString(R.string.game_delete_file_shortcut),
                )
            }
        }

        private fun attempt(block: () -> Unit) {
            runCatching(block).onFailure { Timber.w(it, "Unable to clean up after a deleted game") }
        }

        companion object {
            private val CACHE_FOLDERS =
                listOf(
                    LocalStorageProvider.LOCAL_STORAGE_CACHE_SUBFOLDER,
                    StorageAccessFrameworkProvider.SAF_CACHE_SUBFOLDER,
                )

            private val FILE_WORK =
                listOf(
                    LibraryIndexScheduler.LIBRARY_INDEX_WORK_ID,
                    LibraryIndexScheduler.SWITCH_ICON_WORK_ID,
                    SaveSyncWork.UNIQUE_WORK_ID,
                    SaveSyncWork.UNIQUE_PERIODIC_WORK_ID,
                    SaveBackupWork.UNIQUE_WORK_ID,
                )

            /** Queued work may wait for a network for days, so only work that is running counts. */
            private fun isFileWorkRunning(context: Context): Boolean {
                val manager = WorkManager.getInstance(context)
                return FILE_WORK.any { id ->
                    manager.getWorkInfosForUniqueWork(id).get().any { it.state == WorkInfo.State.RUNNING }
                }
            }

            /** Games opened from another app and installed games have nothing here to delete. */
            fun isAvailable(game: Game) = game.isAvailable && GameFileDeleter.isSupported(game)
        }
    }
