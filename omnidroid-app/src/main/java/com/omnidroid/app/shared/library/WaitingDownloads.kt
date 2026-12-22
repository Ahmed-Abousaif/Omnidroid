package com.omnidroid.app.shared.library

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.annotation.StringRes
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.omnidroid.R
import com.omnidroid.app.shared.metadata.MetadataSettings
import com.omnidroid.lib.core.BackgroundDownloads
import com.omnidroid.lib.library.db.RetrogradeDatabase
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

/** What covers, title data and emulators are waiting for before they can be downloaded. */
enum class WaitingFor(
    @param:StringRes val messageId: Int,
) {
    WIFI(R.string.library_waiting_wifi),
    INTERNET(R.string.library_waiting_internet),
}

class WaitingDownloads(
    private val context: Context,
    private val database: RetrogradeDatabase,
) {
    private val settings = MetadataSettings(context)

    /** Null while nothing is left to download, or the network allows it. */
    @OptIn(FlowPreview::class)
    fun observe(): Flow<WaitingFor?> {
        val manager = WorkManager.getInstance(context)
        return combine(
            manager.getWorkInfosForUniqueWorkFlow(LibraryIndexScheduler.DEFERRED_CORE_UPDATE_WORK_ID),
            manager.getWorkInfosForUniqueWorkFlow(ArtworkEnrichmentWork.NAME),
            database.catalogDao().observeCoversToLookUp(),
            networkChanges(),
        ) { cores, covers, newCovers, _ ->
            // Cover work is queued at every start, so on its own it doesn't mean there is anything to do.
            val hasCovers = settings.coversLeft || (settings.configured && newCovers)
            waitingFor(
                hasWork = cores.any(::isQueued) || (hasCovers && covers.any(::isQueued)),
                isAllowed = BackgroundDownloads.areAllowed(context),
                isOnline = BackgroundDownloads.isOnline(context),
            )
        }.debounce(SETTLE_MS)
            .distinctUntilChanged()
    }

    private fun isQueued(info: WorkInfo) = info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED

    private fun networkChanges(): Flow<Unit> =
        callbackFlow {
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            val callback =
                object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(
                        network: Network,
                        capabilities: NetworkCapabilities,
                    ) {
                        trySend(Unit)
                    }

                    override fun onLost(network: Network) {
                        trySend(Unit)
                    }
                }
            trySend(Unit)
            connectivity?.registerDefaultNetworkCallback(callback)
            awaitClose { connectivity?.unregisterNetworkCallback(callback) }
        }.conflate()

    private companion object {
        /** A network change arrives in several steps. */
        const val SETTLE_MS = 1_000L
    }
}

internal fun waitingFor(
    hasWork: Boolean,
    isAllowed: Boolean,
    isOnline: Boolean,
): WaitingFor? =
    when {
        !hasWork || isAllowed -> null
        isOnline -> WaitingFor.WIFI
        else -> WaitingFor.INTERNET
    }
