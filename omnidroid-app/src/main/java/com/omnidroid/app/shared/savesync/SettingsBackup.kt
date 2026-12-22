package com.omnidroid.app.shared.savesync

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Settings worth taking to another device. Only names listed here are written, so logins, folder
 * addresses, and anything tied to this installation can't end up in a backup by accident.
 */
object SettingsBackup {
    private val names =
        setOf(
            "accent_color", "app_theme", "artwork_background_wifi_only", "auto_library_scan", "autosave",
            "confirm_game_menu_actions", "enable_device_rumble", "enable_immersive_mode", "enable_rumble",
            "gamepad_color", "gamepad_dpad_look", "gamepad_shape",
            "haptic_feedback_mode", "hd_mode", "hd_mode_quality", "low_latency_audio",
            "periodic_library_scan", "pref_library_layout", "pref_library_list_zoom", "pref_library_sort",
            "pref_library_zoom_density", "ra_enabled", "ra_encore", "ra_hardcore", "ra_leaderboards",
            "ra_notification_position", "ra_notifications", "ra_rich_presence", "ra_sounds", "ra_spectator",
            "ra_unofficial", "rewind_button_position", "shader_filter_0", "startup_destination",
            "tilt_sensitivity_index", "vibration_intensity", "virtual_pad_opacity",
        )

    private val prefixes =
        listOf("cv_", "game_screen_", "pref_key_core_selection", "pref_key_gamepad_", "touch_controller_settings_")

    internal fun isIncluded(name: String) = name in names || prefixes.any(name::startsWith)

    fun write(preferences: SharedPreferences): JSONObject {
        val result = JSONObject()
        preferences.all.filterKeys(::isIncluded).toSortedMap().forEach { (name, value) ->
            val type =
                when (value) {
                    is Boolean -> "boolean"
                    is Int -> "int"
                    is Long -> "long"
                    is Float -> "float"
                    is String -> "string"
                    is Set<*> -> "strings"
                    else -> return@forEach
                }
            val stored = if (value is Set<*>) JSONArray(value) else if (value is Float) value.toDouble() else value
            result.put(name, JSONObject().put("type", type).put("value", stored))
        }
        return result
    }

    /** Fills in settings that were never changed on this device and leaves the others alone. */
    fun read(
        preferences: SharedPreferences,
        settings: JSONObject,
    ) {
        val editor = preferences.edit()
        settings.keys().asSequence().filter { isIncluded(it) && !preferences.contains(it) }.forEach { name ->
            val setting = settings.getJSONObject(name)
            when (setting.getString("type")) {
                "boolean" -> editor.putBoolean(name, setting.getBoolean("value"))
                "int" -> editor.putInt(name, setting.getInt("value"))
                "long" -> editor.putLong(name, setting.getLong("value"))
                "float" -> editor.putFloat(name, setting.getDouble("value").toFloat())
                "string" -> editor.putString(name, setting.getString("value"))
                "strings" ->
                    editor.putStringSet(name, setting.getJSONArray("value").let { array ->
                        (0 until array.length()).mapTo(mutableSetOf()) { array.getString(it) }
                    })
            }
        }
        editor.apply()
    }
}
