package com.omnidroid.app.shared.game.backend.vita

import android.app.Activity
import android.net.Uri
import android.view.ViewGroup
import androidx.preference.PreferenceManager
import com.omnidroid.R
import com.omnidroid.app.shared.vita.Vita3kBridge
import com.omnidroid.lib.backend.ConsoleBackendRuntime
import com.omnidroid.lib.backend.vita.VitaBackendDescriptor
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.scan.VitaContent
import com.omnidroid.lib.saves.Ps3SaveArchive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class VitaBackendRuntime : ConsoleBackendRuntime {
    override suspend fun prepare(
        activity: Activity,
        game: Game,
        config: SystemCoreConfig,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                check(VitaBackendDescriptor.firmwareInstalled(activity)) {
                    activity.getString(R.string.vita_error_firmware)
                }
                val id = Vita3kBridge.ensureInstalled(activity, Uri.parse(game.fileUri))
                // Restore backed-up saves; native files written after the backup win.
                dependencies(activity).savesManager().getSaveRAM(game, config)?.let { saved ->
                    Vita3kBridge.withDataAccess(activity) {
                        Ps3SaveArchive.restore(
                            VitaBackendDescriptor.saveDataDir(activity).apply { mkdirs() },
                            id,
                            saved,
                        )
                    }
                }
                Unit
            }
        }

    override fun createSession(
        activity: Activity,
        game: Game,
        config: SystemCoreConfig,
        container: ViewGroup,
        onExit: (Int) -> Unit,
    ) = VitaBackendSession(
        activity,
        game,
        // prepare() runs on another runtime instance; it cached the title ID it installed.
        requireNotNull(
            VitaContent.cached(
                activity,
                Uri.parse(game.fileUri),
            ) ?: VitaContent.read(activity, Uri.parse(game.fileUri)),
        ) { activity.getString(R.string.vita_error_unreadable) }.titleId,
        PreferenceManager.getDefaultSharedPreferences(activity),
        VitaBackendDescriptor().capabilities(config),
        dependencies(activity).savesManager(),
        onExit,
    )

    private fun dependencies(activity: Activity) =
        dagger.hilt.android.EntryPointAccessors
            .fromApplication(activity, VitaRuntimeDependencies::class.java)
}

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface VitaRuntimeDependencies {
    fun savesManager(): com.omnidroid.lib.saves.SavesManager
}
