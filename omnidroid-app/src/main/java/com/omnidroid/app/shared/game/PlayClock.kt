package com.omnidroid.app.shared.game

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import com.omnidroid.app.shared.gamecrash.GameSessionMarker

/**
 * How long the running game has been on screen. Time in the background or with the screen off doesn't
 * count; the game's own menu does.
 */
class PlayClock(
    private var played: Long = 0L,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    private var since: Long? = null

    val playedMs: Long
        @Synchronized get() = played + (since?.let { (now() - it).coerceAtLeast(0L) } ?: 0L)

    val running: Boolean
        @Synchronized get() = since != null

    @Synchronized
    fun start() {
        if (since == null) since = now()
    }

    @Synchronized
    fun stop() {
        played = playedMs
        since = null
    }

    /**
     * The game process's clock. It outlives the game activity, which Android may recreate mid-game, and runs
     * while any screen of that process is in front.
     */
    companion object : Application.ActivityLifecycleCallbacks {
        private val inFront = mutableSetOf<Activity>()
        private var current: PlayClock? = null

        /**
         * [restart] for a newly opened game; false when its activity is only being recreated, maybe in a new
         * process that goes on from what the old one had [played].
         */
        fun of(
            restart: Boolean,
            played: () -> Long,
        ): PlayClock = current?.takeUnless { restart } ?: PlayClock(if (restart) 0L else played()).also { current = it }

        /** Also called once the game is marked as running: its menu may have come to the front before it. */
        fun update(context: Context) {
            val clock = current ?: return
            if (inFront.isNotEmpty() == clock.running) return
            if (inFront.isNotEmpty()) clock.start() else clock.stop()
            GameSessionMarker.markPlayed(context.applicationContext, clock.playedMs, running = clock.running)
        }

        override fun onActivityResumed(activity: Activity) {
            inFront += activity
            update(activity)
        }

        override fun onActivityPaused(activity: Activity) {
            inFront -= activity
            update(activity)
        }

        override fun onActivityCreated(
            activity: Activity,
            savedInstanceState: Bundle?,
        ) = Unit

        override fun onActivityStarted(activity: Activity) = Unit

        override fun onActivityStopped(activity: Activity) = Unit

        override fun onActivitySaveInstanceState(
            activity: Activity,
            outState: Bundle,
        ) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
    }
}
