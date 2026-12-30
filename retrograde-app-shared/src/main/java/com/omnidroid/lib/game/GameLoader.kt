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

import com.omnidroid.lib.core.CoreChecksums
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.omnidroid.archive.ArchiveException
import com.omnidroid.lib.R
import com.omnidroid.lib.bios.BiosManager
import com.omnidroid.lib.core.BackgroundDownloads
import com.omnidroid.lib.core.ConsoleInstallPreferences
import com.omnidroid.lib.core.CoreAssets
import com.omnidroid.lib.core.CoreAssetsException
import com.omnidroid.lib.core.CoreDownloadProgress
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
import com.omnidroid.lib.library.metaSystemID
import com.omnidroid.lib.library.scan.ChdFamily
import com.omnidroid.lib.saves.Ps2MemoryCards
import com.omnidroid.lib.saves.SaveState
import com.omnidroid.lib.saves.SavesCoherencyEngine
import com.omnidroid.lib.saves.SavesManager
import com.omnidroid.lib.saves.StatesManager
import com.omnidroid.lib.storage.DirectoriesManager
import com.omnidroid.lib.storage.RomFiles
import com.omnidroid.lib.storage.local.ChildChdException
import com.omnidroid.lib.storage.local.CiaGameFiles
import com.omnidroid.lib.storage.local.CiaNotPlayableException
import com.omnidroid.lib.storage.local.JoinedChds
import com.omnidroid.lib.storage.local.NotEnoughSpaceException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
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

        data class DownloadingCore(
            val progress: CoreDownloadProgress,
        ) : LoadingState()

        object LoadingGame : LoadingState()

        /** Copying or unpacking the game before it can start. */
        data class PreparingGame(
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
                        resolveCoreLibrary(appContext, systemCoreConfig.coreID) {
                            trySend(LoadingState.DownloadingCore(it))
                        }
                    }.getOrElse {
                        when (it) {
                            is CancellationException -> throw it
                            // Already says what went wrong, such as waiting for Wi-Fi.
                            is GameLoaderException -> throw it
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
                        val reportProgress = { decoded: Long, total: Long ->
                            if (total > 0L) {
                                val percent = ((decoded * 100L) / total).toInt().coerceIn(0, 100)
                                if (percent != lastReportedPercent) {
                                    lastReportedPercent = percent
                                    trySend(LoadingState.PreparingGame(percent))
                                }
                            }
                        }
                        // A CIA is opened in place and only its game content is passed on, never the whole file.
                        val isCia = system.id == SystemID.NINTENDO_3DS && CiaGameFiles.isCia(game.fileName)
                        val withChildChds =
                            JoinedChds.prepare(
                                appContext,
                                game,
                                dataFiles,
                                ChdFamily(retrogradeDatabase.chdFileDao().selectAll()),
                                { ensureActive() },
                                reportProgress,
                            ) { plainGame, plainFiles ->
                                omnidroidLibrary.getGameFilesSuspend(plainGame, plainFiles, false, reportProgress)
                            }
                        val provided =
                            withChildChds
                                ?: omnidroidLibrary.getGameFilesSuspend(
                                    game,
                                    dataFiles,
                                    useVFS || isCia,
                                    reportProgress,
                                )
                        val files =
                            if (isCia) {
                                CiaGameFiles.prepare(appContext, provided, useVFS, { ensureActive() }, reportProgress)
                            } else {
                                provided
                            }
                        // FCEUmm swaps Famicom Disk System sides itself and cannot open .m3u playlists.
                        val usesPlaylist = system.hasMultiDiskSupport && system.id != SystemID.NES
                        if (usesPlaylist) DiscPlaylist.addTo(appContext, files) else files
                    }.getOrElse {
                        when (it) {
                            is ArchiveException ->
                                throw GameLoaderException(GameLoaderError.ArchiveError(it.error.message))
                            is NotEnoughSpaceException ->
                                throw GameLoaderException(GameLoaderError.NotEnoughSpace(it.requiredBytes))
                            is ChildChdException -> {
                                Timber.e(it, "Could not apply a child CHD")
                                throw GameLoaderException(
                                    GameLoaderError.ArchiveError(appContext.getString(R.string.child_chd_error)),
                                )
                            }
                            is CiaNotPlayableException ->
                                throw GameLoaderException(GameLoaderError.ArchiveError(ciaMessage(appContext, it)))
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

    /** Native backends share code with the app, so they are updated whenever the network allows it. */
    suspend fun ensureCoreDownloaded(
        context: Context,
        coreID: CoreID,
        onProgress: (CoreDownloadProgress) -> Unit = {},
    ): File {
        requireAllowedDownload(context, coreID)
        try {
            return updateCore(context, coreID, throttled(onProgress))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.w(error, "Could not update ${coreID.coreDisplayName}")
            return CoreLibraryLocator.find(context, coreID) ?: throw GameLoaderException(GameLoaderError.LoadCore)
        }
    }

    private fun ciaMessage(
        context: Context,
        error: CiaNotPlayableException,
    ): String =
        context.getString(
            when (error.kind) {
                CiaNotPlayableException.Reason.ENCRYPTED -> R.string.cia_error_encrypted
                CiaNotPlayableException.Reason.NOT_A_GAME -> R.string.cia_error_not_a_game
                CiaNotPlayableException.Reason.INVALID -> R.string.cia_error_invalid
            },
        )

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
        onProgress: (CoreDownloadProgress) -> Unit,
    ): String {
        // A core from the previous release still plays, so never make the player wait for mobile data
        // or fail offline because of an update. Wi-Fi updates it here or in the background.
        val installed = CoreLibraryLocator.find(context, coreID)
        if (installed != null &&
            CoreLibraryLocator.findCurrent(context, coreID) == null &&
            !BackgroundDownloads.areAllowed(context) &&
            CoreAssets.isReady(context, coreID)
        ) {
            return installed.absolutePath
        }
        requireAllowedDownload(context, coreID)
        return try {
            updateCore(context, coreID, throttled(onProgress)).absolutePath
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: CoreAssetsException) {
            // Support files from the previous release are enough to play.
            installed?.absolutePath?.takeIf { CoreAssets.isReady(context, coreID) } ?: throw error
        } catch (error: Exception) {
            Timber.w(error, "Could not update ${coreID.coreDisplayName}")
            CoreLibraryLocator.find(context, coreID)?.absolutePath ?: throw error
        }
    }

    /** The player asked for downloads on Wi-Fi only, and nothing can play until this one ends. */
    private fun requireAllowedDownload(
        context: Context,
        coreID: CoreID,
    ) {
        if (CoreLibraryLocator.find(context, coreID) != null || !BackgroundDownloads.waitForWifi(context)) return
        val size = CoreChecksums.load(context)?.downloadSize(listOf(coreID))
        throw GameLoaderException(GameLoaderError.WaitingForWifi(size))
    }

    private suspend fun updateCore(
        context: Context,
        coreID: CoreID,
        onProgress: (CoreDownloadProgress) -> Unit,
    ): File {
        coreUpdater.downloadCores(context, listOf(coreID), onProgress)
        return CoreLibraryLocator.find(context, coreID) ?: throw GameLoaderException(GameLoaderError.LoadCore)
    }

    /** Reports whole percents only, so a fast download does not flood the loading screen. */
    private fun throttled(report: (CoreDownloadProgress) -> Unit): (CoreDownloadProgress) -> Unit {
        var lastPercent = -1L
        return { progress ->
            val percent = if (progress.totalBytes > 0L) progress.downloadedBytes * 100 / progress.totalBytes else 0L
            if (percent != lastPercent) {
                lastPercent = percent
                report(progress)
            }
        }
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
