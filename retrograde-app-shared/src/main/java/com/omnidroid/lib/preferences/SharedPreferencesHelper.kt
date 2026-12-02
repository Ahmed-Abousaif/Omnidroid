package com.omnidroid.lib.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import com.frybits.harmony.getHarmonySharedPreferences
import com.omnidroid.common.preferences.SharedPreferencesDataStore

object SharedPreferencesHelper {
    fun getSharedPreferences(context: Context): SharedPreferences =
        context.getHarmonySharedPreferences("harmony_options")

    fun getSharedPreferencesDataStore(context: Context): SharedPreferencesDataStore =
        SharedPreferencesDataStore(getSharedPreferences(context))

    fun getSaveStoragePreferences(context: Context): SharedPreferences {
        val prefs = getSharedPreferences(context)
        if (!prefs.getBoolean(SAVE_STORAGE_PREFS_MIGRATED, false)) {
            synchronized(this) {
                if (!prefs.getBoolean(SAVE_STORAGE_PREFS_MIGRATED, false)) {
                    val legacy = PreferenceManager.getDefaultSharedPreferences(context)
                    val editor = prefs.edit()
                    legacy.getString(CUSTOM_SAVES_FOLDER, null)?.let { editor.putString(CUSTOM_SAVES_FOLDER, it) }
                    legacy.getStringSet(OFFLINE_SAVE_STASH, null)?.let { editor.putStringSet(OFFLINE_SAVE_STASH, it) }
                    editor.putBoolean(SAVE_STORAGE_PREFS_MIGRATED, true).apply()
                }
            }
        }
        return prefs
    }

    /** Default shared preferences does not work with multi-process. It's currently used only for
     *  stored directory which are only read in the main process.*/
    @Deprecated("Uses standard preference manager. This is not supported in multi-processes.")
    fun getLegacySharedPreferences(context: Context): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context)

    internal const val CUSTOM_SAVES_FOLDER = "custom_saves_folder"
    internal const val OFFLINE_SAVE_STASH = "custom_saves_offline_stash"
    private const val SAVE_STORAGE_PREFS_MIGRATED = "save_storage_preferences_migrated"
}
