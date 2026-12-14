package com.omnidroid.app.shared.bios

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import com.omnidroid.R
import com.omnidroid.lib.bios.Bios
import com.omnidroid.lib.bios.BiosManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Adds BIOS files the user picks, wherever the app asks for them. */
object BiosImporter {
    fun pick(
        context: Context,
        picker: ActivityResultLauncher<Array<String>>,
    ) {
        try {
            picker.launch(arrayOf("*/*"))
        } catch (error: ActivityNotFoundException) {
            Timber.w(error, "No document picker")
            Toast.makeText(context, R.string.file_picker_missing, Toast.LENGTH_LONG).show()
        }
    }

    /** Returns whether any of [uris] was a BIOS. */
    suspend fun importAndReport(
        context: Context,
        biosManager: BiosManager,
        uris: List<Uri>,
    ): Boolean {
        val added = withContext(Dispatchers.IO) { uris.flatMap { import(context, biosManager, it) }.distinct() }
        val message =
            if (added.isEmpty()) {
                context.getString(R.string.bios_import_unknown)
            } else {
                context.getString(R.string.bios_import_success, added.joinToString(", ") { it.description })
            }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        return added.isNotEmpty()
    }

    private fun import(
        context: Context,
        biosManager: BiosManager,
        uri: Uri,
    ): List<Bios> =
        runCatching {
            val name = displayName(context, uri)
            context.contentResolver.openInputStream(uri)?.use { biosManager.importBios(name, it) }.orEmpty()
        }.onFailure { Timber.e(it, "Unable to import a BIOS file") }.getOrDefault(emptyList())

    private fun displayName(
        context: Context,
        uri: Uri,
    ): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment.orEmpty()
}
