package com.omnidroid.app.shared

import timber.log.Timber
import android.widget.Toast
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.omnidroid.R
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.shared.covers.CustomCoverManager
import com.omnidroid.app.shared.game.GameLauncher
import com.omnidroid.app.shared.main.BusyActivity
import com.omnidroid.app.shared.metadata.MetadataRepository
import com.omnidroid.app.shared.savesync.SaveSyncWork
import com.omnidroid.app.tv.shared.TVHelper
import com.omnidroid.common.displayToast
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.metadata.catalog.CatalogGame
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.savesync.GameCloudSyncOverride
import com.omnidroid.lib.savesync.GameCloudSyncPreferences
import com.omnidroid.lib.savesync.GameFrameSpeedPreferences
import com.omnidroid.lib.savesync.SaveSyncManager
import com.omnidroid.metadata.libretrodb.CoverSearchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class GameInteractor(
    private val activity: BusyActivity,
    private val retrogradeDb: RetrogradeDatabase,
    private val useLeanback: Boolean,
    private val gameLauncher: GameLauncher,
    private val saveSyncManager: SaveSyncManager,
    private val requestNotificationsPermission: ((onResult: (Boolean) -> Unit) -> Unit)? = null,
) {
    private val cloudPrefs = GameCloudSyncPreferences(activity.activity())
    private val frameSpeedPrefs = GameFrameSpeedPreferences(activity.activity())
    private val appScope get() = OmnidroidApplication.scope(activity.activity())

    fun onGamePlay(game: Game) {
        if (!game.isAvailable) {
            activity.activity().displayToast(R.string.game_unavailable)
            return
        }
        askForNotificationsThen {
            gameLauncher.launchGameAsync(activity.activity(), game, true, useLeanback, busy = activity)
        }
    }

    fun onGameRestart(game: Game) {
        if (!game.isAvailable) {
            activity.activity().displayToast(R.string.game_unavailable)
            return
        }
        askForNotificationsThen {
            gameLauncher.launchGameAsync(activity.activity(), game, false, useLeanback, busy = activity)
        }
    }

    fun onFavoriteToggle(
        game: Game,
        isFavorite: Boolean,
    ) {
        appScope.launchInOrder(favoriteWrites) { retrogradeDb.gameDao().setFavorite(game.id, isFavorite) }
    }

    /** The file stays where it is. Hidden games come back from Settings. */
    fun onHide(game: Game) {
        appScope.launch { retrogradeDb.gameDao().setHidden(game.id, true) }
        activity.activity().displayToast(R.string.game_hidden, Toast.LENGTH_LONG)
    }

    fun onAddShortcut(game: Game) {
        val context = activity.activity()
        appScope.launch {
            val added =
                runCatching { GameShortcut.add(context, game) }
                    .onFailure { Timber.w(it, "Cannot add the shortcut") }
                    .getOrDefault(false)
            if (!added) withContext(Dispatchers.Main) { context.displayToast(R.string.game_shortcut_failed) }
        }
    }

    fun onSetCustomCover(
        game: Game,
        uri: Uri,
    ) {
        appScope.launch {
            try {
                val manager = CustomCoverManager(activity.activity())
                val path = manager.saveCustomCover(game.id, uri)
                retrogradeDb.gameDao().setCustomCover(game.id, path)
                withContext(Dispatchers.Main) {
                    activity.activity().displayToast(R.string.game_cover_updated_success)
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    activity.activity().displayToast(R.string.game_custom_thumbnail_error)
                }
            }
        }
    }

    fun onRemoveCustomCover(game: Game) {
        appScope.launch {
            CustomCoverManager(activity.activity()).deleteCustomCover(game.id, game.customCoverPath)
            retrogradeDb.gameDao().removeCustomCover(game.id)
        }
    }

    fun onSetCoverUrl(
        game: Game,
        result: CoverSearchResult,
    ) = onSetCoverUrl(game, result.coverUrl, result.catalogMatch)

    fun onSetCoverUrl(
        game: Game,
        newCoverUrl: String,
        catalogMatch: CatalogGame? = null,
    ) {
        appScope.launch {
            MetadataRepository
                .get(activity.activity().applicationContext)
                .applyManualMatch(
                    game = game,
                    newTitle = null,
                    newCoverUrl = newCoverUrl,
                    catalogMatch = catalogMatch,
                )
            withContext(Dispatchers.Main) {
                activity.activity().displayToast(R.string.game_cover_updated_success)
            }
        }
    }

    fun onFixGameMatch(
        game: Game,
        result: CoverSearchResult,
    ) = onFixGameMatch(game, result.title, result.coverUrl, result.catalogMatch)

    fun onFixGameMatch(
        game: Game,
        newTitle: String,
        newCoverUrl: String,
        catalogMatch: CatalogGame? = null,
    ) {
        appScope.launch {
            MetadataRepository
                .get(activity.activity().applicationContext)
                .applyManualMatch(
                    game = game,
                    newTitle = newTitle,
                    newCoverUrl = newCoverUrl,
                    catalogMatch = catalogMatch,
                )
            runCatching {
                com.omnidroid.app.shared.library.LibraryIndexScheduler.scheduleLibrarySync(
                    activity.activity().applicationContext,
                )
            }
            withContext(Dispatchers.Main) {
                activity.activity().displayToast(R.string.game_match_updated_success)
            }
        }
    }

    fun onSetCustomName(
        game: Game,
        name: String,
    ) {
        appScope.launch {
            val current = retrogradeDb.gameDao().selectById(game.id) ?: game
            val trimmed = name.trim()
            val customName = trimmed.takeIf { it.isNotEmpty() && it != current.title }
            retrogradeDb.gameDao().setCustomName(game.id, customName)
        }
    }

    fun onRemoveCustomName(game: Game) {
        appScope.launch {
            retrogradeDb.gameDao().setCustomName(game.id, null)
        }
    }

    fun setFrameSpeed(
        game: Game,
        speed: Float,
    ) {
        frameSpeedPrefs.set(game.id, speed)
    }

    fun isSaveSyncSupported(): Boolean = saveSyncManager.isSupported()

    fun setCloudOverride(
        game: Game,
        override: GameCloudSyncOverride,
    ) {
        cloudPrefs.setOverride(game.id, override)
    }

    fun syncGameNow(game: Game) {
        SaveSyncWork.enqueueGameWork(activity.activity().applicationContext, game.fileName, game.systemId)
    }

    private fun askForNotificationsThen(onReady: () -> Unit) {
        val host = activity.activity()
        if (useLeanback || TVHelper.isTV(host) || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            onReady()
            return
        }
        if (hasNotificationsPermission(host)) {
            onReady()
            return
        }

        // The notification only adds quick controls, so playing never depends on the answer. Ask once.
        val preferences = SharedPreferencesHelper.getSharedPreferences(host)
        val requester = requestNotificationsPermission
        if (requester == null || preferences.getBoolean(NOTIFICATIONS_ASKED_KEY, false)) {
            onReady()
            return
        }
        preferences.edit { putBoolean(NOTIFICATIONS_ASKED_KEY, true) }
        requester { onReady() }
    }

    private fun hasNotificationsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val NOTIFICATIONS_ASKED_KEY = "notification_permission_asked"

        /** Shared by every screen, so a tap in the library and one in the details also stay in order. */
        val favoriteWrites = Mutex()
    }
}

/**
 * Runs [block] after the earlier blocks launched with [order]. It starts right away on the caller's
 * thread, so blocks queue in the order of the calls, whichever threads the scope uses.
 */
internal fun CoroutineScope.launchInOrder(
    order: Mutex,
    block: suspend () -> Unit,
) = launch(start = CoroutineStart.UNDISPATCHED) { order.withLock { block() } }
