package com.omnidroid.app.shared.ra

import android.content.Context
import android.content.SharedPreferences
import com.omnidroid.BuildConfig
import com.omnidroid.app.mobile.feature.settings.SettingsManager
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.db.entity.RaUnlock
import com.omnidroid.lib.ra.HardcorePolicy
import com.omnidroid.lib.ra.RaAchievement
import com.omnidroid.lib.ra.RaCredentialStore
import com.omnidroid.lib.ra.RaGameInfo
import com.omnidroid.lib.ra.RaInstalledModule
import com.omnidroid.lib.ra.RaLoadStatus
import com.omnidroid.lib.ra.RaModuleDeliveryStatus
import com.omnidroid.lib.ra.RaModuleLoadStatus
import com.omnidroid.lib.ra.RaModuleManager
import com.omnidroid.lib.ra.RaUnlockLedger
import com.omnidroid.lib.ra.RaUnlockMerge
import com.omnidroid.lib.ra.RaUpdateCheckOutcome
import com.omnidroid.lib.ra.RaUserInfo
import com.omnidroid.lib.ra.RetroAchievementsEngine
import com.omnidroid.lib.ra.RetroAchievementsEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Singleton

/**
 * Process-scoped coordinator bridging `libomnidroid_ra.so` loading, key-backed token sign-in,
 * settings synchronization, and Room game-cache persistence.
 */
