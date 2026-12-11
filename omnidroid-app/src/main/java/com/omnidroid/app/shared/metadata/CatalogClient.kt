package com.omnidroid.app.shared.metadata

import com.omnidroid.lib.library.metadata.catalog.CompactBatch
import com.omnidroid.lib.library.metadata.catalog.CompactChanges
import com.omnidroid.lib.library.metadata.catalog.CompactItem
import com.omnidroid.lib.library.metadata.catalog.CompactResponse
import com.omnidroid.lib.library.metadata.catalog.CompactSearch
import com.omnidroid.lib.library.metadata.catalog.CompactSelect
import com.omnidroid.lib.library.metadata.catalog.DetailsResponse
import com.omnidroid.lib.library.metadata.catalog.SearchResponse
import com.omnidroid.lib.library.metadata.catalog.SelectResponse
import com.omnidroid.lib.library.metadata.catalog.SeenReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

class CatalogUnavailable(
    val retryAt: Long,
) : IOException("Metadata service temporarily unavailable")

/** Client for the compact v2 catalog API. Requests never carry an account or device identifier. */
@Singleton
class CatalogClient internal constructor(
    private val settings: MetadataSettings,
    private val client: OkHttpClient,
    private val baseUrl: String,
) {
    @Inject
    constructor(settings: MetadataSettings) : this(settings, defaultClient(), settings.baseUrl)

    /** Local storage format for lookups (complete records, defaults included). */
    val json =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
        }

    /** Wire format: omits nulls and defaults so requests stay small. */
    @OptIn(ExperimentalSerializationApi::class)
    private val wire =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = false
            explicitNulls = false
        }

    suspend fun resolve(items: List<CompactItem>): CompactResponse =
        wire.decodeFromString(post("resolve", wire.encodeToString(CompactBatch(items))))

    suspend fun search(item: CompactItem): SearchResponse =
        wire.decodeFromString(post("search", wire.encodeToString(CompactSearch(item))))

    /** Records a fix-match choice with the game's original scan names; returns the chosen game with its catalog ID. */
    suspend fun select(
        item: CompactItem,
        providerGameId: String,
        provider: String?,
    ): SelectResponse =
        wire.decodeFromString(
            post("select", wire.encodeToString(CompactSelect(item, providerGameId, provider?.takeIf { it != "igdb" }))),
        )

    /** Details by catalog ID only. Returns null when the server no longer knows the game. */
    suspend fun details(
        catalogId: String,
        refresh: Boolean = false,
    ): DetailsResponse? =
        withContext(Dispatchers.IO) {
            requireConfigured()
            val url = "$baseUrl/api/v2/metadata/game/$catalogId" + if (refresh) "?refresh=1" else ""
            client.newCall(get(url)).execute().use { response ->
                if (response.code == 404) return@withContext null
                check(response)
                wire.decodeFromString<DetailsResponse>(readBody(response.body ?: throw IOException("Empty catalog response")))
            }
        }

    /** Anonymous unique-install report: catalog IDs only. */
    suspend fun seen(ids: List<String>) {
        post("seen", wire.encodeToString(SeenReport(ids)), expectBody = false)
    }

    suspend fun changes(after: Long): CompactChanges =
        withContext(Dispatchers.IO) {
            requireConfigured()
            client.newCall(get("$baseUrl/api/v2/metadata/changes?after=$after")).execute().use { response ->
                check(response)
                wire.decodeFromString(readBody(response.body ?: throw IOException("Empty catalog response")))
            }
        }

    private suspend fun post(
        path: String,
        payload: String,
        expectBody: Boolean = true,
    ): String =
        withContext(Dispatchers.IO) {
            requireConfigured()
            val request =
                Request
                    .Builder()
                    .url("$baseUrl/api/v2/metadata/$path")
                    .header("Accept", "application/json")
                    .header("User-Agent", USER_AGENT)
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .build()
            client.newCall(request).execute().use { response ->
                check(response)
                if (!expectBody) return@use ""
                readBody(response.body ?: throw CatalogUnavailable(System.currentTimeMillis() + 60_000))
            }
        }

    private fun get(url: String) =
        Request
            .Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

    private fun requireConfigured() {
        if (!settings.configured) throw CatalogUnavailable(System.currentTimeMillis() + 3_600_000)
    }

    private fun check(response: Response) {
        if (response.isSuccessful) return
        val seconds = response.header("Retry-After")?.toLongOrNull()?.coerceIn(30, 86_400) ?: 60
        throw CatalogUnavailable(System.currentTimeMillis() + seconds * 1000)
    }

    private fun readBody(body: ResponseBody): String {
        if (body.contentLength() > 2_000_000) throw IOException("Oversized metadata response")
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        body.byteStream().use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size() + count > 2_000_000) throw IOException("Oversized metadata response")
                output.write(buffer, 0, count)
            }
        }
        return output.toString("UTF-8")
    }

    companion object {
        private const val USER_AGENT = "Omnidroid-metadata/2"

        private fun defaultClient() =
            OkHttpClient
                .Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .callTimeout(100, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
    }
}
