package com.omnidroid.lib.ra

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLDecoder

/**
 * Recognises rcheevos' `awardachievement` requests and their answers as they pass through the
 * host HTTP bridge, so the app learns which unlocks the server accepted without changing the
 * native module.
 */
object RaAwardRequests {
    data class Award(
        val username: String,
        val achievementId: Int,
        val hardcore: Boolean,
        val gameHash: String,
    )

    private val json = Json { ignoreUnknownKeys = true }

    /** The award in a request, from its form body or URL query, or null for any other request. */
    fun parseRequest(
        url: String,
        postData: String?,
    ): Award? {
        val params = formParams(url.substringAfter('?', "")) + formParams(postData.orEmpty())
        if (params["r"] != "awardachievement") return null
        val id = params["a"]?.toIntOrNull() ?: return null
        return Award(
            username = params["u"].orEmpty(),
            achievementId = id,
            hardcore = params["h"] == "1",
            gameHash = params["m"].orEmpty(),
        )
    }

    /**
     * Whether the server accepted the award. rcheevos treats "User already has ..." as success too,
     * since the unlock is on the server either way.
     */
    fun parseResponse(
        httpStatus: Int,
        body: ByteArray,
    ): Pair<Boolean, String?> {
        if (httpStatus != 200) return false to "HTTP $httpStatus"
        val obj =
            runCatching { json.parseToJsonElement(body.decodeToString()) as? JsonObject }.getOrNull()
                ?: return false to "Unreadable response"
        val success = obj["Success"]?.jsonPrimitive?.booleanOrNull == true
        val error = obj["Error"]?.jsonPrimitive?.contentOrNull
        if (success) return true to null
        if (error != null && error.startsWith("User already has", ignoreCase = true)) return true to null
        return false to (error ?: "Rejected")
    }

    private fun formParams(raw: String): Map<String, String> =
        raw
            .split('&')
            .filter { it.isNotEmpty() }
            .associate { pair ->
                val key = pair.substringBefore('=')
                val value = pair.substringAfter('=', "")
                decode(key) to decode(value)
            }

    private fun decode(value: String): String = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
}
