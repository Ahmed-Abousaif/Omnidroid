// Retain the established backend package for existing imports.
@file:Suppress("ktlint:standard:package-name")

package com.omnidroid.app.shared.game.backend.switch_backend

import android.app.Activity
import android.view.ViewGroup
import androidx.preference.PreferenceManager
import com.omnidroid.app.shared.switch_emu.EdenBridge
import com.omnidroid.lib.backend.ConsoleBackendRuntime
import com.omnidroid.lib.backend.switch_backend.SwitchBackendDescriptor
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.scan.SwitchContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.yuzu.yuzu_emu.utils.GameMetadata
import timber.log.Timber
import java.io.IOException

class SwitchBackendRuntime(
    private val database: () -> RetrogradeDatabase,
) : ConsoleBackendRuntime {
    override suspend fun prepare(
        activity: Activity,
        game: Game,
        config: SystemCoreConfig,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val context = activity.applicationContext
                check(EdenBridge.awaitStop()) { "The previous Switch session is still stopping" }
                EdenBridge.initialize(context)
                try {
                    EdenBridge.synchronizeSaves(context, restore = true)
                } catch (failure: IOException) {
                    Timber.w(failure, "Could not reconcile Switch saves before launch")
                }
                registerAddons(game)
            }
        }

    /** Hands Eden the game's enabled updates and DLC, found by the library scan. */
    private fun registerAddons(game: Game) {
        val gamePath = EdenBridge.launchPath(game.fileUri)
        val programId = runCatching { GameMetadata.getProgramId(gamePath) }.getOrNull()
        val titleId = programId?.let(SwitchContent::hexFromDecimal)
        val addons =
            runCatching {
                val dao = database().switchContentDao()
                // Cartridge dumps rarely name their title ID; remember the one Eden read.
                if (titleId != null) dao.setBaseTitleId(game.fileUri, titleId)
                val baseTitleId = titleId ?: dao.selectByUri(game.fileUri)?.baseTitleId
                baseTitleId?.let(dao::selectAddons).orEmpty().filter { it.isEnabled }
            }.onFailure { Timber.w(it, "Could not read Switch updates and DLC") }
                .getOrDefault(emptyList())
        EdenBridge.registerContent(
            gamePath,
            programId?.takeIf { titleId != null },
            addons.map { EdenBridge.launchPath(it.fileUri) },
        )
    }

    override fun createSession(
        activity: Activity,
        game: Game,
        config: SystemCoreConfig,
        container: ViewGroup,
        onExit: (Int) -> Unit,
    ) = SwitchBackendSession(
        activity,
        game,
        PreferenceManager.getDefaultSharedPreferences(activity),
        SwitchBackendDescriptor().capabilities(config),
        onExit,
    )
}
