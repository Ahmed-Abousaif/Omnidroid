package com.omnidroid.app.shared.metadata

import android.content.Context
import androidx.room.withTransaction
import com.omnidroid.app.shared.covers.CoverCacheStore
import com.omnidroid.app.shared.covers.CoverUtils
import com.omnidroid.app.shared.covers.CustomCoverManager
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.CatalogLookup
import com.omnidroid.lib.library.db.entity.CatalogReported
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.db.entity.GameArtwork
import com.omnidroid.lib.library.db.entity.GameIdentity
import com.omnidroid.lib.library.metadata.GameMetadataProvider
import com.omnidroid.lib.library.metadata.catalog.CatalogGame
import com.omnidroid.lib.library.metadata.catalog.CatalogImages
import com.omnidroid.lib.library.metadata.catalog.CatalogKeys
import com.omnidroid.lib.library.metadata.catalog.CatalogResolution
import com.omnidroid.lib.library.metadata.catalog.CompactItem
import com.omnidroid.lib.library.scan.MetadataKey
import com.omnidroid.lib.library.scan.MetadataKeyType
import com.omnidroid.metadata.libretrodb.CoverSearchResult
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MetadataRepository
    internal constructor(
        private val context: Context,
        private val database: RetrogradeDatabase,
        private val local: GameMetadataProvider,
        private val client: CatalogClient,
        private val settings: MetadataSettings,
        private val cacheProvider: () -> CoverCacheStore,
    ) {
        @Inject
        constructor(
            @ApplicationContext context: Context,
            database: RetrogradeDatabase,
            local: GameMetadataProvider,
            client: CatalogClient,
            settings: MetadataSettings,
        ) : this(context, database, local, client, settings, { CoverUtils.coverCache(context) })

        private val dao get() = database.catalogDao()
        private val locks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
        private val cache: CoverCacheStore get() = cacheProvider().also { it.attachAttempts(dao) }

        suspend fun syncCorrections() {
            if (!settings.configured) return
            try {
                repeat(5) {
                    val changes = client.changes(settings.catalogRevision)
                    for (change in changes.c) {
                        // Retain corrections even before a ROM is imported, so an older offline
                        // seed cannot later resurrect the superseded provider association.
                        dao.putLookup(
                            CatalogLookup(
                                change.k,
                                "matched",
                                client.json.encodeToString(change.toResolution()),
                                0,
                                System.currentTimeMillis(),
                            ),
                        )
                    }
                    settings.catalogRevision = changes.revision
                    if (!changes.more) return
                }
            } catch (
                cancelled: CancellationException,
            ) {
                throw cancelled
            } catch (_: Exception) {
                // Permanent local matches remain valid without the service.
            }
        }

        /**
         * Reports each matched catalog game once per install to the anonymous unique-install
         * counter. Only catalog IDs are sent; an ID is marked reported once the server accepts it.
         */
        suspend fun reportSeen() {
            if (!settings.configured) return
            repeat(20) {
                val ids = dao.pendingReports(500)
                if (ids.isEmpty()) return
                try {
                    client.seen(ids)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    return
                }
                dao.markReported(ids, System.currentTimeMillis())
            }
        }

        suspend fun identity(game: Game): GameIdentity {
            val existing = dao.identity(game.id)
            existing
                ?.takeIf {
                    it.system == game.systemId &&
                        (
                            !game.isManualMatch ||
                                CatalogKeys.normalize(it.title) == CatalogKeys.normalize(game.title)
                        )
                }?.let { return it }
            // Existing libraries are backfilled without opening ROMs or forcing a deep scan.
            val described =
                try {
                    if (game.isManualMatch) {
                        null
                    } else {
                        local.describe(
                            game.systemId,
                            game.title,
                            null,
                            game.fileSize ?: 0,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            val title = CatalogKeys.cleanTitle(described?.name ?: game.title)
            val value =
                GameIdentity(
                    gameId = game.id,
                    identityKey = CatalogKeys.fingerprint(game.systemId, title, null, null),
                    lookupKey = CatalogKeys.lookup(game.systemId, title),
                    system = game.systemId,
                    title = title,
                    alternateTitle =
                        if (game.isManualMatch) {
                            null
                        } else {
                            CatalogKeys.cleanTitle(game.fileName.substringBeforeLast('.')).takeIf {
                                CatalogKeys.normalize(it) !=
                                    CatalogKeys.normalize(title)
                            }
                        },
                    region = CatalogKeys.region(described?.rawTitle ?: game.fileName),
                    keyType = null,
                    keyValue = null,
                    matchMethod = if (game.isManualMatch) "manual" else described?.matchMethod ?: "filename",
                    updatedAt = System.currentTimeMillis(),
                    fileSize = game.fileSize,
                    fileLastModified = game.fileLastModified,
                )
            if (existing == null) dao.backfillIdentity(value) else dao.putIdentity(value)
            return dao.identity(game.id) ?: value
        }

        /**
         * Titles used to be compared so loosely that "Mega Man 2" could be saved as "Mega Man". Goes
         * over the saved title matches once per console and corrects the ones that were wrong.
         */
        suspend fun recheckTitles() {
            // Without a console's title data every game would look unmatched, so it waits for that.
            val due = local.sliceStamps().keys - settings.recheckedSystems
            for (system in due) {
                for (identity in dao.matchedByTitle(system)) recheckTitle(identity)
                settings.recheckedSystems += system
            }
        }

        private suspend fun recheckTitle(saved: GameIdentity) {
            val fileTitle = saved.alternateTitle ?: return
            val game = database.gameDao().selectById(saved.gameId) ?: return
            // The file name also has the region, which picks between copies of the same game.
            val fileName = game.fileName.substringAfterLast('/').substringBeforeLast('.')
            val source = fileName.takeIf { CatalogKeys.normalize(it) == CatalogKeys.normalize(fileTitle) } ?: fileTitle
            val key =
                saved.keyValue?.let { value ->
                    MetadataKeyType.entries.find { it.name == saved.keyType }?.let { MetadataKey(it, value) }
                }
            val described = local.describe(saved.system, source, key, game.fileSize ?: 0)
            val name = described.name?.takeIf { described.matchMethod != "filename" } ?: fileTitle
            val title = CatalogKeys.cleanTitle(name)
            if (CatalogKeys.normalize(title) == CatalogKeys.normalize(saved.title)) return
            val corrected =
                saved.copy(
                    identityKey = CatalogKeys.fingerprint(saved.system, title, saved.keyType, saved.keyValue),
                    lookupKey = CatalogKeys.lookup(saved.system, title),
                    title = title,
                    alternateTitle = fileTitle.takeIf { CatalogKeys.normalize(it) != CatalogKeys.normalize(title) },
                    region = CatalogKeys.region(described.rawTitle ?: fileName),
                    matchMethod = described.matchMethod,
                    updatedAt = System.currentTimeMillis(),
                )
            // A title that no longer comes from the wrong match is left as it is.
            val shown = game.title.takeIf { CatalogKeys.normalize(it) == CatalogKeys.normalize(saved.title) }
            dao.correctTitle(saved, corrected, shown.orEmpty(), name)
        }

        private fun decode(lookup: CatalogLookup?): CatalogResolution? =
            lookup?.let {
                runCatching { client.json.decodeFromString<CatalogResolution>(it.payload) }.getOrNull()
            }

        private suspend fun lookup(identity: GameIdentity): CatalogLookup? {
            dao.lookup(identity.lookupKey)?.let { return it }
            val payload = local.catalogSeed(identity.system, identity.lookupKey) ?: return null
            val seed =
                runCatching { client.json.decodeFromString<CatalogResolution>(payload) }.getOrNull() ?: return null
            val match = seed.match ?: return null
            if (seed.state != "matched") return null
            val value =
                CatalogLookup(
                    identity.lookupKey,
                    "matched",
                    client.json.encodeToString(seed.copy(key = identity.lookupKey)),
                    0,
                    match.fetchedAt,
                )
            dao.putLookup(value)
            return value
        }

        /** Saved, bundled and corrected matches apply locally; only unknown games reach the service. */
        suspend fun enrich(games: List<Game>): Boolean {
            var retry = false
            val pending = ArrayList<Pair<Game, GameIdentity>>()
            for (snapshot in games) {
                val game = database.gameDao().selectById(snapshot.id) ?: continue
                if (!game.isAvailable ||
                    game.isManualMatch ||
                    (game.customCoverPath != null && game.customCoverOrigin != "embedded")
                ) {
                    continue
                }
                val identity = identity(game)
                val cached = lookup(identity)
                val result = decode(cached)
                if (result?.state == "matched") {
                    if (result.match?.let { apply(game, identity, it) } == true) retry = true
                } else if (cached == null || cached.retryAt <= System.currentTimeMillis()) {
                    pending += game to identity
                } else if (cached.state == "retry") {
                    retry = true
                }
            }
            for (chunk in pending.chunked(BATCH_SIZE)) {
                if (!settings.configured) break
                // One device batch lock also coalesces background/visible/detail lookups.
                locks.getOrPut("batch") { Mutex() }.withLock {
                    val now = System.currentTimeMillis()
                    val firstKeys = HashSet<String>()
                    val due =
                        chunk.mapNotNull { (game, id) ->
                            val row = dao.lookup(id.lookupKey)
                            if (row == null || (row.state != "matched" && row.retryAt <= now)) {
                                // A name counts once per install: only the first submission is flagged.
                                Triple(game, id, row == null && firstKeys.add(id.lookupKey))
                            } else {
                                null
                            }
                        }
                    if (due.isEmpty()) return@withLock
                    // Preserve each ROM name even when several entries share a lookup key.
                    val requests = due.map { (game, identity, first) -> LookupRequest(identity.lookupKey, identity.title, item(game, identity, first)) }
                    val results = fetch(requests)
                    if (results.any { it.state == "retry" }) retry = true
                    for ((game, identity) in due) {
                        val match = results.find { it.key == identity.lookupKey }?.match ?: continue
                        if (apply(game, identity, match)) retry = true
                    }
                }
            }
            return retry
        }

        private class LookupRequest(
            val key: String,
            val title: String,
            val item: CompactItem,
        )

        /** Compact v2 item: no lookup key, no duplicate titles, filename without any folder path. */
        private fun item(
            game: Game?,
            identity: GameIdentity,
            first: Boolean,
            title: String = identity.title,
        ) = CompactItem(
            s = identity.system,
            t = title.take(MAX_TITLE),
            f =
                game
                    ?.fileName
                    ?.substringAfterLast('/')
                    ?.substringAfterLast('\\')
                    ?.take(512)
                    ?.takeIf { it.isNotBlank() },
            r = CatalogImages.regionCode(identity.region),
            n = if (first) 1 else null,
        )

        private suspend fun fetch(requests: List<LookupRequest>): List<CatalogResolution> {
            val now = System.currentTimeMillis()
            val results =
                try {
                    val response = client.resolve(requests.map { it.item }).r
                    requests.mapIndexed { index, request ->
                        response.getOrNull(index)?.toResolution(request.key, request.title, now)
                            ?: CatalogResolution(request.key, "retry", retryAt = now + 60_000)
                    }
                } catch (
                    cancelled: CancellationException,
                ) {
                    throw cancelled
                } catch (error: Exception) {
                    val retryAt = (error as? CatalogUnavailable)?.retryAt ?: now + 60_000
                    Timber.d("Metadata lookup deferred")
                    requests.map { CatalogResolution(it.key, "retry", retryAt = retryAt) }
                }
            for (result in results.distinctBy { it.key }) store(result)
            return results
        }

        private suspend fun store(result: CatalogResolution) {
            val previous = decode(dao.lookup(result.key))
            // A transient failure cannot erase a permanent provider association.
            val retained =
                if (result.state != "matched" &&
                    previous?.state == "matched"
                ) {
                    previous.copy(retryAt = result.retryAt)
                } else {
                    result
                }
            val retryAt =
                retained.retryAt
                    ?: if (retained.state == "matched") 0 else System.currentTimeMillis() + 14 * 86_400_000L
            val assetRetry =
                if (retained.state == "matched" &&
                    retained.match?.assets?.none { it.kind == "cover" } == true
                ) {
                    System.currentTimeMillis() +
                        14 * 86_400_000L
                } else {
                    0
                }
            dao.putLookup(
                CatalogLookup(
                    result.key,
                    retained.state,
                    client.json.encodeToString(retained),
                    retryAt,
                    System.currentTimeMillis(),
                    assetRetry,
                ),
            )
        }

        /** Replaces a stored match with a fuller record (details or refreshed artwork). */
        private suspend fun saveMatch(
            key: String,
            match: CatalogGame,
            retryAt: Long = 0,
        ) {
            val current = dao.lookup(key)
            dao.putLookup(
                CatalogLookup(
                    key,
                    "matched",
                    client.json.encodeToString(CatalogResolution(key, "matched", match)),
                    retryAt,
                    System.currentTimeMillis(),
                    current?.assetRetryAt ?: 0,
                ),
            )
        }

        /** Returns whether the cover could not be downloaded for now, and is worth another try. */
        private suspend fun apply(
            game: Game,
            identity: GameIdentity,
            match: CatalogGame,
        ): Boolean {
            // Counted once per install, whatever supplied the match.
            match.catalogId?.let { dao.queueReport(CatalogReported(it)) }
            val artwork = match.artwork("cover", identity.region)
            if (artwork == null) return refreshArtwork(game, identity, match)
            if (!CoverUtils.isAllowedRemoteCoverUrl(artwork.url)) return false
            if (cache.ensureGrid(game.id, artwork.url) == null) {
                // A cover that doesn't exist would fail again, so look for another one instead.
                val isMissing = cache.failure(artwork.url)?.state == "missing"
                return !isMissing || refreshArtwork(game, identity, match)
            }
            dao.applyArtwork(
                GameArtwork(game.id, identity.identityKey, artwork.provider ?: match.provider, artwork.url),
            )
            match.developer?.takeIf { it.isNotBlank() }?.let { dao.fillDeveloper(game.id, identity.identityKey, it) }
            return false
        }

        private suspend fun refreshArtwork(
            game: Game,
            identity: GameIdentity,
            match: CatalogGame,
        ): Boolean {
            val row = dao.lookup(identity.lookupKey) ?: return false
            val now = System.currentTimeMillis()
            if (match.fetchedAt >= now - 86_400_000 || row.retryAt > now || row.assetRetryAt > now) return false
            return locks.getOrPut("asset:${identity.lookupKey}") { Mutex() }.withLock {
                val current = dao.lookup(identity.lookupKey) ?: return@withLock false
                if (current.assetRetryAt > System.currentTimeMillis()) return@withLock false
                // A failed/unchanged asset refresh does not start a loop across duplicate ROMs.
                dao.putLookup(current.copy(assetRetryAt = now + 7 * 86_400_000L))
                // Refresh by catalog ID: no names are sent again.
                val catalogId = match.catalogId ?: return@withLock false
                val refreshed =
                    try {
                        client.details(catalogId, refresh = true)?.match
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    } ?: return@withLock false
                saveMatch(identity.lookupKey, refreshed)
                val replacement = refreshed.artwork("cover", identity.region)
                val previous = match.artwork("cover", identity.region)
                val updated = dao.lookup(identity.lookupKey)
                if (updated != null) dao.putLookup(updated.copy(assetRetryAt = now + 7 * 86_400_000L))
                replacement != null && replacement.url != previous?.url && apply(game, identity, refreshed)
            }
        }

        suspend fun details(game: Game): CatalogGame? {
            val id = identity(game)
            return locks.getOrPut("batch") { Mutex() }.withLock {
                val cached = lookup(id)
                var stored = decode(cached)?.match
                val now = System.currentTimeMillis()
                if (stored?.detailsComplete == true || (cached != null && cached.retryAt > now)) {
                    return@withLock stored
                }
                if (stored == null) {
                    if (!settings.configured) return@withLock null
                    fetch(listOf(LookupRequest(id.lookupKey, id.title, item(game, id, cached == null))))
                    stored = decode(dao.lookup(id.lookupKey))?.match ?: return@withLock null
                }
                // Details are requested by catalog ID alone and are HTTP-cacheable.
                val catalogId = stored.catalogId ?: return@withLock stored
                val response =
                    try {
                        client.details(catalogId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    } ?: return@withLock stored
                val full = response.match
                saveMatch(
                    id.lookupKey,
                    full,
                    if (full.detailsComplete) 0 else now + (response.w ?: 60) * 1000,
                )
                full.developer?.takeIf { it.isNotBlank() }?.let { developer ->
                    if (game.isManualMatch) {
                        database.gameDao().fillDeveloper(game.id, developer)
                    } else {
                        dao.fillDeveloper(game.id, id.identityKey, developer)
                    }
                }
                full
            }
        }

        /**
         * Applies a user-selected match locally. When [catalogMatch] comes from online discovery,
         * its catalog lookup, artwork provenance, developer, and full details are persisted just
         * like an automatic server match for both cover-only and full-match selections.
         */
        suspend fun applyManualMatch(
            game: Game,
            newTitle: String?,
            newCoverUrl: String,
            catalogMatch: CatalogGame? = null,
        ) {
            CustomCoverManager(context).deleteCustomCover(game.id, game.customCoverPath)
            val current = database.gameDao().selectById(game.id) ?: game
            // Tell the catalog which game the user picked, described by the original scan.
            val confirmedMatch = catalogMatch?.let { selectOnServer(current, it) ?: it }
            // The server can take a while, so start from the row as it is now, not as it was before.
            val updatedGame =
                database.withTransaction {
                    val latest = database.gameDao().selectById(game.id) ?: return@withTransaction null
                    latest
                        .copy(
                            title = newTitle ?: latest.title,
                            coverFrontUrl = newCoverUrl,
                            developer = confirmedMatch?.developer?.takeIf { it.isNotBlank() } ?: latest.developer,
                            customCoverPath = null,
                            customName = if (newTitle != null) null else latest.customName,
                            isManualMatch = true,
                        ).also { database.gameDao().update(it) }
                } ?: return
            val identity = identity(updatedGame)
            if (confirmedMatch == null) {
                dao.deleteArtwork(updatedGame.id)
                return
            }
            saveManualCatalogMatch(updatedGame, identity, newCoverUrl, confirmedMatch)
            runCatching {
                cache.ensureGrid(updatedGame.id, newCoverUrl)
            }
            if (!confirmedMatch.detailsComplete && settings.configured) {
                locks.getOrPut("batch") { Mutex() }.withLock {
                    val hydrated = hydrateManualMatch(updatedGame, identity, confirmedMatch)
                    if (hydrated != null) {
                        saveManualCatalogMatch(updatedGame, identity, newCoverUrl, hydrated)
                        val hydratedDeveloper = hydrated.developer?.takeIf { it.isNotBlank() }
                        if (hydratedDeveloper != null) {
                            database.gameDao().setDeveloper(updatedGame.id, hydratedDeveloper)
                        }
                    }
                }
            }
        }

        /**
         * Sends the user's choice with the game's original title and filename, as a library scan
         * would, never the searched text. Returns the chosen game with its catalog ID, or null
         * when offline (the choice still applies on this device).
         */
        private suspend fun selectOnServer(
            current: Game,
            choice: CatalogGame,
        ): CatalogGame? {
            if (!settings.configured || choice.providerGameId.isBlank()) return null
            return try {
                val scanTitle =
                    if (current.isManualMatch) {
                        CatalogKeys.cleanTitle(
                            current.fileName.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.'),
                        )
                    } else {
                        identity(current).title
                    }
                val original = identity(current)
                val previous = decode(dao.lookup(original.lookupKey))?.match?.providerGameId
                client
                    .select(
                        item(current, original, first = previous != choice.providerGameId, title = scanTitle.ifBlank { original.title }),
                        choice.providerGameId,
                        choice.provider,
                    ).match
                    .takeIf { it.providerGameId == choice.providerGameId }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }

        private suspend fun saveManualCatalogMatch(
            game: Game,
            identity: GameIdentity,
            coverUrl: String,
            match: CatalogGame,
        ) {
            val now = System.currentTimeMillis()
            val resolution =
                CatalogResolution(
                    key = identity.lookupKey,
                    state = "matched",
                    match = match,
                )
            dao.putLookup(
                CatalogLookup(
                    lookupKey = identity.lookupKey,
                    state = "matched",
                    payload = client.json.encodeToString(resolution),
                    retryAt = 0L,
                    fetchedAt = now,
                    assetRetryAt =
                        if (match.assets.none { it.kind == "cover" }) {
                            now + 14 * 86_400_000L
                        } else {
                            0L
                        },
                ),
            )
            match.catalogId?.let { dao.queueReport(CatalogReported(it)) }
            val artworkProvider =
                match.artwork("cover", identity.region)?.provider ?: match.provider
            dao.putManualArtwork(
                GameArtwork(
                    gameId = game.id,
                    identityKey = identity.identityKey,
                    source = artworkProvider,
                    sourceUrl = coverUrl,
                ),
            )
        }

        private suspend fun hydrateManualMatch(
            game: Game,
            identity: GameIdentity,
            catalogMatch: CatalogGame,
        ): CatalogGame? =
            try {
                val match =
                    catalogMatch.catalogId?.let { client.details(it)?.match }
                        ?: run {
                            val title = CatalogKeys.cleanTitle(catalogMatch.title)
                            val resolved =
                                client
                                    .resolve(listOf(item(null, identity, false, title)))
                                    .r
                                    .firstOrNull()
                                    ?.toResolution(CatalogKeys.lookup(identity.system, title), catalogMatch.title)
                                    ?.match
                            resolved?.catalogId?.let { client.details(it)?.match } ?: resolved
                        }
                match?.takeIf {
                    catalogMatch.providerGameId.isBlank() ||
                        it.providerGameId.isBlank() ||
                        it.providerGameId == catalogMatch.providerGameId
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }

        /** Invoked explicitly, never on every keystroke. A selected candidate remains user-local. */
        suspend fun search(
            game: Game,
            query: String,
        ): List<CoverSearchResult> {
            val id = identity(game)
            // Search results are kept for one day under their own key, apart from library lookups,
            // so the same search the next day asks the catalog again.
            val key = SEARCH_PREFIX + CatalogKeys.lookup(game.systemId, query)
            val now = System.currentTimeMillis()
            val existing = dao.lookup(key)?.takeIf { now - it.fetchedAt < SEARCH_CACHE_MS }
            val resolution =
                if (existing != null) {
                    decode(existing)
                } else {
                    val response =
                        client.search(
                            CompactItem(
                                s = game.systemId,
                                t = CatalogKeys.cleanTitle(query).take(MAX_TITLE),
                                r = CatalogImages.regionCode(id.region),
                            ),
                        )
                    val result =
                        CatalogResolution(
                            key,
                            response.st,
                            response.match,
                            response.candidates,
                            response.w?.let { now + it * 1000 },
                        )
                    // A retry answer is not kept, so the user can search again right away.
                    if (result.state != "retry") {
                        dao.putLookup(CatalogLookup(key, result.state, client.json.encodeToString(result), now + SEARCH_CACHE_MS, now))
                    }
                    result
                }
            return (listOfNotNull(resolution?.match) + resolution?.candidates.orEmpty())
                .mapNotNull { record ->
                    record.artwork("cover", id.region)?.let {
                        CoverSearchResult(
                            record.title,
                            it.url,
                            if (resolution?.state ==
                                "matched"
                            ) {
                                100
                            } else {
                                0
                            },
                            catalogMatch = record,
                        )
                    }
                }.filter { CoverUtils.isAllowedRemoteCoverUrl(it.coverUrl) }
                .distinctBy { it.coverUrl }
        }

        companion object {
            /** Items per v2 resolve request (the server accepts up to 50). */
            const val BATCH_SIZE = 50
            private const val MAX_TITLE = 200
            private const val SEARCH_PREFIX = "search:"
            private const val SEARCH_CACHE_MS = 86_400_000L

            fun get(context: Context): MetadataRepository =
                EntryPointAccessors
                    .fromApplication(
                        context.applicationContext,
                        MetadataEntryPoint::class.java,
                    ).metadataRepository()
        }
    }

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MetadataEntryPoint {
    fun metadataRepository(): MetadataRepository
}
