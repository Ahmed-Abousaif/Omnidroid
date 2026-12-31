package com.omnidroid.app.mobile.feature.game

import com.omnidroid.app.mobile.feature.settings.general.GamepadLookSettings
import com.omnidroid.app.mobile.feature.settings.general.rememberGamepadLookUndo
import com.omnidroid.app.mobile.feature.settings.general.rememberGamepadTheme
import com.omnidroid.app.mobile.shared.compose.ui.LanguageDirection
import com.omnidroid.app.mobile.shared.compose.ui.LeftToRight
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.viewinterop.AndroidView
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.omnidroid.app.mobile.feature.gamemenu.tilt.TiltConfigurationMenuEntry
import com.omnidroid.app.mobile.shared.compose.dialog.DialogActionRole
import com.omnidroid.app.mobile.shared.compose.dialog.DialogWidth
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.mobile.shared.compose.ui.CutoutClearance
import com.omnidroid.app.mobile.shared.compose.ui.rememberHuggingCutoutInsets
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.app.shared.game.BaseGameScreenViewModel
import com.omnidroid.app.shared.game.GamePlaybackLifecycle
import com.omnidroid.app.shared.game.GameScreenPreset
import com.omnidroid.app.shared.game.GameScreenSettings
import com.omnidroid.app.shared.game.GameViewport
import com.omnidroid.app.shared.game.PausedFrame
import com.omnidroid.app.shared.game.fitGameScreen
import com.omnidroid.app.shared.game.inside
import com.omnidroid.app.shared.game.placeIn
import com.omnidroid.app.shared.game.relativeTo
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.app.shared.game.view.captureGameScreen
import com.omnidroid.app.shared.game.view.visibleIn
import com.omnidroid.app.shared.game.viewmodel.GameViewModelTouchControls.Companion.MENU_LOADING_ANIMATION_MILLIS
import com.omnidroid.app.shared.game.viewmodel.TouchScreenRegion
import com.omnidroid.app.shared.ra.RaOverlayHost
import com.omnidroid.app.shared.settings.HapticFeedbackMode
import com.omnidroid.lib.controller.ControllerConfig
import com.omnidroid.touchinput.R
import com.omnidroid.touchinput.radial.LocalOmnidroidPadTheme
import com.omnidroid.touchinput.radial.layouts.LocalTouchControlsTopClearance
import com.omnidroid.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.omnidroid.touchinput.radial.sensors.TiltConfiguration
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager
import com.omnidroid.touchinput.radial.ui.GlassPanel
import com.omnidroid.touchinput.radial.ui.OmnidroidButtonPressFeedback
import com.omnidroid.libretrodroid.GLRetroView
import gg.padkit.PadKit
import gg.padkit.config.DirectionHapticFeedback
import gg.padkit.config.HapticFeedbackSettings
import gg.padkit.config.HapticFeedbackType
import gg.padkit.ids.Id
import gg.padkit.inputstate.InputState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.take
import kotlin.math.roundToInt

@Composable
fun MobileGameScreen(
    viewModel: BaseGameScreenViewModel,
    playback: GamePlaybackLifecycle,
    onCloseSettingsEditor: () -> Unit,
) {
    // The left pad stays on the left whatever the language; menus opened over the game follow it.
    LeftToRight { GameScreenContent(viewModel, playback, onCloseSettingsEditor) }
}

