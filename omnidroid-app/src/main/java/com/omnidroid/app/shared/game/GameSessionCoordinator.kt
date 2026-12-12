package com.omnidroid.app.shared.game

import com.omnidroid.common.displayToast
import com.omnidroid.app.mobile.feature.main.MainActivity
import android.widget.Toast
import com.omnidroid.lib.game.GameLoaderError
import android.app.Activity
import android.content.Intent
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.mobile.feature.game.GameService
import com.omnidroid.app.shared.gamecrash.GameCrashActivity
import com.omnidroid.app.shared.gamecrash.GameFailure
import com.omnidroid.app.shared.gamecrash.GameSessionMarker
import com.omnidroid.app.shared.savesync.SaveSyncWork
import com.omnidroid.app.shared.storage.cache.CacheCleanerWork
import com.omnidroid.app.tv.channel.ChannelUpdateWork
import com.omnidroid.app.tv.shared.TVHelper
import com.omnidroid.common.animationDuration
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Coordinates game session termination, result reporting, stats/XP recording,
 * save sync, and `:game` process termination across all backend host activities.
 */
class GameSessionCoordinator(
    private val activity: Activity,
    private val retrogradeDatabase: RetrogradeDatabase,
    private val gameProvider: () -> Game?,
    private val startGameTime: Long,
    private val isExternalLaunch: Boolean,
    private val onFinishTriggered: () -> Unit = {},
) {
    constructor(
        activity: Activity,
        retrogradeDatabase: RetrogradeDatabase,
        game: Game,
        startGameTime: Long,
        isExternalLaunch: Boolean,
        onFinishTriggered: () -> Unit = {},
    ) : this(
        activity = activity,
        retrogradeDatabase = retrogradeDatabase,
        gameProvider = { game },
        startGameTime = startGameTime,
        isExternalLaunch = isExternalLaunch,
        onFinishTriggered = onFinishTriggered,
    )

    fun performSuccessfulActivityFinish(beforeExit: (suspend () -> Unit)? = null) {
        val resultIntent = Intent().apply {
            putExtra(BaseGameActivity.PLAY_GAME_RESULT_SESSION_DURATION, System.currentTimeMillis() - startGameTime)
            putExtra(BaseGameActivity.PLAY_GAME_RESULT_GAME, activity.intent.getSerializableExtra(BaseGameActivity.EXTRA_GAME))
            putExtra(BaseGameActivity.PLAY_GAME_RESULT_LEANBACK, activity.intent.getBooleanExtra(BaseGameActivity.EXTRA_LEANBACK, false))
        }

        activity.setResult(Activity.RESULT_OK, resultIntent)
        finishAndExitProcess(beforeExit)
    }

    fun performUnexpectedErrorFinish(
        exception: Throwable,
        beforeExit: (suspend () -> Unit)? = null,
    ) {
        Timber.e(exception, "Handling unexpected exception in game session")
        finishWithFailure(GameFailure.Kind.CRASHED, detail = exception.toString(), beforeExit = beforeExit)
    }

    fun performErrorFinish(
        message: String,
        error: GameLoaderError? = null,
        beforeExit: (suspend () -> Unit)? = null,
    ) {
        finishWithFailure(
            GameFailure.Kind.COULD_NOT_START,
            message = message.ifBlank { null },
            autosaveLoaded = error is GameLoaderError.Saves,
            missingBios = (error as? GameLoaderError.MissingBiosFiles)?.missingFiles.orEmpty(),
            beforeExit = beforeExit,
        )
    }

    fun performRelaunch(message: String) {
        val game = gameProvider()
        val loadSave = activity.intent.getBooleanExtra(BaseGameActivity.EXTRA_LOAD_SAVE, false)
        if (game == null || (isExternalLaunch && game.id == 0)) {
            performErrorFinish(message)
            return
        }
        if (isExternalLaunch) {
            activity.displayToast(message, Toast.LENGTH_LONG)
            activity.startActivity(MainActivity.playIntent(activity, game.id, loadSave))
        }
        activity.setResult(
            BaseGameActivity.RESULT_RELAUNCH,
            Intent()
                .putExtra(BaseGameActivity.PLAY_GAME_RESULT_MESSAGE, message)
                .putExtra(BaseGameActivity.PLAY_GAME_RESULT_GAME, game)
                .putExtra(BaseGameActivity.EXTRA_LOAD_SAVE, loadSave),
        )
        finishAndExitProcess()
    }

    private fun finishWithFailure(
        kind: GameFailure.Kind,
        message: String? = null,
        detail: String? = null,
        autosaveLoaded: Boolean = GameSessionMarker.current?.autosaveLoaded == true,
        missingBios: List<String> = emptyList(),
        beforeExit: (suspend () -> Unit)?,
    ) {
        val failure =
            GameFailure(
                kind = kind,
                game = gameProvider(),
                loadSave = activity.intent.getBooleanExtra(BaseGameActivity.EXTRA_LOAD_SAVE, false),
                autosaveLoaded = autosaveLoaded,
                message = message,
                detail = detail,
                missingBios = ArrayList(missingBios),
            )
        // Another app started this game, so there is no library behind it to show the error.
        if (isExternalLaunch) GameCrashActivity.launch(activity, failure)
        activity.setResult(
            BaseGameActivity.RESULT_ERROR,
            Intent().putExtra(BaseGameActivity.PLAY_GAME_RESULT_FAILURE, failure),
        )
        finishAndExitProcess(beforeExit)
    }

    fun finishAndExitProcess(beforeExit: (suspend () -> Unit)? = null) {
        onFinishTriggered()
        GameSessionMarker.clear(activity)
        OmnidroidApplication.scope(activity).launch(Dispatchers.IO) {
            try {
                beforeExit?.invoke()
            } catch (e: Throwable) {
                Timber.e(e, "Error executing beforeExit during game termination")
            }
            if (isExternalLaunch) {
                performExternalGameFinishCleanup()
            }
            delay(activity.animationDuration().toLong())
            GameService.requestTermination()
        }
        if (isExternalLaunch) {
            activity.finishAndRemoveTask()
        } else {
            activity.finish()
        }
        activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    suspend fun performExternalGameFinishCleanup() {
        try {
            val game = gameProvider()
            if (game != null && game.id != 0) {
                val endedAt = System.currentTimeMillis()
                recordSession(endedAt - startGameTime, endedAt)
                SaveSyncWork.enqueueGameWork(activity.applicationContext, game.fileName, game.systemId)
            }
            SaveSyncWork.enqueueAutoWork(activity.applicationContext, 5)
            CacheCleanerWork.enqueueCleanCacheLRU(activity.applicationContext)
            if (TVHelper.isTV(activity.applicationContext)) {
                ChannelUpdateWork.enqueue(activity.applicationContext)
            }
        } catch (e: Throwable) {
            Timber.e(e, "Error performing external game finish cleanup")
        }
    }

    /**
     * Records a session that ended without the normal finish result reaching the library, for
     * example when the task is swiped away from recents. The final stretch in the background is
     * not counted: the session ends when the game last left the foreground.
     */
    fun recordInterruptedSession(backgroundedAt: Long?) {
        GameSessionMarker.clear(activity)
        val endedAt = backgroundedAt ?: System.currentTimeMillis()
        val duration = interruptedSessionDuration(startGameTime, backgroundedAt, System.currentTimeMillis())
        GameService.schedule { recordSession(duration, endedAt) }
    }

    private suspend fun recordSession(
        durationMs: Long,
        endedAt: Long,
    ) {
        GameSessionRecorder.record(
            activity.applicationContext,
            retrogradeDatabase,
            gameId = gameProvider()?.id ?: return,
            durationMs = durationMs,
            endedAt = endedAt,
            commit = true,
        )
    }

    companion object {
        internal fun interruptedSessionDuration(
            startedAt: Long,
            backgroundedAt: Long?,
            now: Long,
        ): Long = ((backgroundedAt ?: now) - startedAt).coerceAtLeast(0L)
    }
}
