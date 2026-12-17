package com.omnidroid.app.shared.covers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.LruCache
import com.omnidroid.lib.library.db.dao.CatalogDao
import com.omnidroid.lib.library.db.entity.ArtworkAttempt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * On-disk processed cover cache: grid WebP (JPEG fallback), 300 MB LRU.
 * Detail tier is generated lazily when requested.
 */
class CoverCacheStore(
    private val context: Context,
    private val httpClient: OkHttpClient = defaultClient(),
) {
    enum class Tier { GRID, DETAIL }

    private val root = File(context.filesDir, COVER_CACHE_DIR).also { it.mkdirs() }
    private val metaMutex = Mutex()
    private val negativeCache = LruCache<String, Long>(512)
    private val failureKinds = LruCache<String, String>(512)
    private val sourceLocks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
    private val downloads = Semaphore(4)
    private val estimatedBytes =
        java.util.concurrent.atomic
            .AtomicLong(-1)

    @Volatile private var attempts: CatalogDao? = null

    fun attachAttempts(dao: CatalogDao) {
        attempts = dao
    }

    suspend fun failure(url: String): ArtworkAttempt? {
        val stored = attempts?.attempt(url)
        if (stored != null) return stored.takeIf { it.retryAt > System.currentTimeMillis() }
        val until = negativeCache.get(url) ?: return null
        return if (until >
            System.currentTimeMillis()
        ) {
            ArtworkAttempt(url, failureKinds.get(url) ?: "retry", until)
        } else {
            null
        }
    }

    private suspend fun failed(
        url: String,
        state: String,
        delay: Long,
    ) {
        val until = System.currentTimeMillis() + delay
        negativeCache.put(url, until)
        failureKinds.put(url, state)
        attempts?.putAttempt(ArtworkAttempt(url, state, until))
    }

    private val prefs =
        context.getSharedPreferences(TELEMETRY_PREFS, Context.MODE_PRIVATE)

    @Volatile
    var lastEviction: EvictionStats? = null
        private set

    data class EvictionStats(
        val evictedFiles: Int,
        val evictedBytes: Long,
        val bytesAfter: Long,
        val atMs: Long = System.currentTimeMillis(),
    )

    fun evictionTotals(): Pair<Int, Long> {
        val files = prefs.getInt(KEY_EVICTED_FILES, 0)
        val bytes = prefs.getLong(KEY_EVICTED_BYTES, 0L)
        return files to bytes
    }

    /** Deletes every prepared cover of [gameId] and forgets failed downloads, so they are fetched again. */
    fun clearGame(gameId: Int) {
        File(root, gameId.toString()).deleteRecursively()
        knownFiles.keys.removeIf { key -> Tier.values().any { key.startsWith("${it.name}|$gameId|") } }
        negativeCache.evictAll()
        failureKinds.evictAll()
        estimatedBytes.set(-1)
    }

    fun gridFile(
        gameId: Int,
        sourceUrl: String,
    ): File? = existingFile(gameId, sourceUrl, Tier.GRID)

    fun detailFile(
        gameId: Int,
        sourceUrl: String,
    ): File? = existingFile(gameId, sourceUrl, Tier.DETAIL)

    fun preferredCoverFile(
        gameId: Int,
        sourceUrl: String?,
        tier: Tier = Tier.GRID,
    ): File? {
        if (sourceUrl.isNullOrBlank()) return null
        return existingFile(gameId, sourceUrl, tier)
    }

    suspend fun ensureGrid(
        gameId: Int,
        sourceUrl: String,
    ): File? = ensure(gameId, sourceUrl, Tier.GRID)

    suspend fun ensureDetail(
        gameId: Int,
        sourceUrl: String,
    ): File? {
        ensure(gameId, sourceUrl, Tier.GRID)
        return ensure(gameId, sourceUrl, Tier.DETAIL)
    }

    private fun existingFile(
        gameId: Int,
        sourceUrl: String,
        tier: Tier,
    ): File? {
        // Grid cells look their cover up while composing on the main thread; remember files already
        // found so scrolling back over them skips the hash and the stat calls.
        val memoKey = "${tier.name}|$gameId|$sourceUrl"
        knownFiles[memoKey]?.let {
            touch(it)
            return it
        }
        val base = cacheBase(gameId, sourceUrl, tier)
        val webp = File("$base.webp")
        if (webp.isFile && webp.length() > 0L) {
            knownFiles[memoKey] = webp
            touch(webp)
            return webp
        }
        val jpeg = File("$base.jpg")
        if (jpeg.isFile && jpeg.length() > 0L) {
            knownFiles[memoKey] = jpeg
            touch(jpeg)
            return jpeg
        }
        return null
    }

    private val knownFiles = java.util.concurrent.ConcurrentHashMap<String, File>()

    private suspend fun ensure(
        gameId: Int,
        sourceUrl: String,
        tier: Tier,
    ): File? =
        withContext(Dispatchers.IO) {
            sourceLocks.getOrPut(sourceUrl) { Mutex() }.withLock {
                existingFile(gameId, sourceUrl, tier)?.let { return@withContext it }
                if (!CoverUtils.isAllowedRemoteCoverUrl(sourceUrl)) return@withContext null
                if (failure(sourceUrl) != null) {
                    return@withContext null
                }

                val bytes =
                    try {
                        downloads.withPermit { download(sourceUrl) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.w(error, "Cover download failed")
                        failed(sourceUrl, "retry", 60_000)
                        return@withContext null
                    }
                if (bytes == null) {
                    return@withContext null
                }

                val maxEdge = if (tier == Tier.GRID) GRID_MAX_EDGE else DETAIL_MAX_EDGE
                val bitmap =
                    decodeScaled(bytes, maxEdge) ?: run {
                        File(root, "sources/${sha1(sourceUrl)}.source").delete()
                        failed(sourceUrl, "retry", 3_600_000)
                        return@withContext null
                    }
                try {
                    val base = cacheBase(gameId, sourceUrl, tier)
                    File(base).parentFile?.mkdirs()
                    val encoded = encode(bitmap, base)
                    if (encoded == null) failed(sourceUrl, "retry", 60_000)
                    if (encoded != null && estimatedBytes.get() >= 0) estimatedBytes.addAndGet(encoded.length())
                    metaMutex.withLock { evictIfNeeded() }
                    encoded
                } finally {
                    bitmap.recycle()
                }
            }
        }

    private suspend fun download(url: String): ByteArray? {
        val source = File(root, "sources/${sha1(url)}.source")
        if (source.isFile && source.length() in 1..MAX_DOWNLOAD_BYTES.toLong()) {
            touch(source)
            return source.readBytes()
        }
        val request =
            Request
                .Builder()
                .url(url)
                .get()
                .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val missing = response.code == 404 || response.code == 410
                val retry =
                    response
                        .header("Retry-After")
                        ?.toLongOrNull()
                        ?.coerceIn(10, 3600)
                        ?.times(1000) ?: 60_000L
                failed(url, if (missing) "missing" else "retry", if (missing) NEGATIVE_TTL_MS else retry)
                return null
            }
            val body =
                response.body ?: run {
                    failed(url, "retry", 60_000)
                    return null
                }
            val type = body.contentType()?.toString().orEmpty()
            if (type.isNotBlank() && !type.startsWith("image/") && !type.contains("octet-stream")) {
                failed(url, "retry", 3_600_000)
                return null
            }
            val bytes =
                body.byteStream().use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (output.size() <= MAX_DOWNLOAD_BYTES) {
                        val count = input.read(buffer, 0, minOf(buffer.size, MAX_DOWNLOAD_BYTES + 1 - output.size()))
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
            if (bytes.isEmpty() || bytes.size > MAX_DOWNLOAD_BYTES) {
                failed(url, "retry", 3_600_000)
                return null
            }
            source.parentFile?.mkdirs()
            val tmp = File("${source.path}.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(source)) tmp.delete()
            if (source.exists() && estimatedBytes.get() >= 0) estimatedBytes.addAndGet(source.length())
            return bytes
        }
    }

    private fun decodeScaled(
        bytes: ByteArray,
        maxEdge: Int,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample =
            max(1, max(bounds.outWidth, bounds.outHeight) / maxEdge).let { s ->
                Integer.highestOneBit(s).coerceAtLeast(1)
            }
        val opts =
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        val longest = max(bitmap.width, bitmap.height)
        if (longest > maxEdge) {
            val scale = maxEdge.toFloat() / longest
            val w = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val h = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
            if (scaled !== bitmap) bitmap.recycle()
            bitmap = scaled
        }
        return bitmap
    }

    private fun encode(
        bitmap: Bitmap,
        basePathWithoutExt: String,
    ): File? {
        val tmp = File("$basePathWithoutExt.tmp")
        val started = System.nanoTime()
        val webpOk =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching {
                    FileOutputStream(tmp).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, WEBP_QUALITY, out)
                    }
                }.getOrDefault(false)
            } else {
                @Suppress("DEPRECATION")
                runCatching {
                    FileOutputStream(tmp).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.WEBP, WEBP_QUALITY, out)
                    }
                }.getOrDefault(false)
            }
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
        if (webpOk && tmp.length() > 0L && elapsedMs <= WEBP_SLOW_MS) {
            val dest = File("$basePathWithoutExt.webp")
            if (tmp.renameTo(dest)) {
                return dest
            }
        }
        tmp.delete()
        val jpegTmp = File("$basePathWithoutExt.jpg.tmp")
        val jpegOk =
            runCatching {
                FileOutputStream(jpegTmp).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                }
            }.getOrDefault(false)
        if (!jpegOk || jpegTmp.length() <= 0L) {
            jpegTmp.delete()
            return null
        }
        val dest = File("$basePathWithoutExt.jpg")
        return if (jpegTmp.renameTo(dest)) {
            dest
        } else {
            jpegTmp.delete()
            null
        }
    }

    private fun cacheBase(
        gameId: Int,
        sourceUrl: String,
        tier: Tier,
    ): String {
        val hash = sha1(sourceUrl)
        val tierName = if (tier == Tier.GRID) "grid" else "detail"
        return File(root, "$gameId/${hash}_v${SETTINGS_VERSION}_$tierName").absolutePath
    }

    private fun touch(file: File) {
        // Every cover lookup lands here while scrolling; LRU eviction only needs a coarse access
        // time, so write the marker at most once per TOUCH_INTERVAL_MS per file.
        val now = System.currentTimeMillis()
        val last = lastTouched[file.path]
        if (last != null && now - last < TOUCH_INTERVAL_MS) return
        lastTouched[file.path] = now
        // The image timestamp is its content version in Coil's cache key, not its LRU age.
        val marker = accessMarker(file)
        runCatching {
            if (!marker.setLastModified(now)) marker.createNewFile()
        }
    }

    private val lastTouched = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun accessMarker(file: File): File = File("${file.path}.access")

    private fun evictIfNeeded() {
        // Do not walk the entire cache after every cover in a large library scan.
        if (estimatedBytes.get() in 0..MAX_CACHE_BYTES) return
        val files =
            root
                .walkTopDown()
                .filter { it.isFile && it.extension in setOf("webp", "jpg", "source") }
                .sortedBy { maxOf(it.lastModified(), accessMarker(it).lastModified()) }
                .toList()
        var total = files.sumOf { it.length() }
        estimatedBytes.set(total)
        if (total <= MAX_CACHE_BYTES) return
        var index = 0
        var evictedFiles = 0
        var evictedBytes = 0L
        while (total > MAX_CACHE_BYTES && index < files.size) {
            val file = files[index++]
            val size = file.length()
            if (file.delete()) {
                accessMarker(file).delete()
                total -= size
                evictedFiles++
                evictedBytes += size
            }
        }
        if (evictedFiles > 0) {
            estimatedBytes.set(total)
            knownFiles.clear()
            val stats = EvictionStats(evictedFiles, evictedBytes, total)
            lastEviction = stats
            prefs
                .edit()
                .putInt(KEY_EVICTED_FILES, prefs.getInt(KEY_EVICTED_FILES, 0) + evictedFiles)
                .putLong(KEY_EVICTED_BYTES, prefs.getLong(KEY_EVICTED_BYTES, 0L) + evictedBytes)
                .apply()
            Timber.i(
                "Cover cache eviction: removed %d files (%d bytes), cache now %d bytes",
                evictedFiles,
                evictedBytes,
                total,
            )
        }
    }

    private fun sha1(value: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
        return digest.digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val COVER_CACHE_DIR = "cover_cache"
        const val SETTINGS_VERSION = 3
        const val GRID_MAX_EDGE = 480
        private const val TOUCH_INTERVAL_MS = 10 * 60 * 1000L
        const val DETAIL_MAX_EDGE = 768
        const val WEBP_QUALITY = 85
        const val JPEG_QUALITY = 90
        const val WEBP_SLOW_MS = 250L
        const val MAX_CACHE_BYTES = 300L * 1024L * 1024L
        const val MAX_DOWNLOAD_BYTES = 8 * 1024 * 1024
        const val NEGATIVE_TTL_MS = 7L * 24L * 60L * 60L * 1000L
        private const val TELEMETRY_PREFS = "cover_cache_telemetry"
        private const val KEY_EVICTED_FILES = "evicted_files"
        private const val KEY_EVICTED_BYTES = "evicted_bytes"

        private fun defaultClient(): OkHttpClient =
            OkHttpClient
                .Builder()
                .addInterceptor(SecureCoverInterceptor)
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
    }
}
