package com.omnidroid.lib.backend.switch_backend

import android.content.Context
import java.io.File

/** Checks `prod.keys` files, which list one `name = hexadecimal value` per line. */
object SwitchKeys {
    enum class Check { VALID, TITLE_KEYS, NOT_KEYS }

    const val MAX_BYTES = 1024 * 1024

    /** Every Switch game file is opened with this key, so nothing runs without it. */
    private const val HEADER_KEY = "header_key"
    private const val HEADER_KEY_LENGTH = 64

    private val titleId = Regex("[0-9a-f]{32}")
    private val hex = Regex("[0-9a-f]+")

    fun file(context: Context): File = File(context.filesDir, "switch/keys/prod.keys")

    fun isInstalled(context: Context): Boolean {
        val file = file(context)
        return file.length() in 1..MAX_BYTES && runCatching { check(file.readText()) }.getOrNull() == Check.VALID
    }

    fun check(contents: String): Check {
        val keys =
            contents
                .lineSequence()
                .map { it.substringBefore('#').substringBefore(';') }
                .filter { '=' in it }
                .associate { it.substringBefore('=').trim().lowercase() to it.substringAfter('=').trim().lowercase() }
                .filterValues { it.matches(hex) }
        return when {
            keys[HEADER_KEY]?.length == HEADER_KEY_LENGTH -> Check.VALID
            keys.isNotEmpty() && keys.keys.all { it.matches(titleId) } -> Check.TITLE_KEYS
            else -> Check.NOT_KEYS
        }
    }
}
