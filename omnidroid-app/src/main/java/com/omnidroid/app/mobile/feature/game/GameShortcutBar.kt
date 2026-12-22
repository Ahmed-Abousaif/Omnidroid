package com.omnidroid.app.mobile.feature.game

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.settings.general.rememberGamepadButtonShape
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor
import com.omnidroid.app.shared.game.BaseGameScreenViewModel
import com.omnidroid.app.shared.game.rewind.GameRewindController
import com.omnidroid.app.shared.game.viewmodel.GameViewModelTouchControls.Companion.MENU_LOADING_ANIMATION_MILLIS
import com.omnidroid.app.utils.android.settings.booleanPreferenceState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.omnidroid.touchinput.R as TouchInputR

internal enum class OnScreenShortcut(
    @get:StringRes val titleRes: Int,
    @param:StringRes private val preferenceKeyRes: Int,
) {
    QUICK_SAVE(R.string.game_shortcut_quick_save, R.string.pref_key_pin_quick_save),
    QUICK_LOAD(R.string.game_shortcut_quick_load, R.string.pref_key_pin_quick_load),
    REWIND(R.string.game_shortcut_rewind, R.string.pref_key_pin_rewind),
    SPEED(R.string.game_speed, R.string.pref_key_pin_speed),
    ;

    fun isSupported(
        statesSupported: Boolean,
        rewindSupported: Boolean,
        speedSupported: Boolean,
    ): Boolean =
        when (this) {
            QUICK_SAVE, QUICK_LOAD -> statesSupported
            REWIND -> rewindSupported
            SPEED -> speedSupported
        }

    @Composable
    fun pinPreference() = booleanPreferenceState(preferenceKeyRes, false)
}

@Composable
internal fun GameShortcutBar(
    shortcuts: List<OnScreenShortcut>,
    viewModel: BaseGameScreenViewModel,
    onQuickLoadPressed: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasQuickLoad = OnScreenShortcut.QUICK_LOAD in shortcuts
    val hasRewind = OnScreenShortcut.REWIND in shortcuts
    val hasSpeed = OnScreenShortcut.SPEED in shortcuts
    val isHardcore =
        if (hasQuickLoad || hasRewind || hasSpeed) {
            val session = viewModel.hardcorePolicy.sessionState
            val hardcoreUpdates = remember(session) { session.map { it.isHardcoreActive }.distinctUntilChanged() }
            hardcoreUpdates.collectAsState(session.value.isHardcoreActive).value
        } else {
            false
        }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (OnScreenShortcut.QUICK_SAVE in shortcuts) {
            val label = stringResource(R.string.game_shortcut_quick_save)
            ShortcutIcon(
                iconRes = R.drawable.ic_menu_save,
                modifier =
                    Modifier
                        .semantics { contentDescription = label }
                        .clickable(role = Role.Button, onClick = viewModel::saveQuickSave),
            )
        }
        if (hasQuickLoad) {
            QuickLoadShortcut(
                enabled = !isHardcore,
                onPressed = onQuickLoadPressed,
                onLoad = viewModel::loadQuickSave,
            )
        }
        if (hasRewind) {
            val rewind = viewModel.rewind.state
            val rewindUpdates =
                remember(rewind) {
                    rewind.distinctUntilChanged { previous, next ->
                        previous.canRewind == next.canRewind && previous.rewinding == next.rewinding
                    }
                }
            val rewindState by rewindUpdates.collectAsState(rewind.value)
            val enabled = rewindState.canRewind && !isHardcore
            val label = stringResource(R.string.rewind_hold)
            ShortcutIcon(
                iconRes = TouchInputR.drawable.button_rewind,
                enabled = enabled,
                active = rewindState.rewinding,
                modifier =
                    Modifier
                        .semantics {
                            role = Role.Button
                            contentDescription = label
                            if (!enabled) disabled()
                        }.pointerInput(viewModel, enabled) {
                            detectTapGestures(
                                onPress = {
                                    if (enabled) {
                                        try {
                                            viewModel.holdTouchRewind(true)
                                            tryAwaitRelease()
                                        } finally {
                                            viewModel.holdTouchRewind(false)
                                        }
                                    }
                                },
                            )
                        },
            )
        }
        if (hasSpeed) {
            val frameSpeed by viewModel.retroGameView.frameSpeed.collectAsState()
            GameSpeedButton(
                frameSpeed = frameSpeed,
                slowMotionAllowed = !isHardcore,
                onToggle = viewModel::cycleFrameSpeedFromTouch,
                onSelect = viewModel::applyFrameSpeed,
            )
        }
    }
}

@Composable
private fun QuickLoadShortcut(
    enabled: Boolean,
    onPressed: (Boolean) -> Unit,
    onLoad: () -> Unit,
) {
    val label = stringResource(R.string.game_shortcut_quick_load)
    val holdLabel = stringResource(R.string.game_shortcut_hold_to_load)
    val currentOnPressed by rememberUpdatedState(onPressed)
    val systemConfiguration = LocalViewConfiguration.current
    val holdConfiguration =
        remember(systemConfiguration) {
            object : ViewConfiguration by systemConfiguration {
                override val longPressTimeoutMillis = MENU_LOADING_ANIMATION_MILLIS.toLong()
            }
        }

    CompositionLocalProvider(LocalViewConfiguration provides holdConfiguration) {
        ShortcutIcon(
            iconRes = R.drawable.ic_menu_load,
            enabled = enabled,
            modifier =
                Modifier
                    .semantics {
                        role = Role.Button
                        contentDescription = label
                        if (enabled) {
                            onLongClick(label = holdLabel) {
                                onLoad()
                                true
                            }
                        } else {
                            disabled()
                        }
                    }.pointerInput(enabled, onLoad) {
                        if (enabled) {
                            detectTapGestures(
                                onPress = {
                                    val notifyPressed = currentOnPressed
                                    try {
                                        notifyPressed(true)
                                        tryAwaitRelease()
                                    } finally {
                                        notifyPressed(false)
                                    }
                                },
                                onLongPress = { onLoad() },
                            )
                        } else {
                            detectTapGestures()
                        }
                    },
        )
    }
}

private val GameRewindController.State.canRewind: Boolean
    get() = enabled && snapshots > 0

@Composable
private fun ShortcutIcon(
    @DrawableRes iconRes: Int,
    modifier: Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
) {
    val background = if (active) libraryAccentColor.copy(alpha = 0.62f) else Color(0x701B1B22)
    val shape = rememberGamepadButtonShape()
    Box(
        modifier =
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .then(modifier)
                .padding(6.dp)
                .background(background, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = Color.White.copy(alpha = if (enabled) 1f else 0.45f),
        )
    }
}
