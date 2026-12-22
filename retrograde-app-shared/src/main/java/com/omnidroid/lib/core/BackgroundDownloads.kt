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

    /** Online, but only on a network the player asked not to download on. */
    fun waitForWifi(context: Context): Boolean {
        return onlyOnWifi(context) && isOnline(context) && !isUnmetered(context)
    }

    fun areAllowed(context: Context): Boolean = if (onlyOnWifi(context)) isUnmetered(context) else isOnline(context)

    fun isOnline(context: Context): Boolean =
        capabilities(context)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    fun isUnmetered(context: Context): Boolean =
        isOnline(context) &&
            capabilities(context)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true

    private fun capabilities(context: Context): NetworkCapabilities? {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return null
        return connectivity.getNetworkCapabilities(connectivity.activeNetwork)
    }
}
