package com.omnidroid.app.shared.startup

import android.app.Application
import android.content.Context
import androidx.startup.Initializer
import com.omnidroid.app.shared.game.GameProcessLock
import com.omnidroid.app.shared.game.PlayClock
import timber.log.Timber

class GameProcessInitializer : Initializer<Unit> {
    override fun create(context: Context) {
        Timber.i("Requested initialization of game process tasks")
        GameProcessLock.acquire(context.applicationContext)
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(PlayClock)
    }

    override fun dependencies(): List<Class<out Initializer<*>>> {
        return listOf(DebugInitializer::class.java)
    }
}
