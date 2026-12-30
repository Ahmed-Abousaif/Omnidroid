package com.omnidroid.app.mobile.feature.gamedetails

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omnidroid.app.mobile.feature.settings.SettingsManager
import com.omnidroid.app.shared.covers.CoverCacheStore
import com.omnidroid.app.shared.covers.CoverUtils
import com.omnidroid.app.shared.metadata.MetadataRepository
import com.omnidroid.common.coroutines.combine
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.db.entity.RaGameCache
import com.omnidroid.lib.library.db.entity.SwitchContentFile
import com.omnidroid.lib.ra.RaUnlockMerge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GameDetailsViewModel(
    private val appContext: Context,
    private val retrogradeDb: RetrogradeDatabase,
    private val settingsManager: SettingsManager,
    gameId: Int,
    initialGame: Game? = null,
    /** The signed-in RA account (lower-case), or null; picks whose achievements to show. */
    private val raUsername: () -> String? = { null },
) : ViewModel() {
    class Factory(
        private val appContext: Context,
        private val retrogradeDb: RetrogradeDatabase,
        private val settingsManager: SettingsManager,
        private val gameId: Int,
        private val initialGame: Game? = null,
        private val raUsername: () -> String? = { null },
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            GameDetailsViewModel(appContext, retrogradeDb, settingsManager, gameId, initialGame, raUsername) as T
    }

    data class UiState(
        val game: Game? = null,
        val metadata: GameRemoteMetadata = GameRemoteMetadata(),
        val playTimeMs: Long = 0L,
        val sessionCount: Int = 0,
        val playingTrailer: Boolean = false,
        val raCache: RaGameCache? = null,
        /** [raCache] with unlocks recorded on this device laid over it. */
        val raDisplay: RaUnlockMerge.Display? = null,
    )

    /** Updates and DLC found next to a Switch game; null for other systems. */
    data class SwitchAddonsState(
        /** False until the base game's title ID is known, from its file or its first launch. */
        val titleKnown: Boolean = false,
        val addons: List<SwitchContentFile> = emptyList(),
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val switchAddons: StateFlow<SwitchAddonsState?> =
        retrogradeDb
            .gameDao()
            .observeById(gameId)
            .filterNotNull()
            .map { it.fileUri.takeIf { _ -> it.systemId == SystemID.SWITCH.dbname } }
            .distinctUntilChanged()
            .flatMapLatest { fileUri ->
                if (fileUri == null) return@flatMapLatest flowOf(null)
                val dao = retrogradeDb.switchContentDao()
                dao
                    .observeByUri(fileUri)
                    .map { it?.baseTitleId }
                    .distinctUntilChanged()
                    .flatMapLatest { baseTitleId ->
                        if (baseTitleId == null) {
                            flowOf(SwitchAddonsState())
                        } else {
                            dao.observeAddons(baseTitleId).map { SwitchAddonsState(titleKnown = true, addons = it) }
                        }
                    }
            }.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                if (initialGame?.systemId == SystemID.SWITCH.dbname) SwitchAddonsState() else null,
            )

    fun setAddonEnabled(
        addon: SwitchContentFile,
        enabled: Boolean,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            retrogradeDb.switchContentDao().setEnabled(addon.fileUri, enabled)
        }
    }

    /** Updates and DLC CIAs for a 3DS game; its state is null for other systems. */
    val threeDsAddons =
        ThreeDsAddons(
            appContext,
            retrogradeDb,
            viewModelScope,
            retrogradeDb.gameDao().observeById(gameId).filterNotNull(),
            initialGame,
        )

    /** Child CHDs that can replace a disc of this game. */
    val childChds =
        ChildChds(
            retrogradeDb,
            viewModelScope,
            retrogradeDb.gameDao().observeById(gameId).filterNotNull(),
        )

    private val playTimeStore = PlayTimeStore(appContext)
    private val metadataFlow = MutableStateFlow(GameRemoteMetadata())
    private val playingTrailerFlow = MutableStateFlow(false)

    val state: StateFlow<UiState> =
        combine(
            retrogradeDb.gameDao().observeById(gameId).filterNotNull(),
            metadataFlow,
            playTimeStore.observe(gameId),
            retrogradeDb.gameSessionDao().observeStatsForGame(gameId),
            playingTrailerFlow,
            raDetailsFlow(gameId),
        ) { game, metadata, legacyPlayTimeMs, sessionStats, playingTrailer, ra ->
            val (raCache, raDisplay) = ra
            val totalPlayTimeMs = maxOf(sessionStats.totalDurationMs, legacyPlayTimeMs)
            val sessionCount = maxOf(sessionStats.sessionCount, if (totalPlayTimeMs > 0L) 1 else 0)
            UiState(
                game = game,
                metadata = metadata,
                playTimeMs = totalPlayTimeMs,
                sessionCount = sessionCount,
                playingTrailer = playingTrailer,
                raCache = raCache,
                raDisplay = raDisplay,
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            UiState(
                game = initialGame,
                playTimeMs = playTimeStore.get(gameId),
                sessionCount = if (playTimeStore.get(gameId) > 0L) 1 else 0,
            ),
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun raDetailsFlow(gameId: Int): Flow<Pair<RaGameCache?, RaUnlockMerge.Display?>> =
        retrogradeDb
            .gameDao()
            .observeById(gameId)
            .filterNotNull()
            .map { it.fileUri }
            .distinctUntilChanged()
            .flatMapLatest { fileUri ->
                val user = raUsername()
                retrogradeDb
                    .raGameCacheDao()
                    .observeForGame(gameId, fileUri, user)
                    .flatMapLatest { cache ->
                        if (cache == null) {
                            flowOf(null to null)
                        } else {
                            retrogradeDb.raUnlockDao().observeForGame(user, cache.raGameId).map { unlocks ->
                                cache to
                                    RaUnlockMerge.display(
                                        buckets = RaUnlockMerge.decodeAchievements(cache.achievementsJson),
                                        unlocks = unlocks,
                                        cachedNumUnlocked = cache.numUnlockedAchievements,
                                        cachedPointsUnlocked = cache.pointsUnlocked,
                                    )
                            }
                        }
                    }
            }

    init {
        viewModelScope.launch {
            retrogradeDb
                .gameDao()
                .observeById(gameId)
                .filterNotNull()
                .distinctUntilChangedBy { listOf(it.id, it.systemId, it.title, it.coverFrontUrl, it.isManualMatch) }
                .collectLatest { game ->
                    try {
                        val metadata = MetadataRepository.get(appContext).details(game)
                        metadataFlow.value = metadata?.let {
                            GameRemoteMetadata(
                                description = it.description,
                                genre = it.genres.joinToString(", ").ifBlank { null },
                                releaseDate = it.releaseDate,
                                publisher = it.publisher,
                                rating = it.rating?.let { rating -> "${rating.toInt()} / 100" },
                                backgroundImageUrl =
                                    it
                                        .artwork(
                                            "background",
                                            null,
                                        )?.url
                                        ?.takeIf(CoverUtils::isAllowedRemoteCoverUrl),
                            )
                        } ?: GameRemoteMetadata()
                    } catch (
                        cancelled: CancellationException,
                    ) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Existing local details remain useful offline.
                    }
                }
        }
        viewModelScope.launch {
            retrogradeDb.gameDao().observeById(gameId).collect { game ->
                val url = game?.coverFrontUrl ?: return@collect
                if (url.isBlank()) return@collect
                runCatching {
                    CoverUtils.ensureCover(
                        CoverUtils.coverCache(appContext),
                        game.id,
                        url,
                        CoverCacheStore.Tier.DETAIL,
                    )
                }
            }
        }
    }

    fun toggleTrailer() {
        if (state.value.metadata.trailerUrl
                .isNullOrBlank()
        ) {
            return
        }
        playingTrailerFlow.value = !playingTrailerFlow.value
    }

    fun stopTrailer() {
        playingTrailerFlow.value = false
    }
}
