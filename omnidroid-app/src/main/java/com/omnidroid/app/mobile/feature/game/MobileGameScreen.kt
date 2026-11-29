package com.omnidroid.app.mobile.feature.game

import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.omnidroid.app.mobile.shared.compose.dialog.DialogWidth
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.mobile.shared.compose.ui.CutoutClearance
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor
import com.omnidroid.app.mobile.shared.compose.ui.onLibraryAccentColor
import com.omnidroid.app.mobile.shared.compose.ui.rememberHuggingCutoutInsets
import com.omnidroid.app.shared.game.BaseGameScreenViewModel
import com.omnidroid.app.shared.game.GamepadColor
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.app.shared.game.viewmodel.GameViewModelTouchControls.Companion.MENU_LOADING_ANIMATION_MILLIS
import com.omnidroid.app.shared.game.viewmodel.TouchScreenRegion
import com.omnidroid.app.shared.ra.RaOverlayHost
import com.omnidroid.app.shared.settings.HapticFeedbackMode
import com.omnidroid.app.utils.android.settings.stringPreferenceState
import com.omnidroid.lib.controller.ControllerConfig
import com.omnidroid.touchinput.R
import com.omnidroid.touchinput.radial.LocalOmnidroidPadTheme
import com.omnidroid.touchinput.radial.OmnidroidPadTheme
import com.omnidroid.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.omnidroid.touchinput.radial.sensors.TiltConfiguration
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager
import com.omnidroid.touchinput.radial.ui.GlassSurface
import com.omnidroid.touchinput.radial.ui.OmnidroidButtonForeground
import com.omnidroid.touchinput.radial.ui.OmnidroidButtonPressFeedback
import com.omnidroid.touchinput.radial.ui.OmnidroidControlBackground
import gg.padkit.PadKit
import gg.padkit.config.DirectionHapticFeedback
import gg.padkit.config.HapticFeedbackSettings
import gg.padkit.config.HapticFeedbackType
import gg.padkit.ids.Id
import gg.padkit.inputstate.InputState

