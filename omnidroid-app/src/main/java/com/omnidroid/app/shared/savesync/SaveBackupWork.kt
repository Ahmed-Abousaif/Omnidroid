package com.omnidroid.app.shared.savesync

import com.omnidroid.lib.library.db.RetrogradeDatabase
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.omnidroid.app.mobile.shared.NotificationsManager
import com.omnidroid.app.utils.android.createSyncForegroundInfo
import com.omnidroid.lib.storage.DirectoriesManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import timber.log.Timber

@HiltWorker
class SaveBackupWork
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted workerParams: WorkerParameters,
        private val directoriesManager: DirectoriesManager,
        private val database: RetrogradeDatabase,
    ) : CoroutineWorker(context, workerParams) {
        override suspend fun doWork(): Result {
            val action = inputData.getString(ACTION)
                ?: if (inputData.getBoolean(IS_EXPORT, true)) ACTION_EXPORT else ACTION_IMPORT
            val uri = inputData.getString(URI)?.let { Uri.parse(it) }

            val notificationsManager = NotificationsManager(applicationContext)
            setForegroundAsync(
                createSyncForegroundInfo(
                    NotificationsManager.SAVE_SYNC_NOTIFICATION_ID,
                    notificationsManager.saveSyncNotification(),
                ),
            )

            val output = Data.Builder().putString(ACTION, action)
            return try {
                val count = run(action, uri)
                Result.success(output.putInt(COUNT, count).build())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.e(error, "Save backup/migration failed for action: $action")
                if (action == ACTION_EXPORT && uri != null) deleteIncompleteBackup(uri)
                Result.failure(output.build())
            }
        }

        private suspend fun run(
            action: String,
            uri: Uri?,
        ): Int {
            val manager = SaveBackupManager(applicationContext, directoriesManager, LibraryBackup(applicationContext, database))
            return when (action) {
                ACTION_EXPORT -> manager.exportTo(requireNotNull(uri))
                ACTION_IMPORT -> manager.importFrom(requireNotNull(uri))
                ACTION_IMPORT_FOLDER -> manager.importFromFolder(requireNotNull(uri))
                ACTION_MIGRATE_LEMUROID -> {
                    val result = LemuroidMigrationManager(applicationContext, directoriesManager).migrateFromLemuroid()
                    check(result.success) { result.errorMessage ?: "Migration failed" }
                    result.romSavesImported + result.statesImported
                }
                else -> error("Unknown action $action")
            }
        }

        /** A cut-off zip looks like a real backup, so don't leave one behind. */
        private fun deleteIncompleteBackup(uri: Uri) {
            runCatching { DocumentsContract.deleteDocument(applicationContext.contentResolver, uri) }
                .onFailure { Timber.w(it, "Could not delete the incomplete backup") }
        }

        companion object {
            val UNIQUE_WORK_ID: String = SaveBackupWork::class.java.simpleName
            private const val URI = "URI"
            private const val IS_EXPORT = "IS_EXPORT"
            private const val ACTION = "ACTION"
            private const val COUNT = "COUNT"
            private const val ACTION_TAG = "save_backup_action:"

            const val ACTION_EXPORT = "EXPORT"
            const val ACTION_IMPORT = "IMPORT"
            const val ACTION_IMPORT_FOLDER = "IMPORT_FOLDER"
            const val ACTION_MIGRATE_LEMUROID = "MIGRATE_LEMUROID"

            /** The current or last backup job; null when there is none, or it came from an older version. */
            fun observeStatus(context: Context): Flow<SaveBackupStatus?> =
                WorkManager
                    .getInstance(context)
                    .getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_ID)
                    .map { infos -> infos.lastOrNull()?.let(::statusOf) }

            private fun statusOf(info: WorkInfo): SaveBackupStatus? {
                val action =
                    info.tags.firstOrNull { it.startsWith(ACTION_TAG) }?.removePrefix(ACTION_TAG) ?: return null
                return when (info.state) {
                    WorkInfo.State.SUCCEEDED ->
                        SaveBackupStatus.Finished(info.id.toString(), action, info.outputData.getInt(COUNT, 0))
                    WorkInfo.State.FAILED -> SaveBackupStatus.Failed(info.id.toString(), action)
                    WorkInfo.State.CANCELLED -> null
                    else -> SaveBackupStatus.Running(action)
                }
            }

            fun enqueueExport(
                context: Context,
                uri: Uri,
            ) {
                enqueue(context, uri, ACTION_EXPORT)
            }

            fun enqueueImport(
                context: Context,
                uri: Uri,
            ) {
                enqueue(context, uri, ACTION_IMPORT)
            }

            fun enqueueImportFolder(
                context: Context,
                treeUri: Uri,
            ) {
                enqueue(context, treeUri, ACTION_IMPORT_FOLDER)
            }

            fun enqueueLemuroidMigration(
                context: Context,
            ) {
                enqueue(context, null, ACTION_MIGRATE_LEMUROID)
            }

            private fun enqueue(
                context: Context,
                uri: Uri?,
                action: String,
            ) {
                val workData = workDataOf(
                    ACTION to action,
                    URI to (uri?.toString() ?: ""),
                    IS_EXPORT to (action == ACTION_EXPORT),
                )

                WorkManager.getInstance(context).enqueueUniqueWork(
                    UNIQUE_WORK_ID,
                    ExistingWorkPolicy.REPLACE,
                    OneTimeWorkRequestBuilder<SaveBackupWork>()
                        .setInputData(workData)
                        .addTag(ACTION_TAG + action)
                        .build(),
                )
            }
        }
    }

sealed interface SaveBackupStatus {
    val action: String

    data class Running(
        override val action: String,
    ) : SaveBackupStatus

    data class Finished(
        val id: String,
        override val action: String,
        val fileCount: Int,
    ) : SaveBackupStatus

    data class Failed(
        val id: String,
        override val action: String,
    ) : SaveBackupStatus
}
