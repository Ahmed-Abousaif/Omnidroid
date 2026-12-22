package com.omnidroid.app.shared.library

import com.omnidroid.lib.core.CoreDownloadTotals
import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.omnidroid.app.mobile.feature.library.RegisteredSystemsStore
import com.omnidroid.app.mobile.shared.NotificationsManager
import com.omnidroid.app.utils.android.createSyncForegroundInfo
import com.omnidroid.lib.core.BackgroundDownloads
import com.omnidroid.lib.core.ConsoleInstallPreferences
import com.omnidroid.lib.core.CoreLibraryLocator
import com.omnidroid.lib.core.CoreOverrides
import com.omnidroid.lib.core.CoreUpdater
import com.omnidroid.lib.core.CoresSelection
import com.omnidroid.lib.core.GithubCoreDownloader
import com.omnidroid.lib.core.MetadataSliceInstaller
import com.omnidroid.lib.core.SyncProgressTracker
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.MetaSystemID
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.metaSystemID
import com.omnidroid.lib.storage.DirectoriesManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import timber.log.Timber

@HiltWorker
class CoreUpdateWork
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted workerParams: WorkerParameters,
        private val retrogradeDatabase: RetrogradeDatabase,
        private val coreUpdater: CoreUpdater,
        private val coresSelection: CoresSelection,
        private val sliceInstaller: MetadataSliceInstaller,
        private val directoriesManager: DirectoriesManager,
    ) : CoroutineWorker(context, workerParams) {
        override suspend fun doWork(): Result {
            val progress = SyncProgressTracker.session()
            val isDeferred = inputData.getBoolean(LibraryIndexScheduler.KEY_DEFERRED, false)
            Timber.i("Checking core existence for scanned games")

            try {
                val requiredCores = requiredCores()
                val missingCores =
                    requiredCores.filter { coreID ->
                        CoreLibraryLocator.findCurrent(applicationContext, coreID) == null
                    }

                Timber.i(
                    "Cores required=${requiredCores.map { it.coreName }}, missing=${missingCores.map { it.coreName }}",
                )

                if (missingCores.isNotEmpty() && !BackgroundDownloads.areAllowed(applicationContext)) {
                    // Installed cores keep working meanwhile. A missing one waits for Wi-Fi too, also when a game needs it.
                    Timber.i("Waiting for a network that allows background downloads")
                    LibraryIndexScheduler.scheduleDeferredCoreUpdate(applicationContext, again = isDeferred)
                    // Small, and needed to recognise the games that were just scanned.
                    sliceInstaller.ensureSlices(applicationContext, requiredCores)
                    return Result.success()
                }

                val needsDownload = missingCores.isNotEmpty()
                val lastIndex = LastLibraryIndexResult.get()
                val noisy =
                    needsDownload ||
                        lastIndex.deltaCount >= LibraryIndexWork.SILENT_DELTA_THRESHOLD ||
                        lastIndex.newSystemIds.isNotEmpty()

                if (noisy) {
                    val notificationsManager = NotificationsManager(applicationContext)
                    val foregroundInfo =
                        createSyncForegroundInfo(
                            NotificationsManager.CORE_INSTALL_NOTIFICATION_ID,
                            notificationsManager.installingCoresNotification(),
                        )
                    setForegroundAsync(foregroundInfo)
                    progress.update(
                        stepText = applicationContext.getString(com.omnidroid.R.string.library_scanning),
                        isIndeterminate = true,
                    )
                }

                val totals = CoreDownloadTotals.of(applicationContext, missingCores)
                coreUpdater.downloadCores(applicationContext, requiredCores) { download ->
                    if (noisy && totals.add(download)) {
                        setForegroundAsync(
                            createSyncForegroundInfo(
                                NotificationsManager.CORE_INSTALL_NOTIFICATION_ID,
                                NotificationsManager(applicationContext).downloadingCoresNotification(
                                    totals.describe(applicationContext, download.coreID),
                                    totals.percent,
                                ),
                            ),
                        )
                    }
                }
                sliceInstaller.ensureSlices(applicationContext, requiredCores)
                GithubCoreDownloader.deleteOutdatedReleases(directoriesManager.getCoresDirectory())
                if (!sliceInstaller.hasSlices(requiredCores) && !BackgroundDownloads.isOnline(applicationContext)) {
                    Timber.i("Waiting for the internet to download title data")
                    LibraryIndexScheduler.scheduleDeferredCoreUpdate(
                        applicationContext,
                        onlyTitles = true,
                        again = isDeferred,
                    )
                } else if (!isDeferred) {
                    LibraryIndexScheduler.cancelDeferredCoreUpdate(applicationContext)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Core update work failed with exception: ${e.message}")
                if (!BackgroundDownloads.areAllowed(applicationContext)) {
                    // The connection dropped. New work starts as soon as it is back, a retry might wait for hours.
                    LibraryIndexScheduler.scheduleDeferredCoreUpdate(applicationContext, again = isDeferred)
                    return Result.success()
                }
                if (runAttemptCount < (if (isDeferred) MAX_DEFERRED_RETRIES else MAX_RETRIES)) return Result.retry()
                if (isDeferred) return Result.failure()
                // Keep trying in the background, without holding up the library.
                LibraryIndexScheduler.scheduleDeferredCoreUpdate(applicationContext)
            } finally {
                progress.clear()
                LibraryIndexWork.clearProgress()
            }

            return Result.success()
        }

        private companion object {
            const val MAX_RETRIES = 2
            const val MAX_DEFERRED_RETRIES = 10
        }

        private suspend fun requiredCores(): List<CoreID> {
            val systemsWithGames =
                retrogradeDatabase
                    .gameDao()
                    .selectSystems()
                    .mapNotNull { systemId -> runCatching { GameSystem.findById(systemId) }.getOrNull() }

            val registeredSystems =
                RegisteredSystemsStore(applicationContext)
                    .get()
                    .flatMap { it.systemIDs }
                    .mapNotNull { systemId -> runCatching { GameSystem.findById(systemId.dbname) }.getOrNull() }

            return requiredCoreIds(
                systemsWithGames + registeredSystems,
                ConsoleInstallPreferences(applicationContext).uninstalled(),
                extraCoresFor = { CoreOverrides.companionCores(it.id) },
            ) { coresSelection.getCoreConfigForSystem(it).coreID }
        }
    }

/**
 * The cores to keep installed: one for each system that has games or was added by hand, except
 * consoles the user uninstalled. Systems sharing a core need it only once.
 */
internal suspend fun requiredCoreIds(
    systems: List<GameSystem>,
    uninstalled: Set<MetaSystemID>,
    extraCoresFor: (GameSystem) -> List<CoreID> = { emptyList() },
    coreFor: suspend (GameSystem) -> CoreID,
): List<CoreID> =
    systems
        .distinctBy { it.id }
        .filter { it.metaSystemID() !in uninstalled }
        .flatMap { listOf(coreFor(it)) + extraCoresFor(it) }
        .distinct()
