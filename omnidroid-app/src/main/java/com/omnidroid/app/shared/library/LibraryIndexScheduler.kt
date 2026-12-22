package com.omnidroid.app.shared.library

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.omnidroid.lib.core.BackgroundDownloads
import java.util.concurrent.TimeUnit

object LibraryIndexScheduler {
    val CORE_UPDATE_WORK_ID: String = CoreUpdateWork::class.java.simpleName
    val LIBRARY_INDEX_WORK_ID: String = LibraryIndexWork::class.java.simpleName
    val SWITCH_ICON_WORK_ID: String = SwitchIconExtractionWork::class.java.simpleName

    const val DEFERRED_CORE_UPDATE_WORK_ID = "core_update_when_network_allows"

    const val KEY_FORCE_DEEP = "force_deep"
    const val KEY_DEFERRED = "deferred"

    fun scheduleLibrarySync(
        applicationContext: Context,
        forceDeep: Boolean = false,
    ) {
        val input = Data.Builder().putBoolean(KEY_FORCE_DEEP, forceDeep).build()
        WorkManager.getInstance(applicationContext)
            .beginUniqueWork(
                LIBRARY_INDEX_WORK_ID,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<LibraryIndexWork>()
                    .setInputData(input)
                    .build(),
            )
            .then(OneTimeWorkRequestBuilder<CoreUpdateWork>().build())
            .then(OneTimeWorkRequestBuilder<SwitchIconExtractionWork>().build())
            .enqueue()
    }

    fun scheduleCoreUpdate(applicationContext: Context) {
        WorkManager.getInstance(applicationContext)
            .beginUniqueWork(
                CORE_UPDATE_WORK_ID,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<CoreUpdateWork>().build(),
            )
            .then(OneTimeWorkRequestBuilder<SwitchIconExtractionWork>().build())
            .enqueue()
    }

    /**
     * Updates cores once the network allows background downloads. Kept apart from the other work ids,
     * because queued work under those counts as a library operation in progress. Title data is small,
     * so [onlyTitles] doesn't wait for Wi-Fi. [again] is for the deferred work itself, which must not
     * replace itself while it runs.
     */
    fun scheduleDeferredCoreUpdate(
        applicationContext: Context,
        onlyTitles: Boolean = false,
        again: Boolean = false,
    ) {
        val waitForWifi = !onlyTitles && BackgroundDownloads.onlyOnWifi(applicationContext)
        val network = if (waitForWifi) NetworkType.UNMETERED else NetworkType.CONNECTED
        WorkManager.getInstance(applicationContext).enqueueUniqueWork(
            DEFERRED_CORE_UPDATE_WORK_ID,
            if (again) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CoreUpdateWork>()
                .setInputData(Data.Builder().putBoolean(KEY_DEFERRED, true).build())
                .setInitialDelay(if (again) 10L else 0L, TimeUnit.SECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
                .build(),
        )
    }

    /** For when everything it would download is installed. */
    fun cancelDeferredCoreUpdate(applicationContext: Context) {
        WorkManager.getInstance(applicationContext).cancelUniqueWork(DEFERRED_CORE_UPDATE_WORK_ID)
    }

    fun cancelLibrarySync(applicationContext: Context) {
        WorkManager.getInstance(applicationContext).cancelUniqueWork(LIBRARY_INDEX_WORK_ID)
        WorkManager.getInstance(applicationContext).cancelUniqueWork(SWITCH_ICON_WORK_ID)
        LibraryIndexWork.clearProgress()
    }

    fun cancelCoreUpdate(applicationContext: Context) {
        WorkManager.getInstance(applicationContext).cancelUniqueWork(CORE_UPDATE_WORK_ID)
        LibraryIndexWork.clearProgress()
    }
}