@Composable
private fun GameScreenContent(
    viewModel: BaseGameScreenViewModel,
    playback: GamePlaybackLifecycle,
    onCloseSettingsEditor: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isLandscape = constraints.maxWidth > constraints.maxHeight
        val orientation =
            if (isLandscape) {
                TouchControllerSettingsManager.Orientation.LANDSCAPE
            } else {
                TouchControllerSettingsManager.Orientation.PORTRAIT
            }
        val editorOpen by viewModel.gameScreenEditorOpen.collectAsState()
        val touchControlsEditorOpen by viewModel.touchControlsEditorOpen.collectAsState()
        val editorOrientation = remember(editorOpen, touchControlsEditorOpen) { orientation }

        LaunchedEffect(orientation) {
            viewModel.onScreenOrientationChanged(orientation)
            if ((editorOpen || touchControlsEditorOpen) && editorOrientation != orientation) onCloseSettingsEditor()
        }

        val controllerConfigState = remember(viewModel) { viewModel.getTouchControllerConfig() }.collectAsState(null)
        val touchControlsVisibleState =
            remember(viewModel) { viewModel.isTouchControllerVisible() }.collectAsState(false)
        val forceHidePadsState = viewModel.isForceHideTouchControls().collectAsState(false)
        val touchControllerSettingsState =
            remember(viewModel) { viewModel.getTouchControlsSettings() }.collectAsState(null)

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
        var touchControlsDraft by remember(touchControlsEditorOpen, orientation) {
            mutableStateOf<TouchControllerSettingsManager.Settings?>(null)
        }
        val touchControllerSettings = touchControlsDraft ?: touchControllerSettingsState.value
        val padOpacity = resolvePadOpacity(touchControllerSettings?.opacity, globalPadOpacity)
        val padTheme = rememberGamepadTheme(controllerConfigState.value?.touchControllerID)
        val currentControllerConfig = controllerConfigState.value

        // DS/3DS showing one screen, or a big and a small one, fill the display with pads overlaid
        // (like PSP) instead of squeezing the game between the side pad columns.
        val isSingleScreenLayout by remember(viewModel) { viewModel.isSingleScreenLayout() }.collectAsState(false)
        val screenSplit by remember(viewModel) { viewModel.getScreenSplit() }.collectAsState(null)
        val allowTouchOverlay =
            (currentControllerConfig?.allowTouchOverlay ?: true) ||
                isSingleScreenLayout ||
                screenSplit?.largeScreen != null

        val tiltConfiguration = viewModel.getTiltConfiguration().collectAsState(TiltConfiguration.Disabled)
        val tiltSimulatedStates =
            remember(viewModel) { viewModel.getSimulatedTiltEvents() }.collectAsState(InputState())
        val tiltSimulatedControls = remember { derivedStateOf { tiltConfiguration.value.controlIds() } }

        val touchGamePads = currentControllerConfig?.getTouchControllerConfig()
        val leftGamePad = touchGamePads?.leftComposable
        val rightGamePad = touchGamePads?.rightComposable

        val localContext = LocalContext.current
        val lifecycle = LocalLifecycleOwner.current

        val fullScreenPosition = remember { mutableStateOf<Rect?>(null) }
        var gameArea by remember { mutableStateOf<Rect?>(null) }
        var savedScreenSettings by remember(viewModel, orientation) {
            mutableStateOf(viewModel.gameScreenPreferences.read(orientation))
        }
        val screenSettings =
            savedScreenSettings
                ?: GameScreenSettings.fromLegacy(touchControllerSettings?.screenPositionY)
        var draft by remember(editorOpen) { mutableStateOf(screenSettings) }
        var preview by remember(editorOpen) { mutableStateOf<Bitmap?>(null) }
        val insets = WindowInsets.displayCutout
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val retroViewState = remember { mutableStateOf<IRetroGameView?>(null) }

        val fullPos = fullScreenPosition.value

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

        val isLoading by viewModel.loadingState.collectAsState(true)
        val shortcutPlacement =
            ShortcutPlacement.of(
                pinned =
                    OnScreenShortcut.entries.filter { shortcut ->
                        val supported =
                            shortcut.isSupported(
                                viewModel.systemCoreConfig.statesSupported,
                                viewModel.rewind.supported,
                                viewModel.system.fastForwardSupport,
                            )
                        supported && shortcut.pinPreference().value
                    },
                touchControlsVisible = isVisible,
                rewindPosition = RewindButtonPosition.preference(),
            )
        val pinnedShortcuts = shortcutPlacement.bar
        val hasPinnedShortcuts = pinnedShortcuts.isNotEmpty()
        val quickLoadPressed =
            if (OnScreenShortcut.QUICK_LOAD in pinnedShortcuts) {
                remember { mutableStateOf(false) }
            } else {
                null
            }
        val shortcutInsets =
            if (hasPinnedShortcuts) {
                rememberHuggingCutoutInsets(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    CutoutClearance.InGame,
                )
            } else {
                noCutoutInsets
            }
        var shortcutBarHeightPx by remember(hasPinnedShortcuts) { mutableIntStateOf(0) }
        val showFps = PerformanceCounter.FPS.preference().value
        val showTemperature = PerformanceCounter.CPU_TEMP.preference().value
        val showPerformanceOverlay = (showFps || showTemperature) && !editorOpen && !touchControlsEditorOpen
        val performanceOverlayInsets =
            if (showPerformanceOverlay) {
                rememberHuggingCutoutInsets(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    CutoutClearance.InGame,
                )
            } else {
                noCutoutInsets
            }
        var performanceOverlayHeightPx by remember(showPerformanceOverlay) { mutableIntStateOf(0) }
        // Top-centre and top-left panels and banners clear whichever top-corner element is taller.
        val topControlsHeight = with(density) { maxOf(shortcutBarHeightPx, performanceOverlayHeightPx).toDp() }
        val touchControlsTopClearance = with(density) { (shortcutBarHeightPx + shortcutInsets.getTop(density)).toDp() }
        val sidePadTopClearance = if (isLandscape && !allowTouchOverlay) touchControlsTopClearance else 0.dp
        val gameConstraints =
            remember(isLandscape, allowTouchOverlay, isVisible, sidePadTopClearance) {
                GameScreenLayout.buildConstraintSet(
                    isLandscape = isLandscape,
                    allowTouchOverlay = allowTouchOverlay,
                    padsVisible = isVisible,
                    touchControlsTopClearance = sidePadTopClearance,
                )
            }

        val targetAspect by remember(viewModel) {
            viewModel.getGameAspectRatio()
        }.collectAsState(viewModel.system.aspectRatio)
        val touchRegion by remember(viewModel) {
            viewModel.getTouchScreenRegion()
        }.collectAsState(TouchScreenRegion.FULL)
        val layoutRevision by viewModel.getScreenLayoutRevision().collectAsState()
        val safeArea =
            fullPos?.let {
                Rect(
                    it.left + insets.getLeft(density, layoutDirection),
                    it.top + insets.getTop(density),
                    it.right - insets.getRight(density, layoutDirection),
                    it.bottom - insets.getBottom(density),
                )
            }
        val placement =
            gameArea?.let { area ->
                val available =
                    if (screenSettings.usesDefaultArea ||
                        safeArea == null
                    ) {
                        area
                    } else {
                        area.intersect(safeArea)
                    }
                if (available.isEmpty) null else screenSettings.placeIn(available, targetAspect, screenSplit)
            }
        val requestedViewport =
            if (fullPos != null && !fullPos.isEmpty && placement != null) {
                val source = fitGameScreen(checkNotNull(gameArea), targetAspect)
                val parts = if (screenSettings.gap > 0 || placement.bigAndSmall) placement.parts else emptyList()
                GameViewport(
                    placement.image.relativeTo(fullPos),
                    screenSettings.preset != GameScreenPreset.DEFAULT || parts.isNotEmpty(),
                    IntSize(source.width.roundToInt().coerceAtLeast(2), source.height.roundToInt().coerceAtLeast(2)),
                    parts.map { it.copy(bounds = it.bounds.relativeTo(fullPos)) },
                )
            } else {
                null
            }

        val retroView = retroViewState.value
        val appliedViewport =
            remember(retroView, requestedViewport, layoutRevision, fullPos, isLoading) {
                mutableStateOf<Rect?>(null)
            }
        var lastPresented by remember(retroView) { mutableStateOf<Rect?>(null) }

        // GLSurfaceView releases its last buffer on pause. Request the copy before that
        // happens and keep it until the game, not just the activity, draws again. The paused engine
        // can't redraw after a resize or layout change, so the copy only shows where it was taken.
        // On the dispatcher captureGameScreen uses: switching to it would put the copy off until after the pause.
        val scope = rememberCoroutineScope { Dispatchers.Main }
        val pausedFrame = remember(retroView) { PausedFrame<Pair<Rect, Bitmap>>(scope) }
        DisposableEffect(playback, retroView) {
            playback.onBeforePause = {
                val host = fullScreenPosition.value
                val bounds = lastPresented
                if (retroView != null && host != null && bounds != null) {
                    pausedFrame.capture {
                        retroView
                            .captureGameScreen(PREVIEW_RESOLUTION, bounds = bounds)
                            ?.let { bounds.inside(host) to it }
                    }
                }
            }
            onDispose { playback.onBeforePause = null }
        }
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME, playback) {
            pausedFrame.release {
                // Two, because OpenGL games first repeat the event of the last frame before the pause.
                retroView
                    ?.getGLRetroEvents()
                    ?.filterIsInstance<GLRetroView.GLRetroEvents.FrameRendered>()
                    ?.take(2)
                    ?.collect()
                // The frame reaches the screen with the next refresh.
                withFrameNanos { }
            }
        }

        LaunchedEffect(editorOpen) {
            if (editorOpen && retroView != null) {
                preview = retroView.captureGameScreen(PREVIEW_RESOLUTION)
            }
        }
        LaunchedEffect(retroView) {
            if (retroView == null) return@LaunchedEffect
            viewModel.screenshotRequests.collect {
                viewModel.onScreenshot(retroView.captureGameScreen())
            }
        }
        DisposableEffect(retroView, appliedViewport, editorOpen) {
            var active = true
            if (!editorOpen && retroView != null && requestedViewport != null) {
                retroView.applyGameViewport(requestedViewport) { result ->
                    if (active) {
                        val visible = result.visibleIn(requestedViewport)
                        appliedViewport.value = visible
                        lastPresented = visible
                    }
                }
            }
            onDispose { active = false }
        }

        val appliedBounds = fullPos?.let { host -> appliedViewport.value?.inside(host) }
        val touchBounds =
            if (appliedBounds != null && touchRegion != null) {
                val region = checkNotNull(touchRegion)
                val touchScreen = requestedViewport?.parts?.find { it.isTouchScreen }
                touchScreen?.bounds?.inside(checkNotNull(fullPos))
                    ?: Rect(region.left, region.top, region.right, region.bottom).inside(appliedBounds)
            } else {
                null
            }
        val gameTouchInput =
            rememberGameTouchInput(
                viewModel.hasTouchScreen && !editorOpen,
                retroView,
                fullPos,
                touchBounds,
            )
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

            pausedFrame.shown?.let { (onScreen, frame) ->
                val presented = lastPresented
                if (presented != null && fullPos != null && presented.inside(fullPos) == onScreen) {
                    val image = remember(frame) { frame.asImageBitmap() }
                    Canvas(Modifier.fillMaxSize()) {
                        val bounds = presented.inside(Rect(Offset.Zero, size)).roundToIntRect()
                        drawImage(image, dstOffset = bounds.topLeft, dstSize = bounds.size)
                    }
                }
            }

            ConstraintLayout(
                modifier = Modifier.fillMaxSize(),
                constraintSet = gameConstraints,
            ) {
                val gameViewInsets =
                    when {
                        !isLandscape -> noCutoutInsets
                        !allowTouchOverlay && isVisible -> noCutoutInsets
                        else -> horizontalCutoutInsets
                    }

                Box(
                    modifier =
                        Modifier
                            .layoutId(GameScreenLayout.CONSTRAINTS_GAME_VIEW)
                            .windowInsetsPadding(gameViewInsets)
                            .fillMaxSize(),
                ) {
                    Box(Modifier.fillMaxSize().onGloballyPositioned { gameArea = it.boundsInRoot() })
                }

                if (isVisible) {
                    CompositionLocalProvider(
                        LocalOmnidroidPadTheme provides padTheme,
                        LocalTouchControlsTopClearance provides touchControlsTopClearance,
                    ) {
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

                        GameScreenHoldFeedback(
                            modifier = Modifier.layoutId(GameScreenLayout.CONSTRAINTS_GAME_CONTAINER),
                            viewModel = viewModel,
                            quickLoadPressed = quickLoadPressed,
                        )
                    }
                }
            }
        }

        if (touchControlsEditorOpen && editorOrientation == orientation) {
            LanguageDirection {
                MenuEditTouchControls(
                    controllerConfig = currentControllerConfig,
                    touchControllerSettings = touchControllerSettings.takeIf { isVisible },
                    defaultOpacity = globalPadOpacity,
                    tiltConfiguration = tiltConfiguration.value,
                    onChange = { touchControlsDraft = it },
                    onSave = { tilt ->
                        touchControlsDraft?.let(viewModel::updateTouchControllerSettings)
                        tilt?.let(viewModel::changeTiltConfiguration)
                        onCloseSettingsEditor()
                    },
                    onCancel = onCloseSettingsEditor,
                )
            }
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

        if (!isLoading) {
            if (showPerformanceOverlay) {
                // Absolute, not Start: it stays in the top-left corner in right-to-left languages too.
                PerformanceOverlay(
                    viewModel = viewModel,
                    showFps = showFps,
                    showTemperature = showTemperature,
                    modifier =
                        Modifier
                            .align(AbsoluteAlignment.TopLeft)
                            .windowInsetsPadding(performanceOverlayInsets)
                            .onSizeChanged { performanceOverlayHeightPx = it.height }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            if (hasPinnedShortcuts) {
                // Keep these gestures out of PadKit and the emulated touchscreen.
                GameShortcutBar(
                    shortcuts = pinnedShortcuts,
                    viewModel = viewModel,
                    onQuickLoadPressed = { quickLoadPressed?.value = it },
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .windowInsetsPadding(shortcutInsets)
                            .onSizeChanged { shortcutBarHeightPx = it.height }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            if (shortcutPlacement.rewindAtBottom && !editorOpen && !touchControlsEditorOpen) {
                // Portrait controls end the game's area early, which puts the button right above them.
                val controlsHeight =
                    with(density) {
                        val screenBottom = fullPos?.bottom ?: 0f
                        (screenBottom - (gameArea?.bottom ?: screenBottom)).coerceAtLeast(0f).toDp()
                    }
                val aboveControls = !isLandscape && isVisible
                // A finger held in the gesture area would leave the game.
                val screenEdges =
                    WindowInsets.displayCutout
                        .union(WindowInsets.mandatorySystemGestures)
                        .only(WindowInsetsSides.Bottom)
                val showsRestoreTab = viewModel.hasTouchScreen && forceHidePadsState.value
                RewindButton(
                    viewModel = viewModel,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .then(
                                if (aboveControls) {
                                    Modifier.padding(bottom = controlsHeight)
                                } else {
                                    Modifier.windowInsetsPadding(screenEdges)
                                },
                            ).padding(bottom = if (showsRestoreTab) RESTORE_TAB_CLEARANCE else 4.dp),
                )
            }
            LegacyInputPanel(
                viewModel.system.id,
                retroViewState.value,
                Modifier.align(Alignment.TopCenter).padding(top = topControlsHeight),
            )
            RaOverlayHost(viewModel = viewModel, topControlsHeight = topControlsHeight)
        }

        if (editorOpen && editorOrientation == orientation) {
            val draftArea =
                gameArea?.let { area ->
                    if (draft.usesDefaultArea || safeArea == null) area else area.intersect(safeArea)
                }
            val draftPlacement =
                draftArea
                    ?.takeUnless { it.isEmpty }
                    ?.let { draft.placeIn(it, targetAspect, screenSplit) }
            val previewParts =
                placement?.parts.orEmpty().map { it.bounds.relativeTo(checkNotNull(placement).image) }
            LanguageDirection {
                GameScreenEditor(
                    consoleName = stringResource(viewModel.system.titleResId),
                    landscape = isLandscape,
                    settings = draft,
                    placement = draftPlacement,
                    preview = preview,
                    previewParts = previewParts,
                    onChange = { draft = it },
                    onSave = {
                        viewModel.gameScreenPreferences.save(orientation, draft)
                        savedScreenSettings = draft
                        onCloseSettingsEditor()
                    },
                    onCancel = onCloseSettingsEditor,
                )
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

private const val PREVIEW_RESOLUTION = 960

/** Keeps the Rewind button above the tab that brings the touch controls back. */
private val RESTORE_TAB_CLEARANCE = 40.dp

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
    GlassPanel(
        modifier = modifier,
        cornerRadius = theme.level0CornerRadius,
        fill = { theme.level0Fill },
        border = { theme.level0Border },
        borderWidth = theme.level0BorderWidth,
        shadowColor = theme.level0Shadow,
        shadowWidth = theme.level0ShadowWidth,
    )
}

@Composable
private fun GameScreenHoldFeedback(
    modifier: Modifier = Modifier,
    viewModel: BaseGameScreenViewModel,
    quickLoadPressed: State<Boolean>?,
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
        if (quickLoadPressed != null) {
            OmnidroidButtonPressFeedback(
                pressed = quickLoadPressed.value,
                animationDurationMillis = MENU_LOADING_ANIMATION_MILLIS,
                icon = com.omnidroid.R.drawable.ic_menu_load,
            )
        }
    }
}

@Composable
private fun MenuEditTouchControls(
    controllerConfig: ControllerConfig?,
    touchControllerSettings: TouchControllerSettingsManager.Settings?,
    defaultOpacity: Float,
    tiltConfiguration: TiltConfiguration,
    onChange: (TouchControllerSettingsManager.Settings) -> Unit,
    onSave: (TiltConfiguration?) -> Unit,
    onCancel: () -> Unit,
) {
    val tiltModes = controllerConfig?.tiltConfigurations.orEmpty().filterNot { it == TiltConfiguration.Disabled }
    var tiltEnabled by remember { mutableStateOf(tiltConfiguration != TiltConfiguration.Disabled) }
    var selectedTiltMode by remember { mutableStateOf(tiltConfiguration) }
    val tiltMode = selectedTiltMode.takeIf { it in tiltModes } ?: tiltModes.firstOrNull()
    val undoLook = rememberGamepadLookUndo()
    val cancel = {
        undoLook()
        onCancel()
    }
    OmnidroidDialog(
        onDismissRequest = cancel,
        width = DialogWidth.Standard,
        dismissButton = {
            OmnidroidDialogButton(onClick = cancel) { Text(stringResource(android.R.string.cancel)) }
            if (touchControllerSettings != null) {
                OmnidroidDialogButton(
                    onClick = {
                        onChange(
                            TouchControllerSettingsManager.Settings(
                                screenPositionY = touchControllerSettings.screenPositionY,
                            ),
                        )
                    },
                    role = DialogActionRole.Alternative,
                ) { Text(stringResource(R.string.touch_customize_button_reset)) }
            }
        },
        confirmButton = {
            OmnidroidDialogButton(
                onClick = { onSave(tiltMode?.let { if (tiltEnabled) it else TiltConfiguration.Disabled }) },
            ) {
                Text(stringResource(R.string.touch_customize_button_save))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tiltMode != null) {
                    GameEditorSwitch(
                        label = stringResource(com.omnidroid.R.string.game_menu_tilt_sensor),
                        checked = tiltEnabled,
                        onCheckedChange = { tiltEnabled = it },
                        icon = Icons.Default.Sensors,
                    )
                    if (tiltEnabled && tiltModes.size > 1) {
                        TiltModePicker(tiltModes, tiltMode, onSelect = { selectedTiltMode = it })
                    }
                }
                if (touchControllerSettings != null && controllerConfig != null) {
                    MenuEditTouchControlSlider(
                        icon = Icons.Default.OpenInFull,
                        label = stringResource(R.string.touch_customize_scale),
                        rotation = 0f,
                    ) {
                        Slider(
                            value = touchControllerSettings.scale,
                            onValueChange = { onChange(touchControllerSettings.copy(scale = it)) },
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
                            onValueChange = { onChange(touchControllerSettings.copy(opacity = it)) },
                        )
                    }

                    MenuEditTouchControlSlider(
                        icon = Icons.Default.Height,
                        label = stringResource(R.string.touch_customize_margin_x),
                        rotation = 90f,
                    ) {
                        Slider(
                            value = touchControllerSettings.marginX,
                            onValueChange = { onChange(touchControllerSettings.copy(marginX = it)) },
                        )
                    }

                    MenuEditTouchControlSlider(
                        icon = Icons.Default.Height,
                        label = stringResource(R.string.touch_customize_margin_y),
                        rotation = 0f,
                    ) {
                        Slider(
                            value = touchControllerSettings.marginY,
                            onValueChange = { onChange(touchControllerSettings.copy(marginY = it)) },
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
                                onValueChange = { onChange(touchControllerSettings.copy(rotation = it)) },
                            )
                        }
                    }

                    if (controllerConfig.allowDpadDiagonalsToggle) {
                        GameEditorSwitch(
                            label = stringResource(R.string.touch_customize_dpad_8way),
                            checked = touchControllerSettings.allowDiagonals,
                            onCheckedChange = { onChange(touchControllerSettings.copy(allowDiagonals = it)) },
                            icon = Icons.Default.SportsEsports,
                        )
                    }

                    if (controllerConfig.allowDpadAsAnalog) {
                        GameEditorSwitch(
                            label = stringResource(R.string.touch_customize_dpad_as_analog),
                            checked =
                                touchControllerSettings.dpadStyle == TouchControllerSettingsManager.DpadStyle.ANALOG,
                            onCheckedChange = { isAnalog ->
                                val style =
                                    if (isAnalog) {
                                        TouchControllerSettingsManager.DpadStyle.ANALOG
                                    } else {
                                        TouchControllerSettingsManager.DpadStyle.CROSS
                                    }
                                onChange(touchControllerSettings.copy(dpadStyle = style))
                            },
                            icon = Icons.Default.SportsEsports,
                        )
                    }
                }
                GamepadLookSettings()
            }
        },
    )
}

@Composable
private fun TiltModePicker(
    modes: List<TiltConfiguration>,
    selected: TiltConfiguration,
    onSelect: (TiltConfiguration) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.controllerFocusGlow()) {
            Text(stringResource(TiltConfigurationMenuEntry.fromTiltConfiguration(selected).descriptionId))
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            modes.forEach { mode ->
                val description = TiltConfigurationMenuEntry.fromTiltConfiguration(mode).descriptionId
                DropdownMenuItem(
                    text = { Text(stringResource(description)) },
                    onClick = {
                        expanded = false
                        onSelect(mode)
                    },
                )
            }
        }
    }
}

@Composable
internal fun GameEditorSwitch(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .controllerFocusGlow()
                .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = null)
    }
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
