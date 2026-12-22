package com.omnidroid.app.mobile.feature.gamedetails

import android.content.Context
import android.net.Uri
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.library.ThreeDsTitles
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.db.entity.UnrecognizedFile
import com.omnidroid.lib.library.scan.CiaContent
import com.omnidroid.lib.library.scan.DetectionRules
import com.omnidroid.lib.storage.DirectoriesManager
import com.omnidroid.lib.storage.local.ChannelBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Updates and DLC for a 3DS game. The library scan leaves update and DLC CIAs out of the game list and
 * records them as unrecognised files, naming their title ID; those that share the game's title ID are
 * offered here, and installing one copies it into the emulator's SD card.
 */
class ThreeDsAddons(
    private val appContext: Context,
    private val retrogradeDb: RetrogradeDatabase,
    private val scope: CoroutineScope,
    game: Flow<Game>,
    initialGame: Game?,
) {
    data class Addon(
        val fileUri: String,
        val fileName: String,
        val kind: CiaContent.Kind,
        val titleId: Long,
        val version: Int?,
        val installedVersion: Int?,
    ) {
        val isInstalled: Boolean get() = installedVersion != null
    }

    data class State(
        /** False when the game file does not say its title ID, so nothing can be matched to it. */
        val titleKnown: Boolean = true,
        val addons: List<Addon> = emptyList(),
        /** The add-on being installed or removed, by file address. */
        val busyUri: String? = null,
        val failedFileName: String? = null,
    )

    private val savesDirectory by lazy { DirectoriesManager(appContext).getSavesDirectory() }
    private val refresh = MutableStateFlow(0)
    private val busy = MutableStateFlow<String?>(null)
    private val failed = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val state: StateFlow<State?> =
        game
            .distinctUntilChangedBy { it.systemId to it.fileUri }
            .flatMapLatest { current ->
                if (current.systemId != SystemID.NINTENDO_3DS.dbname) return@flatMapLatest flowOf(null)
                val titleId = gameTitleId(current)
                combine(
                    retrogradeDb.unrecognizedFileDao().observeAll(),
                    refresh,
                    busy,
                    failed,
                ) { files, _, busyUri, failedName ->
                    if (titleId == null) {
                        State(titleKnown = false)
                    } else {
                        State(addons = addonsFor(titleId, files), busyUri = busyUri, failedFileName = failedName)
                    }
                }
            }.flowOn(Dispatchers.IO)
            .stateIn(
                scope,
                SharingStarted.WhileSubscribed(5_000),
                if (initialGame?.systemId == SystemID.NINTENDO_3DS.dbname) State() else null,
            )

    fun setInstalled(
        addon: Addon,
        installed: Boolean,
    ) {
        if (busy.value != null) return
        busy.value = addon.fileUri
        failed.value = null
        scope.launch(Dispatchers.IO) {
            try {
                if (installed) {
                    val source =
                        ChannelBytes.open(appContext, Uri.parse(addon.fileUri))
                            ?: error("Cannot open ${addon.fileName}")
                    source.use { ThreeDsTitles.install(it, savesDirectory) }
                } else {
                    ThreeDsTitles.uninstall(savesDirectory, addon.titleId)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.e(error, "Could not ${if (installed) "install" else "remove"} ${addon.fileName}")
                if (installed) ThreeDsTitles.uninstall(savesDirectory, addon.titleId)
                failed.value = addon.fileName
            } finally {
                busy.value = null
                refresh.value++
            }
        }
    }

    private fun gameTitleId(game: Game): Long? {
        // A game inside an archive is read from its copy only when it starts, so it cannot be matched here.
        val document = Uri.decode(game.fileUri)
        if (!document.endsWith(game.fileName, ignoreCase = true)) return null
        return runCatching {
            ChannelBytes.open(appContext, Uri.parse(game.fileUri))?.use { CiaContent.titleIdOf(game.fileName, it) }
        }.onFailure { Timber.w(it, "Could not read the title ID of ${game.fileName}") }
            .getOrNull()
    }

    private fun addonsFor(
        gameTitleId: Long,
        files: List<UnrecognizedFile>,
    ): List<Addon> {
        val wanted = ThreeDsTitles.addonIds(gameTitleId).toSet()
        return files
            .mapNotNull { file ->
                val kind =
                    when {
                        file.reason.startsWith(DetectionRules.CIA_UPDATE_REASON) -> CiaContent.Kind.UPDATE
                        file.reason.startsWith(DetectionRules.CIA_DLC_REASON) -> CiaContent.Kind.DLC
                        else -> return@mapNotNull null
                    }
                val titleId =
                    TITLE_IN_REASON
                        .find(file.reason)
                        ?.groupValues
                        ?.get(1)
                        ?.toULongOrNull(16)
                        ?.toLong()
                        ?: return@mapNotNull null
                if (titleId !in wanted) return@mapNotNull null
                Addon(
                    fileUri = file.fileUri,
                    fileName = file.fileName,
                    kind = kind,
                    titleId = titleId,
                    version = ciaVersion(file.fileUri),
                    installedVersion = ThreeDsTitles.installed(savesDirectory, titleId)?.version,
                )
            }.sortedWith(compareBy({ it.kind }, { it.fileName.lowercase() }))
    }

    private fun ciaVersion(fileUri: String): Int? =
        runCatching {
            ChannelBytes.open(appContext, Uri.parse(fileUri))?.use { CiaContent.read(it)?.titleVersion }
        }.getOrNull()

    private companion object {
        val TITLE_IN_REASON = Regex("""\(title ([0-9A-Fa-f]{16})\)""")
    }
}