@Composable
fun MobileGameScreen(viewModel: BaseGameScreenViewModel) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isLandscape = constraints.maxWidth > constraints.maxHeight

        LaunchedEffect(isLandscape) {
            val orientation =
                if (isLandscape) {
                    TouchControllerSettingsManager.Orientation.LANDSCAPE
                } else {
                    TouchControllerSettingsManager.Orientation.PORTRAIT
                }
            viewModel.onScreenOrientationChanged(orientation)
        }

        val controllerConfigState = viewModel.getTouchControllerConfig().collectAsState(null)
        val touchControlsVisibleState = viewModel.isTouchControllerVisible().collectAsState(false)
        val forceHidePadsState = viewModel.isForceHideTouchControls().collectAsState(false)
        val touchControllerSettingsState =
            viewModel
                .getTouchControlsSettings()
                .collectAsState(null)

        val hapticMode = viewModel.getTouchHapticFeedbackMode().collectAsState(HapticFeedbackMode.NONE).value
        val hapticIntensity = viewModel.getTouchVibrationIntensity().collectAsState(0f).value
        val hostFeedbackIds =
            remember {
                setOf<Id>(
                    Id.Key(ComposeTouchLayouts.HOST_KEY_SCREEN_LAYOUT),
                    Id.Key(ComposeTouchLayouts.HOST_KEY_HIDE_PADS),
                    Id.Key(ComposeTouchLayouts.HOST_KEY_CLOSE_LID),
                )
            }
        val globalPadOpacity = viewModel.getVirtualPadOpacity().collectAsState(1f).value
        val touchControllerSettings = touchControllerSettingsState.value
        val padOpacity = resolvePadOpacity(touchControllerSettings?.opacity, globalPadOpacity)
        val gamepadColor =
            stringPreferenceState(
                id = com.omnidroid.R.string.pref_key_gamepad_color,
                default = GamepadColor.DEFAULT,
            ).value
        val currentAccent = libraryAccentColor
        val currentOnAccent = onLibraryAccentColor
        val padTheme =
            remember(gamepadColor, currentAccent, currentOnAccent) {
                GamepadColor.padTheme(gamepadColor, currentAccent, currentOnAccent)
            }
        val currentControllerConfig = controllerConfigState.value

        // DS/3DS showing one screen fill the display with pads overlaid (like PSP) instead of
        // squeezing the game between the side pad columns.
        val isSingleScreenLayout = viewModel.isSingleScreenLayout().collectAsState(false).value
        val allowTouchOverlay = (currentControllerConfig?.allowTouchOverlay ?: true) || isSingleScreenLayout

        val tiltConfiguration = viewModel.getTiltConfiguration().collectAsState(TiltConfiguration.Disabled)
        val tiltSimulatedStates = viewModel.getSimulatedTiltEvents().collectAsState(InputState())
        val tiltSimulatedControls = remember { derivedStateOf { tiltConfiguration.value.controlIds() } }

        val touchGamePads = currentControllerConfig?.getTouchControllerConfig()
        val leftGamePad = touchGamePads?.leftComposable
        val rightGamePad = touchGamePads?.rightComposable

        val localContext = LocalContext.current
        val lifecycle = LocalLifecycleOwner.current

        val fullScreenPosition = remember { mutableStateOf<Rect?>(null) }
        val viewportPosition = remember { mutableStateOf<Rect?>(null) }
        val retroViewState = remember { mutableStateOf<IRetroGameView?>(null) }

        val fullPos = fullScreenPosition.value
        val viewPos = viewportPosition.value

        // Pads are laid out edge-to-edge, and the user can raise `scale` or drop the
        // margins, so inset them out of the display cutout here rather than relying on a
        // default margin. Directional insets ensure pads only inset on their outer edge
        // away from the bezel, never creating dead padding facing the game viewport.
        val noCutoutInsets = WindowInsets(0, 0, 0, 0)
        val leftCutoutInsets = rememberHuggingCutoutInsets(WindowInsetsSides.Left, CutoutClearance.InGame)
        val rightCutoutInsets = rememberHuggingCutoutInsets(WindowInsetsSides.Right, CutoutClearance.InGame)
        val bottomCutoutInsets = rememberHuggingCutoutInsets(WindowInsetsSides.Bottom, CutoutClearance.InGame)
        val horizontalCutoutInsets =
            rememberHuggingCutoutInsets(WindowInsetsSides.Horizontal, CutoutClearance.InGame)
        val leftPadCutoutInsets = if (isLandscape) leftCutoutInsets else noCutoutInsets
        val rightPadCutoutInsets = if (isLandscape) rightCutoutInsets else noCutoutInsets
        val bottomPadCutoutInsets = if (isLandscape) noCutoutInsets else bottomCutoutInsets

        val isVisible =
            touchControllerSettings != null &&
                currentControllerConfig != null &&
                touchControlsVisibleState.value

        val gameAspectRatioState =
            viewModel.getGameAspectRatio().collectAsState(viewModel.system.aspectRatio)
        val touchRegionState = viewModel.getTouchScreenRegion().collectAsState(TouchScreenRegion.FULL)

        LaunchedEffect(fullPos, viewPos) {
            val gameView = viewModel.retroGameView.retroGameViewFlow()
            if (fullPos == null || viewPos == null) return@LaunchedEffect
            val viewport =
                RectF(
                    (viewPos.left - fullPos.left) / fullPos.width,
                    (viewPos.top - fullPos.top) / fullPos.height,
                    (viewPos.right - fullPos.left) / fullPos.width,
                    (viewPos.bottom - fullPos.top) / fullPos.height,
                )
            gameView.viewport = viewport
        }

        // Preserve the whole visible touchscreen. PadKit excludes individual control gestures.
        val region = touchRegionState.value
        val touchBounds =
            if (viewPos != null && region != null) {
                Rect(
                    viewPos.left + viewPos.width * region.left,
                    viewPos.top + viewPos.height * region.top,
                    viewPos.left + viewPos.width * region.right,
                    viewPos.top + viewPos.height * region.bottom,
                )
            } else {
                null
            }
        val gameTouchInput =
            rememberGameTouchInput(viewModel.hasTouchScreen, retroViewState.value, fullPos, touchBounds)
        PadKit(
            modifier = Modifier.fillMaxSize(),
            onInputEvents = viewModel::handleVirtualInputEvent,
            onUnhandledPointers = gameTouchInput,
            hapticFeedbackType =
                when (hapticMode) {
                    HapticFeedbackMode.NONE -> HapticFeedbackType.NONE
                    HapticFeedbackMode.PRESS -> HapticFeedbackType.PRESS
                    HapticFeedbackMode.PRESS_RELEASE -> HapticFeedbackType.PRESS_RELEASE
                },
            hapticFeedbackSettings =
                HapticFeedbackSettings(
                    intensity = hapticIntensity,
                    discreteDirections = DirectionHapticFeedback.ACTIVATION,
                    continuousDirections = false,
                    coalesceEffects = false,
                    excludedControlIds = hostFeedbackIds,
                ),
            simulatedState = tiltSimulatedStates,
            simulatedControlIds = tiltSimulatedControls,
        ) {
            AndroidView(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { fullScreenPosition.value = it.boundsInRoot() },
                factory = {
                    val view = viewModel.createGameView(localContext, lifecycle)
                    // Switch (and similar) return a bare SurfaceView; the IRetroGameView session
                    // is stored on the view-model. Prefer that so stylus forwarding works.
                    retroViewState.value =
                        viewModel.retroGameView.retroGameView
                            ?: (view as? IRetroGameView)
                    view
                },
            )

            ConstraintLayout(
                modifier = Modifier.fillMaxSize(),
                constraintSet =
                    GameScreenLayout.buildConstraintSet(
                        isLandscape = isLandscape,
                        allowTouchOverlay = allowTouchOverlay,
                        padsVisible = isVisible,
                    ),
            ) {
                val screenPosY =
                    touchControllerSettings?.screenPositionY
                        ?: TouchControllerSettingsManager.DEFAULT_SCREEN_POSITION_Y
                val verticalBias = (screenPosY * 2f - 1f).coerceIn(-1f, 1f)
                val targetAspect = gameAspectRatioState.value

                val gameViewInsets =
                    when {
                        !isLandscape -> noCutoutInsets
                        !allowTouchOverlay && isVisible -> noCutoutInsets
                        else -> horizontalCutoutInsets
                    }

                BoxWithConstraints(
                    modifier =
                        Modifier
                            .layoutId(GameScreenLayout.CONSTRAINTS_GAME_VIEW)
                            .windowInsetsPadding(gameViewInsets)
                            .fillMaxSize(),
                ) {
                    val containerAspect =
                        if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else targetAspect
                    val boxWidth =
                        if (targetAspect > containerAspect) maxWidth else maxHeight * targetAspect
                    val boxHeight =
                        if (targetAspect > containerAspect) maxWidth / targetAspect else maxHeight

                    Box(
                        modifier =
                            Modifier
                                .size(width = boxWidth, height = boxHeight)
                                .align(BiasAlignment(horizontalBias = 0f, verticalBias = verticalBias))
                                .onGloballyPositioned { viewportPosition.value = it.boundsInRoot() },
                    )
                }

                if (isVisible) {
                    CompositionLocalProvider(LocalOmnidroidPadTheme provides padTheme) {
                        // Portrait pads sit on a glass panel. Landscape pads are drawn straight over
                        // the background for every core, including DS/3DS dual screen whose pads sit
                        // beside the game rather than over it.
                        if (!isLandscape) {
                            PadContainer(
                                modifier =
                                    Modifier
                                        .layoutId(GameScreenLayout.CONSTRAINTS_BOTTOM_CONTAINER)
                                        .windowInsetsPadding(bottomPadCutoutInsets)
                                        .alpha(padOpacity),
                            )
                        }

                        val leftPadInsets = if (isLandscape) leftPadCutoutInsets else bottomPadCutoutInsets
                        leftGamePad?.invoke(
                            this,
                            Modifier
                                .layoutId(GameScreenLayout.CONSTRAINTS_LEFT_PAD)
                                .windowInsetsPadding(leftPadInsets)
                                .alpha(padOpacity),
                            touchControllerSettings,
                        )
                        rightGamePad?.invoke(
                            this,
                            Modifier
                                .layoutId(GameScreenLayout.CONSTRAINTS_RIGHT_PAD)
                                .windowInsetsPadding(rightPadCutoutInsets)
                                .alpha(padOpacity),
                            touchControllerSettings,
                        )

                        GameScreenRunningCentralMenu(
                            modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_GAME_CONTAINER),
                            viewModel = viewModel,
                        )
                    }
                }
            }
        }

        val showEditControlsState = viewModel.isEditControlShown().collectAsState(false)
        if (showEditControlsState.value && touchControllerSettings != null) {
            MenuEditTouchControls(
                viewModel = viewModel,
                controllerConfig = currentControllerConfig,
                touchControllerSettings = touchControllerSettings,
                defaultOpacity = globalPadOpacity,
                isTouchControlsVisible = isVisible,
            )
        }

        AnimatedVisibility(
            visible = viewModel.hasTouchScreen && forceHidePadsState.value,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            TouchControlsRestoreTab(
                onClick = { viewModel.showTouchControls() },
            )
        }

        val isLoading =
            viewModel.loadingState
                .collectAsState(true)
                .value

        if (!isLoading) {
            LegacyInputPanel(viewModel.system.id, retroViewState.value, Modifier.align(Alignment.TopCenter))
            RaOverlayHost(viewModel = viewModel)
            val rewindState by viewModel.rewind.state.collectAsState()
            val raState by viewModel.hardcorePolicy.sessionState.collectAsState()
            val rewindLabel = stringResource(com.omnidroid.R.string.rewind_hold)
            if (isVisible && rewindState.enabled && !raState.isHardcoreActive && rewindState.snapshots > 0) {
                var pressed by remember { mutableStateOf(false) }
                DisposableEffect(viewModel) { onDispose { viewModel.rewind.hold(false) } }
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopStart)
                            .windowInsetsPadding(leftCutoutInsets)
                            .padding(4.dp)
                            .size(48.dp)
                            .semantics {
                                contentDescription = rewindLabel
                                onClick {
                                    viewModel.rewindStep()
                                    true
                                }
                            }.pointerInput(viewModel) {
                                detectTapGestures(onPress = {
                                    pressed = true
                                    viewModel.rewind.hold(true)
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        pressed = false
                                        viewModel.rewind.hold(false)
                                    }
                                })
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    PlaybackPadButtonFace(padTheme, padOpacity, pressed, Icons.Default.FastRewind)
                }
            }
            if (isVisible && viewModel.system.fastForwardSupport) {
                val frameSpeed by viewModel.retroGameView.frameSpeed.collectAsState()
                val speedLabel = stringResource(com.omnidroid.R.string.game_playback_speed, frameSpeed)
                val toggleLabel = stringResource(com.omnidroid.R.string.game_toggle_double_speed)
                val interactions = remember { MutableInteractionSource() }
                val pressed by interactions.collectIsPressedAsState()
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .windowInsetsPadding(rightCutoutInsets)
                            .padding(4.dp)
                            .size(48.dp)
                            .semantics(mergeDescendants = true) {
                                contentDescription = toggleLabel
                                stateDescription = speedLabel
                            }.clickable(
                                interactionSource = interactions,
                                indication = null,
                                onClickLabel = toggleLabel,
                            ) { viewModel.toggleDoubleSpeed() },
                    contentAlignment = Alignment.Center,
                ) {
                    PlaybackPadButtonFace(
                        theme = padTheme,
                        opacity = padOpacity,
                        pressed = pressed || frameSpeed > 1,
                        icon = Icons.Default.FastForward,
                        label = speedLabel,
                    )
                }
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun PlaybackPadButtonFace(
    theme: OmnidroidPadTheme,
    opacity: Float,
    pressed: Boolean,
    icon: ImageVector,
    label: String? = null,
) {
    // Use the same ring, foreground and press treatment as the pads, scaled for a compact control.
    val compactTheme = remember(theme) { theme.copy(foregroundPadding = theme.foregroundPadding / 2) }
    val pressedState = rememberUpdatedState(pressed)
    CompositionLocalProvider(LocalOmnidroidPadTheme provides compactTheme) {
        Box(Modifier.size(36.dp).alpha(opacity)) {
            OmnidroidControlBackground()
            OmnidroidButtonForeground(
                pressed = pressedState,
                label = {},
                icon = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = compactTheme.icons(pressed),
                            modifier = Modifier.size(if (label == null) 18.dp else 14.dp),
                        )
                        if (label != null) {
                            Text(
                                label,
                                color = compactTheme.icons(pressed),
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun TouchControlsRestoreTab(onClick: () -> Unit) {
    Surface(
        modifier =
            Modifier
                .padding(bottom = 8.dp)
                .width(72.dp)
                .height(28.dp)
                .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        tonalElevation = 2.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun PadContainer(modifier: Modifier = Modifier) {
    val theme = LocalOmnidroidPadTheme.current
    GlassSurface(
        modifier = modifier,
        cornerRadius = theme.level0CornerRadius,
        fillColor = theme.level0Fill,
        borderColor = theme.level0Border,
        borderWidth = theme.level0BorderWidth,
        shadowColor = theme.level0Shadow,
        shadowWidth = theme.level0ShadowWidth,
    )
}

@Composable
private fun GameScreenRunningCentralMenu(
    modifier: Modifier = Modifier,
    viewModel: BaseGameScreenViewModel,
) {
    val menuPressed = viewModel.isMenuPressed().collectAsState(false)
    Box(
        modifier = modifier.wrapContentSize(),
        contentAlignment = Alignment.Center,
    ) {
        OmnidroidButtonPressFeedback(
            pressed = menuPressed.value,
            animationDurationMillis = MENU_LOADING_ANIMATION_MILLIS,
            icon = R.drawable.button_menu,
        )
    }
}

@Composable
private fun MenuEditTouchControls(
    viewModel: BaseGameScreenViewModel,
    controllerConfig: ControllerConfig?,
    touchControllerSettings: TouchControllerSettingsManager.Settings,
    defaultOpacity: Float,
    isTouchControlsVisible: Boolean,
) {
    val originalSettings = remember { touchControllerSettings }
    val cancel = {
        viewModel.updateTouchControllerSettings(originalSettings)
        viewModel.showEditControls(false)
    }
    OmnidroidDialog(
        onDismissRequest = cancel,
        width = DialogWidth.Standard,
        dismissButton = {
            OmnidroidDialogButton(onClick = cancel) { Text(stringResource(android.R.string.cancel)) }
            OmnidroidDialogButton(
                onClick = { viewModel.resetTouchControls() },
                role = com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole.Alternative,
            ) { Text(stringResource(R.string.touch_customize_button_reset)) }
        },
        confirmButton = {
            OmnidroidDialogButton(onClick = { viewModel.showEditControls(false) }) {
                Text(stringResource(R.string.touch_customize_button_save))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MenuEditTouchControlSlider(
                    icon = Icons.Default.Height,
                    label = stringResource(R.string.touch_customize_screen_position),
                    rotation = 0f,
                ) {
                    Slider(
                        value = touchControllerSettings.screenPositionY,
                        onValueChange = {
                            viewModel.updateTouchControllerSettings(
                                touchControllerSettings.copy(screenPositionY = it),
                            )
                        },
                    )
                }

                if (isTouchControlsVisible && controllerConfig != null) {
                    MenuEditTouchControlSlider(
                        icon = Icons.Default.OpenInFull,
                        label = stringResource(R.string.touch_customize_scale),
                        rotation = 0f,
                    ) {
                        Slider(
                            value = touchControllerSettings.scale,
                            onValueChange = {
                                viewModel.updateTouchControllerSettings(
                                    touchControllerSettings.copy(scale = it),
                                )
                            },
                        )
                    }

                    MenuEditTouchControlSlider(
                        icon = Icons.Default.Visibility,
                        label = stringResource(R.string.touch_customize_opacity),
                        rotation = 0f,
                    ) {
                        Slider(
                            value = resolvePadOpacity(touchControllerSettings.opacity, defaultOpacity),
                            valueRange = 0f..1f,
                            onValueChange = {
                                viewModel.updateTouchControllerSettings(
                                    touchControllerSettings.copy(opacity = it),
                                )
                            },
                        )
                    }

                    MenuEditTouchControlSlider(
                        icon = Icons.Default.Height,
                        label = stringResource(R.string.touch_customize_margin_x),
                        rotation = 90f,
                    ) {
                        Slider(
                            value = touchControllerSettings.marginX,
                            onValueChange = {
                                viewModel.updateTouchControllerSettings(
                                    touchControllerSettings.copy(marginX = it),
                                )
                            },
                        )
                    }

                    MenuEditTouchControlSlider(
                        icon = Icons.Default.Height,
                        label = stringResource(R.string.touch_customize_margin_y),
                        rotation = 0f,
                    ) {
                        Slider(
                            value = touchControllerSettings.marginY,
                            onValueChange = {
                                viewModel.updateTouchControllerSettings(
                                    touchControllerSettings.copy(marginY = it),
                                )
                            },
                        )
                    }

                    if (controllerConfig.allowTouchRotation) {
                        MenuEditTouchControlSlider(
                            icon = Icons.AutoMirrored.Filled.RotateLeft,
                            label = stringResource(R.string.touch_customize_rotation),
                            rotation = 0f,
                        ) {
                            Slider(
                                value = touchControllerSettings.rotation,
                                onValueChange = {
                                    viewModel.updateTouchControllerSettings(
                                        touchControllerSettings.copy(rotation = it),
                                    )
                                },
                            )
                        }
                    }

                    if (controllerConfig.allowDpadDiagonalsToggle) {
                        val dpadLabel = stringResource(R.string.touch_customize_dpad_8way)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                modifier = Modifier.size(18.dp),
                                imageVector = Icons.Default.SportsEsports,
                                contentDescription = dpadLabel,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = dpadLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = touchControllerSettings.allowDiagonals,
                                onCheckedChange = {
                                    viewModel.updateTouchControllerSettings(
                                        touchControllerSettings.copy(allowDiagonals = it),
                                    )
                                },
                            )
                        }
                    }

                    if (controllerConfig.allowDpadAsAnalog) {
                        val dpadAnalogLabel = stringResource(R.string.touch_customize_dpad_as_analog)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                modifier = Modifier.size(18.dp),
                                imageVector = Icons.Default.SportsEsports,
                                contentDescription = dpadAnalogLabel,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = dpadAnalogLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked =
                                    touchControllerSettings.dpadStyle == TouchControllerSettingsManager.DpadStyle.ANALOG,
                                onCheckedChange = { isAnalog ->
                                    viewModel.updateTouchControllerSettings(
                                        touchControllerSettings.copy(
                                            dpadStyle =
                                                if (isAnalog) {
                                                    TouchControllerSettingsManager.DpadStyle.ANALOG
                                                } else {
                                                    TouchControllerSettingsManager.DpadStyle.CROSS
                                                },
                                        ),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun MenuEditTouchControlSlider(
    icon: ImageVector,
    label: String,
    rotation: Float = 0f,
    slider: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                modifier =
                    Modifier
                        .size(18.dp)
                        .rotate(rotation),
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
        }
        slider()
    }
}

private fun resolvePadOpacity(
    perLayoutOpacity: Float?,
    globalDefaultOpacity: Float,
): Float =
    (perLayoutOpacity ?: globalDefaultOpacity)
        .let { if (it.isFinite()) it.coerceIn(0f, 1f) else TouchControllerSettingsManager.DEFAULT_OPACITY }
