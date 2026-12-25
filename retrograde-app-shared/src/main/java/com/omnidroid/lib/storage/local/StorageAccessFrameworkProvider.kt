package com.omnidroid.lib.storage.local

import com.omnidroid.lib.storage.GamesFolders
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import androidx.leanback.preference.LeanbackPreferenceFragment
import com.omnidroid.archive.ArchiveExtractor
import com.omnidroid.common.kotlin.ArchiveFormat
import com.omnidroid.common.kotlin.archiveFormat
import com.omnidroid.common.kotlin.extractEntryToFile
import com.omnidroid.common.kotlin.isZipped
import com.omnidroid.lib.R
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.scan.ArchiveReader
import com.omnidroid.lib.library.scan.ChdSectors
import com.omnidroid.lib.library.scan.LibraryFileFilter
import com.omnidroid.lib.library.scan.RandomAccessBytes
import com.omnidroid.lib.library.scan.SafDirectorySkipCache
import com.omnidroid.lib.library.scan.SkippedSubtreeTracker
import com.omnidroid.lib.storage.BaseStorageFile
import com.omnidroid.lib.storage.RomFiles
import com.omnidroid.lib.storage.StorageFile
import com.omnidroid.lib.storage.StorageListOptions
import com.omnidroid.lib.storage.StorageProvider
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import timber.log.Timber
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

