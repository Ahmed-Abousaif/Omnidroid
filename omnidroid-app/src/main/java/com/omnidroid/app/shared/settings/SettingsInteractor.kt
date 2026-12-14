package com.omnidroid.app.shared.settings

import com.omnidroid.lib.storage.GamesFolders
import android.content.Context
import com.omnidroid.app.OmnidroidApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.omnidroid.app.shared.library.LibraryIndexScheduler
import com.omnidroid.app.shared.storage.cache.CacheCleanerWork
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.saves.CustomSaveStorage
import com.omnidroid.lib.storage.DirectoriesManager

class SettingsInteractor(
    private val context: Context,
    private val directoriesManager: DirectoriesManager,
    private val customSaveStorage: CustomSaveStorage = CustomSaveStorage(context, directoriesManager),
) {
    fun addGamesFolder() {
        StorageFrameworkPickerLauncher.pickFolder(context)
    }

    /** Games in [folder] stay in the library as unavailable, with their play time and favorites. */
    fun removeGamesFolder(folder: GamesFolder) {
        val folders = GamesFolders(context)
        when (folder) {
            is GamesFolder.Tree -> {
                folders.removeTree(folder.uri)
                GamesFolderAccess.release(context, folder.uri)
            }
            is GamesFolder.Directory -> folders.removeDirectory(folder.file)
        }
        LibraryIndexScheduler.scheduleLibrarySync(context.applicationContext, forceDeep = true)
    }

    fun changeCustomSavesFolder() {
        SaveFrameworkPickerLauncher.pickFolder(context)
    }

    suspend fun resetCustomSavesFolder(): CustomSaveStorage.MigrationResult {
        val currentUri =
            customSaveStorage.getCustomSavesFolderUriString()
                ?: return CustomSaveStorage.MigrationResult.Success

        val result = customSaveStorage.migrateStorage(currentUri, null)
        if (result is CustomSaveStorage.MigrationResult.Success) {
            runCatching {
                val uri = android.net.Uri.parse(currentUri)
                if (uri !in GamesFolders(context).trees) {
                    context.contentResolver.releasePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
            }
        }
        return result
    }

    fun resetAllSettings() {
        val legacyPrefs = SharedPreferencesHelper.getLegacySharedPreferences(context)
        val defaultPrefs = SharedPreferencesHelper.getSharedPreferences(context)
        legacyPrefs.edit().clear().apply()
        defaultPrefs.edit().clear().apply()
        LibraryIndexScheduler.scheduleLibrarySync(context.applicationContext)
        CacheCleanerWork.enqueueCleanCacheAll(context.applicationContext)
        OmnidroidApplication.scope(context.applicationContext).launch(Dispatchers.IO) { deleteDownloadedCores() }
    }

    private fun deleteDownloadedCores() {
        directoriesManager
            .getCoresDirectory()
            .listFiles()
            ?.forEach { runCatching { it.deleteRecursively() } }
    }
}
