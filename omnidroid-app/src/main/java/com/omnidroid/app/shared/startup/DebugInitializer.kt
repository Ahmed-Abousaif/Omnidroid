package com.omnidroid.app.shared.startup

import android.util.Log
import android.content.Context
import android.os.StrictMode
import androidx.startup.Initializer
import com.omnidroid.BuildConfig
import timber.log.Timber

class DebugInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
            enableStrictMode()
        } else {
            Timber.plant(WarningTree())
        }
    }

    private fun enableStrictMode() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectAll()
                .penaltyLog()
                .build(),
        )
    }

    override fun dependencies(): List<Class<out Initializer<*>>> {
        return emptyList()
    }

    /** Release builds log only what went wrong, so a problem report can say why. */
    private class WarningTree : Timber.DebugTree() {
        override fun isLoggable(
            tag: String?,
            priority: Int,
        ) = priority >= Log.WARN
    }
}
