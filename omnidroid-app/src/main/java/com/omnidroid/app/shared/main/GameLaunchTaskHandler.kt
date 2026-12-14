package com.omnidroid.app.shared.main

import com.omnidroid.common.displayToast
import com.omnidroid.app.mobile.feature.main.MainActivity
import android.widget.Toast
import android.app.Activity
import android.content.Context
import android.content.Intent
import com.omnidroid.app.shared.game.BaseGameActivity
import com.omnidroid.app.shared.game.GameSessionRecorder
import com.omnidroid.app.shared.gamecrash.GameCrashActivity
import com.omnidroid.app.shared.gamecrash.GameExit
import com.omnidroid.app.shared.gamecrash.GameFailure
import com.omnidroid.app.shared.gamecrash.GameSessionMarker
import com.omnidroid.app.shared.savesync.SaveSyncWork
import com.omnidroid.app.shared.storage.cache.CacheCleanerWork
import com.omnidroid.ext.feature.review.ReviewManager
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.delay

class GameLaunchTaskHandler(
    private val reviewManager: ReviewManager,
    private val retrogradeDb: RetrogradeDatabase,
) {
    fun handleGameStart(context: Context) {
        cancelBackgroundWork(context)
    }

    suspend fun handleGameFinish(
        activity: Activity,
        resultCode: Int,
        data: Intent?,
    ) {
        val interrupted = GameSessionMarker.take(activity).takeIf { resultCode == Activity.RESULT_CANCELED }
        @Suppress("DEPRECATION")
        val finishedGame =
            data?.getSerializableExtra(BaseGameActivity.PLAY_GAME_RESULT_GAME) as? Game ?: interrupted?.game
        rescheduleBackgroundWork(activity.applicationContext, finishedGame)
        when {
            resultCode == Activity.RESULT_OK && finishedGame != null ->
                handleSuccessfulGameFinish(activity, finishedGame, data)
            resultCode == BaseGameActivity.RESULT_RELAUNCH && finishedGame != null -> {
                data?.getStringExtra(BaseGameActivity.PLAY_GAME_RESULT_MESSAGE)?.let {
                    activity.displayToast(it, Toast.LENGTH_LONG)
                }
                val loadSave = data?.getBooleanExtra(BaseGameActivity.EXTRA_LOAD_SAVE, true) != false
                activity.startActivity(MainActivity.playIntent(activity, finishedGame.id, loadSave))
            }
            resultCode == BaseGameActivity.RESULT_ERROR -> {
                @Suppress("DEPRECATION")
                val failure = data?.getSerializableExtra(BaseGameActivity.PLAY_GAME_RESULT_FAILURE) as? GameFailure
                failure?.let { GameCrashActivity.launch(activity, it) }
            }
            interrupted != null -> handleInterruptedGame(activity, interrupted)
        }
    }

    /** The game process died without a result, usually because the emulator crashed. */
    private suspend fun handleInterruptedGame(
        activity: Activity,
        session: GameSessionMarker.Session,
    ) {
        val exit = GameExit.find(activity, session.pid)
        val duration = (exit.endedAt - session.startedAt).coerceAtLeast(0L)
        GameSessionRecorder.record(activity, retrogradeDb, session.game.id, duration, exit.endedAt)
        val kind =
            when (exit.kind) {
                GameExit.Kind.CRASHED -> GameFailure.Kind.CRASHED
                GameExit.Kind.FROZEN -> GameFailure.Kind.FROZEN
                GameExit.Kind.OUT_OF_MEMORY -> GameFailure.Kind.OUT_OF_MEMORY
                GameExit.Kind.CLOSED -> return
            }
        GameCrashActivity.launch(
            activity,
            GameFailure(kind, session.game, session.loadSave, session.autosaveLoaded, detail = exit.detail),
        )
    }

    private fun cancelBackgroundWork(context: Context) {
        SaveSyncWork.cancelAutoWork(context)
        SaveSyncWork.cancelManualWork(context)
        CacheCleanerWork.cancelCleanCacheLRU(context)
    }

    private suspend fun rescheduleBackgroundWork(
        context: Context,
        game: Game? = null,
    ) {
        if (game != null) {
            val name =
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.omnidroid.lib.savesync
                        .GameCloudSyncPreferences(context)
                        .syncFileName(game)
                }
            SaveSyncWork.enqueueGameWork(context, name, game.systemId)
        }
        SaveSyncWork.enqueueAutoWork(context, 5)
        CacheCleanerWork.enqueueCleanCacheLRU(context)
    }

    private suspend fun handleSuccessfulGameFinish(
        activity: Activity,
        game: Game,
        data: Intent?,
    ) {
        val duration = data?.getLongExtra(BaseGameActivity.PLAY_GAME_RESULT_SESSION_DURATION, 0L) ?: 0L
        GameSessionRecorder.record(activity, retrogradeDb, game.id, duration, System.currentTimeMillis())
        displayReviewRequest(activity, duration)
    }

    private suspend fun displayReviewRequest(
        activity: Activity,
        durationMillis: Long,
    ) {
        delay(500)
        reviewManager.launchReviewFlow(activity, durationMillis)
    }
}
