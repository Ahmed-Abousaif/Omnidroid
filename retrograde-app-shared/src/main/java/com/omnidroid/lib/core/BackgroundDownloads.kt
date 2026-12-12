package com.omnidroid.lib.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.omnidroid.lib.R
import com.omnidroid.lib.preferences.SharedPreferencesHelper

/** Whether the app may download something the player is not waiting for, on the current network. */
object BackgroundDownloads {
    fun onlyOnWifi(context: Context): Boolean =
        SharedPreferencesHelper
            .getSharedPreferences(context)
            .getBoolean(context.getString(R.string.pref_key_background_wifi_only), true)

    fun areAllowed(context: Context): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            (
                !onlyOnWifi(context) ||
                    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            )
    }
}