@Singleton
class RetroAchievementsCoordinator(
    private val context: Context,
    val moduleManager: RaModuleManager,
    val credentialStore: RaCredentialStore,
    val engine: RetroAchievementsEngine,
    val hardcorePolicy: HardcorePolicy,
    private val settingsManager: SettingsManager,
    private val database: RetrogradeDatabase,
    private val sharedPreferences: SharedPreferences,
) {
    private val loadMutex = Mutex()
    private val unlockSyncMutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ledger = RaUnlockLedger(database.raGameCacheDao(), database.raUnlockDao(), engine)

    init {
        startUnlockObservers()
    }

    private val _loadStatus = MutableStateFlow(RaLoadStatus())

    /** What happened when the running game's achievements were loaded. */
    val loadStatus: StateFlow<RaLoadStatus> = _loadStatus.asStateFlow()

    fun reportLoad(status: RaLoadStatus) {
        _loadStatus.value = status
        if (status.problem != null) Timber.w("RetroAchievements load: %s", status)
    }

    @Volatile
    private var loadedModule: RaInstalledModule? = null

    fun deliveryStatus(): RaModuleDeliveryStatus = moduleManager.getDeliveryStatus()

    fun isSignedIn(): Boolean = credentialStore.hasCredentials() || engine.getUserInfo() != null

    fun savedUsername(): String? = engine.getUserInfo()?.username ?: credentialStore.getSavedUsername()

    fun formatUserAgent(
        moduleVersion: String,
        rcheevosVersion: String,
        coreLabel: String? = null,
        appVersion: String = BuildConfig.VERSION_NAME,
    ): String = formatUserAgentHeader(appVersion, moduleVersion, rcheevosVersion, coreLabel)

    /**
     * Loads packaged or downloaded `libomnidroid_ra.so` if available, optionally fetching it on
     * first use for GitHub builds when missing.
     */
    suspend fun ensureModuleLoaded(
        coreLabel: String? = null,
        downloadIfMissing: Boolean = false,
    ): Result<RaInstalledModule> =
        loadMutex.withLock {
            withContext(Dispatchers.IO) {
                loadedModule?.takeIf { engine.isModuleLoaded() }?.let { existing ->
                    val status = engine.moduleStatus.value
                    val loadedState = status as? RaModuleLoadStatus.Loaded
                    val buildInfo = loadedState?.buildInfo
                    val buildVer = buildInfo?.moduleVersion
                    val modVer = buildVer?.takeIf { it.isNotBlank() } ?: existing.version
                    val rchVer = buildInfo?.rcheevosVersion ?: ""
                    engine.setUserAgent(formatUserAgent(modVer, rchVer, coreLabel))
                    return@withContext Result.success(existing)
                }

                var candidate = moduleManager.resolveLoadableModule()
                if (candidate == null && downloadIfMissing) {
                    moduleManager.checkAndUpdateIfNeeded(force = false)
                    candidate = moduleManager.resolveLoadableModule()
                }
                if (candidate == null) {
                    return@withContext Result.failure(
                        IllegalStateException("RetroAchievements native module is not installed"),
                    )
                }

                tryLoadCandidate(candidate, coreLabel)
            }
        }

    private suspend fun tryLoadCandidate(
        candidate: RaInstalledModule,
        coreLabel: String?,
    ): Result<RaInstalledModule> {
        val res = engine.loadModule(candidate.file.absolutePath)
        return res.fold(
            onSuccess = { buildInfo ->
                moduleManager.markNativeInitSucceeded(candidate, buildInfo)
                engine.setUserAgent(
                    formatUserAgent(
                        buildInfo.moduleVersion.ifBlank { candidate.version },
                        buildInfo.rcheevosVersion,
                        coreLabel,
                    ),
                )
                engine.applySettings(settingsManager.raSettings())
                loadedModule = candidate
                Result.success(candidate)
            },
            onFailure = { err ->
                val reason = err.message ?: "Native RA load failed"
                moduleManager.markNativeInitFailed(candidate, reason)
                Timber.e(err, "Failed to load RA module %s", candidate.version)
                Result.failure(err)
            },
        )
    }

    suspend fun loginWithPassword(
        username: String,
        password: String,
    ): Result<RaUserInfo> {
        val loaded = ensureModuleLoaded(downloadIfMissing = true)
        if (loaded.isFailure) {
            return Result.failure(loaded.exceptionOrNull() ?: IllegalStateException("RA module missing"))
        }
        val loginRes = engine.loginWithPassword(username.trim(), password)
        loginRes.onSuccess { user ->
            credentialStore.saveToken(user.username, user.token)
            val keyEnabled = context.getString(com.omnidroid.R.string.pref_key_ra_enabled)
            if (!sharedPreferences.getBoolean(keyEnabled, false)) {
                sharedPreferences.edit().putBoolean(keyEnabled, true).apply()
            }
            scope.launch { syncPendingUnlocks() }
        }
        return loginRes
    }

    suspend fun silentLoginIfNeeded(coreLabel: String? = null): Result<RaUserInfo>? {
        val creds = credentialStore.loadToken() ?: return null
        val loaded = ensureModuleLoaded(coreLabel = coreLabel, downloadIfMissing = false)
        if (loaded.isFailure) {
            return Result.failure(loaded.exceptionOrNull() ?: IllegalStateException("RA module missing"))
        }
        val existing = engine.getUserInfo()
        if (existing != null && existing.username.equals(creds.username, ignoreCase = true)) {
            return Result.success(existing)
        }
        val res = engine.loginWithToken(creds.username, creds.token)
        res.onSuccess { user ->
            if (user.token.isNotBlank() && user.token != creds.token) {
                credentialStore.saveToken(user.username, user.token)
            }
            scope.launch { syncPendingUnlocks() }
        }
        return res
    }

    /** Signs out. Cached achievements and recorded unlocks are kept per account. */
    fun logout() {
        runCatching { engine.logout() }
        credentialStore.clear()
        hardcorePolicy.clearSession()
    }

    suspend fun checkForModuleUpdates(force: Boolean): RaUpdateCheckOutcome =
        moduleManager.checkAndUpdateIfNeeded(force = force)

    suspend fun syncSettingsToEngine() {
        if (!engine.isModuleLoaded()) return
        engine.applySettings(settingsManager.raSettings())
    }

    /**
     * Turns Hardcore off in the engine when this session didn't start with it. Otherwise a setting
     * changed outside the game would earn Hardcore unlocks without the session's restrictions.
     */
    suspend fun matchHardcoreToSession() {
        if (engine.isHardcoreEffective.value && !hardcorePolicy.isHardcoreActive) {
            engine.applySettings(settingsManager.raSettings().copy(hardcore = false))
        }
    }

    suspend fun setHardcorePreference(enabled: Boolean) {
        val key = context.getString(com.omnidroid.R.string.pref_key_ra_hardcore)
        sharedPreferences.edit().putBoolean(key, enabled).apply()
        if (engine.isModuleLoaded()) {
            engine.applySettings(settingsManager.raSettings().copy(hardcore = enabled))
        }
    }

    suspend fun dataFilesForGame(gameId: Int): List<DataFile> =
        withContext(Dispatchers.IO) {
            database.dataFileDao().selectDataFilesForGame(gameId)
        }

    /** Username the RA data on screen belongs to, lower-case; null when signed out. */
    fun dataUsername(): String? = savedUsername()?.let(RaUnlockLedger::normalize)?.takeIf { it.isNotEmpty() }

    /**
     * Merges the engine's current view of [game] into the stored cache (never losing unlocks).
     * [fromServerLoad] marks state that came straight from the server on a game load.
     */
    suspend fun persistGameCache(
        game: Game,
        gameInfo: RaGameInfo,
        fromServerLoad: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        ledger.persistGameCache(
            username = dataUsername(),
            gameId = game.id,
            gameFileUri = game.fileUri,
            gameInfo = gameInfo,
            summary = engine.activeSummary.value,
            achievements = engine.getAchievements(),
            leaderboards = engine.getLeaderboards(),
            richPresence = engine.richPresence.value,
            fromServerLoad = fromServerLoad,
        )
    }

    /** Unlocks recorded on this device for [raGameId], for the signed-in account. */
    fun observeLocalUnlocks(raGameId: Int): Flow<List<RaUnlock>> =
        database.raUnlockDao().observeForGame(dataUsername() ?: "", raGameId)

    /** Resubmits unlocks from earlier sessions that never reached the server (as Casual). */
    suspend fun syncPendingUnlocks() =
        withContext(Dispatchers.IO) {
            unlockSyncMutex.withLock {
                val user = dataUsername() ?: return@withLock
                val outcome =
                    runCatching { ledger.resubmitPending(user) }
                        .onFailure { Timber.w(it, "RA pending unlock resubmission failed") }
                        .getOrNull()
                if (outcome?.unsupported == true) {
                    Timber.i("RA module cannot resubmit delayed unlocks; they stay pending")
                }
            }
        }

    /**
     * How many Hardcore unlocks were saved as Casual since the player was last told; marks them
     * told. Shown once as "Earned offline, saved as Casual".
     */
    suspend fun takeCasualSaveNotice(): Int =
        withContext(Dispatchers.IO) {
            unlockSyncMutex.withLock { ledger.takeCasualSaveNotice(dataUsername()) }
        }

    private fun startUnlockObservers() {
        scope.launch {
            engine.events.collect { event ->
                if (event !is RetroAchievementsEvent.AchievementTriggered) return@collect
                runCatching { recordTriggered(event.achievement) }
                    .onFailure { Timber.w(it, "Failed to record RA unlock %d", event.achievement.id) }
            }
        }
        scope.launch {
            engine.awardResults.collect { result ->
                runCatching { ledger.onAwardResult(result, engine.activeGame.value?.id ?: 0) }
                    .onFailure { Timber.w(it, "Failed to store RA award result") }
            }
        }
    }

    private suspend fun recordTriggered(achievement: RaAchievement) {
        val user = engine.getUserInfo()?.username ?: return
        if (settingsManager.raSettings().spectatorMode) return
        val game = engine.activeGame.value ?: return
        val category =
            engine
                .getAchievements()
                .asSequence()
                .flatMap { it.achievements.asSequence() }
                .firstOrNull { it.id == achievement.id }
                ?.category
        // Unofficial achievements are never sent to the server.
        if (category != null && category != RaUnlockMerge.CATEGORY_CORE) return
        ledger.recordTriggered(
            username = user,
            achievementId = achievement.id,
            hardcore = (achievement.unlocked and RaUnlockMerge.UNLOCKED_HARDCORE) != 0,
            raGameId = game.id,
            gameHash = game.hash,
        )
    }

    companion object {
        internal fun formatUserAgentHeader(
            appVersion: String,
            moduleVersion: String,
            rcheevosVersion: String,
            coreLabel: String? = null,
        ): String {
            val cleanAppVer = appVersion.substringBefore('-').ifBlank { "0" }
            val modVer = moduleVersion.ifBlank { "0" }
            val rchVer = rcheevosVersion.ifBlank { "12.5.0" }
            val platformClause = if (coreLabel.isNullOrBlank()) "(Android)" else "(Android; $coreLabel)"
            return "Omnidroid/$cleanAppVer $platformClause omnidroid_ra/$modVer rcheevos/$rchVer"
        }
    }
}
