package com.omnidroid.app.mobile.feature.settings.savesync

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.shared.savesync.SaveBackupManager
import com.omnidroid.app.shared.savesync.SaveBackupStatus
import com.omnidroid.app.shared.savesync.SaveBackupWork
import com.omnidroid.app.shared.savesync.SaveSyncWork
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsGroup
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsList
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsListMultiSelect
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsMenuLink
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsPage
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsSwitch
import com.omnidroid.app.utils.android.settings.SettingsHorizontalDivider
import com.omnidroid.app.utils.android.settings.booleanPreferenceState
import com.omnidroid.app.utils.android.settings.indexPreferenceState
import com.omnidroid.app.utils.android.settings.stringsSetPreferenceState
import com.omnidroid.lib.savesync.CloudSaveProviderInfo
import com.omnidroid.lib.savesync.ConflictResolution

@Composable
fun SaveSyncSettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SaveSyncSettingsViewModel,
    showConflicts: Boolean = false,
) {
    val context = LocalContext.current
    val saveSyncState = viewModel.uiState.collectAsState().value
    val isSyncInProgress = viewModel.saveSyncInProgress.collectAsState(true).value
    val backupStatus = viewModel.backupStatus.collectAsState().value
    val canStartBackup = !isSyncInProgress && backupStatus !is SaveBackupStatus.Running
    var signOutProvider by remember { mutableStateOf<CloudSaveProviderInfo?>(null) }
    var showingConflicts by remember { mutableStateOf(showConflicts) }
    var showMigrateConfirmDialog by remember { mutableStateOf(false) }
    var showMigrationGuideDialog by remember { mutableStateOf(false) }

    // Also runs on the way back from a cloud provider's sign-in page.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.refresh() }
    }

    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
            uri?.let { SaveBackupWork.enqueueExport(context, it) }
        }
    val importLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            uri?.let { SaveBackupWork.enqueueImport(context, it) }
        }
    val importFolderLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
            uri?.let { SaveBackupWork.enqueueImportFolder(context, it) }
        }

    OmnidroidSettingsPage(modifier = modifier.fillMaxSize()) {
        if (saveSyncState.providers.isNotEmpty()) {
            saveSyncState.providers.forEach { provider ->
                OmnidroidSettingsGroup(title = { Text(provider.displayName) }) {
                    OmnidroidSettingsMenuLink(
                        title = { Text(provider.accountLabel.ifBlank { stringResource(R.string.settings_save_sync_not_configured) }) },
                        subtitle = {
                            val parts = mutableListOf<String>()
                            if (provider.remoteUsage.isNotBlank()) parts += provider.remoteUsage
                            parts += provider.lastSync
                            Text(parts.joinToString("\n"))
                        },
                        enabled = !isSyncInProgress,
                        onClick = {
                            if (!provider.configured && provider.signInActivity != null) {
                                context.startActivity(Intent(context, provider.signInActivity))
                            }
                        },
                    )
                    if (!provider.lastError.isNullOrBlank()) {
                        OmnidroidSettingsMenuLink(
                            title = { Text(stringResource(R.string.settings_save_sync_last_error, provider.lastError!!), color = MaterialTheme.colorScheme.error) },
                            enabled = false,
                            onClick = {},
                        )
                    }
                    if (provider.configured) {
                        OmnidroidSettingsMenuLink(
                            title = { Text(stringResource(R.string.settings_save_sync_sign_out)) },
                            enabled = !isSyncInProgress,
                            onClick = { signOutProvider = provider },
                        )
                    } else {
                        OmnidroidSettingsMenuLink(
                            title = { Text(stringResource(R.string.settings_save_sync_connect)) },
                            enabled = !isSyncInProgress && provider.signInActivity != null,
                            onClick = {
                                provider.signInActivity?.let { context.startActivity(Intent(context, it)) }
                            },
                        )
                    }
                }
                SettingsHorizontalDivider()
            }

            OmnidroidSettingsGroup(titleRes = R.string.settings_title_save_sync) {
                val configured = saveSyncState.isConfigured
                val syncSaves = booleanPreferenceState(R.string.pref_key_save_sync_enable, default = false)
                val statesKey = stringResource(R.string.pref_key_save_sync_cores)
                val syncStates = stringsSetPreferenceState(statesKey, emptySet())
                OmnidroidSettingsSwitch(
                    state = syncSaves,
                    titleRes = R.string.settings_save_sync_include_saves,
                    subtitle = {
                        Text(
                            text =
                                stringResource(
                                    id = R.string.settings_save_sync_include_saves_description,
                                    saveSyncState.savesSpace,
                                ),
                        )
                    },
                    enabled = configured && !isSyncInProgress,
                )
                OmnidroidSettingsListMultiSelect(
                    state = syncStates,
                    titleRes = R.string.settings_save_sync_include_states,
                    subtitleRes = R.string.settings_save_sync_include_states_description,
                    entryValues = saveSyncState.coreNames,
                    entries = saveSyncState.coreVisibleNames,
                    enabled = configured && !isSyncInProgress,
                    confirmButton = stringResource(id = R.string.ok),
                )
                OmnidroidSettingsSwitch(
                    state = booleanPreferenceState(R.string.pref_key_save_sync_auto, default = false),
                    titleRes = R.string.settings_save_sync_enable_auto,
                    subtitleRes = R.string.settings_save_sync_enable_auto_description,
                    enabled = configured && !isSyncInProgress,
                    onCheckedChange = { enabled ->
                        if (enabled) {
                            SaveSyncWork.enqueueAutoWork(context)
                        } else {
                            SaveSyncWork.cancelAutoWork(context)
                        }
                    },
                )
                val intervalValues = stringArrayResource(R.array.pref_key_save_sync_interval_values).toList()
                val intervalNames = stringArrayResource(R.array.pref_key_save_sync_interval_display_names).toList()
                OmnidroidSettingsList(
                    state = indexPreferenceState(R.string.pref_key_save_sync_interval, "3h", intervalValues),
                    title = { Text(stringResource(R.string.settings_save_sync_interval)) },
                    items = intervalNames,
                    enabled = configured && !isSyncInProgress,
                    onItemSelected = { _, _ -> SaveSyncWork.enqueueAutoWork(context) },
                )
                OmnidroidSettingsSwitch(
                    state = booleanPreferenceState(R.string.pref_key_save_sync_before_game, default = true),
                    title = { Text(stringResource(R.string.settings_save_sync_before_game)) },
                    subtitle = { Text(stringResource(R.string.settings_save_sync_before_game_description)) },
                    enabled = configured && !isSyncInProgress,
                )
                OmnidroidSettingsMenuLink(
                    titleRes = R.string.settings_save_sync_refresh,
                    subtitle = {
                        Text(
                            if (syncSaves.value || syncStates.value.isNotEmpty()) {
                                stringResource(
                                    id = R.string.settings_save_sync_refresh_description,
                                    saveSyncState.lastSyncInfo,
                                )
                            } else {
                                stringResource(R.string.settings_save_sync_nothing_selected)
                            },
                        )
                    },
                    enabled = configured && !isSyncInProgress,
                    onClick = { SaveSyncWork.enqueueManualWork(context) },
                )
            }
            SettingsHorizontalDivider()
        }

        // Backup & Migration Section
        OmnidroidSettingsGroup(titleRes = R.string.settings_section_backup_and_migration) {
            if (backupStatus is SaveBackupStatus.Running) {
                OmnidroidSettingsMenuLink(
                    title = { Text(stringResource(backupStatus.runningLabel())) },
                    subtitle = { LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp)) },
                    enabled = false,
                    onClick = {},
                )
            }
            // Direct Lemuroid 1-Tap Migration (shown if detected)
            val stats = saveSyncState.lemuroidStats
            if (stats != null && stats.totalCount > 0) {
                OmnidroidSettingsMenuLink(
                    title = { Text(stringResource(R.string.settings_save_sync_migrate_lemuroid), color = MaterialTheme.colorScheme.primary) },
                    subtitle = {
                        Text(
                            stringResource(
                                R.string.settings_save_sync_migrate_lemuroid_detected,
                                stats.romSavesCount,
                                stats.statesCount,
                            ),
                        )
                    },
                    enabled = canStartBackup,
                    onClick = { showMigrateConfirmDialog = true },
                )
            }

            OmnidroidSettingsMenuLink(
                title = { Text(stringResource(R.string.settings_save_sync_import_folder)) },
                subtitle = { Text(stringResource(R.string.settings_save_sync_import_folder_description)) },
                enabled = canStartBackup,
                onClick = { importFolderLauncher.launch(null) },
            )
            OmnidroidSettingsMenuLink(
                title = { Text(stringResource(R.string.settings_save_sync_import)) },
                subtitle = { Text(stringResource(R.string.settings_save_sync_import_description)) },
                enabled = canStartBackup,
                onClick = { importLauncher.launch(arrayOf("application/zip", "*/*")) },
            )
            OmnidroidSettingsMenuLink(
                title = { Text(stringResource(R.string.settings_save_sync_export)) },
                subtitle = { Text(stringResource(R.string.settings_save_sync_export_description)) },
                enabled = canStartBackup,
                onClick = { exportLauncher.launch(SaveBackupManager.suggestedFileName()) },
            )
            OmnidroidSettingsMenuLink(
                title = { Text(stringResource(R.string.settings_save_sync_migrate_lemuroid_guide)) },
                subtitle = { Text(stringResource(R.string.settings_save_sync_migrate_lemuroid_guide_description)) },
                enabled = true,
                onClick = { showMigrationGuideDialog = true },
            )
            OmnidroidSettingsMenuLink(
                title = { Text(stringResource(R.string.settings_save_sync_conflicts)) },
                subtitle = {
                    Text(
                        if (saveSyncState.conflicts.isEmpty()) {
                            stringResource(R.string.settings_save_sync_conflicts_none)
                        } else {
                            stringResource(R.string.settings_save_sync_conflicts_count, saveSyncState.conflicts.size)
                        },
                    )
                },
                enabled = !isSyncInProgress,
                onClick = { showingConflicts = true },
            )
        }
    }

    val backupMessage = backupStatus?.resultMessage()
    if (backupMessage != null) {
        OmnidroidDialog(
            onDismissRequest = viewModel::dismissBackupResult,
            text = { Text(backupMessage) },
            confirmButton = {
                OmnidroidDialogButton(onClick = viewModel::dismissBackupResult) { Text(stringResource(R.string.ok)) }
            },
        )
    }

    // Lemuroid 1-Tap Migration Confirmation Dialog
    if (showMigrateConfirmDialog && saveSyncState.lemuroidStats != null) {
        val stats = saveSyncState.lemuroidStats!!
        OmnidroidDialog(
            onDismissRequest = { showMigrateConfirmDialog = false },
            title = { Text(stringResource(R.string.settings_save_sync_migrate_lemuroid_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.settings_save_sync_migrate_lemuroid_confirm_message,
                        stats.romSavesCount,
                        stats.statesCount,
                    ),
                )
            },
            confirmButton = {
                OmnidroidDialogButton(
                    onClick = {
                        viewModel.migrateFromLemuroid()
                        showMigrateConfirmDialog = false
                    },
                ) { Text(stringResource(R.string.settings_save_sync_migrate_lemuroid_action)) }
            },
            dismissButton = {
                OmnidroidDialogButton(onClick = { showMigrateConfirmDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    // Lemuroid Transfer Guide Dialog
    if (showMigrationGuideDialog) {
        OmnidroidDialog(
            onDismissRequest = { showMigrationGuideDialog = false },
            title = { Text(stringResource(R.string.migration_guide_title)) },
            text = {
                Column(
                    modifier = Modifier,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.migration_guide_intro), style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.migration_guide_method1_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.migration_guide_method1_body), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.migration_guide_method2_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.migration_guide_method2_body), style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.migration_guide_method3_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.migration_guide_method3_body), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                OmnidroidDialogButton(onClick = { showMigrationGuideDialog = false }) {
                    Text(stringResource(R.string.ok))
                }
            },
        )
    }

    signOutProvider?.let { provider ->
        OmnidroidDialog(
            destructive = true,
            onDismissRequest = { signOutProvider = null },
            title = { Text(stringResource(R.string.settings_save_sync_sign_out)) },
            text = { Text(stringResource(R.string.settings_save_sync_sign_out_confirm, provider.displayName)) },
            confirmButton = {
                OmnidroidDialogButton(
                    onClick = {
                        viewModel.signOut(provider.id)
                        signOutProvider = null
                    },
                    role = DialogActionRole.Destructive,
                ) { Text(stringResource(R.string.settings_save_sync_sign_out)) }
            },
            dismissButton = {
                OmnidroidDialogButton(onClick = { signOutProvider = null }) {
                    Text(stringResource(R.string.pre_game_sync_cancel))
                }
            },
        )
    }

    if (showingConflicts) {
        OmnidroidDialog(
            onDismissRequest = { showingConflicts = false },
            title = { Text(stringResource(R.string.settings_save_sync_conflicts)) },
            text = {
                if (saveSyncState.conflicts.isEmpty()) {
                    Text(stringResource(R.string.settings_save_sync_conflicts_none))
                } else {
                    Column(
                        modifier = Modifier,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        saveSyncState.conflicts.forEach { conflict ->
                            Text(conflict.relativePath, style = MaterialTheme.typography.titleSmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OmnidroidDialogButton(role = DialogActionRole.Destructive, onClick = { viewModel.resolveConflict(conflict.id, ConflictResolution.USE_LOCAL) }) {
                                    Text(stringResource(R.string.settings_save_sync_conflict_use_local))
                                }
                                OmnidroidDialogButton(role = DialogActionRole.Destructive, onClick = { viewModel.resolveConflict(conflict.id, ConflictResolution.USE_CLOUD) }) {
                                    Text(stringResource(R.string.settings_save_sync_conflict_use_cloud))
                                }
                                OmnidroidDialogButton(role = DialogActionRole.Alternative, onClick = { viewModel.resolveConflict(conflict.id, ConflictResolution.KEEP_BOTH) }) {
                                    Text(stringResource(R.string.settings_save_sync_conflict_keep_both))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                OmnidroidDialogButton(onClick = { showingConflicts = false }) { Text(stringResource(R.string.ok)) }
            },
        )
    }
}

private fun SaveBackupStatus.Running.runningLabel(): Int =
    if (action == SaveBackupWork.ACTION_EXPORT) R.string.save_backup_exporting else R.string.save_backup_importing

/** What to tell the player once a backup job ends; null while it runs. */
@Composable
private fun SaveBackupStatus.resultMessage(): String? {
    val exporting = action == SaveBackupWork.ACTION_EXPORT
    return when (this) {
        is SaveBackupStatus.Running -> null
        is SaveBackupStatus.Failed ->
            stringResource(if (exporting) R.string.save_backup_export_failed else R.string.save_backup_import_failed)
        is SaveBackupStatus.Finished ->
            when {
                fileCount > 0 ->
                    pluralStringResource(
                        if (exporting) R.plurals.save_backup_exported else R.plurals.save_backup_imported,
                        fileCount,
                        fileCount,
                    )
                exporting -> stringResource(R.string.save_backup_export_empty)
                else -> stringResource(R.string.save_backup_import_empty)
            }
    }
}
