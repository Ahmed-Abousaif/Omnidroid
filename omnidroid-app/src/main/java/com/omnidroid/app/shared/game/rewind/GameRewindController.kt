package com.omnidroid.app.shared.game.rewind

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.ra.HardcoreDecision
import com.omnidroid.lib.ra.HardcorePolicy
import com.omnidroid.lib.ra.RaSaveStateProgressCodec
import com.omnidroid.lib.ra.RetroAchievementsEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/** All state capture/restore runs between frames, off the UI thread, under the session lock. */
class GameRewindController(
    val supported: Boolean,
    private val enabled: suspend () -> Boolean,
    private val awaitReady: suspend () -> Unit,
    private val getView: () -> IRetroGameView?,
    private val policy: HardcorePolicy,
    private val achievements: RetroAchievementsEngine,
    private val scope: CoroutineScope,
    private val sessionLock: Mutex,
) : DefaultLifecycleObserver {
    data class State(
        val enabled: Boolean = false,
        val snapshots: Int = 0,
        val rewinding: Boolean = false,
    )

    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()
    private val history = RewindHistory()
    private var capture: Job? = null
    private var playback: Job? = null
    private val holdEpoch = java.util.concurrent.atomic.AtomicLong()
    private var touchHeld = false
    private var gamepadHeld = false

    @Volatile private var held = false

    @Volatile private var resumed = false

    override fun onResume(owner: LifecycleOwner) {
        resumed = true
        capture?.cancel()
        capture =
            scope.launch(Dispatchers.IO) {
                if (!supported) return@launch
                val enabled = enabled()
                mutableState.update { it.copy(enabled = enabled) }
                if (!enabled) {
                    clear()
                    return@launch
                }
                awaitReady()
                while (isActive && resumed) {
                    delay(SNAPSHOT_INTERVAL_MS)
                    sessionLock.withLock {
                        if (policy.canEnableRewind() is HardcoreDecision.Blocked) {
                            clearLocked()
                            return@withLock
                        }
                        if (held || !resumed) return@withLock
                        try {
                            val core = getView()?.serializeState(true) ?: return@withLock
                            val progress = if (achievements.isModuleLoaded()) achievements.serializeProgress() else null
                            if (policy.canEnableRewind() !is HardcoreDecision.Blocked) {
                                if (!history.push(RaSaveStateProgressCodec.wrap(core, progress))) {
                                    mutableState.update { it.copy(enabled = false, snapshots = 0) }
                                    return@launch
                                }
                                publish()
                            }
                        } catch (
                            error: CancellationException,
                        ) {
                            throw error
                        } catch (
                            error: Exception,
                        ) {
                            Timber.w(error, "Rewind capture disabled")
                            clearLocked()
                            return@launch
                        }
                    }
                }
            }
    }

    override fun onPause(owner: LifecycleOwner) {
        resumed = false
        cancelHold()
        capture?.cancel()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        onPause(owner)
        scope.launch(Dispatchers.IO) { clear() }
    }

    fun hold(pressed: Boolean) {
        if (touchHeld == pressed) return
        touchHeld = pressed
        if (!gamepadHeld) updateHold(pressed)
    }

    fun holdFromGamepad(pressed: Boolean) {
        if (gamepadHeld == pressed) return
        gamepadHeld = pressed
        if (!touchHeld) updateHold(pressed)
    }

    fun acceptsGamepadHold(): Boolean =
        supported && resumed && state.value.enabled && policy.canEnableRewind() !is HardcoreDecision.Blocked

    fun cancelHold() {
        touchHeld = false
        gamepadHeld = false
        updateHold(false)
    }

    private fun updateHold(pressed: Boolean) {
        val epoch = holdEpoch.incrementAndGet()
        held = pressed && resumed && state.value.enabled && state.value.snapshots > 0
        playback?.cancel()
        if (!held) {
            mutableState.update { it.copy(rewinding = false) }
            return
        }
        playback =
            scope.launch(Dispatchers.IO) {
                try {
                    while (isActive && held && resumed && holdEpoch.get() == epoch) {
                        if (!rewind(1)) break
                        delay(PLAYBACK_INTERVAL_MS)
                    }
                } finally {
                    if (holdEpoch.get() == epoch) {
                        held = false
                        mutableState.update { it.copy(rewinding = false) }
                    }
                }
            }
    }

    /** Steps are [SNAPSHOT_INTERVAL_MS] apart. */
    suspend fun rewind(steps: Int): Boolean =
        withContext(Dispatchers.IO) {
            sessionLock.withLock {
                if (!supported || !state.value.enabled || policy.canEnableRewind() is HardcoreDecision.Blocked) {
                    clearLocked()
                    return@withLock false
                }
                val saved = history.back(steps) ?: return@withLock false
                try {
                    val unwrapped = RaSaveStateProgressCodec.unwrap(saved)
                    val restored = getView()?.unserializeState(unwrapped.coreState, true) == true
                    val progress = unwrapped.raProgress
                    if (restored && progress != null && achievements.isModuleLoaded()) {
                        achievements.deserializeProgress(progress)
                    }
                    if (!restored) history.clear()
                    mutableState.update { it.copy(snapshots = history.size, rewinding = held && restored) }
                    restored
                } catch (
                    error: CancellationException,
                ) {
                    throw error
                } catch (error: Exception) {
                    Timber.w(error, "Rewind failed")
                    clearLocked()
                    false
                }
            }
        }

    suspend fun clear() = sessionLock.withLock { clearLocked() }

    /** Caller owns sessionLock (e.g. a Hardcore transition or cheat application). */
    fun clearLocked() {
        holdEpoch.incrementAndGet()
        held = false
        history.clear()
        publish()
    }

    private fun publish() {
        mutableState.update { it.copy(snapshots = history.size, rewinding = held) }
    }

    companion object {
        /** Long enough that each jump is easy to follow, and half the work and memory of shorter ones. */
        private const val SNAPSHOT_INTERVAL_MS = 1_000L
        private const val PLAYBACK_INTERVAL_MS = 200L

        val SYSTEMS =
            setOf(
                SystemID.NES,
                SystemID.SNES,
                SystemID.GB,
                SystemID.GBC,
                SystemID.GBA,
                SystemID.GENESIS,
                SystemID.SMS,
                SystemID.SG1000,
                SystemID.GG,
                SystemID.PC_ENGINE,
                SystemID.PC_ENGINE_CD,
                SystemID.ATARI2600,
                SystemID.ATARI7800,
                SystemID.LYNX,
                SystemID.NGP,
                SystemID.NGC,
                SystemID.WS,
                SystemID.WSC,
                SystemID.SEGA32X,
                SystemID.ATARI5200,
                SystemID.COLECOVISION,
                SystemID.MSX,
                SystemID.MSX2,
            )
    }
}
