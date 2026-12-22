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
        // Folders picked before games could be deleted have no write access, so release each on its own.
        listOf(Intent.FLAG_GRANT_WRITE_URI_PERMISSION, Intent.FLAG_GRANT_READ_URI_PERMISSION).forEach { access ->
            runCatching { context.contentResolver.releasePersistableUriPermission(folder, access) }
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
