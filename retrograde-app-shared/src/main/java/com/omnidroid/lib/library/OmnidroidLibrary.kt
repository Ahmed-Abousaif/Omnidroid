package com.omnidroid.lib.library

import com.omnidroid.lib.library.scan.DiscSets
import android.content.SharedPreferences
import android.net.Uri
import com.omnidroid.common.kotlin.ArchiveFormat
import com.omnidroid.lib.bios.BiosManager
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.ChdFile
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.db.entity.SwitchContentFile
import com.omnidroid.lib.library.db.entity.UnrecognizedFile
import com.omnidroid.lib.library.metadata.GameMetadataProvider
import com.omnidroid.lib.library.metadata.LibretroTitles
import com.omnidroid.lib.library.scan.ArchiveOpener
import com.omnidroid.lib.library.scan.ChdFamily
import com.omnidroid.lib.library.scan.ChdHeader
import com.omnidroid.lib.library.scan.ChdOpener
import com.omnidroid.lib.library.scan.Detection
import com.omnidroid.lib.library.scan.DetectionRules
import com.omnidroid.lib.library.scan.FolderHints
import com.omnidroid.lib.library.scan.LibraryDiff
import com.omnidroid.lib.library.scan.LibraryDiffEntry
import com.omnidroid.lib.library.scan.MetadataKey
import com.omnidroid.lib.library.scan.MetadataKeyType
import com.omnidroid.lib.library.scan.PartialContentHasher
import com.omnidroid.lib.library.scan.ScanInput
import com.omnidroid.lib.library.scan.SkippedSubtreeTracker
import com.omnidroid.lib.library.scan.SwitchContent
import com.omnidroid.lib.saves.CustomSaveStorage
import com.omnidroid.lib.saves.SaveFileRenamer
import com.omnidroid.lib.storage.BaseStorageFile
import com.omnidroid.lib.storage.DirectoriesManager
import com.omnidroid.lib.storage.GroupedStorageFiles
import com.omnidroid.lib.storage.RomFiles
import com.omnidroid.lib.storage.StorageFile
import com.omnidroid.lib.storage.StorageListOptions
import com.omnidroid.lib.storage.StorageProvider
import com.omnidroid.lib.storage.StorageProviderRegistry
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.File
import java.io.IOException

private const val CHD_EXTENSION = "chd"

