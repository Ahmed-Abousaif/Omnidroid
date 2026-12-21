package com.omnidroid.lib.core

import android.content.Context
import android.content.SharedPreferences

/**
 * Remembers how large each game database was when it was imported. Every database is merged into
 * one shared SQLite file, so its own size is only known while its downloaded file still exists.
 */
object SliceSizeStore {
    private const val PREFERENCES = "omnidroid_slice_sizes"

    private fun preferences(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun record(
        context: Context,
        sliceId: String,
        bytes: Long,
    ) {
        if (bytes <= 0L) return
        preferences(context).edit().putLong(sliceId, bytes).apply()
    }

    /** The recorded size, or null for a database imported before sizes were recorded. */
    fun get(
        context: Context,
        sliceId: String,
    ): Long? = preferences(context).getLong(sliceId, -1L).takeIf { it > 0L }
}
