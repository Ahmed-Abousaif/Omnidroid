package com.omnidroid.app.shared.game.rewind

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.lib.library.RewindConfig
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
    /** Null when this console or core can't rewind. */
    private val config: RewindConfig?,
    memoryLimitBytes: Long,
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
        /** Why recording gave up, if it did. */
        val stopped: RewindUnavailable? = null,
    )

    val supported: Boolean get() = config != null

    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()
    private val history =
        RewindHistory(
            maxEntries = config?.let { (HISTORY_MS / it.intervalMs).toInt() } ?: 0,
            maxBytes = memoryLimitBytes,
        )
    private var capture: Job? = null
    private var playback: Job? = null
    private val holdEpoch = java.util.concurrent.atomic.AtomicLong()
    private var touchHeld = false
    private var gamepadHeld = false

    @Volatile private var held = false

    @Volatile private var resumed = false

    override fun onResume(owner: LifecycleOwner) {
        resumed = true
        startCapture()
    }

    /** Applies a switch of the setting during play; the setting itself is saved by the caller. */
    fun setEnabled(enabled: Boolean) {
        mutableState.update { it.copy(enabled = enabled) }
        if (!enabled) cancelHold()
        if (resumed) startCapture()
    }

    private fun startCapture() {
        capture?.cancel()
        capture =
            scope.launch(Dispatchers.IO) {
                if (config == null) return@launch
                val enabled = enabled()
                mutableState.update { state ->
                    // A failure may pass, but a state that is too big or too slow stays that way.
                    val stopped = state.stopped?.takeIf { enabled && it != RewindUnavailable.CAPTURE_FAILED }
                    state.copy(enabled = enabled, stopped = stopped)
                }
                if (!enabled) {
                    clear()
                    return@launch
                }
                awaitReady()
                val guard = RewindCaptureGuard(config.intervalMs)
                while (isActive && resumed && state.value.stopped == null) {
                    delay(guard.nextDelayMs)
                    sessionLock.withLock {
                        if (policy.canEnableRewind() is HardcoreDecision.Blocked) {
                            clearLocked()
                        } else if (!held && resumed) {
                            capture(guard)?.let(::stopLocked)
                        }
                    }
                }
            }
    }

    /** Adds one snapshot. The reason to stop recording, or null to go on. */
    private fun capture(guard: RewindCaptureGuard): RewindUnavailable? =
        try {
            val start = System.nanoTime()
            val core = getView()?.serializeState(true)
            val elapsedMs = (System.nanoTime() - start) / 1_000_000
            if (core == null) {
                guard.onFailed()
            } else {
                val progress = if (achievements.isModuleLoaded()) achievements.serializeProgress() else null
                if (policy.canEnableRewind() is HardcoreDecision.Blocked) {
                    null
                } else if (!history.push(RaSaveStateProgressCodec.wrap(core, progress))) {
                    RewindUnavailable.LOW_MEMORY
                } else {
                    publish()
                    guard.onCaptured(elapsedMs)
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Timber.w(error, "Rewind capture failed")
            guard.onFailed()
        } catch (error: OutOfMemoryError) {
            Timber.w(error, "Not enough memory for rewind")
            RewindUnavailable.LOW_MEMORY
        }

    private fun stopLocked(reason: RewindUnavailable) {
        Timber.w("Rewind stopped: %s", reason)
        clearLocked()
        mutableState.update { it.copy(stopped = reason) }
    }

    /** Null when the player can rewind now. */
    fun unavailableReason(
        state: State = this.state.value,
        hardcore: Boolean = policy.canEnableRewind() is HardcoreDecision.Blocked,
    ): RewindUnavailable? =
        when {
            !supported -> RewindUnavailable.NOT_SUPPORTED
            hardcore -> RewindUnavailable.HARDCORE
            !state.enabled -> RewindUnavailable.TURNED_OFF
            state.stopped != null -> state.stopped
            state.snapshots == 0 -> RewindUnavailable.RECORDING
            else -> null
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
        supported &&
            resumed &&
            state.value.enabled &&
            state.value.stopped == null &&
            policy.canEnableRewind() !is HardcoreDecision.Blocked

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

    /** Steps are [RewindConfig.intervalMs] apart. */
    suspend fun rewind(steps: Int): Boolean =
        withContext(Dispatchers.IO) {
            sessionLock.withLock {
                if (!supported || !state.value.enabled || policy.canEnableRewind() is HardcoreDecision.Blocked) {
                    clearLocked()
                    return@withLock false
                }
                try {
                    val saved = history.back(steps) ?: return@withLock false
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
                } catch (error: OutOfMemoryError) {
                    Timber.w(error, "Not enough memory to rewind")
                    stopLocked(RewindUnavailable.LOW_MEMORY)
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
        private const val HISTORY_MS = 30_000L
        private const val PLAYBACK_INTERVAL_MS = 200L
    }
}
