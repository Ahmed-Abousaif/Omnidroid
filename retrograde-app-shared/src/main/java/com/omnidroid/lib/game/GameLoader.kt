/*
 * GameLoader.kt
 *
 * Copyright (C) 2017 Retrograde Project
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.omnidroid.lib.game

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.omnidroid.lib.bios.BiosManager
import com.omnidroid.lib.core.ConsoleInstallPreferences
import com.omnidroid.lib.core.CoreAssetsException
import com.omnidroid.lib.core.CoreLibraryLocator
import com.omnidroid.lib.core.CoreUpdater
import com.omnidroid.lib.core.CoreVariable
import com.omnidroid.lib.core.CoreVariablesManager
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.OmnidroidLibrary
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.saves.Ps2MemoryCards
import com.omnidroid.lib.library.metaSystemID
import com.omnidroid.lib.saves.SaveState
import com.omnidroid.lib.saves.SavesCoherencyEngine
import com.omnidroid.lib.saves.SavesManager
import com.omnidroid.lib.saves.StatesManager
import com.omnidroid.lib.storage.DirectoriesManager
import com.omnidroid.lib.storage.RomFiles
import com.omnidroid.sevenzip.SevenZipException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import timber.log.Timber
import java.io.File

class GameLoader(
    private val omnidroidLibrary: OmnidroidLibrary,
    private val statesManager: StatesManager,
    private val savesManager: SavesManager,
    private val coreVariablesManager: CoreVariablesManager,
    private val retrogradeDatabase: RetrogradeDatabase,
    private val savesCoherencyEngine: SavesCoherencyEngine,
    private val directoriesManager: DirectoriesManager,
    private val biosManager: BiosManager,
    private val coreUpdater: CoreUpdater,
    private val coreApi: CoreUpdater.CoreManagerApi,
    private val sharedPreferences: SharedPreferences,
) {
    sealed class LoadingState {
        object LoadingCore : LoadingState()

        object LoadingGame : LoadingState()

        data class ExtractingGame(
            val percent: Int,
        ) : LoadingState()

        class Ready(
            val gameData: GameData,
        ) : LoadingState()
    }

    fun load(
        appContext: Context,
        game: Game,
        loadSave: Boolean,
        systemCoreConfig: SystemCoreConfig,
        directLoad: Boolean,
    ): Flow<LoadingState> =
        channelFlow {
            try {
                send(LoadingState.LoadingCore)

                val system = GameSystem.findById(game.systemId)
                if (system.metaSystemID() in ConsoleInstallPreferences(appContext).uninstalled()) {
                    throw GameLoaderException(GameLoaderError.CoreUninstalled)
                }

                if (!isArchitectureSupported(systemCoreConfig)) {
                    throw GameLoaderException(GameLoaderError.UnsupportedArchitecture)
                }

                val coreLibrary =
                    runCatching {
                        resolveCoreLibrary(appContext, systemCoreConfig.coreID)
                    }.getOrElse {
                        when (it) {
                            is CancellationException -> throw it
                            is CoreAssetsException ->
                                throw GameLoaderException(GameLoaderError.MissingAssets(it.coreID))
                            else -> throw GameLoaderException(GameLoaderError.LoadCore)
                        }
                    }

                send(LoadingState.LoadingGame)

                if (system.id == SystemID.PS2) {
                    biosManager.stageActivePs2Bios(game)
                }

                val missingBiosFiles = biosManager.getMissingBiosFiles(systemCoreConfig, game)
                if (missingBiosFiles.isNotEmpty()) {
                    throw GameLoaderException(GameLoaderError.MissingBiosFiles(missingBiosFiles))
                }

                var lastReportedPercent = -1
                val gameFiles =
                    runCatching {
                        val useVFS = systemCoreConfig.supportsLibretroVFS && directLoad
                        val dataFiles = retrogradeDatabase.dataFileDao().selectDataFilesForGame(game.id)
                        omnidroidLibrary.getGameFilesSuspend(game, dataFiles, useVFS) { decoded, total ->
                            if (total > 0L) {
                                val percent = ((decoded * 100L) / total).toInt().coerceIn(0, 100)
                                if (percent != lastReportedPercent) {
                                    lastReportedPercent = percent
                                    trySend(LoadingState.ExtractingGame(percent))
                                }
                            }
                        }
                    }.getOrElse {
                        when (it) {
                            is SevenZipException ->
                                throw GameLoaderException(GameLoaderError.ArchiveError(it.error.message))
                            else -> throw it
                        }
                    }

                val saveRAMData =
                    runCatching {
                        savesManager.getSaveRAM(game, systemCoreConfig)
                    }.getOrElse { throw GameLoaderException(GameLoaderError.Saves) }

                val quickSaveResult =
                    runCatching {
                        if (systemCoreConfig.statesSupported &&
                            loadSave &&
                            !savesCoherencyEngine.shouldDiscardAutoSaveState(
                                game,
                                systemCoreConfig.coreID,
                            )
                        ) {
                            statesManager.getAutoSave(game, systemCoreConfig.coreID)
                        } else {
                            null
                        }
                    }
                quickSaveResult.exceptionOrNull()?.let {
                    if (it is CancellationException) throw it
                    Timber.e(it, "Cannot read autosave; continuing without restoring it")
                }

                val coreVariables =
                    coreVariablesManager
                        .getOptionsForCore(system.id, systemCoreConfig)
                        .toTypedArray()

                val systemDirectory = directoriesManager.getSystemDirectory()
                val savesDirectory = directoriesManager.getSavesDirectory()
                if (systemCoreConfig.coreID == CoreID.ARMSX2) {
                    // On failure the core keeps its old card folder, so the game still starts with its saves.
                    runCatching { Ps2MemoryCards.prepare(systemDirectory, savesDirectory) }
                        .onFailure { Timber.e(it, "Could not move PS2 memory cards to the saves folder") }
                }

                send(
                    LoadingState.Ready(
                        GameData(
                            game,
                            coreLibrary,
                            gameFiles,
                            quickSaveResult.getOrNull(),
                            saveRAMData,
                            coreVariables,
                            systemDirectory,
                            savesDirectory,
                            autoSaveLoadError = quickSaveResult.exceptionOrNull() as? Exception,
                        ),
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: GameLoaderException) {
                Timber.e(e, "Error while preparing game")
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Error while preparing game")
                throw GameLoaderException(GameLoaderError.Generic)
            }
        }

    suspend fun ensureCoreDownloaded(
        context: Context,
        coreID: CoreID,
    ): File {
        val existing = CoreLibraryLocator.find(context, coreID)
        if (existing != null && existing.exists() && existing.length() > 0L) {
            return existing
        }
        coreUpdater.downloadCores(context, listOf(coreID))
        return CoreLibraryLocator.find(context, coreID)
            ?: throw GameLoaderException(GameLoaderError.LoadCore)
    }

    private fun isArchitectureSupported(systemCoreConfig: SystemCoreConfig): Boolean {
        val supportedOnlyArchitectures = systemCoreConfig.supportedOnlyArchitectures ?: return true
        return Build.SUPPORTED_ABIS
            .toSet()
            .intersect(supportedOnlyArchitectures)
            .isNotEmpty()
    }

    private suspend fun resolveCoreLibrary(
        context: Context,
        coreID: CoreID,
    ): String {
        coreUpdater.downloadCores(context, listOf(coreID))

        return CoreLibraryLocator.find(context, coreID)?.absolutePath
            ?: throw GameLoaderException(GameLoaderError.LoadCore)
    }

    @Suppress("ArrayInDataClass")
    data class GameData(
        val game: Game,
        val coreLibrary: String,
        val gameFiles: RomFiles,
        val quickSaveData: SaveState?,
        val saveRAMData: ByteArray?,
        val coreVariables: Array<CoreVariable>,
        val systemDirectory: File,
        val savesDirectory: File,
        val autoSaveLoadError: Exception? = null,
    )
}
