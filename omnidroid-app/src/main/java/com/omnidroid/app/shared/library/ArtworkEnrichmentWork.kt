package com.omnidroid.app.shared.library

import android.content.Context
import android.os.SystemClock
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.omnidroid.app.shared.metadata.MetadataRepository
import com.omnidroid.app.shared.metadata.MetadataSettings
import com.omnidroid.lib.core.BackgroundDownloads
import com.omnidroid.lib.library.db.RetrogradeDatabase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import java.util.concurrent.TimeUnit

@HiltWorker
class ArtworkEnrichmentWork
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val database: RetrogradeDatabase,
        private val repository: MetadataRepository,
        private val settings: MetadataSettings,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            repository.syncCorrections()
            try {
                repository.recheckTitles()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.w(error, "Unable to check the saved titles")
            }
            val started = SystemClock.elapsedRealtime()
            while (!isStopped && SystemClock.elapsedRealtime() - started < TIME_LIMIT_MS) {
                // Two full v2 batches per page.
                val games = database.catalogDao().automaticGames(MetadataRepository.BATCH_SIZE * 2, settings.cursor)
                if (games.isEmpty()) {
                    val retry = settings.coversLeft
                    settings.cursor = 0
                    settings.coversLeft = false
                    repository.reportSeen()
                    return if (retry && runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
                }
                if (repository.enrich(games)) {
                    settings.coversLeft = true
                    // The connection dropped, so continue with these games as soon as it is back.
                    if (!BackgroundDownloads.areAllowed(applicationContext)) return continueLater()
                }
                settings.cursor = games.last().id
            }
            repository.reportSeen()
            return continueLater()
        }

        /** New work starts when the network allows it. A retry would first wait longer after each failure. */
        private fun continueLater(): Result {
            enqueue(applicationContext, ExistingWorkPolicy.APPEND_OR_REPLACE, delaySeconds = 10)
            return Result.success()
        }

        companion object {
            const val NAME = "artwork_enrichment"
            private const val TIME_LIMIT_MS = 180_000L
            private const val MAX_RETRIES = 10

            fun schedule(
                context: Context,
                reset: Boolean = false,
                restart: Boolean = false,
            ) {
                val settings = MetadataSettings(context.applicationContext)
                if (reset) settings.cursor = 0
                val prefs =
                    com.omnidroid.lib.preferences.SharedPreferencesHelper
                        .getSharedPreferences(context)
                val changedNetwork =
                    prefs.contains("artwork_scheduled_wifi_only") &&
                        prefs.getBoolean("artwork_scheduled_wifi_only", true) != settings.wifiOnly
                prefs.edit().putBoolean("artwork_scheduled_wifi_only", settings.wifiOnly).apply()
                enqueue(context, if (changedNetwork || restart) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP)
            }

            private fun enqueue(
                context: Context,
                policy: ExistingWorkPolicy,
                delaySeconds: Long = 0,
            ) {
                val network =
                    if (BackgroundDownloads.onlyOnWifi(context)) NetworkType.UNMETERED else NetworkType.CONNECTED
                val constraints =
                    Constraints
                        .Builder()
                        .setRequiredNetworkType(network)
                        .setRequiresBatteryNotLow(true)
                        .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                    NAME,
                    policy,
                    OneTimeWorkRequestBuilder<ArtworkEnrichmentWork>()
                        .setConstraints(constraints)
                        .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                        .build(),
                )
            }
        }
    }
