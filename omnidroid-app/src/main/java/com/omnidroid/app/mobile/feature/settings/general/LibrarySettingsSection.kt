package com.omnidroid.app.mobile.feature.settings.general

import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.documentfile.provider.DocumentFile
import com.omnidroid.R
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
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
    val wifiOnly = booleanPreferenceState(LibR.string.pref_key_background_wifi_only, true)

    OmnidroidSettingsGroup(
        titleRes = R.string.settings_section_artwork,
    ) {
        OmnidroidSettingsMenuLink(
            titleRes = R.string.cover_manager_title,
            subtitleRes = R.string.cover_manager_description,
            onClick = { onNavigateSubscreen(SettingsSubscreen.COVER_MANAGER) },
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
}

@Composable
internal fun LibraryMaintenanceSettings(onNavigateSubscreen: (SettingsSubscreen) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clearMissingDialogState = remember { mutableStateOf(false) }

    OmnidroidSettingsGroup(
        titleRes = R.string.settings_section_maintenance,
    ) {
        OmnidroidSettingsMenuLink(
            titleRes = R.string.settings_title_unrecognized_files,
            subtitleRes = R.string.settings_description_unrecognized_files,
            onClick = { onNavigateSubscreen(SettingsSubscreen.UNRECOGNIZED_FILES) },
        )
        OmnidroidSettingsMenuLink(
            titleRes = R.string.settings_title_clear_missing_games,
            subtitleRes = R.string.settings_description_clear_missing_games,
            onClick = { clearMissingDialogState.value = true },
        )
    }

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
    onChangeFolder: () -> Unit,
    indexingInProgress: Boolean,
    scanInProgress: Boolean,
) {
    val context = LocalContext.current
    val autoScan = booleanPreferenceState(R.string.pref_key_auto_library_scan, true)
    val periodicScan = booleanPreferenceState(R.string.pref_key_periodic_library_scan, false)

    LaunchedEffect(periodicScan.value) {
        LibraryPeriodicScanScheduler.syncWithPreference(context)
    }

    val currentDirectory = state.currentDirectory
    val emptyDirectory = stringResource(R.string.none)

    val currentDirectoryName by produceState(emptyDirectory, context, currentDirectory, emptyDirectory) {
        value =
            withContext(Dispatchers.IO) {
                runCatching {
                    DocumentFile.fromTreeUri(context, Uri.parse(currentDirectory))?.name
                }.getOrNull() ?: emptyDirectory
            }
    }

    OmnidroidSettingsGroup(
        titleRes = R.string.settings_section_folder,
    ) {
        OmnidroidSettingsMenuLink(
            titleRes = R.string.directory,
            subtitle = {
                Text(
                    text =
                        if (indexingInProgress) {
                            stringResource(R.string.settings_unavailable_while_indexing)
                        } else {
                            currentDirectoryName
                        },
                )
            },
            onClick = { onChangeFolder() },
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
