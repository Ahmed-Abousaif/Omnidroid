package com.omnidroid.app.shared.savesync

import android.content.SharedPreferences
import androidx.core.content.edit

/** Connecting a cloud account means wanting saves synced, so that is on unless the player chose otherwise. */
object CloudSyncDefaults {
    /** Returns true when it turned syncing on. Choices that were already made are never changed. */
    fun applyAfterConnecting(
        preferences: SharedPreferences,
        switchKeys: List<String>,
    ): Boolean {
        val unset = switchKeys.filterNot(preferences::contains)
        if (unset.isEmpty()) return false
        preferences.edit { unset.forEach { putBoolean(it, true) } }
        return true
    }
}
