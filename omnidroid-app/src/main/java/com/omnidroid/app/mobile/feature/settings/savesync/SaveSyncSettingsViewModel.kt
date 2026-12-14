package com.omnidroid.app.mobile.feature.settings.savesync

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omnidroid.R
import com.omnidroid.app.shared.library.PendingOperationsMonitor
import com.omnidroid.app.shared.savesync.CloudSyncDefaults
import com.omnidroid.app.shared.savesync.LemuroidMigrationManager
import com.omnidroid.app.shared.savesync.SaveBackupStatus
import com.omnidroid.app.shared.savesync.SaveBackupWork
import com.omnidroid.app.shared.savesync.SaveSyncWork
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.savesync.CloudSaveProviderInfo
import com.omnidroid.lib.savesync.ConflictResolution
import com.omnidroid.lib.savesync.SaveConflict
import com.omnidroid.lib.savesync.SaveSyncManager
import com.omnidroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SaveSyncSettingsViewModel(
    private val application: Application,
    private val saveSyncManager: SaveSyncManager,
    private val directoriesManager: DirectoriesManager,
) : ViewModel() {
    private val migrationManager = LemuroidMigrationManager(application.applicationContext, directoriesManager)

    class Factory(
        private val application: Application,
        private val saveSyncManager: SaveSyncManager,
        private val directoriesManager: DirectoriesManager,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SaveSyncSettingsViewModel(application, saveSyncManager, directoriesManager) as T
        }
    }

    val saveSyncInProgress = PendingOperationsMonitor(getContext()).anySaveOperationInProgress()

    private val preferences = SharedPreferencesHelper.getSharedPreferences(getContext())
    private val seenBackupResult = MutableStateFlow(preferences.getString(SEEN_BACKUP_RESULT_KEY, null))

    /** The running backup job, or the result of one the player has not seen yet. */
    val backupStatus =
        combine(SaveBackupWork.observeStatus(getContext()), seenBackupResult) { status, seen ->
            status.takeUnless { it?.resultId() != null && it.resultId() == seen }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun dismissBackupResult() {
        val id = backupStatus.value?.resultId() ?: return
        preferences.edit { putString(SEEN_BACKUP_RESULT_KEY, id) }
        seenBackupResult.value = id
        refresh()
    }

    private fun SaveBackupStatus.resultId(): String? =
        when (this) {
            is SaveBackupStatus.Finished -> id
            is SaveBackupStatus.Failed -> id
            is SaveBackupStatus.Running -> null
        }

    data class State(
        val isConfigured: Boolean = false,
        val savesSpace: String = "",
        val lastSyncInfo: String = "",
        val coreNames: List<String> = emptyList(),
        val coreVisibleNames: List<String> = emptyList(),
        val providers: List<CloudSaveProviderInfo> = emptyList(),
        val conflicts: List<SaveConflict> = emptyList(),
        val lemuroidStats: LemuroidMigrationManager.LemuroidSaveStats? = null,
    )

    private val refreshTick = MutableStateFlow(0)

    val uiState =
        flow {
            refreshTick.collect {
                emit(buildState())
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), State())

    fun refresh() {
        refreshTick.value += 1
    }

    fun signOut(providerId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            saveSyncManager.signOut(providerId)
            withContext(Dispatchers.Main) { refresh() }
        }
    }

    fun resolveConflict(
        conflictId: String,
        resolution: ConflictResolution,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            saveSyncManager.resolveConflict(conflictId, resolution)
            withContext(Dispatchers.Main) { refresh() }
        }
    }

    fun migrateFromLemuroid() {
        SaveBackupWork.enqueueLemuroidMigration(getContext())
        refresh()
    }

    private suspend fun buildState(): State = withContext(Dispatchers.IO) {
        val configured = saveSyncManager.isConfigured()
        if (configured && CloudSyncDefaults.applyAfterConnecting(preferences, syncSwitchKeys)) {
            SaveSyncWork.enqueueAutoWork(getContext())
        }
        val stats = withContext(Dispatchers.IO) {
            migrationManager.detectLemuroidSaves()
        }
        State(
            isConfigured = configured,
            savesSpace = saveSyncManager.computeSavesSpace(),
            lastSyncInfo = saveSyncManager.getLastSyncInfo(),
            coreNames = CoreID.values().map { it.coreName },
            coreVisibleNames = CoreID.values().map { saveSyncManager.getDisplayNameForCore(getContext(), it) },
            providers = saveSyncManager.getProviders(),
            conflicts = saveSyncManager.getConflicts(),
            lemuroidStats = stats,
        )
    }

    private val syncSwitchKeys
        get() = listOf(R.string.pref_key_save_sync_enable, R.string.pref_key_save_sync_auto).map(getContext()::getString)

    private fun getContext(): Context = application.applicationContext

    private companion object {
        const val SEEN_BACKUP_RESULT_KEY = "save_backup_seen_result"
    }
}
