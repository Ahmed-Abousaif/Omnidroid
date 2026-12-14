package com.omnidroid.app.shared.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.omnidroid.lib.R
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.storage.GamesFolders

/** Android limits how many folders an app can keep access to, so give back those no longer used. */
object GamesFolderAccess {
    fun release(
        context: Context,
        folder: Uri,
    ) {
        if (isSavesFolder(context, folder) || folder in GamesFolders(context).trees) return
        runCatching {
            context.contentResolver.releasePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun isSavesFolder(
        context: Context,
        folder: Uri,
    ): Boolean =
        SharedPreferencesHelper
            .getSaveStoragePreferences(context)
            .getString(context.getString(R.string.pref_key_custom_saves_folder), null) == folder.toString()
}
