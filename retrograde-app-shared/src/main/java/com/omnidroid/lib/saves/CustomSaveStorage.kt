package com.omnidroid.lib.saves

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.omnidroid.lib.library.db.dao.GameDao
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.preferences.SharedPreferencesHelper.CUSTOM_SAVES_FOLDER
import com.omnidroid.lib.preferences.SharedPreferencesHelper.OFFLINE_SAVE_STASH
import com.omnidroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException

/**
 * Manages reading, writing, and querying game saves and save states from a user-selected custom directory
 * or default internal app storage without unnecessary duplication.
 *
 * Supports offline stashing with deferred sync when a network folder is unreachable,
 * and verified transactional migration when changing save locations.
 */
class CustomSaveStorage(
    private val context: Context,
    private val directoriesManager: DirectoriesManager = DirectoriesManager(context),
    private val gameDao: GameDao? = null,
) {
    private val stashLock = Any()

    sealed class MigrationResult {
        object Success : MigrationResult()

        data class Failure(
            val error: String,
        ) : MigrationResult()
    }

    private val preferences by lazy { SharedPreferencesHelper.getSaveStoragePreferences(context) }

    fun getCustomSavesFolderUriString(): String? =
        preferences.getString(CUSTOM_SAVES_FOLDER, null)?.takeIf { it.isNotBlank() }

    fun isConfigured(): Boolean = getCustomSavesFolderUriString() != null

    fun isReachable(folderUriString: String? = null): Boolean {
        val folderStr = folderUriString ?: getCustomSavesFolderUriString() ?: return true
        return runCatching {
            val uri = Uri.parse(folderStr)
            if (isContentUri(uri)) {
                val doc = DocumentFile.fromTreeUri(context, uri)
                doc != null && doc.isDirectory && doc.canRead() && doc.canWrite()
            } else {
                val file = getFileDirectory(uri, folderStr)
                file.isDirectory && file.canRead() && file.canWrite()
            }
        }.getOrDefault(false)
    }

    fun clear() = setCustomFolderPreference(null)

    fun getDisplayName(): String? {
        val folderStr = getCustomSavesFolderUriString() ?: return null
        return runCatching {
            val uri = Uri.parse(folderStr)
            if (isContentUri(uri)) {
                DocumentFile.fromTreeUri(context, uri)?.name ?: uri.lastPathSegment
            } else {
                val path =
                    if (folderStr.startsWith("file://")) {
                        uri.path ?: folderStr
                    } else {
                        folderStr
                    }
                val file = File(path)
                file.name.ifBlank { file.path }
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: folderStr
    }

    // --- Offline Stash Store ---

    private fun getOfflineStashedPaths(): MutableSet<String> =
        synchronized(stashLock) {
            preferences.getStringSet(OFFLINE_SAVE_STASH, emptySet())?.toMutableSet() ?: mutableSetOf()
        }

    private fun markStashedLocally(relativePath: String) {
        synchronized(stashLock) {
            val current = getOfflineStashedPaths()
            current.add(relativePath)
            preferences.edit().putStringSet(OFFLINE_SAVE_STASH, current).apply()
        }
    }

    private fun unmarkStashedLocally(relativePath: String) {
        synchronized(stashLock) {
            val current = getOfflineStashedPaths()
            if (current.remove(relativePath)) {
                preferences.edit().putStringSet(OFFLINE_SAVE_STASH, current).apply()
            }
        }
    }

    fun isStashedLocally(relativePath: String): Boolean = getOfflineStashedPaths().contains(relativePath)

    // --- Unified File Operations ---

    fun readSave(relativePath: String): ByteArray? {
        // If file was stashed locally while offline, read the stashed version
        if (isStashedLocally(relativePath)) {
            val data = readInternal(relativePath)
            if (data != null && data.isNotEmpty()) return data
        }
        val folderStr = getCustomSavesFolderUriString()
        if (folderStr != null) {
            val uri = Uri.parse(folderStr)
            val customData = readFromTarget(uri, folderStr, relativePath)
            if (customData != null && customData.isNotEmpty()) {
                return customData
            }
            // Fallback to internal storage if custom is unreachable or file only exists locally
            return readInternal(relativePath)
        }
        return readInternal(relativePath)
    }

    fun writeSave(
        relativePath: String,
        data: ByteArray,
    ): Boolean {
        if (data.isEmpty()) return false
        val folderStr = getCustomSavesFolderUriString()
        if (folderStr != null) {
            val uri = Uri.parse(folderStr)
            val success = writeToTarget(uri, folderStr, relativePath, data)
            if (success) {
                // Successfully written to custom location; clean up local stash if present
                if (isStashedLocally(relativePath)) {
                    deleteInternal(relativePath)
                    unmarkStashedLocally(relativePath)
                }
                return true
            } else {
                // Custom storage is unreachable; stash locally in internal storage for deferred sync
                Timber.w("Custom storage unreachable; stashed $relativePath locally in internal storage")
                val stashedOk = writeInternal(relativePath, data)
                if (stashedOk) {
                    markStashedLocally(relativePath)
                }
                return stashedOk
            }
        }
        return writeInternal(relativePath, data)
    }

    fun getSaveInfo(relativePath: String): SaveInfo? {
        if (isStashedLocally(relativePath)) {
            val info = getInfoInternal(relativePath)
            if (info != null && info.exists) return info
        }
        val folderStr = getCustomSavesFolderUriString()
        if (folderStr != null) {
            val uri = Uri.parse(folderStr)
            val info = getInfoFromTarget(uri, folderStr, relativePath)
            if (info != null && info.exists) return info
            return getInfoInternal(relativePath)
        }
        return getInfoInternal(relativePath)
    }

    fun deleteSave(relativePath: String): Boolean {
        val folderStr = getCustomSavesFolderUriString()
        if (folderStr != null) {
            val uri = Uri.parse(folderStr)
            val deletedCustom = deleteFromTarget(uri, folderStr, relativePath)
            deleteInternal(relativePath)
            unmarkStashedLocally(relativePath)
            return deletedCustom
        }
        return deleteInternal(relativePath)
    }

    fun renameSave(
        oldRelativePath: String,
        newRelativePath: String,
    ): Boolean {
        val folderStr = getCustomSavesFolderUriString()
        if (folderStr != null) {
            val uri = Uri.parse(folderStr)
            val renamed = renameInTarget(uri, folderStr, oldRelativePath, newRelativePath)
            renameInternal(oldRelativePath, newRelativePath)
            if (isStashedLocally(oldRelativePath)) {
                unmarkStashedLocally(oldRelativePath)
                markStashedLocally(newRelativePath)
            }
            return renamed
        }
        return renameInternal(oldRelativePath, newRelativePath)
    }

    fun listSaveFiles(subPath: String? = null): List<String> {
        val folderStr = getCustomSavesFolderUriString() ?: return listInternal(subPath)
        return (listFromTarget(Uri.parse(folderStr), folderStr, subPath) + listInternal(subPath)).distinct()
    }

    internal fun listSaveFileInfos(
        subPath: String?,
        matches: (String) -> Boolean,
    ): Map<String, SaveInfo> {
        fun path(name: String) = if (subPath.isNullOrBlank()) name else "$subPath/$name"

        val local =
            listInternal(subPath)
                .filter(matches)
                .mapNotNull { name ->
                    getInfoInternal(path(name))?.takeIf { it.exists }?.let { name to it }
                }.toMap()
        val folder = getCustomSavesFolderUriString() ?: return local
        val uri = Uri.parse(folder)
        val custom =
            runCatching {
                if (isContentUri(uri)) {
                    safFolder(uri).listInfo(subPath, matches).filterValues { it.exists }
                } else {
                    listFromTarget(uri, folder, subPath)
                        .filter(matches)
                        .mapNotNull { name ->
                            getInfoFromTarget(uri, folder, path(name))?.takeIf { it.exists }?.let { name to it }
                        }.toMap()
                }
            }.getOrDefault(emptyMap())
        val stashed = getOfflineStashedPaths()
        return local + custom + local.filterKeys { path(it) in stashed }
    }

    suspend fun canSafelyDeleteLegacySave(
        srmFileName: String,
        systemId: String,
    ): Boolean {
        if (systemId == "ps3") return true
        val dao = gameDao ?: return false
        val stem = srmFileName.substringBeforeLast('.')
        val matchingSystems =
            runCatching { dao.selectAll() }
                .getOrNull()
                ?.filter { it.fileName.substringBeforeLast('.') == stem }
                ?.map { it.systemId }
                ?.toSet()
                ?: return false
        return matchingSystems.size == 1 && systemId in matchingSystems
    }

    suspend fun canSafelyDeleteLegacyState(
        coreName: String,
        romFileName: String,
        systemId: String,
    ): Boolean {
        if (SaveConsoleFolders.isUnambiguousStateOwner(coreName, romFileName, systemId)) {
            return true
        }
        val dao = gameDao ?: return false
        val matchingSystems =
            runCatching { dao.selectByFileName(romFileName) }
                .getOrNull()
                ?.map { it.systemId }
                ?.toSet()
                ?: return false
        return SaveConsoleFolders.isUnambiguousStateOwner(coreName, romFileName, systemId, matchingSystems)
    }

    // --- Deferred Sync for Stashed Files ---

    fun syncOfflineStash(): Boolean {
        if (!isConfigured()) return true
        val folderStr = getCustomSavesFolderUriString() ?: return true
        val stashed = getOfflineStashedPaths()
        if (stashed.isEmpty()) return true

        val uri = Uri.parse(folderStr)
        if (!isReachable(folderStr)) return false

        val toRemove = mutableListOf<String>()
        for (path in stashed) {
            val localFile = getInternalFile(path)
            if (!localFile.exists()) {
                toRemove.add(path)
                continue
            }
            val data = runCatching { localFile.readBytes() }.getOrNull() ?: continue
            val success = writeToTarget(uri, folderStr, path, data)
            if (success) {
                localFile.delete()
                toRemove.add(path)
            }
        }
        if (toRemove.isNotEmpty()) {
            synchronized(stashLock) {
                val current = getOfflineStashedPaths()
                current.removeAll(toRemove.toSet())
                preferences.edit().putStringSet(OFFLINE_SAVE_STASH, current).apply()
            }

            cleanEmptyDirectories(directoriesManager.getSavesDirectory())
            cleanEmptyDirectories(directoriesManager.getStatesDirectory())
            cleanEmptyDirectories(directoriesManager.getStatesPreviewDirectory())
        }
        return getOfflineStashedPaths().isEmpty()
    }

    // --- Verified Storage Migration ---

    suspend fun migrateStorage(
        fromUriString: String?,
        toUriString: String?,
    ): MigrationResult =
        withContext(Dispatchers.IO) {
            if (fromUriString == toUriString) return@withContext MigrationResult.Success

            if (fromUriString != null && !isReachable(fromUriString)) {
                return@withContext MigrationResult.Failure("Source storage is not reachable")
            }

            if (toUriString != null && !isReachable(toUriString)) {
                return@withContext MigrationResult.Failure("Destination storage is not reachable or writable")
            }

            // 1. Collect all files from source location and build console-aware transfer plan
            val filesToMove =
                try {
                    listAllFiles(fromUriString)
                } catch (e: Exception) {
                    Timber.w(e, "Failed to list the previous save location")
                    return@withContext MigrationResult.Failure("Failed to list source storage")
                }
            if (filesToMove.isEmpty()) {
                setCustomFolderPreference(toUriString)
                return@withContext MigrationResult.Success
            }

            val games =
                if (toUriString != null) {
                    runCatching { gameDao?.selectAll() }.getOrNull().orEmpty()
                } else {
                    emptyList()
                }
            val gamesByStem =
                games
                    .groupBy({ it.fileName.substringBeforeLast('.') }, { it.systemId })
                    .mapValues { it.value.toSet() }
            val gamesByFileName =
                games
                    .groupBy({ it.fileName }, { it.systemId })
                    .mapValues { it.value.toSet() }

            val sortedFiles =
                filesToMove.sortedWith(
                    compareBy<String>(
                        { SaveConsoleFolders.pathPriority(it) },
                        { it },
                    ),
                )

            val claimedDestinations = mutableMapOf<String, String>()
            val transferPlan = mutableListOf<Pair<String, String>>()
            for (sourcePath in sortedFiles) {
                val preferredDest =
                    if (toUriString != null) {
                        SaveConsoleFolders.toConsoleScopedPath(sourcePath, gamesByStem, gamesByFileName)
                    } else {
                        SaveConsoleFolders.toInternalPath(sourcePath)
                    }

                val existingClaim = claimedDestinations[preferredDest]
                val destPath =
                    if (existingClaim == null) {
                        preferredDest
                    } else if (toUriString == null &&
                        SaveConsoleFolders.isConsoleScoped(sourcePath) &&
                        SaveConsoleFolders.isConsoleScoped(existingClaim) &&
                        sourcePath != existingClaim
                    ) {
                        // Distinct consoles colliding on flat internal storage: keep console subfolder
                        sourcePath
                    } else {
                        Timber.i("Skipping legacy save superseded during migration: $sourcePath ($existingClaim)")
                        continue
                    }

                claimedDestinations[destPath] = sourcePath
                transferPlan.add(sourcePath to destPath)
            }

            // 2. Copy and verify each planned transfer
            val destinationBackups = linkedMapOf<String, File?>()
            val stashedInPlace = mutableSetOf<String>()
            try {
                for ((sourcePath, destPath) in transferPlan) {
                    val data =
                        readFromLocation(fromUriString, sourcePath)
                            ?: throw IOException("Failed to read $sourcePath from source")
                    if (toUriString == null &&
                        fromUriString != null &&
                        isStashedLocally(sourcePath) &&
                        getInternalFile(sourcePath).canonicalFile == getInternalFile(destPath).canonicalFile &&
                        data.contentEquals(readInternal(sourcePath))
                    ) {
                        stashedInPlace.add(sourcePath)
                        continue
                    }

                    val previous = readAtLocation(toUriString, destPath)
                    if (data.contentEquals(previous)) continue
                    val backup =
                        previous?.let {
                            val file = File.createTempFile("save-migration-", ".bak", context.cacheDir)
                            try {
                                file.writeBytes(it)
                            } catch (e: IOException) {
                                file.delete()
                                throw e
                            }
                            file
                        }
                    destinationBackups[destPath] = backup
                    if (!writeToLocation(toUriString, destPath, data)) {
                        throw IOException("Failed to write $destPath to destination")
                    }
                    if (!data.contentEquals(readAtLocation(toUriString, destPath))) {
                        throw IOException("Verification failed for $destPath at destination")
                    }
                }
            } catch (e: Exception) {
                for ((path, backup) in destinationBackups.entries.reversed()) {
                    val restored =
                        if (backup == null) {
                            deleteAtLocation(toUriString, path)
                        } else {
                            runCatching { writeToLocation(toUriString, path, backup.readBytes()) }.getOrDefault(false)
                        }
                    if (restored) backup?.delete()
                }
                Timber.w(e, "Save-folder migration failed")
                return@withContext MigrationResult.Failure(e.message.orEmpty())
            }
            destinationBackups.values.forEach { it?.delete() }

            // 3. Only delete from previous location if EVERY file was moved and verified
            for ((sourcePath, _) in transferPlan) {
                if (sourcePath in stashedInPlace && fromUriString != null) {
                    unmarkStashedLocally(sourcePath)
                    deleteFromTarget(Uri.parse(fromUriString), fromUriString, sourcePath)
                } else {
                    deleteFromLocation(fromUriString, sourcePath)
                }
            }

            if (fromUriString == null || toUriString == null) {
                cleanEmptyDirectories(directoriesManager.getSavesDirectory())
                cleanEmptyDirectories(directoriesManager.getStatesDirectory())
                cleanEmptyDirectories(directoriesManager.getStatesPreviewDirectory())
            }

            setCustomFolderPreference(toUriString)
            syncOfflineStash()
            MigrationResult.Success
        }

    fun listAllFiles(locationUriString: String?): List<String> {
        if (locationUriString == null) {
            val result = mutableListOf<String>()
            val savesDir = directoriesManager.getSavesDirectory()
            val statesDir = directoriesManager.getStatesDirectory()
            val previewsDir = directoriesManager.getStatesPreviewDirectory()

            savesDir.walkTopDown().filter { it.isFile }.forEach {
                result.add("saves/" + it.relativeTo(savesDir).path.replace('\\', '/'))
            }
            statesDir.walkTopDown().filter { it.isFile }.forEach {
                result.add("states/" + it.relativeTo(statesDir).path.replace('\\', '/'))
            }
            previewsDir.walkTopDown().filter { it.isFile }.forEach {
                result.add("state-previews/" + it.relativeTo(previewsDir).path.replace('\\', '/'))
            }
            return result
        }

        val uri = Uri.parse(locationUriString)
        val files = mutableListOf<String>()
        if (isContentUri(uri)) {
            files.addAll(safFolder(uri).listAll())
        } else {
            val root = getFileDirectory(uri, locationUriString)
            if (root.exists()) {
                root.walkTopDown().filter { it.isFile }.forEach {
                    files.add(it.relativeTo(root).path.replace('\\', '/'))
                }
            }
        }
        val stashed = getOfflineStashedPaths()
        return (files + stashed).distinct()
    }

    fun setCustomFolderPreference(toUriString: String?) {
        val prefs = preferences
        if (toUriString.isNullOrBlank()) {
            prefs.edit().remove(CUSTOM_SAVES_FOLDER).apply()
        } else {
            prefs.edit().putString(CUSTOM_SAVES_FOLDER, toUriString).apply()
        }
    }

    // --- Internal Storage Helpers ---

    fun getInternalFile(relativePath: String): File {
        val clean = relativePath.trimStart('/')
        return when {
            clean == "saves" -> directoriesManager.getSavesDirectory()
            clean.startsWith("saves/") ->
                File(directoriesManager.getSavesDirectory(), clean.removePrefix("saves/"))
            clean == "states" -> directoriesManager.getStatesDirectory()
            clean.startsWith("states/") ->
                File(directoriesManager.getStatesDirectory(), clean.removePrefix("states/"))
            clean == "state-previews" -> directoriesManager.getStatesPreviewDirectory()
            clean.startsWith("state-previews/") ->
                File(
                    directoriesManager.getStatesPreviewDirectory(),
                    clean.removePrefix("state-previews/"),
                )
            clean.endsWith(".srm") || clean.endsWith(".sav") ->
                File(directoriesManager.getSavesDirectory(), clean)
            clean.contains(".state") || clean.contains(".slot") ->
                File(directoriesManager.getStatesDirectory(), clean)
            else ->
                File(directoriesManager.getSavesDirectory(), clean)
        }
    }

    private fun writeInternal(
        relativePath: String,
        data: ByteArray,
    ): Boolean =
        runCatching {
            val file = getInternalFile(relativePath)
            val parent = file.parentFile
            if (parent != null && !parent.exists()) {
                if (!parent.mkdirs()) {
                    return@runCatching false
                }
            }
            if (parent != null && !parent.isDirectory) {
                return@runCatching false
            }
            val tempFile = File(parent, "${file.name}.tmp")
            tempFile.writeBytes(data)
            if (!tempFile.renameTo(file)) {
                file.writeBytes(data)
                tempFile.delete()
            }
            true
        }.getOrDefault(false)

    private fun readInternal(relativePath: String): ByteArray? =
        runCatching {
            val file = getInternalFile(relativePath)
            if (file.isFile && file.length() > 0L) file.readBytes() else null
        }.getOrNull()

    private fun getInfoInternal(relativePath: String): SaveInfo? =
        runCatching {
            val file = getInternalFile(relativePath)
            val exists = file.exists() && file.length() > 0L
            SaveInfo(exists, if (exists) file.lastModified() else 0L)
        }.getOrNull()

    private fun deleteInternal(relativePath: String): Boolean =
        runCatching {
            val file = getInternalFile(relativePath)
            file.delete()
        }.getOrDefault(false)

    private fun renameInternal(
        oldPath: String,
        newPath: String,
    ): Boolean =
        runCatching {
            val oldFile = getInternalFile(oldPath)
            val newFile = getInternalFile(newPath)
            newFile.parentFile?.mkdirs()
            if (oldFile.exists() && !newFile.exists()) {
                oldFile.renameTo(newFile)
            } else {
                false
            }
        }.getOrDefault(false)

    private fun listInternal(subPath: String?): List<String> =
        runCatching {
            if (subPath.isNullOrBlank()) {
                val saves =
                    directoriesManager
                        .getSavesDirectory()
                        .listFiles()
                        ?.filter { it.isFile }
                        ?.map { it.name }
                        ?: emptyList()
                val states =
                    directoriesManager
                        .getStatesDirectory()
                        .listFiles()
                        ?.filter { it.isFile }
                        ?.map { it.name }
                        ?: emptyList()
                saves + states
            } else {
                val dir = getInternalFile(subPath)
                dir.listFiles()?.filter { it.isFile }?.map { it.name } ?: emptyList()
            }
        }.getOrDefault(emptyList())

    // --- Custom Storage Helpers ---

    private fun readFromTarget(
        uri: Uri,
        folderStr: String,
        relativePath: String,
    ): ByteArray? =
        runCatching {
            if (isContentUri(uri)) {
                safFolder(uri).read(relativePath)
            } else {
                val file = getFile(uri, folderStr, relativePath)
                if (file.isFile && file.length() > 0L) file.readBytes() else null
            }
        }.onFailure {
            Timber.w(it, "Error reading $relativePath from target storage")
        }.getOrNull()

    private fun writeToTarget(
        uri: Uri,
        folderStr: String,
        relativePath: String,
        data: ByteArray,
    ): Boolean =
        runCatching {
            if (isContentUri(uri)) {
                safFolder(uri).write(relativePath, data)
            } else {
                val file = getFile(uri, folderStr, relativePath)
                file.parentFile?.mkdirs()
                val tempFile = File(file.parentFile, "${file.name}.tmp")
                tempFile.writeBytes(data)
                if (tempFile.renameTo(file)) {
                    true
                } else {
                    file.writeBytes(data)
                    tempFile.delete()
                    true
                }
            }
        }.onFailure {
            Timber.w(it, "Error writing $relativePath to target storage")
        }.getOrDefault(false)

    private fun getInfoFromTarget(
        uri: Uri,
        folderStr: String,
        relativePath: String,
    ): SaveInfo? =
        runCatching {
            if (isContentUri(uri)) {
                safFolder(uri).info(relativePath)
            } else {
                val file = getFile(uri, folderStr, relativePath)
                val exists = file.exists() && file.length() > 0L
                SaveInfo(exists, if (exists) file.lastModified() else 0L)
            }
        }.getOrNull()

    private fun deleteFromTarget(
        uri: Uri,
        folderStr: String,
        relativePath: String,
    ): Boolean =
        runCatching {
            if (isContentUri(uri)) {
                safFolder(uri).delete(relativePath)
            } else {
                val file = getFile(uri, folderStr, relativePath)
                file.delete()
            }
        }.getOrDefault(false)

    private fun renameInTarget(
        uri: Uri,
        folderStr: String,
        oldRelativePath: String,
        newRelativePath: String,
    ): Boolean =
        runCatching {
            if (isContentUri(uri)) {
                safFolder(uri).rename(oldRelativePath, newRelativePath)
            } else {
                val oldFile = getFile(uri, folderStr, oldRelativePath)
                val newFile = getFile(uri, folderStr, newRelativePath)
                newFile.parentFile?.mkdirs()
                if (oldFile.exists() && !newFile.exists()) {
                    oldFile.renameTo(newFile)
                } else {
                    false
                }
            }
        }.getOrDefault(false)

    private fun listFromTarget(
        uri: Uri,
        folderStr: String,
        subPath: String?,
    ): List<String> =
        runCatching {
            if (isContentUri(uri)) {
                safFolder(uri).list(subPath).toList()
            } else {
                val root = getFileDirectory(uri, folderStr)
                val targetDir = if (subPath.isNullOrBlank()) root else File(root, subPath)
                targetDir
                    .listFiles()
                    ?.filter { it.isFile }
                    ?.map { it.name } ?: emptyList()
            }
        }.getOrDefault(emptyList())

    // --- Location Abstraction Helpers ---

    private fun readFromLocation(
        uriString: String?,
        relativePath: String,
    ): ByteArray? =
        if (uriString != null && isStashedLocally(relativePath)) {
            readInternal(relativePath) ?: readAtLocation(uriString, relativePath)
        } else {
            readAtLocation(uriString, relativePath)
        }

    internal fun listFilesAtLocation(
        location: String?,
        relativeDirectory: String,
    ): List<String> {
        val directory =
            if (location == null) {
                getInternalFile(relativeDirectory)
            } else {
                val uri = Uri.parse(location)
                if (isContentUri(uri)) return safFolder(uri).listAll(relativeDirectory)
                getFile(uri, location, relativeDirectory)
            }
        if (!directory.exists()) return emptyList()
        return directory
            .walkTopDown()
            .onFail { _, error -> throw error }
            .filter(File::isFile)
            .map { file -> "$relativeDirectory/${file.relativeTo(directory).invariantSeparatorsPath}" }
            .toList()
    }

    internal fun readAtLocation(
        uriString: String?,
        relativePath: String,
    ): ByteArray? =
        when {
            uriString == null -> readMigrationFile(getInternalFile(relativePath))
            else -> {
                val uri = Uri.parse(uriString)
                if (isContentUri(uri)) {
                    safFolder(uri).read(relativePath)
                } else {
                    readMigrationFile(getFile(uri, uriString, relativePath))
                }
            }
        }

    private fun readMigrationFile(file: File): ByteArray? = if (file.exists()) file.readBytes() else null

    internal fun writeToLocation(
        uriString: String?,
        relativePath: String,
        data: ByteArray,
    ): Boolean =
        if (uriString == null) {
            writeInternal(relativePath, data)
        } else {
            writeToTarget(Uri.parse(uriString), uriString, relativePath, data)
        }

    internal fun deleteAtLocation(
        uriString: String?,
        relativePath: String,
    ): Boolean =
        if (uriString == null) {
            deleteInternal(relativePath)
        } else {
            deleteFromTarget(Uri.parse(uriString), uriString, relativePath)
        }

    private fun deleteFromLocation(
        uriString: String?,
        relativePath: String,
    ): Boolean {
        if (uriString != null && isStashedLocally(relativePath)) {
            deleteInternal(relativePath)
            unmarkStashedLocally(relativePath)
        }
        return deleteAtLocation(uriString, relativePath)
    }

    private fun cleanEmptyDirectories(directory: File) {
        directory.listFiles()?.filter { it.isDirectory }?.forEach { subDir ->
            cleanEmptyDirectories(subDir)
            if (subDir.listFiles().isNullOrEmpty()) {
                subDir.delete()
            }
        }
    }

    private fun safFolder(uri: Uri) = SafSaveFolder(context.contentResolver, uri)

    private fun isContentUri(uri: Uri): Boolean = uri.scheme == "content"

    private fun getFileDirectory(
        uri: Uri,
        folderStr: String,
    ): File =
        if (uri.scheme == "file") {
            File(uri.path ?: folderStr)
        } else {
            File(folderStr)
        }

    private fun getFile(
        uri: Uri,
        folderStr: String,
        relativePath: String,
    ): File {
        val root = getFileDirectory(uri, folderStr)
        return File(root, relativePath)
    }
}
