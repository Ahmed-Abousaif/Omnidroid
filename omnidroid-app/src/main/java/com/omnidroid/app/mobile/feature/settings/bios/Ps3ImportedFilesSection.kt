package com.omnidroid.app.mobile.feature.settings.bios

import android.widget.Toast
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.shared.ps3.Armsx3Bridge
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsGroup
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsMenuLink
import com.omnidroid.app.utils.android.settings.SettingsHorizontalDivider
import com.omnidroid.lib.backend.ps3.Ps3Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lists the PS3 licenses and disc keys the user added, each removable. Hidden when there are none. */
@Composable
internal fun Ps3ImportedFilesSection(
    revision: Int,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val files by produceState(emptyList<Ps3Files.ImportedFile>(), revision) {
        value =
            withContext(Dispatchers.IO) {
                Ps3Files.licenses(context.filesDir) + Ps3Files.discKeys(context.filesDir)
            }
    }
    val scope = rememberCoroutineScope()
    var pendingRemoval by remember { mutableStateOf<Ps3Files.ImportedFile?>(null) }
    if (files.isEmpty()) return
    SettingsHorizontalDivider()
    OmnidroidSettingsGroup(titleRes = R.string.ps3_imported_files_title) {
        files.forEach { file ->
            OmnidroidSettingsMenuLink(
                title = { Text(text = file.name) },
                subtitle = {
                    Text(
                        text =
                            stringResource(
                                if (file.kind == Ps3Files.Kind.LICENSE) {
                                    R.string.ps3_imported_license
                                } else {
                                    R.string.ps3_imported_disc_key
                                },
                            ),
                    )
                },
                onClick = { pendingRemoval = file },
            )
        }
    }
    pendingRemoval?.let { file ->
        OmnidroidDialog(
            destructive = true,
            title = { Text(stringResource(R.string.ps3_remove_file_title, file.name)) },
            text = { Text(stringResource(R.string.ps3_remove_file_message)) },
            onDismissRequest = { pendingRemoval = null },
            confirmButton = {
                OmnidroidDialogButton(
                    onClick = {
                        pendingRemoval = null
                        scope.launch {
                            // The data lock keeps a running PS3 game from losing a file mid-session;
                            // an install in progress holds it, so wait off the main thread.
                            val removed =
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        Armsx3Bridge.withDataAccess(context) { Ps3Files.remove(context.filesDir, file) }
                                    }.getOrElse { false }
                                }
                            if (!removed) {
                                Toast
                                    .makeText(
                                        context,
                                        context.getString(R.string.ps3_remove_failed, file.name),
                                        Toast.LENGTH_LONG,
                                    ).show()
                            }
                            onChanged()
                        }
                    },
                    role = DialogActionRole.Destructive,
                ) { Text(stringResource(R.string.ps3_remove_action)) }
            },
            dismissButton = {
                OmnidroidDialogButton(
                    onClick = { pendingRemoval = null },
                    role = DialogActionRole.Cancel,
                ) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}
