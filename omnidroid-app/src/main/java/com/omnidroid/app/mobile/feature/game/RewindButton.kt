package com.omnidroid.app.mobile.feature.game

import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.omnidroid.R
import com.omnidroid.app.shared.game.BaseGameScreenViewModel
import com.omnidroid.app.utils.android.settings.stringPreferenceState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.omnidroid.touchinput.R as TouchInputR

/** Where the pinned Rewind button is drawn. */
internal enum class RewindButtonPosition(
    val preferenceValue: String,
    @get:StringRes val titleRes: Int,
) {
    TOP("top", R.string.rewind_button_position_top),
    BOTTOM("bottom", R.string.rewind_button_position_bottom),
    ;

    companion object {
        fun fromPreference(value: String): RewindButtonPosition =
            entries.firstOrNull { it.preferenceValue == value } ?: TOP

        @Composable
        fun preference() = fromPreference(stringPreferenceState(R.string.pref_key_rewind_button_position).value)
    }
}

/** Which place draws each pinned shortcut, so that Rewind is never drawn twice. */
internal data class ShortcutPlacement(
    val bar: List<OnScreenShortcut>,
    val rewindAtBottom: Boolean,
) {
    companion object {
        /** The bar goes away with the touch controls. A Rewind button at the bottom stays. */
        fun of(
            pinned: List<OnScreenShortcut>,
            touchControlsVisible: Boolean,
            rewindPosition: RewindButtonPosition,
        ): ShortcutPlacement {
            val rewindAtBottom = rewindPosition == RewindButtonPosition.BOTTOM && OnScreenShortcut.REWIND in pinned
            val bar = if (rewindAtBottom) pinned - OnScreenShortcut.REWIND else pinned
            return ShortcutPlacement(bar.takeIf { touchControlsVisible }.orEmpty(), rewindAtBottom)
        }
    }
}

/** Hold to rewind. While it can't, tapping it says why. */
@Composable
internal fun RewindButton(
    viewModel: BaseGameScreenViewModel,
    modifier: Modifier = Modifier,
) {
    val rewind = viewModel.rewind
    val session = viewModel.hardcorePolicy.sessionState
    val hardcoreUpdates = remember(session) { session.map { it.isHardcoreActive }.distinctUntilChanged() }
    val isHardcore by hardcoreUpdates.collectAsState(session.value.isHardcoreActive)
    val stateUpdates =
        remember(rewind) {
            // The snapshot count changes every second, but only reaching or leaving zero matters here.
            rewind.state.map { it.copy(snapshots = it.snapshots.coerceAtMost(1)) }.distinctUntilChanged()
        }
    val state by stateUpdates.collectAsState(rewind.state.value)
    val reason = rewind.unavailableReason(state, isHardcore)
    val enabled = reason == null
    val label = stringResource(R.string.rewind_hold)
    val reasonText = reason?.let { stringResource(it.messageRes) }
    ShortcutIcon(
        iconRes = TouchInputR.drawable.button_rewind,
        enabled = enabled,
        active = state.rewinding,
        modifier =
            modifier
                .semantics {
                    role = Role.Button
                    contentDescription = label
                    if (reasonText != null) {
                        stateDescription = reasonText
                        disabled()
                    }
                }.pointerInput(viewModel, enabled) {
                    if (enabled) {
                        detectTapGestures(
                            onPress = {
                                try {
                                    viewModel.holdTouchRewind(true)
                                    tryAwaitRelease()
                                } finally {
                                    viewModel.holdTouchRewind(false)
                                }
                            },
                        )
                    } else {
                        detectTapGestures { viewModel.explainRewind() }
                    }
                },
    )
}