class StorageAccessFrameworkProvider(
    private val context: Context,
    private val skipCache: SafDirectorySkipCache? = null,
) : StorageProvider {
    override val id: String = "access_framework"

    override val name: String = context.getString(R.string.local_storage)

    override val uriSchemes = listOf("content")

    override val prefsFragmentClass: Class<LeanbackPreferenceFragment>? = null

    override val enabledByDefault = true

    private val skippedTracker = SkippedSubtreeTracker()
    private var listingHadErrors = false
    private val gamesFolders = GamesFolders(context)

    override fun listBaseStorageFiles(options: StorageListOptions): Flow<List<BaseStorageFile>> =
        flow {
            skippedTracker.clear()
            listingHadErrors = false
            for (folder in gamesFolders.trees) {
                if (isReadable(folder)) {
                    emitAll(traverseDirectoryEntries(folder, options))
                } else {
                    // An SD card that was taken out, for example. Games there become unavailable.
                    Timber.w("Games folder is not readable: $folder")
                    listingHadErrors = true
                }
            }
        }

    override fun lastSkippedDocumentIds(): Set<String> = skippedTracker.snapshot()

    override fun lastListingHadErrors(): Boolean = listingHadErrors

    override fun isLibraryRootReadable(): Boolean = gamesFolders.trees.any(::isReadable)

    private fun isReadable(folder: Uri): Boolean =
        runCatching {
            val documentId = DocumentsContract.getTreeDocumentId(folder)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(folder, documentId)
            context.contentResolver
                .query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
                ?.use { true } ?: false
        }.getOrDefault(false)

    override fun openRandomAccess(uri: Uri): RandomAccessBytes? = ChannelBytes.open(context, uri)

    override fun openChd(uri: Uri): ChdSectors? = ChdImages.open(context, uri)

    override fun openArchive(
        uri: Uri,
        format: ArchiveFormat,
    ): ArchiveReader? = ArchiveBackends.opener(format)?.let { NativeArchiveImages.open(context, uri, it) }

    override fun describe(file: BaseStorageFile): BaseStorageFile {
        val document = DocumentFile.fromSingleUri(context, file.uri) ?: return file
        return file.copy(size = document.length(), lastModified = document.lastModified(), path = file.uri.path)
    }

    override fun getStorageFile(baseStorageFile: BaseStorageFile): StorageFile? =
        DocumentFileParser.parseDocumentFile(context, baseStorageFile)

    private fun traverseDirectoryEntries(
        rootUri: Uri,
        options: StorageListOptions,
    ): Flow<List<BaseStorageFile>> =
        flow {
            var folderHadErrors = false
            val treeUriString = rootUri.toString()
            val rootId =
                DocumentsContract.getTreeDocumentId(rootUri)
                    ?: throw IOException("Missing library document ID")

            val cache = skipCache
            val reliability = cache?.reliability(treeUriString) ?: SafDirectorySkipCache.Reliability.UNKNOWN
            val forceDeep =
                options.forceDeep ||
                    cache == null ||
                    reliability != SafDirectorySkipCache.Reliability.RELIABLE ||
                    cache.shouldForceDeepThisRun(treeUriString)

            if (forceDeep) {
                Timber.i("SAF deep listing for $treeUriString (force=${options.forceDeep}, reliability=$reliability)")
            }

            data class DirJob(
                val documentId: String,
                val knownMtime: Long,
            )

            val queue = ArrayDeque<DirJob>()
            queue.add(DirJob(rootId, knownMtime = 0L))

            val seenDirectoryMtimes = mutableListOf<Long>()
            val visitedDirectoryIds = mutableSetOf<String>()
            val directoryMtimesToStore = mutableMapOf<String, Long>()

            while (queue.isNotEmpty()) {
                val job = queue.removeFirst()
                if (!visitedDirectoryIds.add(job.documentId)) continue

                // !forceDeep implies cache != null (null cache always forces a deep walk).
                if (!forceDeep &&
                    job.knownMtime > 0L &&
                    cache!!.cachedMtime(treeUriString, job.documentId) == job.knownMtime
                ) {
                    skippedTracker.add(job.documentId)
                    directoryMtimesToStore[job.documentId] = job.knownMtime
                    continue
                }

                val result =
                    runCatching {
                        listChildren(rootUri, job.documentId)
                    }
                if (result.isFailure) {
                    folderHadErrors = true
                    listingHadErrors = true
                    Timber.e(result.exceptionOrNull(), "Error while listing files")
                    continue
                }

                val listing = result.getOrThrow()

                emit(listing.files)

                if (job.knownMtime > 0L) {
                    directoryMtimesToStore[job.documentId] = job.knownMtime
                    seenDirectoryMtimes += job.knownMtime
                }

                for (dir in listing.directories) {
                    seenDirectoryMtimes += dir.lastModified
                    if (dir.lastModified > 0L) {
                        directoryMtimesToStore[dir.documentId] = dir.lastModified
                    }
                    queue.add(DirJob(dir.documentId, dir.lastModified))
                }
            }

            if (!folderHadErrors) {
                cache?.upsertAll(treeUriString, directoryMtimesToStore)
                cache?.pruneMissing(treeUriString, visitedDirectoryIds + directoryMtimesToStore.keys)
                if (forceDeep) {
                    cache?.evaluateProbe(treeUriString, seenDirectoryMtimes)
                }
            }
        }

    private data class DirEntry(
        val documentId: String,
        val lastModified: Long,
    )

    private data class Listing(
        val files: List<BaseStorageFile>,
        val directories: List<DirEntry>,
    )

    private fun listChildren(
        treeUri: Uri,
        rootDocumentId: String,
    ): Listing {
        val resultFiles = mutableListOf<BaseStorageFile>()
        val resultDirectories = mutableListOf<DirEntry>()

        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocumentId)

        Timber.d("Querying files in directory: $childrenUri")

        val projection =
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
        val cursor =
            context.contentResolver.query(childrenUri, projection, null, null, null)
                ?: throw IOException("Cannot list library folder $rootDocumentId")
        cursor.use {
            while (it.moveToNext()) {
                val documentId = it.getString(0)
                val documentName = it.getString(1)
                val documentSize = it.getLong(2)
                val mimeType = it.getString(3)
                val lastModified = if (it.isNull(4)) 0L else it.getLong(4)

                if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                    resultDirectories.add(DirEntry(documentId, lastModified))
                } else if (LibraryFileFilter.accept(documentName, documentSize)) {
                    val documentUri =
                        DocumentsContract.buildDocumentUriUsingTree(
                            treeUri,
                            documentId,
                        )
                    resultFiles.add(
                        BaseStorageFile(
                            name = documentName,
                            size = documentSize,
                            uri = documentUri,
                            path = documentUri.path,
                            lastModified = lastModified,
                        ),
                    )
                }
            }
        }

        return Listing(resultFiles, resultDirectories)
    }

    override fun getGameRomFiles(
        game: Game,
        dataFiles: List<DataFile>,
        allowVirtualFiles: Boolean,
    ): RomFiles {
        val originalDocument = DocumentFile.fromSingleUri(context, Uri.parse(game.fileUri))!!

        val nativeOpener = ArchiveBackends.opener(originalDocument.archiveFormat())
        if (nativeOpener != null) {
            val cacheFile = GameCacheUtils.getCacheFileForGame(SAF_CACHE_SUBFOLDER, context, game)
            if (!GameFileCache.isUsable(cacheFile, 0L, originalDocument.lastModified())) {
                ArchiveExtractor.extractEntryToFileBlocking(
                    opener = nativeOpener,
                    openSourceFd = { context.contentResolver.openFileDescriptor(originalDocument.uri, "r") },
                    entryName = game.fileName,
                    destFile = cacheFile,
                    openStreamFallback = { context.contentResolver.openInputStream(originalDocument.uri) },
                )
            }
            return standardFiles(listOf(cacheFile) + copyDataFiles(game, dataFiles))
        }
        return openGameFiles(game, dataFiles, allowVirtualFiles, originalDocument)
    }

    override suspend fun getGameRomFilesSuspend(
        game: Game,
        dataFiles: List<DataFile>,
        allowVirtualFiles: Boolean,
        onProgress: ((decodedBytes: Long, totalBytes: Long) -> Unit)?,
    ): RomFiles {
        val originalDocument = DocumentFile.fromSingleUri(context, Uri.parse(game.fileUri))!!
        val caller = currentCoroutineContext()
        val nativeOpener = ArchiveBackends.opener(originalDocument.archiveFormat())
        if (nativeOpener != null) {
            val cacheFile = GameCacheUtils.getCacheFileForGame(SAF_CACHE_SUBFOLDER, context, game)
            if (!GameFileCache.isUsable(cacheFile, 0L, originalDocument.lastModified())) {
                // The extracted game is never meaningfully smaller than its archive.
                GameFileCache.reserveSpace(context, cacheFile.parentFile!!, originalDocument.length())
                ArchiveExtractor.extractEntryToFile(
                    opener = nativeOpener,
                    openSourceFd = { context.contentResolver.openFileDescriptor(originalDocument.uri, "r") },
                    entryName = game.fileName,
                    destFile = cacheFile,
                    openStreamFallback = { context.contentResolver.openInputStream(originalDocument.uri) },
                    onProgress = onProgress,
                )
            }
            return standardFiles(listOf(cacheFile) + copyDataFiles(game, dataFiles))
        }
        return openGameFiles(game, dataFiles, allowVirtualFiles, originalDocument, onProgress) { caller.ensureActive() }
    }

    private fun openGameFiles(
        game: Game,
        dataFiles: List<DataFile>,
        allowVirtualFiles: Boolean,
        originalDocument: DocumentFile,
        onProgress: ((Long, Long) -> Unit)? = null,
        checkActive: () -> Unit = {},
    ): RomFiles {
        val isZipped =
            originalDocument.isZipped() &&
                originalDocument.name != game.fileName &&
                !game.fileName.endsWith(".zip", ignoreCase = true)

        return when {
            isZipped && dataFiles.isEmpty() ->
                getGameRomFilesZipped(game, originalDocument, onProgress, checkActive)
            allowVirtualFiles -> getGameRomFilesVirtual(game, dataFiles)
            else -> getGameRomFilesStandard(game, dataFiles, originalDocument, onProgress, checkActive)
        }
    }

    /** A game file as it is in the library folder, and where its copy goes when it has to be copied. */
    private class SourceFile(
        val uri: Uri,
        val size: Long,
        val lastModified: Long,
        val copy: File,
    )

    private fun gameSource(
        game: Game,
        document: DocumentFile,
    ) = SourceFile(
        document.uri,
        document.length(),
        document.lastModified(),
        GameCacheUtils.getCacheFileForGame(SAF_CACHE_SUBFOLDER, context, game),
    )

    private fun dataSource(
        game: Game,
        dataFile: DataFile,
    ): SourceFile {
        val document = DocumentFile.fromSingleUri(context, Uri.parse(dataFile.fileUri))!!
        return SourceFile(
            document.uri,
            document.length(),
            document.lastModified(),
            GameCacheUtils.getDataFileForGame(SAF_CACHE_SUBFOLDER, context, game, dataFile),
        )
    }

    private fun getGameRomFilesStandard(
        game: Game,
        dataFiles: List<DataFile>,
        originalDocument: DocumentFile,
        onProgress: ((Long, Long) -> Unit)?,
        checkActive: () -> Unit,
    ): RomFiles {
        val sources = listOf(gameSource(game, originalDocument)) + dataFiles.map { dataSource(game, it) }
        openInPlace(sources)?.let { return RomFiles.Standard(it) }
        val copies = copyToCache(sources, onProgress, checkActive)
        return standardFiles(copies + copyArcadeBios(game, copies.first(), checkActive))
    }

    private fun copyArcadeBios(
        game: Game,
        gameCopy: File,
        checkActive: () -> Unit,
    ): List<File> {
        if (!ArcadeBios.isUsedBy(game)) return emptyList()
        return ArcadeBios.copyBeside(context, gameCopy, checkActive) { findArcadeBios(Uri.parse(game.fileUri)) }
    }

    /**
     * BIOS archives in the folder of [gameUri]. The folder is listed once, because looking up each name
     * would miss other spellings where storage is case-sensitive.
     */
    private fun findArcadeBios(gameUri: Uri): List<ArcadeBios.Source> {
        val folderId = parentDocumentId(DocumentsContract.getDocumentId(gameUri)) ?: return emptyList()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(gameUri, folderId)
        val projection =
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
        val found = mutableListOf<ArcadeBios.Source>()
        context.contentResolver.query(children, projection, null, null, null)?.use {
            while (it.moveToNext()) {
                val name = it.getString(1) ?: continue
                if (!ArcadeBios.isBios(name)) continue
                val uri = DocumentsContract.buildDocumentUriUsingTree(gameUri, it.getString(0))
                found +=
                    ArcadeBios.Source(name, it.getLong(2), it.getLong(3)) {
                        context.contentResolver.openInputStream(uri)
                    }
            }
        }
        return found
    }

    /** Document IDs of device storage are paths, such as `primary:ROMs/game.zip`. */
    private fun parentDocumentId(documentId: String): String? =
        when {
            '/' in documentId -> documentId.substringBeforeLast('/')
            ':' in documentId -> documentId.substringBefore(':') + ":"
            else -> null
        }

    /**
     * The files themselves, when every one can be read directly under the name the emulator expects.
     * All or nothing, because a disc's parts are looked up next to each other.
     */
    private fun openInPlace(sources: List<SourceFile>): List<File>? {
        val files =
            sources.map { source ->
                DirectGameFiles.find(source.uri, source.size)?.takeIf { it.name == source.copy.name } ?: return null
            }
        Timber.i("Opening %d game files in place", files.size)
        return files
    }

    private fun copyToCache(
        sources: List<SourceFile>,
        onProgress: ((Long, Long) -> Unit)? = null,
        checkActive: () -> Unit = {},
    ): List<File> {
        val copies = sources.map { it.copy }
        val missing = sources.filterNot { GameFileCache.isUsable(it.copy, it.size, it.lastModified) }
        if (missing.isEmpty()) return copies

        val total = missing.sumOf { it.size }
        GameFileCache.reserveSpace(context, missing.first().copy.parentFile!!, total, copies.toSet())
        var finished = 0L
        missing.forEach { source ->
            val input =
                context.contentResolver.openInputStream(source.uri)
                    ?: throw IOException("Cannot open ${source.uri}")
            GameFileCache.copy(input, source.copy, source.size, checkActive) { copied ->
                onProgress?.invoke(finished + copied, total)
            }
            finished += source.size
        }
        return copies
    }

    private fun copyDataFiles(
        game: Game,
        dataFiles: List<DataFile>,
    ): List<File> = copyToCache(dataFiles.map { dataSource(game, it) })

    private fun standardFiles(copies: List<File>): RomFiles {
        GameFileCache.markPlayed(copies)
        return RomFiles.Standard(copies)
    }

    private fun getGameRomFilesZipped(
        game: Game,
        originalDocument: DocumentFile,
        onProgress: ((Long, Long) -> Unit)?,
        checkActive: () -> Unit,
    ): RomFiles {
        val cacheFile = GameCacheUtils.getCacheFileForGame(SAF_CACHE_SUBFOLDER, context, game)
        if (!GameFileCache.isUsable(cacheFile, 0L, originalDocument.lastModified())) {
            GameFileCache.reserveSpace(context, cacheFile.parentFile!!, originalDocument.length())
            val rawStream =
                context.contentResolver.openInputStream(originalDocument.uri)
                    ?: error("Cannot open stream for ${originalDocument.uri}")
            GameFileCache.replace(cacheFile) { partial ->
                ZipInputStream(BufferedInputStream(rawStream))
                    .extractEntryToFile(game.fileName, partial) { copied, size ->
                        checkActive()
                        if (size > 0L) onProgress?.invoke(copied, size)
                    }
            }
        }
        return standardFiles(listOf(cacheFile))
    }

    private fun getGameRomFilesVirtual(
        game: Game,
        dataFiles: List<DataFile>,
    ): RomFiles {
        val gameEntry = getGameRomVirtual(game)
        val dataEntries = dataFiles.map { getDataFileVirtual(it) }
        return RomFiles.Virtual(listOf(gameEntry) + dataEntries)
    }

    private fun getDataFileVirtual(dataFile: DataFile): RomFiles.Virtual.Entry =
        RomFiles.Virtual.Entry(
            "$VIRTUAL_FILE_PATH/${dataFile.fileName}",
            context.contentResolver.openFileDescriptor(Uri.parse(dataFile.fileUri), "r")!!,
        )

    private fun getGameRomVirtual(game: Game): RomFiles.Virtual.Entry =
        RomFiles.Virtual.Entry(
            "$VIRTUAL_FILE_PATH/${game.fileName}",
            context.contentResolver.openFileDescriptor(Uri.parse(game.fileUri), "r")!!,
        )

    override fun getInputStream(uri: Uri): InputStream? = context.contentResolver.openInputStream(uri)

    companion object {
        const val SAF_CACHE_SUBFOLDER = "storage-framework-games"
        const val VIRTUAL_FILE_PATH = "/virtual/file/path"
    }
}