class OmnidroidLibrary(
    private val retrogradedb: RetrogradeDatabase,
    private val storageProviderRegistry: Lazy<StorageProviderRegistry>,
    private val gameMetadataProvider: Lazy<GameMetadataProvider>,
    private val biosManager: BiosManager,
    private val sliceStamps: SliceStampStore,
    private val directoriesManager: DirectoriesManager,
) {
    private val indexLock = Mutex()

    suspend fun indexLibrary(forceDeep: Boolean = false): LibraryIndexResult =
        indexLock.withLock { indexLibraryLocked(forceDeep) }

    /** Runs [block] while no scan can start. Returns null, without running it, when one is already under way. */
    suspend fun <T : Any> betweenScans(block: suspend () -> T): T? {
        if (!indexLock.tryLock()) return null
        return try {
            block()
        } finally {
            indexLock.unlock()
        }
    }

    private suspend fun indexLibraryLocked(forceDeep: Boolean): LibraryIndexResult {
        val startedAtMs = System.currentTimeMillis()
        val metadata = gameMetadataProvider.get()
        val currentStamps = metadata.sliceStamps()
        val savedStamps = sliceStamps.get()
        var aggregate = LibraryIndexResult.EMPTY
        var completed = true
        try {
            val providers = storageProviderRegistry.get().enabledProviders.toList()
            for (provider in providers) {
                try {
                    val result =
                        indexProvider(
                            provider,
                            startedAtMs,
                            metadata,
                            currentStamps,
                            savedStamps,
                            forceDeep,
                        )
                    aggregate = aggregate.merge(result)
                    if (!result.folderReadable) {
                        completed = false
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Throwable) {
                    completed = false
                    Timber.e(error, "Library indexing stopped for a storage provider")
                    markProviderGamesUnavailable(provider)
                    aggregate = aggregate.copy(folderReadable = false)
                }
            }
            if (completed) {
                // A skipped or unreadable source cannot tell us whether its BIOS still exists.
                if (providers.isNotEmpty() && aggregate.biosScanComplete) {
                    kotlin.runCatching { biosManager.deleteBiosBefore(startedAtMs) }
                }
                // Quick scans skip unchanged folders, so they can't tell that a file there is gone either.
                if (aggregate.biosScanComplete) {
                    kotlin.runCatching { retrogradedb.unrecognizedFileDao().deleteOlderThan(startedAtMs) }
                }
                sliceStamps.set(currentStamps)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Timber.e(error, "Library indexing stopped due to exception")
        }
        Timber.i(
            "Library indexing completed in: ${System.currentTimeMillis() - startedAtMs} ms " +
                "(+${aggregate.added} ~${aggregate.modified} -${aggregate.removed} r${aggregate.renamed})",
        )
        return aggregate
    }

    /** Permanently delete games marked unavailable (user-initiated clear missing). */
    fun clearMissingGames(): Int {
        val missing = retrogradedb.gameDao().selectUnavailable()
        missing.forEach { game ->
            game.customCoverPath?.let { path ->
                runCatching { File(path.substringBefore('?')).delete() }
            }
        }
        retrogradedb.gameDao().delete(missing)
        return missing.size
    }

    /**
     * Adds a file the scanner could not place to the console the user chose. Later scans keep it there.
     * Returns false when the file can't be a game for [system], such as an archive without one.
     */
    suspend fun assignSystem(
        file: UnrecognizedFile,
        system: SystemID,
    ): Boolean =
        indexLock.withLock {
            val uri = Uri.parse(file.fileUri)
            val provider = storageProviderRegistry.get().getProvider(uri)
            val primary = provider.describe(BaseStorageFile(name = file.fileName, size = 0L, uri = uri))
            val group = GroupedStorageFiles(primary, emptyList())
            val detection =
                DetectionRules.identify(
                    scanInput(provider, group).copy(path = FolderHints.pathIn(system, primary.name)),
                )
            val ready = (detection as? Detection.Ready)?.takeIf { it.system == system }
            val opensAsIs = primary.extension in GameSystem.findById(system.dbname).supportedExtensions
            if (ready == null && !opensAsIs) return@withLock false
            saveGame(
                group,
                existing = null,
                insertedId = null,
                system = system,
                key = ready?.key ?: (detection as? Detection.HashedBin)?.let { MetadataKey(MetadataKeyType.CRC, it.crc) },
                startedAtMs = System.currentTimeMillis(),
                metadata = gameMetadataProvider.get(),
                archiveEntry = ready?.archiveEntry ?: (detection as? Detection.HashedBin)?.archiveEntry,
                nativeTitle = ready?.title,
                nativeCover = ready?.cover,
            )
            true
        }

    private suspend fun indexProvider(
        provider: StorageProvider,
        startedAtMs: Long,
        metadata: GameMetadataProvider,
        currentStamps: Map<String, String>,
        savedStamps: Map<String, String>,
        forceDeep: Boolean,
    ): LibraryIndexResult {
        if (!provider.isLibraryRootReadable()) {
            Timber.w("Library root not readable for provider ${provider.id}; marking games unavailable")
            markProviderGamesUnavailable(provider)
            return LibraryIndexResult(folderReadable = false)
        }

        val allFiles = mutableListOf<BaseStorageFile>()
        provider.listBaseStorageFiles(StorageListOptions(forceDeep = forceDeep)).collect { files ->
            allFiles += files
        }
        val skippedIds = provider.lastSkippedDocumentIds()
        val skipTracker =
            SkippedSubtreeTracker().also { tracker ->
                skippedIds.forEach { tracker.add(it) }
            }
        if (skippedIds.isNotEmpty()) {
            Timber.i("SAF skip-cache left ${skippedIds.size} directories unscanned")
        }

        val listingComplete = !provider.lastListingHadErrors()
        val gameFiles =
            separateChildChds(
                provider,
                separateSwitchContent(provider, allFiles, skipTracker, startedAtMs, listingComplete),
                skipTracker,
                startedAtMs,
                listingComplete,
            )
        val grouped = mergeDiscSets(provider, StorageFilesMerger.mergeDataFiles(provider, gameFiles))
        var existing = gamesForProvider(provider)
        // Prefetch hashes for games that share size+mtime with another game (rename disambiguation).
        ensurePartialHashesForAmbiguous(provider, existing)
        existing = gamesForProvider(provider)
        val knownSystemsBefore = existing.map { it.systemId }.toSet()

        // Games under mtime-skipped subtrees stay present without a re-list.
        val existingForDiff =
            if (skippedIds.isEmpty()) {
                existing
            } else {
                existing.filterNot { skipTracker.isUnderSkipped(it.fileUri) }
            }

        val entries =
            LibraryDiff.compute(grouped, existingForDiff) { file ->
                hashFile(provider, file)
            }

        var added = 0
        var modified = 0
        var removed = 0
        var renamed = 0
        var unchanged = 0
        val newSystems = mutableSetOf<String>()

        var biosScanComplete = skippedIds.isEmpty() && !provider.lastListingHadErrors()
        for (entry in entries) {
            try {
                when (entry) {
                    is LibraryDiffEntry.Unchanged -> {
                        unchanged++
                        handleUnchanged(entry, startedAtMs, metadata, currentStamps, savedStamps, provider)
                        // An arcade BIOS archive can already be in the library as a game.
                        importBiosByName(provider, entry.group.primaryFile, startedAtMs)
                    }
                    is LibraryDiffEntry.Modified -> {
                        modified++
                        indexGroup(
                            provider,
                            entry.group,
                            startedAtMs,
                            metadata,
                            currentStamps,
                            savedStamps,
                            entry.game,
                        )
                    }
                    is LibraryDiffEntry.Added -> {
                        added++
                        val beforeSystems = knownSystemsBefore + newSystems
                        indexGroup(
                            provider,
                            entry.group,
                            startedAtMs,
                            metadata,
                            currentStamps,
                            savedStamps,
                            existing = null,
                        )
                        val created =
                            retrogradedb.gameDao().selectByFileUri(
                                entry.group.primaryFile.uri
                                    .toString(),
                            )
                        if (created != null && created.systemId !in beforeSystems) {
                            newSystems += created.systemId
                        }
                    }
                    is LibraryDiffEntry.Removed -> {
                        removed++
                        if (entry.game.isAvailable) {
                            retrogradedb.gameDao().updateFromScan(
                                entry.game.copy(isAvailable = false, lastIndexedAt = startedAtMs),
                            )
                        }
                    }
                    is LibraryDiffEntry.Renamed -> {
                        renamed++
                        applyRename(provider, entry.game, entry.group, startedAtMs)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                biosScanComplete = false
                Timber.e(error, "Failed to apply library diff for ${entryLabel(entry)}")
            }
        }

        return LibraryIndexResult(
            added = added,
            modified = modified,
            removed = removed,
            renamed = renamed,
            unchanged = unchanged,
            folderReadable = true,
            newSystemIds = newSystems,
            biosScanComplete = biosScanComplete,
        )
    }

    private suspend fun handleUnchanged(
        entry: LibraryDiffEntry.Unchanged,
        startedAtMs: Long,
        metadata: GameMetadataProvider,
        currentStamps: Map<String, String>,
        savedStamps: Map<String, String>,
        provider: StorageProvider,
    ) {
        val game = entry.game
        if (game.isManualMatch) {
            val restored = !game.isAvailable
            touch(
                game,
                entry.group.primaryFile,
                startedAtMs,
                backfill = game.fileSize == null,
                forceAvailable = restored || game.isAvailable,
            )
            updateDataFiles(entry.group, game.id, startedAtMs)
            retrogradedb.unrecognizedFileDao().deleteByUri(
                entry.group.primaryFile.uri
                    .toString(),
            )
            return
        }
        val stampChanged =
            currentStamps[game.systemId] != null &&
                currentStamps[game.systemId] != savedStamps[game.systemId]
        val needsTitle =
            currentStamps[game.systemId] != null &&
                (
                    game.coverFrontUrl.isNullOrBlank() ||
                        '_' in game.title ||
                        game.title == game.fileName.substringBeforeLast('.') ||
                        LibretroTitles.isArticleSorted(game.title)
                )
        if (stampChanged || needsTitle) {
            indexGroup(provider, entry.group, startedAtMs, metadata, currentStamps, savedStamps, game)
            return
        }
        val restored = !game.isAvailable
        touch(
            game,
            entry.group.primaryFile,
            startedAtMs,
            backfill = game.fileSize == null,
            forceAvailable = restored || game.isAvailable,
        )
        updateDataFiles(entry.group, game.id, startedAtMs)
        retrogradedb.unrecognizedFileDao().deleteByUri(
            entry.group.primaryFile.uri
                .toString(),
        )
    }

    private fun applyRename(
        provider: StorageProvider,
        game: Game,
        group: GroupedStorageFiles,
        startedAtMs: Long,
    ) {
        val primary = group.primaryFile
        val newFileName = primary.name
        if (game.fileName != newFileName) {
            val renamedOk =
                SaveFileRenamer.renameArtifacts(
                    directoriesManager.getSavesDirectory(),
                    directoriesManager.getStatesDirectory(),
                    directoriesManager.getStatesPreviewDirectory(),
                    game.fileName,
                    newFileName,
                    CustomSaveStorage(directoriesManager.context, directoriesManager, retrogradedb.gameDao()),
                    game.systemId,
                )
            if (!renamedOk) {
                Timber.w("Save rename collision for ${game.fileName}; keeping URIs but marking conflict")
            }
        }
        val hash = game.partialHash ?: hashFile(provider, primary)
        val updated =
            game.copy(
                fileUri = primary.uri.toString(),
                fileName = newFileName,
                fileSize = primary.size,
                fileLastModified = primary.lastModified,
                lastIndexedAt = startedAtMs,
                isAvailable = true,
                partialHash = hash,
            )
        retrogradedb.gameDao().updateFromScan(updated)
        updateDataFiles(group, game.id, startedAtMs)
        retrogradedb.unrecognizedFileDao().deleteByUri(primary.uri.toString())
    }

    /**
     * Records every Switch NSP/XCI with its content type and returns [files] without the updates
     * and DLC, so they attach to their base game instead of showing as games of their own.
     */
    private fun separateSwitchContent(
        provider: StorageProvider,
        files: List<BaseStorageFile>,
        skipTracker: SkippedSubtreeTracker,
        startedAtMs: Long,
        listingComplete: Boolean,
    ): List<BaseStorageFile> {
        val dao = retrogradedb.switchContentDao()
        val schemes = provider.uriSchemes.toSet()
        val known =
            dao
                .selectAll()
                .filter { Uri.parse(it.fileUri).scheme in schemes }
                .associateBy { it.fileUri }
        val providerGames = gamesForProvider(provider)
        // Folders skipped by the SAF cache are not listed; their Switch games still need sorting.
        val unlisted =
            providerGames
                .filter { game ->
                    game.systemId == SystemID.SWITCH.dbname &&
                        SwitchContent.isCandidate(game.fileName) &&
                        skipTracker.isUnderSkipped(game.fileUri)
                }.map { game ->
                    BaseStorageFile(
                        name = game.fileName,
                        size = game.fileSize ?: 0L,
                        uri = Uri.parse(game.fileUri),
                        lastModified = game.fileLastModified ?: 0L,
                    )
                }
        val candidates =
            (files.filter { SwitchContent.isCandidate(it.name) } + unlisted).distinctBy { it.uri.toString() }
        if (candidates.isEmpty() && known.isEmpty()) return files

        val unchanged = mutableListOf<String>()
        val changed = mutableListOf<SwitchContentFile>()
        val addonUris = mutableSetOf<String>()
        for (file in candidates) {
            val uri = file.uri.toString()
            val cached = known[uri]
            val row =
                if (cached != null && cached.fileSize == file.size && cached.fileLastModified == file.lastModified) {
                    unchanged += uri
                    cached
                } else {
                    val info = SwitchContent.classify(file.name) { provider.openRandomAccess(file.uri) }
                    // Keep a title ID learned at launch when the file itself does not name one.
                    val previous = cached?.takeIf { it.contentType == info.kind.code }
                    SwitchContentFile(
                        fileUri = uri,
                        fileName = file.name,
                        contentType = info.kind.code,
                        titleId = info.titleId ?: previous?.titleId,
                        baseTitleId = info.baseTitleId ?: previous?.baseTitleId,
                        version = info.version,
                        fileSize = file.size,
                        fileLastModified = file.lastModified,
                        isEnabled = cached?.isEnabled ?: true,
                        lastIndexedAt = startedAtMs,
                    ).also { changed += it }
                }
            if (row.isAddon) addonUris += uri
        }
        unchanged.chunked(500).forEach { dao.touch(it, startedAtMs) }
        if (changed.isNotEmpty()) dao.upsert(changed)

        if (listingComplete) {
            val listed = candidates.mapTo(mutableSetOf()) { it.uri.toString() }
            val gone =
                known.keys.filter { uri -> uri !in listed && !skipTracker.isUnderSkipped(uri) }
            gone.chunked(500).forEach(dao::delete)
        }

        // Earlier versions listed updates and DLC as games of their own.
        val addonGames = providerGames.filter { it.fileUri in addonUris }
        if (addonGames.isNotEmpty()) {
            addonGames.forEach { game ->
                game.customCoverPath?.let { path -> runCatching { File(path.substringBefore('?')).delete() } }
            }
            retrogradedb.gameDao().delete(addonGames)
            Timber.i("Moved ${addonGames.size} Switch updates and DLC out of the game list")
        }
        return files.filterNot { it.uri.toString() in addonUris }
    }

    /**
     * Records every CHD with the hashes that link children to parents and returns [files] without the
     * children, so they are offered on their parent's game instead of showing as games of their own.
     */
    private fun separateChildChds(
        provider: StorageProvider,
        files: List<BaseStorageFile>,
        skipTracker: SkippedSubtreeTracker,
        startedAtMs: Long,
        listingComplete: Boolean,
    ): List<BaseStorageFile> {
        val dao = retrogradedb.chdFileDao()
        val schemes = provider.uriSchemes.toSet()
        val known = dao.selectAll().filter { Uri.parse(it.fileUri).scheme in schemes }.associateBy { it.fileUri }
        val listed = files.filter { it.extension == CHD_EXTENSION }
        val candidates = listed + unlistedChds(provider, skipTracker, known.keys)
        if (candidates.isEmpty() && known.isEmpty()) return files

        val unchanged = mutableListOf<String>()
        val changed = mutableListOf<ChdFile>()
        for (file in candidates) {
            val uri = file.uri.toString()
            val cached = known[uri]
            if (cached != null && cached.fileSize == file.size && cached.fileLastModified == file.lastModified) {
                unchanged += uri
                continue
            }
            val source =
                runCatching { provider.openRandomAccess(file.uri) }
                    .onFailure { Timber.w(it, "Could not open ${file.name}") }
                    .getOrNull() ?: continue
            val hashes = source.use { ChdHeader.hashes(it) }
            changed +=
                ChdFile(
                    fileUri = uri,
                    fileName = file.name,
                    sha1 = hashes?.sha1.orEmpty(),
                    parentSha1 = hashes?.parentSha1,
                    fileSize = file.size,
                    fileLastModified = file.lastModified,
                    isEnabled = cached?.isEnabled ?: false,
                    lastIndexedAt = startedAtMs,
                )
        }
        unchanged.chunked(500).forEach { dao.touch(it, startedAtMs) }
        if (changed.isNotEmpty()) dao.upsert(changed)
        if (listingComplete) {
            val present = candidates.mapTo(mutableSetOf()) { it.uri.toString() }
            val gone = known.keys.filter { uri -> uri !in present && !skipTracker.isUnderSkipped(uri) }
            gone.chunked(500).forEach(dao::delete)
        }

        val all = dao.selectAll()
        val family = ChdFamily(all)
        val children =
            all
                .filter { it.parentSha1 != null && Uri.parse(it.fileUri).scheme in schemes }
                .filter { family.chainOf(it) != null }
                .mapTo(mutableSetOf()) { it.fileUri }
        if (children.isEmpty()) return files
        // Added by hand from the unrecognized files. One that was played has saves of its own, so it stays.
        val (played, unplayed) =
            gamesForProvider(provider).filter { it.fileUri in children }.partition { it.lastPlayedAt != null }
        if (unplayed.isNotEmpty()) retrogradedb.gameDao().delete(unplayed)
        children -= played.mapTo(mutableSetOf()) { it.fileUri }
        children.forEach { retrogradedb.unrecognizedFileDao().deleteByUri(it) }
        return files.filterNot { it.uri.toString() in children }
    }

    /** CHDs in folders the SAF cache skipped, which no earlier scan has recorded. */
    private fun unlistedChds(
        provider: StorageProvider,
        skipTracker: SkippedSubtreeTracker,
        known: Set<String>,
    ): List<BaseStorageFile> {
        if (skipTracker.snapshot().isEmpty()) return emptyList()
        val recorded =
            gamesForProvider(provider).map { it.fileUri to it.fileName } +
                retrogradedb.dataFileDao().selectAll().map { it.fileUri to it.fileName } +
                retrogradedb.unrecognizedFileDao().selectAll().map { it.fileUri to it.fileName }
        return recorded
            .distinctBy { it.first }
            .filter { (uri, _) ->
                // The address, since a game inside an archive has the name of the CHD.
                Uri.decode(uri).endsWith(".$CHD_EXTENSION", ignoreCase = true) &&
                    uri !in known &&
                    skipTracker.isUnderSkipped(uri)
            }.map { (uri, name) -> provider.describe(BaseStorageFile(name = name, size = 0L, uri = Uri.parse(uri))) }
    }

    /**
     * Joins the discs of a game into one entry that starts with disc 1. Only for consoles whose emulator
     * can change discs, since the others would have no way to reach the second one.
     */
    private fun mergeDiscSets(
        provider: StorageProvider,
        groups: List<GroupedStorageFiles>,
    ): List<GroupedStorageFiles> {
        val sets = DiscSets.find(groups)
        if (sets.isEmpty()) return groups

        val games = gamesForProvider(provider).associateBy { it.fileUri }
        val replacements = mutableMapOf<GroupedStorageFiles, GroupedStorageFiles>()
        val joined = mutableSetOf<GroupedStorageFiles>()
        val obsolete = mutableListOf<Game>()
        for (discs in sets) {
            val first = discs.first()
            val others = discs.drop(1)
            val system =
                games[first.primaryFile.uri.toString()]?.systemId
                    ?: (DetectionRules.identify(scanInput(provider, first)) as? Detection.Ready)?.system?.dbname
                    ?: continue
            val supported = GameSystem.findById(system)
            if (!supported.hasMultiDiskSupport || "m3u" !in supported.supportedExtensions) continue

            val entries = others.mapNotNull { games[it.primaryFile.uri.toString()] }
            // A later disc that was played has saves of its own, so leave that game as the player knows it.
            if (entries.any { it.lastPlayedAt != null }) continue
            if (entries.any { it.isFavorite }) {
                // Without a disc 1 entry to take the favorite, wait for the next scan, when it exists.
                val firstGame = games[first.primaryFile.uri.toString()] ?: continue
                retrogradedb.gameDao().markFavorite(firstGame.id)
            }

            replacements[first] = first.copy(dataFiles = first.dataFiles + others.flatMap { it.allFiles() })
            joined += others
            obsolete += entries
        }
        if (obsolete.isNotEmpty()) {
            retrogradedb.gameDao().delete(obsolete)
            Timber.i("Joined ${obsolete.size} discs with the first disc of their games")
        }
        return groups.filterNot { it in joined }.map { replacements[it] ?: it }
    }

    private fun ensurePartialHashesForAmbiguous(
        provider: StorageProvider,
        games: List<Game>,
    ) {
        val ambiguousKeys =
            games
                .mapNotNull { game ->
                    val size = game.fileSize ?: return@mapNotNull null
                    val mtime = game.fileLastModified ?: return@mapNotNull null
                    LibraryDiff.SizeMtime(size, mtime) to game
                }.groupBy({ it.first }, { it.second })
                .filter { it.value.size > 1 }

        for (group in ambiguousKeys.values) {
            for (game in group) {
                if (game.partialHash != null) continue
                val file =
                    BaseStorageFile(
                        name = game.fileName,
                        size = game.fileSize ?: 0L,
                        uri = Uri.parse(game.fileUri),
                        lastModified = game.fileLastModified ?: 0L,
                    )
                val hash = hashFile(provider, file) ?: continue
                retrogradedb.gameDao().updateFromScan(game.copy(partialHash = hash))
            }
        }
    }

    private fun hashFile(
        provider: StorageProvider,
        file: BaseStorageFile,
    ): String? =
        runCatching {
            provider.openRandomAccess(file.uri)?.use { PartialContentHasher.hash(it) }
        }.onFailure {
            Timber.w(it, "Failed to hash ${file.name}")
        }.getOrNull()

    private fun gamesForProvider(provider: StorageProvider): List<Game> {
        val schemes = provider.uriSchemes.toSet()
        return retrogradedb.gameDao().selectAllBlocking().filter { game ->
            Uri.parse(game.fileUri).scheme in schemes
        }
    }

    private fun markProviderGamesUnavailable(provider: StorageProvider) {
        val ids = gamesForProvider(provider).map { it.id }
        if (ids.isNotEmpty()) {
            ids.chunked(500).forEach { chunk ->
                retrogradedb.gameDao().markUnavailable(chunk)
            }
        }
    }

    private suspend fun indexGroup(
        provider: StorageProvider,
        group: GroupedStorageFiles,
        startedAtMs: Long,
        metadata: GameMetadataProvider,
        currentStamps: Map<String, String>,
        savedStamps: Map<String, String>,
        existing: Game?,
    ) {
        val primary = group.primaryFile
        if (existing != null && existing.isManualMatch) {
            touch(existing, primary, startedAtMs, backfill = true, forceAvailable = true)
            updateDataFiles(group, existing.id, startedAtMs)
            retrogradedb.unrecognizedFileDao().deleteByUri(primary.uri.toString())
            return
        }
        val stampChanged =
            existing != null &&
                currentStamps[existing.systemId] != null &&
                currentStamps[existing.systemId] != savedStamps[existing.systemId]
        val needsTitle =
            existing != null &&
                currentStamps[existing.systemId] != null &&
                (
                    '_' in existing.title ||
                        existing.title == existing.fileName.substringBeforeLast('.') ||
                        LibretroTitles.isArticleSorted(existing.title)
                )
        if (existing != null && !shouldRelookup(existing, primary, stampChanged || needsTitle)) {
            touch(existing, primary, startedAtMs, backfill = existing.fileSize == null, forceAvailable = true)
            updateDataFiles(group, existing.id, startedAtMs)
            retrogradedb.unrecognizedFileDao().deleteByUri(primary.uri.toString())
            return
        }

        if (importBiosByName(provider, primary, startedAtMs)) {
            retrogradedb.unrecognizedFileDao().deleteByUri(primary.uri.toString())
            return
        }

        var insertedId = existing?.id
        val detection =
            DetectionRules.identify(scanInput(provider, group)) { system ->
                if (existing == null && insertedId == null) {
                    insertedId = insertGame(group, system, primary.extensionlessName, null, null, startedAtMs)
                }
            }
        when (detection) {
            is Detection.Ready ->
                saveGame(
                    group,
                    existing,
                    insertedId,
                    detection.system,
                    detection.key,
                    startedAtMs,
                    metadata,
                    detection.archiveEntry,
                    detection.title,
                    detection.cover,
                )
            is Detection.HashedBin ->
                saveHashedBin(
                    provider,
                    group,
                    existing,
                    detection.crc,
                    detection.archiveEntry,
                    startedAtMs,
                    metadata,
                )
            is Detection.Arcade -> saveArcade(provider, group, existing, insertedId, detection, startedAtMs, metadata)
            is Detection.Rejected ->
                reject(provider, group, existing, insertedId, detection.reason, startedAtMs)
        }
    }

    private fun shouldRelookup(
        existing: Game,
        primary: BaseStorageFile,
        stampChanged: Boolean,
    ): Boolean {
        if (stampChanged) return true
        if (existing.fileSize == null) return false
        return existing.fileSize != primary.size || existing.fileLastModified != primary.lastModified
    }

    private suspend fun saveGame(
        group: GroupedStorageFiles,
        existing: Game?,
        insertedId: Int?,
        system: SystemID,
        key: MetadataKey?,
        startedAtMs: Long,
        metadata: GameMetadataProvider,
        archiveEntry: String? = null,
        nativeTitle: String? = null,
        nativeCover: ByteArray? = null,
    ) {
        val primary = group.primaryFile
        if (existing != null && existing.systemId != system.dbname) {
            Timber.w("Keeping system ${existing.systemId} for ${primary.name}; scan found ${system.dbname}")
            touch(existing, primary, startedAtMs, backfill = true, forceAvailable = true)
            updateDataFiles(group, existing.id, startedAtMs)
            return
        }
        val nativeInfo =
            if (system == SystemID.PS3) {
                com.omnidroid.lib.library.scan.Ps3Content
                    .read(directoriesManager.context, primary.uri)
            } else {
                null
            }
        val vitaInfo =
            if (system == SystemID.PSVITA) {
                // The scan already read the title from the archive; reuse it instead of decoding again.
                val scanned =
                    key?.takeIf { it.type == MetadataKeyType.SERIAL && nativeTitle != null }?.let {
                        com.omnidroid.lib.library.scan.VitaContent(it.value, nativeTitle!!, "gd").also { info ->
                            com.omnidroid.lib.library.scan.VitaContent
                                .cache(directoriesManager.context, primary.uri, info)
                        }
                    }
                scanned ?: com.omnidroid.lib.library.scan.VitaContent
                    .read(directoriesManager.context, primary.uri)
            } else {
                null
            }
        val fallbackTitle =
            nativeTitle ?: nativeInfo?.title ?: vitaInfo?.title ?: archiveEntry
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
                ?.substringBeforeLast('.')
                ?.takeIf { it.isNotBlank() }
                ?: if (group.dataFiles.any { DiscSets.parse(it.name) != null }) {
                    DiscSets.titleWithoutDisc(primary.name)
                } else {
                    primary.extensionlessName
                }
        val described =
            metadata.describe(
                system.dbname,
                fallbackTitle,
                key,
                primary.size,
            )
        val nativeCoverPath =
            nativeCover?.let { bytes ->
                val directory = File(directoriesManager.context.filesDir, "ps3/covers").apply { mkdirs() }
                val file = File(directory, "${primary.uri.toString().hashCode().toUInt()}.png")
                file.writeBytes(bytes)
                file.toURI().toString()
            } ?: if (system == SystemID.PS3) {
                File(
                    directoriesManager.context.filesDir,
                    "ps3/covers/${primary.uri.toString().hashCode().toUInt()}.png",
                ).takeIf { it.isFile }
                    ?.toURI()
                    ?.toString()
            } else {
                null
            }
        val gameId =
            upsert(
                group,
                existing,
                insertedId,
                system,
                described.name ?: fallbackTitle,
                described.developer,
                nativeCoverPath,
                startedAtMs,
                archiveEntry,
            )
        val canonicalTitle =
            com.omnidroid.lib.library.metadata.catalog.CatalogKeys.cleanTitle(
                described.name ?: fallbackTitle,
            )
        val keys = com.omnidroid.lib.library.metadata.catalog.CatalogKeys
        retrogradedb.catalogDao().putIdentity(
            com.omnidroid.lib.library.db.entity.GameIdentity(
                gameId = gameId,
                identityKey = keys.fingerprint(system.dbname, canonicalTitle, key?.type?.name, key?.value),
                lookupKey = keys.lookup(system.dbname, canonicalTitle),
                system = system.dbname,
                title = canonicalTitle,
                alternateTitle =
                    keys.cleanTitle(fallbackTitle).takeIf {
                        keys.normalize(it) !=
                            keys.normalize(canonicalTitle)
                    },
                region = keys.region(described.rawTitle ?: fallbackTitle),
                keyType = key?.type?.name,
                keyValue = key?.value,
                matchMethod = described.matchMethod,
                updatedAt = startedAtMs,
                fileSize = primary.size,
                fileLastModified = primary.lastModified,
            ),
        )
        updateDataFiles(group, gameId, startedAtMs)
        retrogradedb.unrecognizedFileDao().deleteByUri(primary.uri.toString())
    }

    private suspend fun saveHashedBin(
        provider: StorageProvider,
        group: GroupedStorageFiles,
        existing: Game?,
        crc: String,
        archiveEntry: String?,
        startedAtMs: Long,
        metadata: GameMetadataProvider,
    ) {
        val primary = group.primaryFile
        if (biosManager.matchesBiosCrc(crc)) {
            val source = provider.getInputStream(primary.uri) ?: throw IOException("Cannot open BIOS ${primary.name}")
            source.use { stream ->
                biosManager.tryAddBiosAfter(
                    StorageFile(primary.name, primary.size, crc, null, primary.uri, primary.path, null),
                    stream,
                    startedAtMs,
                )
            }
            retrogradedb.unrecognizedFileDao().deleteByUri(primary.uri.toString())
            return
        }
        val cartridge = metadata.findCartridge(crc)
        if (cartridge?.system != null) {
            saveGame(
                group,
                existing,
                null,
                systemByName(cartridge.system),
                MetadataKey(MetadataKeyType.CRC, crc),
                startedAtMs,
                metadata,
                archiveEntry,
            )
            return
        }
        val hinted =
            FolderHints.systemAmong(
                primary.path,
                setOf(SystemID.ATARI7800, SystemID.PC_ENGINE),
            )
        if (hinted != null) {
            saveGame(group, existing, null, hinted, null, startedAtMs, metadata, archiveEntry)
        } else {
            reject(
                provider,
                group,
                existing,
                null,
                "Headerless .bin was not in the database. Put Atari 7800 and PC Engine games in a console folder.",
                startedAtMs,
            )
        }
    }

    private suspend fun saveArcade(
        provider: StorageProvider,
        group: GroupedStorageFiles,
        existing: Game?,
        insertedId: Int?,
        detection: Detection.Arcade,
        startedAtMs: Long,
        metadata: GameMetadataProvider,
    ) {
        val resolved = metadata.resolveArcade(detection.setName, detection.memberCrcs)
        if (resolved == null) {
            reject(
                provider,
                group,
                existing,
                insertedId,
                "${detection.setName} is not an FBNeo or MAME 2003-Plus set",
                startedAtMs,
            )
            return
        }
        val (systemId, driverName) = resolved
        saveGame(
            group,
            existing,
            insertedId,
            systemByName(systemId),
            MetadataKey(MetadataKeyType.ROM_NAME, driverName),
            startedAtMs,
            metadata,
            archiveEntry = "$driverName.zip",
        )
    }

    private fun reject(
        provider: StorageProvider,
        group: GroupedStorageFiles,
        existing: Game?,
        insertedId: Int?,
        reason: String,
        startedAtMs: Long,
    ) {
        val primary = group.primaryFile
        if (existing != null) {
            Timber.w("Leaving ${primary.name} as ${existing.systemId}: $reason")
            touch(existing, primary, startedAtMs, backfill = true, forceAvailable = true)
            updateDataFiles(group, existing.id, startedAtMs)
            return
        }
        insertedId?.let { id ->
            if (retrogradedb.gameDao().deleteAutomaticMatch(id) == 0) {
                retrogradedb.gameDao().selectByIdBlocking(id)?.let { game ->
                    touch(game, primary, startedAtMs, backfill = true, forceAvailable = true)
                    updateDataFiles(group, game.id, startedAtMs)
                    retrogradedb.unrecognizedFileDao().deleteByUri(primary.uri.toString())
                    return
                }
            }
        }
        retrogradedb.unrecognizedFileDao().insert(
            UnrecognizedFile(
                fileUri = primary.uri.toString(),
                fileName = primary.name,
                reason = reason,
                lastIndexedAt = startedAtMs,
            ),
        )
        provider.getInputStream(primary.uri)?.use { stream ->
            biosManager.tryAddBiosAfter(
                StorageFile(primary.name, primary.size, null, null, primary.uri, primary.path, null),
                stream,
                startedAtMs,
            )
        }
    }

    private fun touch(
        existing: Game,
        primary: BaseStorageFile,
        startedAtMs: Long,
        backfill: Boolean,
        forceAvailable: Boolean,
    ) {
        val updated =
            existing.copy(
                lastIndexedAt = startedAtMs,
                fileSize = if (backfill || existing.fileSize == null) primary.size else existing.fileSize,
                fileLastModified =
                    if (backfill || existing.fileLastModified == null) {
                        primary.lastModified
                    } else {
                        existing.fileLastModified
                    },
                isAvailable = if (forceAvailable) true else existing.isAvailable,
            )
        retrogradedb.gameDao().updateFromScan(updated)
    }

    private suspend fun upsert(
        group: GroupedStorageFiles,
        existing: Game?,
        insertedId: Int?,
        system: SystemID,
        title: String,
        developer: String?,
        cover: String?,
        startedAtMs: Long,
        archiveEntry: String? = null,
    ): Int {
        val primary = group.primaryFile
        val current = existing ?: insertedId?.let { retrogradedb.gameDao().selectByIdBlocking(it) }
        if (current != null) {
            val finalTitle = if (current.isManualMatch) current.title else title
            val finalDeveloper = if (current.isManualMatch) current.developer else developer
            val selected = retrogradedb.catalogDao().artwork(current.id)
            val keepSelected =
                selected != null &&
                    selected.sourceUrl == current.coverFrontUrl &&
                    current.systemId == system.dbname &&
                    current.fileSize == primary.size &&
                    current.fileLastModified == primary.lastModified
            // Scans only supply embedded covers; online artwork is kept until enrichment replaces it.
            val finalCover = if (current.isManualMatch || keepSelected) current.coverFrontUrl else cover ?: current.coverFrontUrl
            val fileName = archiveEntry ?: current.fileName
            val changed =
                current.title != finalTitle ||
                    current.developer != finalDeveloper ||
                    current.coverFrontUrl != finalCover ||
                    current.fileName != fileName ||
                    current.fileSize != primary.size ||
                    current.fileLastModified != primary.lastModified ||
                    !current.isAvailable
            val updated =
                current.copy(
                    fileName = fileName,
                    title = finalTitle,
                    developer = finalDeveloper,
                    coverFrontUrl = finalCover,
                    lastIndexedAt = startedAtMs,
                    fileSize = primary.size,
                    fileLastModified = primary.lastModified,
                    isAvailable = true,
                )
            if (changed || current.lastIndexedAt != startedAtMs) {
                retrogradedb.gameDao().updateFromScan(updated)
            }
            return current.id
        }
        return insertGame(group, system, title, developer, cover, startedAtMs, archiveEntry)
    }

    private fun insertGame(
        group: GroupedStorageFiles,
        system: SystemID,
        title: String,
        developer: String?,
        cover: String?,
        startedAtMs: Long,
        archiveEntry: String? = null,
    ): Int {
        val primary = group.primaryFile
        val game =
            Game(
                fileName = archiveEntry ?: primary.name,
                fileUri = primary.uri.toString(),
                title = title,
                systemId = system.dbname,
                developer = developer,
                coverFrontUrl = cover,
                lastIndexedAt = startedAtMs,
                fileSize = primary.size,
                fileLastModified = primary.lastModified,
                isAvailable = true,
            )
        return retrogradedb
            .gameDao()
            .insert(listOf(game))
            .first()
            .toInt()
    }

    private fun updateDataFiles(
        group: GroupedStorageFiles,
        gameId: Int,
        startedAtMs: Long,
    ) {
        val dataFiles =
            group.dataFiles.map { file ->
                DataFile(
                    gameId = gameId,
                    fileUri = file.uri.toString(),
                    fileName = file.name,
                    lastIndexedAt = startedAtMs,
                    path = file.path,
                )
            }
        val stored = retrogradedb.dataFileDao().selectDataFilesForGame(gameId).map { it.fileUri to it.fileName }
        if (stored != dataFiles.map { it.fileUri to it.fileName }) {
            retrogradedb.dataFileDao().replaceForGame(gameId, dataFiles)
        }
    }

    private fun importBiosByName(
        provider: StorageProvider,
        primary: BaseStorageFile,
        startedAtMs: Long,
    ): Boolean {
        if (!BiosManager.isKnownBiosName(primary.name)) return false
        val stream = provider.getInputStream(primary.uri) ?: throw IOException("Cannot open BIOS ${primary.name}")
        return stream.use {
            biosManager.tryAddBiosAfter(
                StorageFile(primary.name, primary.size, null, null, primary.uri, primary.path, null),
                it,
                startedAtMs,
            )
        }
    }

    private fun systemByName(systemId: String): SystemID = SystemID.entries.first { it.dbname == systemId }

    private fun scanInput(
        provider: StorageProvider,
        group: GroupedStorageFiles,
    ): ScanInput {
        val primary = group.primaryFile
        val named = (group.dataFiles + primary).associateBy { it.name.lowercase() }
        return ScanInput(
            name = primary.name,
            size = primary.size,
            path = primary.path,
            open = { provider.openRandomAccess(primary.uri) },
            openNamed = { name ->
                named[name.lowercase()]?.let { provider.openRandomAccess(it.uri) }
            },
            openChd = if (primary.extension == "chd") ChdOpener { provider.openChd(primary.uri) } else null,
            openNamedChd = { name ->
                val file = named[name.lowercase()]
                if (file == null || file.extension != "chd") {
                    null
                } else {
                    ChdOpener { provider.openChd(file.uri) }
                }
            },
            openArchive =
                ArchiveFormat
                    .fromExtension(primary.extension)
                    ?.takeIf { it.isNative }
                    ?.let { format -> ArchiveOpener { provider.openArchive(primary.uri, format) } },
        )
    }

    fun getGameFiles(
        game: Game,
        dataFiles: List<DataFile>,
        allowVirtualFiles: Boolean,
    ): RomFiles {
        val provider = storageProviderRegistry.get()
        return provider.getProvider(game).getGameRomFiles(game, dataFiles, allowVirtualFiles)
    }

    suspend fun getGameFilesSuspend(
        game: Game,
        dataFiles: List<DataFile>,
        allowVirtualFiles: Boolean,
        onProgress: ((decodedBytes: Long, totalBytes: Long) -> Unit)? = null,
    ): RomFiles {
        val provider = storageProviderRegistry.get()
        return provider.getProvider(game).getGameRomFilesSuspend(game, dataFiles, allowVirtualFiles, onProgress)
    }

    private fun entryLabel(entry: LibraryDiffEntry): String =
        when (entry) {
            is LibraryDiffEntry.Added -> entry.group.primaryFile.name
            is LibraryDiffEntry.Modified -> entry.group.primaryFile.name
            is LibraryDiffEntry.Unchanged -> entry.group.primaryFile.name
            is LibraryDiffEntry.Renamed -> entry.group.primaryFile.name
            is LibraryDiffEntry.Removed -> entry.game.fileName
        }

    private fun LibraryIndexResult.merge(other: LibraryIndexResult): LibraryIndexResult =
        LibraryIndexResult(
            added = added + other.added,
            modified = modified + other.modified,
            removed = removed + other.removed,
            renamed = renamed + other.renamed,
            unchanged = unchanged + other.unchanged,
            folderReadable = folderReadable && other.folderReadable,
            newSystemIds = newSystemIds + other.newSystemIds,
            biosScanComplete = biosScanComplete && other.biosScanComplete,
        )
}

class SliceStampStore(
    private val preferences: SharedPreferences,
) {
    fun get(): Map<String, String> {
        val raw = preferences.getString(KEY, null) ?: return emptyMap()
        return raw
            .lineSequence()
            .mapNotNull { line ->
                val parts = line.split('=', limit = 2)
                if (parts.size == 2) parts[0] to parts[1] else null
            }.toMap()
    }

    fun set(stamps: Map<String, String>) {
        preferences.edit().putString(KEY, stamps.entries.joinToString("\n") { "${it.key}=${it.value}" }).apply()
    }

    private companion object {
        const val KEY = "libretro_slice_stamps"
    }
}
