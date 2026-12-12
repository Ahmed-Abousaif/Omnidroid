package com.omnidroid.lib.saves

import com.omnidroid.common.kotlin.runCatchingWithRetry
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

class StatesManager(
    private val directoriesManager: DirectoriesManager,
    private val customSaveStorage: CustomSaveStorage =
        CustomSaveStorage(directoriesManager.context, directoriesManager),
) {
    private val writes = Mutex()

    data class SlotInfo(
        val index: Int,
        val saveInfo: SaveInfo,
    )

    suspend fun getSlotSave(
        game: Game,
        coreID: CoreID,
        index: Int,
    ): SaveState? =
        withContext(Dispatchers.IO) {
            require(index >= 0 && index < Int.MAX_VALUE)
            writes.withLock { getSaveState(game, getSlotSaveFileName(game, index), coreID.coreName) }
        }

    suspend fun setSlotSave(
        game: Game,
        saveState: SaveState,
        coreID: CoreID,
        index: Int,
    ) = withContext(Dispatchers.IO) {
        require(index >= 0 && index < Int.MAX_VALUE)
        writes.withLock {
            setSaveState(game, getSlotSaveFileName(game, index), coreID.coreName, saveState)
        }
    }

    /** Allocate only after capture, and serialize allocation with writes to avoid replacing another slot. */
    suspend fun setNewSlotSave(
        game: Game,
        coreID: CoreID,
        saveState: SaveState,
    ): Int =
        withContext(Dispatchers.IO) {
            writes.withLock {
                val index = getSlotIndices(game, coreID.coreName).last() + 1
                require(index < Int.MAX_VALUE) { "No more save slots available" }
                setSaveState(game, getSlotSaveFileName(game, index), coreID.coreName, saveState)
                index
            }
        }

    /** The quick save uses slot file 0, which the numbered slot list never shows. */
    suspend fun getQuickSave(
        game: Game,
        coreID: CoreID,
    ): SaveState? =
        withContext(Dispatchers.IO) {
            writes.withLock { getSaveState(game, getQuickSaveFileName(game), coreID.coreName) }
        }

    suspend fun setQuickSave(
        game: Game,
        coreID: CoreID,
        saveState: SaveState,
    ) = withContext(Dispatchers.IO) {
        writes.withLock {
            setSaveState(game, getQuickSaveFileName(game), coreID.coreName, saveState)
        }
    }

    suspend fun getAutoSaveInfo(
        game: Game,
        coreID: CoreID,
    ): SaveInfo =
        withContext(Dispatchers.IO) {
            val autoSaveFileName = getAutoSaveFileName(game)
            findStateInfo(game, autoSaveFileName, coreID.coreName)
        }

    suspend fun getAutoSave(
        game: Game,
        coreID: CoreID,
    ) = withContext(Dispatchers.IO) {
        writes.withLock { getSaveState(game, getAutoSaveFileName(game), coreID.coreName) }
    }

    suspend fun setAutoSave(
        game: Game,
        coreID: CoreID,
        saveState: SaveState,
    ) = withContext(Dispatchers.IO) {
        writes.withLock {
            setSaveState(game, getAutoSaveFileName(game), coreID.coreName, saveState)
        }
    }

    suspend fun getSavedSlotsInfo(
        game: Game,
        coreID: CoreID,
    ): List<SlotInfo> =
        withContext(Dispatchers.IO) {
            if (coreID == CoreID.ARMSX3) {
                val slots = Ps3StateSlots.forGame(directoriesManager.context, game)
                return@withContext slots.indices().map { SlotInfo(it, slots.info(it)) }
            }
            writes.withLock {
                val pattern = slotFilePattern(game)
                val saved = mutableMapOf<Int, SaveInfo>()
                for (directory in stateSearchDirs(game, coreID.coreName)) {
                    for ((name, info) in customSaveStorage.listSaveFileInfos(directory, pattern::matches)) {
                        getSlotIndex(pattern, name)?.let { saved.putIfAbsent(it, info) }
                    }
                }
                allSlotIndices(saved.keys).map { index ->
                    SlotInfo(index, saved[index] ?: SaveInfo(false, 0L))
                }
            }
        }

    /** Deletes the state in [index] wherever it is stored. Returns false when a copy could not be deleted. */
    suspend fun deleteSlotSave(
        game: Game,
        coreID: CoreID,
        index: Int,
    ): Boolean = deleteState(game, coreID, getSlotSaveFileName(game, index))

    suspend fun deleteAutoSave(
        game: Game,
        coreID: CoreID,
    ): Boolean = deleteState(game, coreID, getAutoSaveFileName(game))

    private suspend fun deleteState(
        game: Game,
        coreID: CoreID,
        fileName: String,
    ): Boolean =
        withContext(Dispatchers.IO) {
            writes.withLock {
                // Older versions stored states elsewhere, and one left behind would take this one's place.
                val paths = stateSearchPaths(game, coreID.coreName, fileName).flatMap { listOf(it, "$it.metadata") }
                for (path in paths) {
                    if (customSaveStorage.getSaveInfo(path)?.exists == true) customSaveStorage.deleteSave(path)
                }
                // Some paths are the same file, so what is left says more than each delete's result.
                paths.none { customSaveStorage.getSaveInfo(it)?.exists == true }
            }
        }

    private fun getSlotIndices(
        game: Game,
        coreName: String,
    ): List<Int> {
        val pattern = slotFilePattern(game)
        val savedIndices =
            stateSearchDirs(game, coreName)
                .flatMap(customSaveStorage::listSaveFiles)
                .mapNotNull { getSlotIndex(pattern, it) }
        return allSlotIndices(savedIndices)
    }

    private fun slotFilePattern(game: Game) = Regex("${Regex.escape(game.fileName)}\\.slot([1-9][0-9]*)")

    private fun getSlotIndex(
        pattern: Regex,
        name: String,
    ): Int? =
        pattern
            .matchEntire(name)
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
            ?.minus(1)

    private fun allSlotIndices(saved: Collection<Int>): List<Int> =
        ((0 until DEFAULT_STATES) + saved).distinct().sorted()

    private suspend fun getSaveState(
        game: Game,
        fileName: String,
        coreName: String,
    ): SaveState? {
        return runCatchingWithRetry(FILE_ACCESS_RETRIES) {
            customSaveStorage.syncOfflineStash()

            val paths = stateSearchPaths(game, coreName, fileName)
            var foundPath: String? = null
            var rawBytes: ByteArray? = null
            for (path in paths) {
                val bytes = customSaveStorage.readSave(path)
                if (bytes != null && bytes.isNotEmpty()) {
                    foundPath = path
                    rawBytes = bytes
                    break
                }
            }
            if (rawBytes == null) return@runCatchingWithRetry null

            val uncompressed = rawBytes.decompressGzipIfNeeded()
            if (uncompressed.isEmpty()) throw IOException("Save state is empty")

            val metaBytes =
                customSaveStorage.readSave("$foundPath.metadata")
                    ?: if (foundPath == "states/$fileName" || foundPath == fileName) {
                        customSaveStorage.readSave("states/$coreName/$fileName.metadata")
                    } else {
                        null
                    }
            val metadata =
                if (metaBytes != null && metaBytes.isNotEmpty()) {
                    Json.decodeFromString(SaveState.Metadata.serializer(), metaBytes.decodeToString())
                } else {
                    SaveState.Metadata()
                }
            SaveState(uncompressed, metadata)
        }.getOrThrow()
    }

    private suspend fun setSaveState(
        game: Game,
        fileName: String,
        coreName: String,
        saveState: SaveState,
    ) {
        require(saveState.state.isNotEmpty()) { "Cannot write an empty save state" }
        runCatchingWithRetry(FILE_ACCESS_RETRIES) {
            val compressed = saveState.state.compressGzip()
            val metadataJson = Json.encodeToString(SaveState.Metadata.serializer(), saveState.metadata)
            val statePath = "${writeStateDir(game, coreName, fileName)}/$fileName"
            val stateOk = customSaveStorage.writeSave(statePath, compressed)
            val metaOk = customSaveStorage.writeSave("$statePath.metadata", metadataJson.encodeToByteArray())
            if (!stateOk || !metaOk) {
                throw IOException("Failed to write save state $fileName")
            }
            cleanupLegacyStateIfSafe(game, coreName, fileName, statePath)
            customSaveStorage.syncOfflineStash()
        }.getOrThrow()
    }

    private fun findStateInfo(
        game: Game,
        fileName: String,
        coreName: String,
    ): SaveInfo {
        for (path in stateSearchPaths(game, coreName, fileName)) {
            val info = customSaveStorage.getSaveInfo(path)
            if (info != null && info.exists) {
                return info
            }
        }
        return SaveInfo(false, 0L)
    }

    private fun consoleStateDir(
        game: Game,
        coreName: String,
    ): String = "states/${SaveConsoleFolders.forSystemId(game.systemId)}/$coreName"

    private fun stateSearchPaths(
        game: Game,
        coreName: String,
        fileName: String,
    ): List<String> =
        stateSearchDirs(game, coreName).map { directory ->
            if (directory == null) fileName else "$directory/$fileName"
        }

    private fun stateSearchDirs(
        game: Game,
        coreName: String,
    ): List<String?> {
        val consoleDir = consoleStateDir(game, coreName)
        val coreDir = "states/$coreName"
        return if (customSaveStorage.isConfigured()) {
            listOf(consoleDir, coreDir, "states", null)
        } else {
            listOf(coreDir, consoleDir, "states", null)
        }
    }

    private fun writeStateDir(
        game: Game,
        coreName: String,
        fileName: String,
    ): String {
        val consoleDir = consoleStateDir(game, coreName)
        if (customSaveStorage.isConfigured()) {
            return consoleDir
        }
        if (customSaveStorage.getSaveInfo("$consoleDir/$fileName")?.exists == true) {
            return consoleDir
        }
        return "states/$coreName"
    }

    private suspend fun cleanupLegacyStateIfSafe(
        game: Game,
        coreName: String,
        fileName: String,
        writtenPath: String,
    ) {
        if (!customSaveStorage.isConfigured()) return
        val legacyPath = "states/$coreName/$fileName"
        if (writtenPath == legacyPath) return
        if (customSaveStorage.isStashedLocally(writtenPath) ||
            customSaveStorage.isStashedLocally("$writtenPath.metadata")
        ) {
            return
        }
        if (customSaveStorage.getSaveInfo(writtenPath)?.exists != true) return
        val hasLegacyState = customSaveStorage.getSaveInfo(legacyPath)?.exists == true
        val hasLegacyMeta = customSaveStorage.getSaveInfo("$legacyPath.metadata")?.exists == true
        if (!hasLegacyState && !hasLegacyMeta) return
        if (customSaveStorage.canSafelyDeleteLegacyState(coreName, game.fileName, game.systemId)) {
            if (hasLegacyState) customSaveStorage.deleteSave(legacyPath)
            if (hasLegacyMeta) customSaveStorage.deleteSave("$legacyPath.metadata")
        }
    }

    private fun ByteArray.compressGzip(): ByteArray =
        ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { it.write(this) }
            baos.toByteArray()
        }

    private fun ByteArray.decompressGzipIfNeeded(): ByteArray {
        if (size >= 2 && this[0] == 0x1f.toByte() && this[1] == 0x8b.toByte()) {
            return GZIPInputStream(ByteArrayInputStream(this)).use { it.readBytes() }
        }
        return this
    }

    private fun getAutoSaveFileName(game: Game) = "${game.fileName}.state"

    private fun getQuickSaveFileName(game: Game) = "${game.fileName}.slot0"

    private fun getSlotSaveFileName(
        game: Game,
        index: Int,
    ) = "${game.fileName}.slot${index + 1}"

    companion object {
        const val DEFAULT_STATES = 4
        private const val FILE_ACCESS_RETRIES = 3
    }
}
