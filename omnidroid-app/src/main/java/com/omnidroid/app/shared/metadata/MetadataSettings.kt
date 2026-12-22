package com.omnidroid.app.shared.metadata

import android.content.Context
import com.omnidroid.BuildConfig
import com.omnidroid.lib.core.BackgroundDownloads
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MetadataSettings
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val prefs get() = SharedPreferencesHelper.getSharedPreferences(context)
        val wifiOnly get() = BackgroundDownloads.onlyOnWifi(context)
        val baseUrl get() = BuildConfig.METADATA_BASE_URL.trimEnd('/')
        val configured get() = baseUrl.startsWith("https://")
        var catalogRevision: Long
            get() = prefs.getLong("metadata_catalog_revision", 0)
            set(value) {
                prefs.edit().putLong("metadata_catalog_revision", value).apply()
            }
        var cursor: Int
            get() = prefs.getInt("metadata_enrichment_cursor", 0)
            set(value) {
                prefs.edit().putInt("metadata_enrichment_cursor", value).apply()
            }

        /** Some covers failed in the current pass over the library, so it has to run again. */
        var coversLeft: Boolean
            get() = prefs.getBoolean("metadata_covers_left", false)
            set(value) {
                prefs.edit().putBoolean("metadata_covers_left", value).apply()
            }

        /** Consoles whose saved titles were compared with the stricter title matching. */
        var recheckedSystems: Set<String>
            get() = prefs.getStringSet("metadata_rechecked_systems", null).orEmpty().toSet()
            set(value) {
                prefs.edit().putStringSet("metadata_rechecked_systems", value).apply()
            }
    }
