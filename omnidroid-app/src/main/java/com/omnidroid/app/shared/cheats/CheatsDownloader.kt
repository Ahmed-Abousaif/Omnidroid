package com.omnidroid.app.shared.cheats

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The user chooses the region/revision before importing. Imported codes are always disabled. */
class CheatsDownloader {
    private val client = OkHttpClient.Builder().callTimeout(25, TimeUnit.SECONDS).build()

    suspend fun find(
        folder: String,
        query: String,
    ): List<String> =
        withContext(Dispatchers.IO) {
            val url =
                "https://api.github.com/repos/libretro/libretro-database/git/trees/"
                    .toHttpUrl()
                    .newBuilder()
                    .addPathSegments("master:cht/$folder")
                    .build()
            val tree = Json.parseToJsonElement(fetch(url.toString())).jsonObject
            if (tree["truncated"]?.jsonPrimitive?.booleanOrNull == true) throw IOException("Cheat index is incomplete")
            val files = tree["tree"]
                ?.jsonArray
                .orEmpty()
                .mapNotNull { it.jsonObject["path"]?.jsonPrimitive?.content }
            matchFiles(files, query)
        }

    companion object {
        /** Search the full title first. Only fall back to the plain title when that finds nothing. */
        internal fun matchFiles(files: List<String>, gameName: String): List<String> {
            val fullName = gameName.trim()
            if (fullName.length < 2) return emptyList()
            val candidates = files.filter { it.endsWith(".cht") }
            fun search(name: String): List<String> =
                candidates.filter { it.removeSuffix(".cht").contains(name, ignoreCase = true) }
                    .sortedWith(compareBy({ !it.removeSuffix(".cht").equals(name, ignoreCase = true) }, { it }))
                    .take(100)

            val fullMatches = search(fullName)
            if (fullMatches.isNotEmpty()) return fullMatches
            var plainName = fullName
            val parentheses = Regex("\\([^()]*\\)")
            while (parentheses.containsMatchIn(plainName)) plainName = plainName.replace(parentheses, " ")
            plainName = plainName.replace(Regex("\\s+"), " ").trim()
            return if (plainName.length >= 2 && plainName != fullName) search(plainName) else emptyList()
        }
    }

    suspend fun download(
        folder: String,
        name: String,
    ): List<Cheat> =
        withContext(Dispatchers.IO) {
            val url =
                "https://raw.githubusercontent.com/libretro/libretro-database/master/cht/"
                    .toHttpUrl()
                    .newBuilder()
                    .addPathSegment(folder)
                    .addPathSegment(name)
                    .build()
            ChtParser.parse(fetch(url.toString())).also { if (it.isEmpty()) throw IOException("No codes in this file") }
        }

    private fun fetch(url: String): String {
        client
            .newCall(
                Request
                    .Builder()
                    .url(url)
                    .header("User-Agent", "Omnidroid")
                    .build(),
            ).execute()
            .use { response ->
                if (!response.isSuccessful) throw IOException("Cheat download failed (HTTP ${response.code})")
                val body = response.body ?: throw IOException("Empty response")
                val bytes = body.byteStream().use { it.readNBytesCompat(4 * 1024 * 1024) }
                return bytes.toString(Charsets.UTF_8)
            }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = read(buffer)
            if (n < 0) break
            if (out.size() + n > limit) throw IOException("Cheat file is too large")
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }
}
