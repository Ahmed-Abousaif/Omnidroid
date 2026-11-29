package com.omnidroid.app.shared.cheats

import android.content.Context
import com.omnidroid.R
import com.omnidroid.app.shared.game.viewmodel.GameViewModelRetroGameView
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.ra.HardcoreDecision
import com.omnidroid.lib.ra.HardcorePolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

class GameCheatsController(
    private val context: Context,
    private val game: Game,
    private val core: CoreID,
    private val view: GameViewModelRetroGameView,
    private val policy: HardcorePolicy,
    private val lock: Mutex,
    private val clearHistory: () -> Unit,
    private val notify: (String) -> Unit,
) {
    private val store = CheatsStore(File(context.filesDir, "cheats"))
    private var applied = emptyList<Cheat>()
    private var appliedTarget: com.omnidroid.app.shared.game.view.IRetroGameView? = null
    private val marker = File(context.filesDir, "cheats/session-${game.id}.marker")
    private var recovered = false

    suspend fun apply() =
        withContext(Dispatchers.IO) {
            lock.withLock {
                if (CheatSupport.folder(core, game.systemId) == null) return@withLock
                try {
                    if (!recovered) {
                        // An interrupted cheat session starts safely with all codes off; the list survives.
                        if (marker.exists()) {
                            store.save(game, store.load(game).map { it.copy(enabled = false) })
                            marker.delete()
                            notify(context.getString(R.string.cheats_recovered))
                        }
                        recovered = true
                    }
                    val desired = store.load(game).filter { it.enabled && CheatSupport.valid(it, game.systemId) }
                    if (policy.canUseCheats() is HardcoreDecision.Blocked) {
                        clearAppliedLocked()
                        return@withLock
                    }
                    val target = view.retroGameView ?: return@withLock
                    val targetChanged = target !== appliedTarget
                    if (targetChanged) {
                        applied = emptyList()
                    }
                    if (!targetChanged && desired == applied) return@withLock
                    clearHistory()
                    check(target.resetCheats(true)) { "This emulator cannot reset cheats" }
                    if (desired.isNotEmpty()) {
                        marker.parentFile?.mkdirs()
                        marker.writeText("active")
                    }
                    var index = 0
                    for (cheat in desired) {
                        val clean = CheatPolicy.withoutHookLines(cheat.code, game.systemId)
                        for (part in CheatPolicy.chunks(clean, game.systemId).orEmpty()) {
                            target.setCheat(index++, true, part, true)
                        }
                    }
                    // Clearing hooks does not undo memory patches. Reapply explicit [Disable] twins once.
                    for (old in applied.filter { previous -> desired.none { it.code == previous.code } }) {
                        val base = old.description.removeSuffix(" [Enable]").removeSuffix(" [Disable]")
                        store
                            .load(game)
                            .firstOrNull { it.description == "$base [Disable]" }
                            ?.takeIf { CheatSupport.valid(it, game.systemId) }
                            ?.let { twin ->
                                CheatPolicy
                                    .chunks(
                                        twin.code,
                                        game.systemId,
                                    ).orEmpty()
                                    .forEach { target.setCheat(index++, true, it, true) }
                            }
                    }
                    applied = desired
                    appliedTarget = target
                    if (desired.isEmpty()) marker.delete()
                } catch (
                    cancelled: kotlinx.coroutines.CancellationException,
                ) {
                    throw cancelled
                } catch (
                    failure: Exception,
                ) {
                    notify(context.getString(R.string.cheats_apply_failed))
                    timber.log.Timber.e(failure)
                }
            }
        }

    /** Must run before enabling Hardcore, while holding the same session lock as rewind. */
    fun clearAppliedLocked() {
        if (applied.isNotEmpty()) check(view.retroGameView?.resetCheats(true) == true) { "Could not clear active cheats" }
        applied = emptyList()
        marker.delete()
        clearHistory()
    }

    fun endSession() {
        marker.delete()
    }
}
