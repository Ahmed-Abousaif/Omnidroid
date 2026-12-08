package com.omnidroid.app.mobile.feature.game

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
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
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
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
import com.omnidroid.app.shared.game.GameScreenPreset
import com.omnidroid.app.shared.game.GameScreenSettings
import com.omnidroid.app.shared.game.GameViewport
import com.omnidroid.app.shared.game.GamepadColor
import com.omnidroid.app.shared.game.fitGameScreen
import com.omnidroid.app.shared.game.inside
import com.omnidroid.app.shared.game.placeIn
import com.omnidroid.app.shared.game.relativeTo
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.app.shared.game.viewmodel.GameViewModelTouchControls.Companion.MENU_LOADING_ANIMATION_MILLIS
import com.omnidroid.app.shared.game.viewmodel.TouchScreenRegion
import com.omnidroid.app.shared.ra.RaOverlayHost
import com.omnidroid.app.shared.settings.HapticFeedbackMode
import com.omnidroid.app.utils.android.settings.stringPreferenceState
import com.omnidroid.common.graphics.takeScreenshot
import com.omnidroid.lib.controller.ControllerConfig
import com.omnidroid.touchinput.R
import com.omnidroid.touchinput.radial.LocalOmnidroidPadTheme
import com.omnidroid.touchinput.radial.layouts.LocalTouchControlsTopClearance
import com.omnidroid.touchinput.radial.layouts.shared.ComposeTouchLayouts
import com.omnidroid.touchinput.radial.sensors.TiltConfiguration
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager
import com.omnidroid.touchinput.radial.ui.GlassSurface
import com.omnidroid.touchinput.radial.ui.OmnidroidButtonPressFeedback
import gg.padkit.PadKit
import gg.padkit.config.DirectionHapticFeedback
import gg.padkit.config.HapticFeedbackSettings
import gg.padkit.config.HapticFeedbackType
import gg.padkit.ids.Id
import gg.padkit.inputstate.InputState
import kotlin.math.roundToInt

@Composable
fun MobileGameScreen(
    viewModel: BaseGameScreenViewModel,
    onCloseGameScreenEditor: () -> Unit,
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
        val editorOrientation = remember(editorOpen) { orientation }

        LaunchedEffect(orientation) {
            viewModel.onScreenOrientationChanged(orientation)
            if (editorOpen && editorOrientation != orientation) onCloseGameScreenEditor()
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
        val isSingleScreenLayout by remember(viewModel) { viewModel.isSingleScreenLayout() }.collectAsState(false)
        val allowTouchOverlay = (currentControllerConfig?.allowTouchOverlay ?: true) || isSingleScreenLayout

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
        val pinnedShortcuts =
            if (isVisible) {
                OnScreenShortcut.entries.filter { shortcut ->
                    val supported =
                        shortcut.isSupported(
                            viewModel.systemCoreConfig.statesSupported,
                            viewModel.rewind.supported,
                            viewModel.system.fastForwardSupport,
                        )
                    supported && shortcut.pinPreference().value
                }
            } else {
                emptyList()
            }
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
        val shortcutBarHeight = with(density) { shortcutBarHeightPx.toDp() }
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
                if (available.isEmpty) null else screenSettings.placeIn(available, targetAspect)
            }
        val requestedViewport =
            if (fullPos != null && !fullPos.isEmpty && placement != null) {
                val source = fitGameScreen(checkNotNull(gameArea), targetAspect)
                GameViewport(
                    placement.image.relativeTo(fullPos),
                    screenSettings.preset != GameScreenPreset.DEFAULT,
                    IntSize(source.width.roundToInt().coerceAtLeast(2), source.height.roundToInt().coerceAtLeast(2)),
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
        LaunchedEffect(editorOpen) {
            if (editorOpen && retroView != null) {
                preview = captureGameScreenPreview(retroView, lastPresented)
            }
        }
        DisposableEffect(retroView, appliedViewport, editorOpen) {
            var active = true
            if (!editorOpen && retroView != null && requestedViewport != null) {
                retroView.applyGameViewport(requestedViewport) { result ->
                    if (active) {
                        val visible =
                            if (result.isEmpty || !result.left.isFinite() || !result.bottom.isFinite()) {
                                requestedViewport.bounds
                            } else {
                                result.intersect(requestedViewport.bounds)
                            }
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
                Rect(region.left, region.top, region.right, region.bottom).inside(appliedBounds)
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

        if (!isLoading) {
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
            LegacyInputPanel(
                viewModel.system.id,
                retroViewState.value,
                Modifier.align(Alignment.TopCenter).padding(top = shortcutBarHeight),
            )
            RaOverlayHost(viewModel = viewModel, topControlsHeight = shortcutBarHeight)
        }

        if (editorOpen && editorOrientation == orientation) {
            val draftArea =
                gameArea?.let { area ->
                    if (draft.usesDefaultArea || safeArea == null) area else area.intersect(safeArea)
                }
            val draftPlacement = draftArea?.takeUnless { it.isEmpty }?.let { draft.placeIn(it, targetAspect) }
            GameScreenEditor(
                consoleName = stringResource(viewModel.system.titleResId),
                landscape = isLandscape,
                settings = draft,
                placement = draftPlacement,
                preview = preview,
                onChange = { draft = it },
                onSave = {
                    viewModel.gameScreenPreferences.save(orientation, draft)
                    savedScreenSettings = draft
                    onCloseGameScreenEditor()
                },
                onCancel = onCloseGameScreenEditor,
            )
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

private suspend fun captureGameScreenPreview(
    view: IRetroGameView,
    bounds: Rect?,
): Bitmap? {
    val surface = view.previewSurface() ?: return null
    val rect = bounds ?: return null
    val image = surface.takeScreenshot(maxResolution = 960) ?: return null
    if (surface !== view.asView()) return image
    val left = (rect.left * image.width).roundToInt().coerceIn(0, image.width - 1)
    val top = (rect.top * image.height).roundToInt().coerceIn(0, image.height - 1)
    val right = (rect.right * image.width).roundToInt().coerceIn(left + 1, image.width)
    val bottom = (rect.bottom * image.height).roundToInt().coerceIn(top + 1, image.height)
    val cropped = Bitmap.createBitmap(image, left, top, right - left, bottom - top)
    if (cropped !== image) image.recycle()
    return cropped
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
