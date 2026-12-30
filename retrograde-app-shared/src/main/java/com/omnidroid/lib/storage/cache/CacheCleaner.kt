package com.omnidroid.lib.storage.cache

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import com.omnidroid.archive.ArchiveExtractor
import com.omnidroid.common.kotlin.gigaBytes
import com.omnidroid.common.kotlin.megaBytes
import com.omnidroid.lib.storage.local.ArcadeBios
import com.omnidroid.lib.storage.local.CiaGameFiles
import com.omnidroid.lib.storage.local.GameFileCache
import com.omnidroid.lib.storage.local.JoinedChds
import com.omnidroid.lib.storage.local.LocalStorageProvider
import com.omnidroid.lib.storage.local.StorageAccessFrameworkProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToLong

object CacheCleaner {
    private val MIN_CACHE_LIMIT = 64L.megaBytes()
    private val MAX_CACHE_LIMIT = 10L.gigaBytes()
    private const val SAME_GAME_TOLERANCE_MS = 2_000L
    private const val ABANDONED_AFTER_MS = 60L * 60 * 1000

    fun getSupportedCacheLimits(): List<Long> {
        return generateSequence(MIN_CACHE_LIMIT) { it * 2L }
            .takeWhile { it <= MAX_CACHE_LIMIT }
            .toList()
    }

    /** A share of storage large enough to hold a disc game or two on common devices. */
    fun getDefaultCacheLimit(): Long {
        val defaultCacheSize = (getInternalMemorySize() * 0.04f).roundToLong()
        return getClosestCacheLimit(defaultCacheSize)
    }

    private fun getClosestCacheLimit(size: Long): Long {
        return getSupportedCacheLimits()
            .minByOrNull { abs(it - size) } ?: 0
    }

    private fun getInternalMemorySize(): Long {
        val path: File = Environment.getDataDirectory()
        val stat = StatFs(path.absolutePath)
        return stat.blockSizeLong * stat.blockCountLong
    }

    suspend fun cleanAll(appContext: Context): Unit =
        withContext(Dispatchers.IO) {
            Timber.i("Running cache cleanup everything task")
            appContext.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        }

    /**
     * Trims game copies to [requestedLimit], least recently played first. The last game played stays even
     * when it is larger than the limit: deleting it would mean copying the same disc again next time.
     */
    suspend fun clean(
        appContext: Context,
        requestedLimit: Long,
    ): Unit =
        withContext(Dispatchers.IO) {
            deleteAbandonedCopies(appContext)
            val cacheLimit = getClosestCacheLimit(requestedLimit)
            val copies = gameCopies(appContext)
            Timber.i(
                "Space used by cache: ${printSize(appContext, copies.sumOf { it.size })} / " +
                    printSize(appContext, cacheLimit),
            )
            evictionsForLimit(copies, cacheLimit).forEach { delete(appContext, it) }
        }

    /** Deletes the least recently played copies, except [keep], until [bytes] are freed. */
    fun freeSpace(
        appContext: Context,
        bytes: Long,
        keep: Set<File>,
    ) {
        deleteAbandonedCopies(appContext)
        val candidates = gameCopies(appContext).filter { it.file !in keep }
        evictionsToFree(candidates, bytes).forEach { delete(appContext, it) }
    }

    internal data class GameCopy(
        val file: File,
        val size: Long,
        val lastPlayed: Long,
    )

    internal fun evictionsForLimit(
        copies: List<GameCopy>,
        limit: Long,
    ): List<GameCopy> {
        val newest = copies.maxOfOrNull { it.lastPlayed } ?: return emptyList()
        // A game's files share one date; allow for file systems that round it.
        val evictable = copies.filter { newest - it.lastPlayed > SAME_GAME_TOLERANCE_MS }
        return evictionsToFree(evictable, copies.sumOf { it.size } - limit)
    }

    internal fun evictionsToFree(
        copies: List<GameCopy>,
        bytes: Long,
    ): List<GameCopy> {
        var remaining = bytes
        // A BIOS has the date of the last game that used it, and goes after that game.
        val order = compareBy<GameCopy>({ it.lastPlayed }, { ArcadeBios.isBios(it.file.name) })
        return copies.sortedWith(order).takeWhile { copy ->
            (remaining > 0L).also { remaining -= copy.size }
        }
    }

    private fun cacheFolders(appContext: Context) =
        sequenceOf(
            File(appContext.cacheDir, StorageAccessFrameworkProvider.SAF_CACHE_SUBFOLDER),
            File(appContext.cacheDir, LocalStorageProvider.LOCAL_STORAGE_CACHE_SUBFOLDER),
            File(appContext.cacheDir, CiaGameFiles.CACHE_SUBFOLDER),
            File(appContext.cacheDir, JoinedChds.CACHE_SUBFOLDER),
        )

    private fun gameCopies(appContext: Context): List<GameCopy> =
        cacheFolders(appContext)
            .flatMap { it.walkBottomUp() }
            .filter { it.isFile && !isTemporary(it) }
            .map { GameCopy(it, it.length(), it.lastModified()) }
            .toList()

    /** Temporary files nothing has written to for a while belong to a launch that was interrupted. */
    private fun deleteAbandonedCopies(appContext: Context) {
        val cutoff = System.currentTimeMillis() - ABANDONED_AFTER_MS
        cacheFolders(appContext)
            .flatMap { it.walkBottomUp() }
            .filter { it.isFile && isTemporary(it) && it.lastModified() < cutoff }
            .forEach { it.delete() }
    }

    private fun isTemporary(file: File) =
        file.name.endsWith(GameFileCache.PARTIAL_SUFFIX) || file.name.endsWith(ArchiveExtractor.TEMP_FILE_SUFFIX)

    private fun delete(
        appContext: Context,
        copy: GameCopy,
    ) {
        if (copy.file.delete()) {
            Timber.i("Cache file deleted ${copy.file.name}, size: ${printSize(appContext, copy.size)}")
        } else {
            Timber.w("Could not delete cache file ${copy.file.name}")
        }
    }

    private fun printSize(
        appContext: Context,
        size: Long,
    ): String {
        return Formatter.formatFileSize(appContext, size)
    }
}
