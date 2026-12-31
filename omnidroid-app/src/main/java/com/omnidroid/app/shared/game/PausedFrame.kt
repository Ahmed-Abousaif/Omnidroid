package com.omnidroid.app.shared.game

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The picture that stands in for the game from just before it pauses until it draws again. */
@Stable
internal class PausedFrame<T : Any>(
    private val scope: CoroutineScope,
) {
    var shown by mutableStateOf<T?>(null)
        private set

    private var job: Job? = null

    /** Starts [take] at once, because the picture is gone after the pause. Without a new one, the last stays. */
    fun capture(take: suspend () -> T?) {
        job?.cancel()
        job = scope.launch(start = CoroutineStart.UNDISPATCHED) { take()?.let { shown = it } }
    }

    /** Lets go once [drawn] returns, so nothing black shows in between, or soon if the game never says so. */
    fun release(drawn: suspend () -> Unit) {
        job?.cancel()
        if (shown == null) return
        job =
            scope.launch {
                withTimeoutOrNull(RELEASE_TIMEOUT_MS) { drawn() }
                shown = null
            }
    }

    companion object {
        const val RELEASE_TIMEOUT_MS = 500L
    }
}
