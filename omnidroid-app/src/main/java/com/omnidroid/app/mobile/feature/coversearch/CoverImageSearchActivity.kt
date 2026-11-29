package com.omnidroid.app.mobile.feature.coversearch

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.ViewGroup
import android.webkit.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import coil.compose.AsyncImage
import com.omnidroid.R
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.mobile.shared.compose.dialog.*
import com.omnidroid.app.mobile.shared.compose.ui.AppTheme
import com.omnidroid.app.shared.covers.CustomCoverManager
import com.omnidroid.common.kotlin.serializable
import com.omnidroid.lib.android.RetrogradeComponentActivity
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** General image search is isolated from the automatic cover fetcher's trusted-source policy. */
class CoverImageSearchActivity : RetrogradeComponentActivity() {
    private var web: WebView? = null
    private var preview by mutableStateOf<File?>(null)
    private var busy by mutableStateOf(false)
    private var message by mutableStateOf<String?>(null)
    private lateinit var game: Game
    private var download: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        game = intent.serializable<Game>(EXTRA_GAME) ?: run {
            finish()
            return
        }
        setContent {
            AppTheme {
                var query by remember {
                    mutableStateOf(
                        intent.getStringExtra(EXTRA_QUERY) ?: "${game.displayName} box art",
                    )
                }
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .systemBarsPadding()
                            .imePadding()
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OmnidroidDialogTextField(
                                query,
                                { query = it },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                label = { Text(stringResource(R.string.cover_online_query)) },
                            )
                            OmnidroidDialogButton(onClick = {
                                search(query)
                            }, enabled = query.isNotBlank()) { Text(stringResource(R.string.cheats_search)) }
                            OmnidroidDialogButton(onClick = {
                                finish()
                            }, role = DialogActionRole.Alternative) { Text(stringResource(R.string.cancel)) }
                        }
                        Text(stringResource(R.string.cover_online_hint), style = MaterialTheme.typography.bodySmall)
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        message?.let {
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        AndroidView(modifier = Modifier.fillMaxWidth().weight(1f), factory = { context ->
                            WebView(context).also { view ->
                                web = view
                                view.settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    setSupportMultipleWindows(false)
                                }
                                view.webViewClient =
                                    object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView,
                                            request: WebResourceRequest,
                                        ): Boolean = request.url.scheme != "https"

                                        override fun onReceivedError(
                                            view: WebView,
                                            request: WebResourceRequest,
                                            error: WebResourceError,
                                        ) {
                                            if (request.isForMainFrame) {
                                                message =
                                                    getString(R.string.cover_online_load_failed)
                                            }
                                        }
                                    }
                                view.setOnLongClickListener {
                                    val hit = view.hitTestResult
                                    if (!busy &&
                                        hit.type in
                                        setOf(
                                            WebView.HitTestResult.IMAGE_TYPE,
                                            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE,
                                        ) &&
                                        !hit.extra.isNullOrBlank()
                                    ) {
                                        preparePreview(hit.extra!!)
                                        true
                                    } else {
                                        false
                                    }
                                }
                                if (savedInstanceState != null) view.restoreState(savedInstanceState) else search(query)
                            }
                        })
                    }
                    preview?.let { file ->
                        OmnidroidDialog(
                            onDismissRequest = { clearPreview() },
                            title = { Text(stringResource(R.string.cover_online_use_title)) },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AsyncImage(
                                        file,
                                        contentDescription = game.displayName,
                                        modifier = Modifier.fillMaxWidth().height(180.dp),
                                        contentScale = ContentScale.Fit,
                                    )
                                    Text(
                                        stringResource(R.string.cover_online_cover_only),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                }
                            },
                            confirmButton = {
                                OmnidroidDialogButton(onClick = {
                                    applyCover(file)
                                }, enabled = !busy) { Text(stringResource(R.string.cover_online_use)) }
                            },
                            dismissButton = {
                                OmnidroidDialogButton(
                                    onClick = { clearPreview() },
                                    enabled = !busy,
                                ) { Text(stringResource(R.string.cancel)) }
                            },
                        )
                    }
                }
            }
        }
    }

    private fun search(query: String) {
        message = null
        web?.loadUrl(
            Uri
                .parse("https://www.google.com/search")
                .buildUpon()
                .appendQueryParameter("tbm", "isch")
                .appendQueryParameter("q", query.trim())
                .build()
                .toString(),
        )
    }

    private fun preparePreview(source: String) {
        busy = true
        message = null
        download =
            lifecycleScope.launch {
                try {
                    preview =
                        withContext(Dispatchers.IO) {
                            val bytes = OnlineCoverDownload.fetch(source)
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                            check(
                                bounds.outWidth > 0 &&
                                    bounds.outHeight > 0 &&
                                    bounds.outWidth.toLong() * bounds.outHeight <= 40_000_000L,
                            )
                            File.createTempFile("online-cover-", ".img", cacheDir).apply { writeBytes(bytes) }
                        }
                } catch (
                    cancelled: CancellationException,
                ) {
                    throw cancelled
                } catch (
                    _: Exception,
                ) {
                    message = getString(R.string.cover_online_download_failed)
                } finally {
                    busy = false
                }
            }
    }

    private fun applyCover(file: File) {
        busy = true
        lifecycleScope.launch {
            try {
                val path =
                    CustomCoverManager(
                        this@CoverImageSearchActivity,
                    ).saveCustomCover(game.id, Uri.fromFile(file))
                val dao = (application as OmnidroidApplication).retrogradeDb.gameDao()
                val current = dao.selectById(game.id) ?: throw IOException("Game is no longer in the library")
                dao.update(current.copy(customCoverPath = path, customCoverOrigin = "user"))
                setResult(RESULT_OK)
                finish()
            } catch (
                cancelled: CancellationException,
            ) {
                throw cancelled
            } catch (
                _: Exception,
            ) {
                message = getString(R.string.game_custom_thumbnail_error)
            } finally {
                busy = false
            }
        }
    }

    private fun clearPreview() {
        preview?.delete()
        preview = null
        message = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        web?.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        web?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
    }

    override fun onDestroy() {
        download?.cancel()
        clearPreview()
        web?.let {
            it.stopLoading()
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
        web = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_GAME = "online_cover_game"
        const val EXTRA_QUERY = "online_cover_query"

        fun intent(
            context: android.content.Context,
            game: Game,
            query: String,
        ) = Intent(
            context,
            CoverImageSearchActivity::class.java,
        ).putExtra(EXTRA_GAME, game).putExtra(EXTRA_QUERY, query)
    }
}

