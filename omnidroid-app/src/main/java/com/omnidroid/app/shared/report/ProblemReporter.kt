package com.omnidroid.app.shared.report

import com.omnidroid.BuildConfig
import com.omnidroid.app.shared.metadata.MetadataSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/** Sends a [ProblemReport] to the Omnidroid website, only ever when the player taps Send. */
class ProblemReporter internal constructor(
    private val client: OkHttpClient,
    private val baseUrl: String,
) {
    @Inject
    constructor(settings: MetadataSettings) : this(
        OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).followRedirects(false).build(),
        settings.baseUrl,
    )

    @Serializable
    private data class Receipt(
        val id: String,
    )

    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

    /** @return the code that finds this report again. */
    suspend fun send(report: ProblemReport): String =
        withContext(Dispatchers.IO) {
            val request =
                Request
                    .Builder()
                    .url("$baseUrl/api/reports")
                    .header("User-Agent", "Omnidroid/${BuildConfig.VERSION_NAME}")
                    .post(json.encodeToString(report).toRequestBody("application/json".toMediaType()))
                    .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("The website answered ${response.code}")
                json.decodeFromString<Receipt>(response.body?.string().orEmpty()).id
            }
        }
}
