package com.omnidroid.app.mobile.feature.settings.general

import com.omnidroid.app.mobile.shared.compose.dialog.DialogWidth
import com.omnidroid.app.mobile.shared.compose.ui.isolatedText
import com.omnidroid.lib.library.db.entity.Game
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import com.omnidroid.app.shared.settings.GamesFolder
import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.omnidroid.R
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.shared.covers.CoverFolderImport
import com.omnidroid.app.shared.covers.CoverRefetch
import com.omnidroid.app.shared.library.LibraryIndexScheduler
import com.omnidroid.app.shared.library.LibraryPeriodicScanScheduler
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsGroup
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsMenuLink
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsSwitch
import com.omnidroid.app.utils.android.settings.booleanPreferenceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.omnidroid.lib.R as LibR

@Composable
internal fun LibraryArtworkSettings(onNavigateSubscreen: (SettingsSubscreen) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val wifiOnly = booleanPreferenceState(LibR.string.pref_key_background_wifi_only, true)
    var confirmRefetch by remember { mutableStateOf(false) }
    val coverFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder: Uri? ->
            folder ?: return@rememberLauncherForActivityResult
            val application = context.applicationContext
            // The app scope lets a large folder finish after the player leaves Settings.
            OmnidroidApplication.scope(application).launch {
                val count = CoverFolderImport.run(application, folder)
                val message =
                    if (count == 0) {
                        application.getString(R.string.settings_covers_from_folder_none)
                    } else {
                        application.resources.getQuantityString(
                            R.plurals.settings_covers_from_folder_done,
                            count,
                            count,
                        )
                    }
                withContext(Dispatchers.Main) { Toast.makeText(application, message, Toast.LENGTH_SHORT).show() }
            }
        }

    OmnidroidSettingsGroup(
        titleRes = R.string.settings_section_artwork,
    ) {
        OmnidroidSettingsMenuLink(
            titleRes = R.string.cover_manager_title,
            subtitleRes = R.string.cover_manager_description,
            onClick = { onNavigateSubscreen(SettingsSubscreen.COVER_MANAGER) },
        )
        OmnidroidSettingsMenuLink(
            titleRes = R.string.settings_title_covers_from_folder,
            subtitleRes = R.string.settings_description_covers_from_folder,
            onClick = {
                try {
                    coverFolder.launch(null)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, R.string.settings_covers_from_folder_no_picker, Toast.LENGTH_LONG).show()
                }
            },
        )
        OmnidroidSettingsMenuLink(
            titleRes = R.string.settings_title_refetch_covers,
            subtitleRes = R.string.settings_description_refetch_covers,
            onClick = { confirmRefetch = true },
        )
        OmnidroidSettingsSwitch(
            state = wifiOnly,
            titleRes = R.string.settings_title_background_wifi_only,
            subtitleRes = R.string.settings_description_background_wifi_only,
            onCheckedChange = { enabled -> if (!enabled) LibraryIndexScheduler.scheduleCoreUpdate(context) },
        )
        LaunchedEffect(wifiOnly.value) {
            com.omnidroid.app.shared.library.ArtworkEnrichmentWork
                .schedule(context, reset = true)
        }
    }

    if (confirmRefetch) {
        OmnidroidDialog(
            title = { Text(stringResource(R.string.settings_title_refetch_covers)) },
            text = { Text(stringResource(R.string.settings_refetch_covers_message)) },
            onDismissRequest = { confirmRefetch = false },
            confirmButton = {
                OmnidroidDialogButton(
                    onClick = {
                        confirmRefetch = false
                        scope.launch {
                            val count = CoverRefetch.refetchAutomaticCovers(context)
                            val message =
                                if (count == 0) {
                                    context.getString(R.string.settings_refetch_covers_none)
                                } else {
                                    context.resources.getQuantityString(R.plurals.settings_refetch_covers_started, count, count)
                                }
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        }
                    },
                ) {
                    Text(stringResource(R.string.settings_refetch_covers_confirm))
                }
            },
            dismissButton = {
                OmnidroidDialogButton(onClick = { confirmRefetch = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
internal fun LibraryMaintenanceSettings(onNavigateSubscreen: (SettingsSubscreen) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clearMissingDialogState = remember { mutableStateOf(false) }
    val hidden by
        remember { (context.applicationContext as OmnidroidApplication).retrogradeDb.gameDao().observeHidden() }
            .collectAsState(emptyList())
    var showHidden by remember { mutableStateOf(false) }

    OmnidroidSettingsGroup(
        titleRes = R.string.settings_section_maintenance,
    ) {
        OmnidroidSettingsMenuLink(
            titleRes = R.string.settings_title_unrecognized_files,
            subtitleRes = R.string.settings_description_unrecognized_files,
            onClick = { onNavigateSubscreen(SettingsSubscreen.UNRECOGNIZED_FILES) },
        )
        OmnidroidSettingsMenuLink(
            titleRes = R.string.settings_hidden_games,
            subtitleRes =
                if (hidden.isEmpty()) R.string.settings_hidden_games_none else R.string.settings_hidden_games_description,
            enabled = hidden.isNotEmpty(),
            onClick = { showHidden = true },
        )
        OmnidroidSettingsMenuLink(
            titleRes = R.string.settings_title_clear_missing_games,
            subtitleRes = R.string.settings_description_clear_missing_games,
            onClick = { clearMissingDialogState.value = true },
        )
    }

    if (showHidden) HiddenGamesDialog(hidden, onDismiss = { showHidden = false })

    if (clearMissingDialogState.value) {
        OmnidroidDialog(
            destructive = true,
            title = { Text(stringResource(id = R.string.settings_title_clear_missing_games)) },
            text = { Text(stringResource(id = R.string.settings_description_clear_missing_games)) },
            onDismissRequest = { clearMissingDialogState.value = false },
            confirmButton = {
                OmnidroidDialogButton(
                    onClick = {
                        clearMissingDialogState.value = false
                        scope.launch {
                            val removed =
                                withContext(Dispatchers.IO) {
                                    val db =
                                        (context.applicationContext as OmnidroidApplication)
                                            .retrogradeDb
                                    val missing = db.gameDao().selectUnavailable()
                                    missing.forEach { game ->
                                        game.customCoverPath?.let { path ->
                                            runCatching { File(path.substringBefore('?')).delete() }
                                        }
                                    }
                                    if (missing.isNotEmpty()) {
                                        db.gameDao().delete(missing)
                                    }
                                    missing.size
                                }
                            val message =
                                if (removed == 0) {
                                    context.getString(R.string.settings_clear_missing_games_none)
                                } else {
                                    context.getString(R.string.settings_clear_missing_games_done, removed)
                                }
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        }
                    },
                    role = DialogActionRole.Destructive,
                ) {
                    Text(text = stringResource(id = R.string.settings_clear_missing_games_confirm))
                }
            },
            dismissButton = {
                OmnidroidDialogButton(onClick = { clearMissingDialogState.value = false }) {
                    Text(text = stringResource(id = R.string.cancel))
                }
            },
        )
    }
}

@Composable
internal fun RomsSettings(
    state: SettingsViewModel.State,
    onAddFolder: () -> Unit,
    onRemoveFolder: (GamesFolder) -> Unit,
    indexingInProgress: Boolean,
    scanInProgress: Boolean,
) {
    val context = LocalContext.current
    val autoScan = booleanPreferenceState(R.string.pref_key_auto_library_scan, true)
    val periodicScan = booleanPreferenceState(R.string.pref_key_periodic_library_scan, false)

    LaunchedEffect(periodicScan.value) {
        LibraryPeriodicScanScheduler.syncWithPreference(context)
    }

    var removing by remember { mutableStateOf<GamesFolder?>(null) }
    removing?.let { folder ->
        RemoveFolderDialog(folder, onRemove = onRemoveFolder, onDismiss = { removing = null })
    }

    OmnidroidSettingsGroup(
        titleRes = R.string.settings_section_folder,
    ) {
        state.gamesFolders.forEach { folder ->
            OmnidroidSettingsMenuLink(
                title = { Text(folder.path(context)) },
                subtitleRes = R.string.settings_games_folder_remove_hint,
                onClick = { removing = folder },
                enabled = !indexingInProgress,
            )
        }
        OmnidroidSettingsMenuLink(
            titleRes = R.string.settings_games_folder_add,
            subtitleRes =
                if (indexingInProgress) R.string.settings_unavailable_while_indexing else R.string.settings_games_folder_add_hint,
            onClick = onAddFolder,
            enabled = !indexingInProgress,
        )
        if (scanInProgress) {
            OmnidroidSettingsMenuLink(
                titleRes = R.string.stop,
                onClick = { LibraryIndexScheduler.cancelLibrarySync(context) },
            )
        } else {
            OmnidroidSettingsMenuLink(
                titleRes = R.string.rescan,
                subtitleRes = if (indexingInProgress) R.string.settings_unavailable_while_indexing else null,
                onClick = { LibraryIndexScheduler.scheduleLibrarySync(context, forceDeep = true) },
                enabled = !indexingInProgress,
            )
        }
        OmnidroidSettingsSwitch(
            state = autoScan,
            titleRes = R.string.settings_title_auto_library_scan,
            subtitleRes = R.string.settings_description_auto_library_scan,
        )
        OmnidroidSettingsSwitch(
            state = periodicScan,
            titleRes = R.string.settings_title_periodic_library_scan,
            subtitleRes = R.string.settings_description_periodic_library_scan,
        )
    }
}

@Composable
private fun RemoveFolderDialog(
    folder: GamesFolder,
    onRemove: (GamesFolder) -> Unit,
    onDismiss: () -> Unit,
) {
    OmnidroidDialog(
        destructive = true,
        title = { Text(stringResource(R.string.settings_games_folder_remove_title)) },
        text = {
            Text(stringResource(R.string.settings_games_folder_remove_message, folder.path(LocalContext.current)))
        },
        onDismissRequest = onDismiss,
        confirmButton = {
            OmnidroidDialogButton(
                onClick = {
                    onDismiss()
                    onRemove(folder)
                },
                role = DialogActionRole.Destructive,
            ) {
                Text(stringResource(R.string.settings_games_folder_remove))
            }
        },
        dismissButton = {
            OmnidroidDialogButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun HiddenGamesDialog(
    games: List<Game>,
    onDismiss: () -> Unit,
) {
    if (games.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val context = LocalContext.current
    OmnidroidDialog(
        width = DialogWidth.Standard,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_hidden_games)) },
        text = {
            games.forEach { game ->
                OmnidroidSettingsMenuLink(
                    title = { Text(isolatedText(game.displayName)) },
                    subtitleRes = R.string.settings_hidden_games_show,
                    onClick = {
                        val application = context.applicationContext as OmnidroidApplication
                        application.applicationScope.launch {
                            application.retrogradeDb.gameDao().setHidden(game.id, false)
                        }
                    },
                )
            }
        },
        confirmButton = {
            OmnidroidDialogButton(onClick = onDismiss) { Text(stringResource(R.string.settings_action_close)) }
        },
    )
}
