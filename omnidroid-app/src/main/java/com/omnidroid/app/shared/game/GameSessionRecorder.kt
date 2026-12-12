package com.omnidroid.app.shared.game

import android.content.Context
import com.omnidroid.app.mobile.feature.gamedetails.PlayTimeStore
import com.omnidroid.app.mobile.feature.profile.UserProfileStore
import com.omnidroid.app.mobile.feature.profile.XPCalculator
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.GameSession

/** Adds a finished session to recently played, play time, the daily streak, and XP. */
object GameSessionRecorder {
    /** @param commit writes synchronously, for callers whose process is about to exit. */
    suspend fun record(
        context: Context,
        database: RetrogradeDatabase,
        gameId: Int,
        durationMs: Long,
        endedAt: Long,
        commit: Boolean = false,
    ) {
        // Games opened from outside the library have no row to update.
        if (gameId == 0) return
        database.gameDao().updateLastPlayedAt(gameId, endedAt)
        val profileStore = UserProfileStore(context)
        profileStore.recordSessionStreak(playedAt = endedAt, commit = commit)
        val streak = profileStore.getCurrentStreak()
        val xpEarned = (XPCalculator.baseXPFromSession(durationMs) * XPCalculator.streakMultiplier(streak)).toLong()
        // This row is the source of truth for XP and total play time.
        database.gameSessionDao().insert(
            GameSession(
                gameId = gameId,
                durationMs = durationMs,
                playedAt = endedAt,
                xpEarned = xpEarned,
                streakDay = streak,
            ),
        )
        // Kept per game in preferences for quick reads on game details.
        PlayTimeStore(context).add(gameId, durationMs, commit = commit)
    }
}
