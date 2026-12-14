package com.omnidroid.app.shared.settings

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.tv.shared.TVHelper
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.storage.GamesFolders

/**
 * Android deletes an app's own storage with the app. Once there is a games folder, offer a single time
 * to keep saves in a folder that outlives Omnidroid. Nothing moves unless the player picks one.
 */
object SaveFolderOffer {
    private const val KEY_OFFERED = "save_folder_offered"

    internal fun isDue(context: Context): Boolean {
        if (SharedPreferencesHelper.getSharedPreferences(context).getBoolean(KEY_OFFERED, false)) return false
        val savesFolder =
            SharedPreferencesHelper
                .getSaveStoragePreferences(context)
                .getString(context.getString(com.omnidroid.lib.R.string.pref_key_custom_saves_folder), null)
        return savesFolder.isNullOrBlank() && !GamesFolders(context).isEmpty() && TVHelper.isSAFSupported(context)
    }

    internal fun markOffered(context: Context) =
        SharedPreferencesHelper.getSharedPreferences(context).edit { putBoolean(KEY_OFFERED, true) }
}

@Composable
fun SaveFolderOfferDialog(enabled: Boolean) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var due by remember { mutableStateOf(false) }
    // The games folder is picked in another activity, so look again when this one comes back.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { due = SaveFolderOffer.isDue(context) }
    }
    if (!due || !enabled) return

    fun close() {
        SaveFolderOffer.markOffered(context)
        due = false
    }
    OmnidroidDialog(
        onDismissRequest = ::close,
        title = { Text(stringResource(R.string.save_folder_offer_title)) },
        text = { Text(stringResource(R.string.save_folder_offer_message)) },
        confirmButton = {
            OmnidroidDialogButton(
                onClick = {
                    close()
                    SaveFrameworkPickerLauncher.pickFolder(context)
                },
            ) { Text(stringResource(R.string.save_folder_offer_choose)) }
        },
        dismissButton = {
            OmnidroidDialogButton(onClick = ::close) { Text(stringResource(R.string.save_folder_offer_skip)) }
        },
    )
}
