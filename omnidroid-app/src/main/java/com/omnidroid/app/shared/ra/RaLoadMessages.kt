package com.omnidroid.app.shared.ra

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.annotation.StringRes
import com.omnidroid.R
import com.omnidroid.lib.ra.RaLoadProblem
import com.omnidroid.lib.ra.RaLoadStatus
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first

/** What to tell the player about loading this game's achievements, or null when all is well. */
@StringRes
internal fun RaLoadStatus.messageRes(): Int? =
    when (problem) {
        null -> if (loading) R.string.ra_load_loading else null
        RaLoadProblem.SIGNED_OUT -> R.string.ra_load_signed_out
        RaLoadProblem.MODULE_MISSING -> R.string.ra_load_module_missing
        RaLoadProblem.NO_CONNECTION -> if (willRetry) R.string.ra_load_retrying else R.string.ra_load_sign_in_offline
        RaLoadProblem.UNKNOWN_ROM -> R.string.ra_load_unknown_rom
        RaLoadProblem.NO_ACHIEVEMENTS -> R.string.ra_load_no_achievements
        RaLoadProblem.FAILED -> R.string.ra_load_failed
    }

/** Returns once the device is online after having been offline. */
internal suspend fun Context.awaitConnectionReturned() {
    val connectivity = getSystemService(ConnectivityManager::class.java) ?: awaitCancellation()
    connectivity.online().awaitReturn()
}

/** Being online from the start is not a return. */
internal suspend fun Flow<Boolean>.awaitReturn() {
    distinctUntilChanged().dropWhile { it }.first { it }
}

private fun ConnectivityManager.online(): Flow<Boolean> =
    callbackFlow {
        fun NetworkCapabilities?.isOnline() = this?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

        trySend(getNetworkCapabilities(activeNetwork).isOnline())
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities,
                ) {
                    trySend(networkCapabilities.isOnline())
                }

                override fun onLost(network: Network) {
                    trySend(false)
                }
            }
        registerDefaultNetworkCallback(callback)
        awaitClose { unregisterNetworkCallback(callback) }
    }