internal object OnlineCoverDownload {
    private const val LIMIT = 10 * 1024 * 1024
    private val client =
        OkHttpClient
            .Builder()
            .callTimeout(30, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .build()

    fun fetch(
        source: String,
        client: OkHttpClient = this.client,
    ): ByteArray {
        val bytes = download(source, client)
        val signatures = listOf(
            byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a),
            byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte()),
            "GIF87a".toByteArray(), "GIF89a".toByteArray(), "BM".toByteArray(),
        )
        val recognized = signatures.any { signature -> bytes.size >= signature.size && bytes.copyOfRange(0, signature.size).contentEquals(signature) } ||
            (bytes.size >= 12 && bytes.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()) && bytes.copyOfRange(8, 12).contentEquals("WEBP".toByteArray()))
        if (!recognized) throw IOException("Unsupported image format")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 ||
            bounds.outHeight <= 0 ||
            bounds.outWidth.toLong() * bounds.outHeight > 40_000_000L
        ) {
            throw IOException("Unsupported or oversized image")
        }
        return bytes
    }

    private fun download(
        source: String,
        client: OkHttpClient,
    ): ByteArray {
        if (source.startsWith("data:image/")) {
            if (source.length > LIMIT * 4 / 3 + 256 ||
                !source.substringBefore(',').endsWith(";base64")
            ) {
                throw IOException("Invalid inline image")
            }
            return Base64.decode(source.substringAfter(','), Base64.DEFAULT).also {
                if (it.size >
                    LIMIT
                ) {
                    throw IOException("Image too large")
                }
            }
        }
        require(Uri.parse(source).scheme == "https")
        client.newCall(Request.Builder().url(source).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Image unavailable")
            val body = response.body ?: throw IOException("Empty image")
            if (body.contentLength() > LIMIT) throw IOException("Image too large")
            val output = ByteArrayOutputStream()
            body.byteStream().use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (output.size() + n > LIMIT) throw IOException("Image too large")
                    output.write(buffer, 0, n)
                }
            }
            return output.toByteArray()
        }
    }
}
