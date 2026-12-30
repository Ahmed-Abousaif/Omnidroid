package com.omnidroid.app.mobile.feature.gamedetails

import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.library.ConsoleBackdrop
import com.omnidroid.app.mobile.feature.library.bleedTop
import com.omnidroid.app.mobile.shared.compose.dialog.DialogWidth
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialog
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogButton
import com.omnidroid.app.mobile.shared.compose.dialog.OmnidroidDialogTextField
import com.omnidroid.app.mobile.shared.compose.ui.GameCoverOrigin
import com.omnidroid.app.mobile.shared.compose.ui.chromeColors
import com.omnidroid.app.mobile.shared.compose.ui.chromeMutedContentColor
import com.omnidroid.app.mobile.shared.compose.ui.gameCoverSharedBounds
import com.omnidroid.app.mobile.shared.compose.ui.homeChromeBackground
import com.omnidroid.app.mobile.shared.compose.ui.isolatedText
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor
import com.omnidroid.app.mobile.shared.compose.ui.localizedNumber
import com.omnidroid.app.mobile.shared.compose.ui.onLibraryAccentColor
import com.omnidroid.app.mobile.shared.controller.LocalControllerNavigation
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.app.shared.covers.CoverCacheStore
import com.omnidroid.app.shared.covers.CoverUtils
import com.omnidroid.app.shared.ra.RaAchievementCard
import com.omnidroid.app.shared.ra.RaGameSummaryHeader
import com.omnidroid.app.shared.ra.RaLeaderboardCard
import com.omnidroid.app.utils.android.benchmarkTag
import com.omnidroid.app.utils.games.GameUtils
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.db.entity.RaGameCache
import com.omnidroid.lib.ra.RaUnlockMerge
import com.omnidroid.lib.library.db.entity.SwitchContentFile
import com.omnidroid.lib.library.scan.SwitchContent
import com.omnidroid.lib.ra.RaLeaderboardBucket
import kotlinx.serialization.json.Json
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

val GameDetailsScreenPadding = 20.dp
val GameDetailsColumnGap = 24.dp
const val GameDetailsCoverWeight = 0.42f

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun GameDetailsScreen(
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    viewModel: GameDetailsViewModel,
    onBack: () -> Unit,
    onPlay: (Game) -> Unit,
    onFavoriteToggle: (Game, Boolean) -> Unit,
    onOpenSettings: (Game) -> Unit,
    onSetCustomName: (Game, String) -> Unit = { _, _ -> },
    onSetCustomThumbnail: (Game, Uri) -> Unit = { _, _ -> },
    onSearchCover: ((Game) -> Unit)? = null,
    onRemoveCover: (Game) -> Unit = {},
    backdropTopBleed: Dp = 0.dp,
    coverOrigin: GameCoverOrigin = GameCoverOrigin.Library,
    /** False where dialogs can't open: the edit buttons then lead to [onOpenSettings], which has both. */
    editInPlace: Boolean = true,
) {
    val state = viewModel.state.collectAsState().value
    val switchAddons = viewModel.switchAddons.collectAsState().value
    val threeDsAddons =
        viewModel.threeDsAddons.state
            .collectAsState()
            .value
    val childChds =
        viewModel.childChds.state
            .collectAsState()
            .value
    val game = state.game

    var showNameDialog by remember { mutableStateOf(false) }
    var nameDraft by remember { mutableStateOf("") }
    var pendingCoverGame by remember { mutableStateOf<Game?>(null) }
    val coverPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val coverGame = pendingCoverGame
            pendingCoverGame = null
            if (uri != null && coverGame != null) {
                onSetCustomThumbnail(coverGame, uri)
            }
        }

    val controllerNav = LocalControllerNavigation.current
    LaunchedEffect(game?.id) {
        if (game != null) {
            controllerNav?.setFocusedGame(game)
        }
    }

    if (game == null) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val context = LocalContext.current
    val initialAspect =
        remember(game.id) {
            CoverUtils.getCachedCoverAspectRatio(context, game, state.metadata.coverImageUrl)
                ?: com.omnidroid.app.mobile.shared.compose.ui.LibraryGameCardAspectRatio
        }
    val layoutDirection = LocalLayoutDirection.current
    var naturalAspect by remember(game.id) { mutableStateOf(initialAspect) }
    var selectedTab by rememberSaveable(game.id) { mutableStateOf(GameDetailsTab.Info) }

    val cornerAnim by animatedVisibilityScope.transition.animateDp(
        label = "detailsCoverCorner",
        transitionSpec = { tween(durationMillis = 400, easing = FastOutSlowInEasing) },
    ) { targetState ->
        if (targetState == EnterExitState.Visible) 16.dp else 4.dp
    }
    val infoAlpha by animatedVisibilityScope.transition.animateFloat(
        label = "infoAlpha",
        transitionSpec = {
            tween(durationMillis = 350, delayMillis = 50, easing = FastOutSlowInEasing)
        },
    ) { targetState ->
        if (targetState == EnterExitState.Visible) 1f else 0f
    }
    val infoOffset by animatedVisibilityScope.transition.animateFloat(
        label = "infoOffset",
        transitionSpec = {
            tween(durationMillis = 350, delayMillis = 50, easing = FastOutSlowInEasing)
        },
    ) { targetState ->
        if (targetState == EnterExitState.Visible) 0f else 28f
    }
    val backdropModifier =
        remember(backdropTopBleed) {
            Modifier.fillMaxSize().bleedTop(backdropTopBleed)
        }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .benchmarkTag("game-details-ready")
                .homeChromeBackground(),
    ) {
        ConsoleBackdrop(
            game = game,
            modifier = backdropModifier,
            preferredCoverUrl = state.metadata.backgroundImageUrl,
        )
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(
                        start = GameDetailsScreenPadding,
                        end = GameDetailsScreenPadding,
                        bottom = GameDetailsScreenPadding,
                        top = 10.dp,
                    ),
        ) {
            val portrait = maxHeight > maxWidth
            val coverMaxWidth =
                if (portrait) maxWidth else (maxWidth - GameDetailsColumnGap) * GameDetailsCoverWeight
            val coverMaxHeight =
                if (portrait) {
                    maxHeight * GameDetailsCoverWeight
                } else {
                    (maxHeight - DetailsActionHeight - 16.dp - DetailsActionShadowPadding).coerceAtLeast(1.dp)
                }
            // Size the column to the visible cover, instead of leaving a weighted gutter beside it.
            // Very short windows can scroll this column to keep all three actions reachable.
            val coverWidth =
                minOf(coverMaxWidth, coverMaxHeight * naturalAspect)
                    .coerceAtLeast(minOf(DetailsActionsMinWidth, coverMaxWidth))
            val cover: @Composable (Modifier) -> Unit = { coverModifier ->
                GameCoverOrTrailer(
                    modifier = coverModifier,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    game = game,
                    preferredCoverUrl = state.metadata.coverImageUrl,
                    trailerUrl = state.metadata.trailerUrl,
                    playingTrailer = state.playingTrailer,
                    cornerRadius = cornerAnim,
                    coverOrigin = coverOrigin,
                    aspectRatio = naturalAspect,
                    onAspectRatio = { naturalAspect = it },
                    onToggleTrailer = { viewModel.toggleTrailer() },
                    onStopTrailer = { viewModel.stopTrailer() },
                    onEditCover = {
                        pendingCoverGame = game
                        coverPicker.launch("image/*")
                    },
                    onSearchCover = onSearchCover?.let { search -> { search(game) } },
                    onRemoveCover = { onRemoveCover(game) },
                    onEditElsewhere = { onOpenSettings(game) }.takeUnless { editInPlace },
                )
            }
            val artwork: @Composable (Modifier) -> Unit = { artworkModifier ->
                Column(
                    modifier =
                        artworkModifier
                            .width(coverWidth)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = DetailsActionShadowPadding),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    cover(Modifier.fillMaxWidth().height(coverWidth / naturalAspect))
                    GameDetailsActions(
                        isFavorite = game.isFavorite,
                        onPlay = { onPlay(game) },
                        onFavoriteToggle = { onFavoriteToggle(game, !game.isFavorite) },
                        onOpenSettings = { onOpenSettings(game) },
                    )
                }
            }
            val infoModifier =
                Modifier.graphicsLayer {
                    alpha = infoAlpha
                    if (portrait) {
                        translationY = infoOffset
                    } else {
                        translationX = if (layoutDirection == LayoutDirection.Rtl) -infoOffset else infoOffset
                    }
                }
            val info: @Composable (Modifier) -> Unit = { detailsModifier ->
                GameDetailsInfo(
                    modifier = detailsModifier.then(infoModifier),
                    game = game,
                    state = state,
                    selectedTab = selectedTab,
                    onTabSelected = { selectedTab = it },
                    switchAddons = switchAddons,
                    onAddonToggle = viewModel::setAddonEnabled,
                    threeDsAddons = threeDsAddons,
                    onThreeDsAddonToggle = viewModel.threeDsAddons::setInstalled,
                    childChds = childChds,
                    onChildChdToggle = viewModel.childChds::setEnabled,
                    onEditName = {
                        if (editInPlace) {
                            nameDraft = game.customName ?: game.title
                            showNameDialog = true
                        } else {
                            onOpenSettings(game)
                        }
                    },
                )
            }
            if (portrait) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    artwork(Modifier.align(Alignment.CenterHorizontally))
                    info(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(GameDetailsColumnGap),
                ) {
                    artwork(Modifier.fillMaxHeight())
                    info(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
        }
    }

    if (showNameDialog) {
        OmnidroidDialog(
            width = DialogWidth.Input,
            onDismissRequest = { showNameDialog = false },
            title = { Text(text = stringResource(R.string.game_context_menu_set_custom_name)) },
            text = {
                OmnidroidDialogTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.game_custom_name_hint)) },
                )
            },
            confirmButton = {
                OmnidroidDialogButton(
                    onClick = {
                        onSetCustomName(game, nameDraft)
                        showNameDialog = false
                    },
                ) {
                    Text(text = stringResource(R.string.ok))
                }
            },
            dismissButton = {
                OmnidroidDialogButton(onClick = { showNameDialog = false }) {
                    Text(text = stringResource(R.string.cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun GameCoverOrTrailer(
    modifier: Modifier,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    game: Game,
    preferredCoverUrl: String?,
    trailerUrl: String?,
    playingTrailer: Boolean,
    cornerRadius: Dp,
    coverOrigin: GameCoverOrigin,
    aspectRatio: Float,
    onAspectRatio: (Float) -> Unit,
    onToggleTrailer: () -> Unit,
    onStopTrailer: () -> Unit,
    onEditCover: () -> Unit,
    onSearchCover: (() -> Unit)? = null,
    onRemoveCover: () -> Unit = {},
    onEditElsewhere: (() -> Unit)? = null,
) {
    val hasTrailer = !trailerUrl.isNullOrBlank()
    var coverMenuOpen by remember { mutableStateOf(false) }
    val coverShape = RoundedCornerShape(cornerRadius)
    val coverSharedModifier =
        Modifier.gameCoverSharedBounds(
            sharedTransitionScope,
            animatedVisibilityScope,
            game.id,
            cornerRadius,
            coverOrigin,
        )
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        val coverModifier =
            Modifier
                .fillMaxHeight()
                .then(
                    if (maxHeight * aspectRatio <= maxWidth) {
                        Modifier.aspectRatio(aspectRatio, matchHeightConstraintsFirst = true)
                    } else {
                        Modifier.fillMaxWidth().aspectRatio(aspectRatio)
                    },
                )
        Box(modifier = coverModifier) {
            Surface(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .then(coverSharedModifier),
                shape = coverShape,
                tonalElevation = 6.dp,
                color = chromeColors.listRow,
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    if (playingTrailer && hasTrailer) {
                        GameTrailerPlayer(
                            trailerUrl = trailerUrl!!,
                            modifier = Modifier.fillMaxSize(),
                        )
                        IconButton(
                            onClick = onStopTrailer,
                            modifier =
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.stop),
                                tint = Color.White,
                            )
                        }
                    } else {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (hasTrailer) {
                                            Modifier.clickable(onClick = onToggleTrailer)
                                        } else {
                                            Modifier
                                        },
                                    ),
                            contentAlignment = Alignment.Center,
                        ) {
                            OmnidroidPoster(
                                game = game,
                                preferredCoverUrl = preferredCoverUrl,
                                modifier = Modifier.fillMaxSize(),
                                onAspectRatio = onAspectRatio,
                            )
                            if (hasTrailer) {
                                Icon(
                                    imageVector = Icons.Outlined.PlayCircle,
                                    contentDescription = stringResource(R.string.game_trailer),
                                    modifier = Modifier.size(64.dp),
                                    tint = Color.White.copy(alpha = 0.85f),
                                )
                            }
                        }
                    }
                }
            }
            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                IconButton(
                    onClick = { onEditElsewhere?.invoke() ?: run { coverMenuOpen = true } },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.game_context_menu_change_thumbnail),
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(18.dp),
                    )
                }
                // Same cover options as the library game menu's Appearance page.
                DropdownMenu(expanded = coverMenuOpen, onDismissRequest = { coverMenuOpen = false }) {
                    val customCover = game.customCoverPath != null
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (customCover) {
                                        R.string.game_context_menu_change_thumbnail
                                    } else {
                                        R.string.game_context_menu_set_custom_thumbnail
                                    },
                                ),
                            )
                        },
                        onClick = {
                            coverMenuOpen = false
                            onEditCover()
                        },
                    )
                    onSearchCover?.let { search ->
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.game_context_menu_search_cover)) },
                            onClick = {
                                coverMenuOpen = false
                                search()
                            },
                        )
                    }
                    if (customCover) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.game_context_menu_remove_thumbnail)) },
                            onClick = {
                                coverMenuOpen = false
                                onRemoveCover()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OmnidroidPoster(
    game: Game,
    preferredCoverUrl: String?,
    modifier: Modifier,
    onAspectRatio: (Float) -> Unit,
) {
    val context = LocalContext.current
    val fallback = remember(game) { CoverUtils.getFallbackDrawable(game) }
    val fallbackPainter = rememberDrawablePainter(drawable = fallback)
    val request =
        remember(context, game.id, game.coverFrontUrl, game.customCoverPath, preferredCoverUrl) {
            // Show the sharper detail-size cover; the grid cover (usually in memory) stands in while it loads.
            val grid = CoverUtils.coverRequest(context, game, preferredCoverUrl)
            val cover = CoverUtils.coverRequest(context, game, preferredCoverUrl, tier = CoverCacheStore.Tier.DETAIL)
            cover.newBuilder().placeholderMemoryCacheKey(grid.memoryCacheKey).build()
        }
    AsyncImage(
        model = request,
        contentDescription = game.displayName,
        modifier = modifier,
        fallback = fallbackPainter,
        error = fallbackPainter,
        contentScale = ContentScale.Crop,
        onSuccess = { state ->
            val size = state.painter.intrinsicSize
            if (size.width > 0f && size.height > 0f) {
                onAspectRatio(size.width / size.height)
            }
        },
        onError = {
            val size = fallbackPainter.intrinsicSize
            if (size.width > 0f && size.height > 0f) {
                onAspectRatio(size.width / size.height)
            }
        },
    )
}

@Composable
private fun GameTrailerPlayer(
    trailerUrl: String,
    modifier: Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            android.widget.VideoView(context).apply {
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                setVideoURI(Uri.parse(trailerUrl))
                setOnPreparedListener { player ->
                    player.isLooping = true
                    start()
                }
            }
        },
        update = { videoView ->
            val current = videoView.tag as? String
            if (current != trailerUrl) {
                videoView.tag = trailerUrl
                videoView.setVideoURI(Uri.parse(trailerUrl))
                videoView.start()
            }
        },
        onRelease = { videoView ->
            videoView.stopPlayback()
        },
    )
}

private val DetailsActionCornerRadius = 8.dp
private val DetailsActionCorner = RoundedCornerShape(DetailsActionCornerRadius)
private val DetailsTabPadding = 3.dp
private val DetailsActionHeight = 40.dp
private val DetailsActionShadowPadding = 12.dp
private val DetailsActionsMinWidth = DetailsActionHeight * 3 + 20.dp

private enum class GameDetailsTab {
    Info,
    Achievements,
    Addons,
    ChildChds,
}

@Composable
private fun GameDetailsInfo(
    modifier: Modifier,
    game: Game,
    state: GameDetailsViewModel.UiState,
    selectedTab: GameDetailsTab,
    onTabSelected: (GameDetailsTab) -> Unit,
    switchAddons: GameDetailsViewModel.SwitchAddonsState?,
    onAddonToggle: (SwitchContentFile, Boolean) -> Unit,
    threeDsAddons: ThreeDsAddons.State?,
    onThreeDsAddonToggle: (ThreeDsAddons.Addon, Boolean) -> Unit,
    childChds: List<ChildChds.Child>,
    onChildChdToggle: (ChildChds.Child, Boolean) -> Unit,
    onEditName: () -> Unit,
) {
    val context = LocalContext.current
    val hasAddons = switchAddons != null || threeDsAddons != null
    val hasChildChds = childChds.isNotEmpty()
    val tabs =
        remember(hasAddons, hasChildChds) {
            GameDetailsTab.entries.filter {
                when (it) {
                    GameDetailsTab.Addons -> hasAddons
                    GameDetailsTab.ChildChds -> hasChildChds
                    else -> true
                }
            }
        }
    val shownTab = selectedTab.takeIf { it in tabs } ?: GameDetailsTab.Info
    val systemName = remember(game.id) { GameUtils.getGameSubtitle(context, game) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onEditName)
                    .padding(end = 4.dp),
        ) {
            Text(
                text = isolatedText(game.displayName),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Outlined.Edit,
                contentDescription = stringResource(R.string.game_context_menu_change_name),
                tint = chromeMutedContentColor.copy(alpha = 0.75f),
                modifier = Modifier.size(18.dp),
            )
        }
        GameDetailsTabs(tabs = tabs, selectedTab = shownTab, onTabSelected = onTabSelected)
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
        ) {
            if (shownTab == GameDetailsTab.Achievements) {
                GameDetailsAchievementsContent(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    raCache = state.raCache,
                    raDisplay = state.raDisplay,
                )
            } else if (shownTab == GameDetailsTab.Addons && switchAddons != null) {
                GameDetailsAddonsContent(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    state = switchAddons,
                    onToggle = onAddonToggle,
                )
            } else if (shownTab == GameDetailsTab.Addons && threeDsAddons != null) {
                ThreeDsAddonsContent(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    state = threeDsAddons,
                    onToggle = onThreeDsAddonToggle,
                )
            } else if (shownTab == GameDetailsTab.ChildChds) {
                ChildChdsContent(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    children = childChds,
                    onToggle = onChildChdToggle,
                )
            } else {
                GameDetailsInfoContent(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    game = game,
                    state = state,
                    systemName = systemName,
                )
            }
        }
    }
}

private val DETAILS_RA_JSON = Json { ignoreUnknownKeys = true }

@Composable
private fun GameDetailsAchievementsContent(
    modifier: Modifier,
    raCache: RaGameCache?,
    raDisplay: RaUnlockMerge.Display?,
) {
    if (raCache == null) {
        Box(modifier = modifier.padding(16.dp), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.ra_details_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = chromeMutedContentColor,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    val achievementBuckets =
        raDisplay?.buckets ?: remember(raCache.achievementsJson) {
            RaUnlockMerge.decodeAchievements(raCache.achievementsJson)
        }
    val pendingIds = raDisplay?.pendingIds.orEmpty()
    val leaderboardBuckets =
        remember(raCache.leaderboardsJson) {
            runCatching {
                DETAILS_RA_JSON.decodeFromString<List<RaLeaderboardBucket>>(raCache.leaderboardsJson)
            }.getOrDefault(emptyList())
        }
    val achievements = remember(achievementBuckets) { achievementBuckets.flatMap { it.achievements } }
    val leaderboards = remember(leaderboardBuckets) { leaderboardBuckets.flatMap { it.leaderboards } }

    Column(
        modifier = modifier.padding(top = 2.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val statusFlags =
            buildList {
                if (raCache.completedTime > 0L) {
                    add(stringResource(R.string.ra_details_mastered))
                } else if (raCache.beatenTime > 0L) {
                    add(stringResource(R.string.ra_details_beaten))
                }
            }
        RaGameSummaryHeader(
            badgeUrl = raCache.badgeUrl,
            title = raCache.title.ifBlank { "RA #${raCache.raGameId}" },
            scoreSummary =
                stringResource(
                    R.string.ra_details_score_summary,
                    raDisplay?.numUnlocked ?: raCache.numUnlockedAchievements,
                    raCache.numCoreAchievements,
                    raDisplay?.pointsUnlocked ?: raCache.pointsUnlocked,
                    raCache.pointsCore,
                ),
            statusText = statusFlags.takeIf { it.isNotEmpty() }?.joinToString(" • "),
            richPresence = raCache.richPresence,
        )

        Text(
            text = stringResource(R.string.ra_details_offline_cached),
            style = MaterialTheme.typography.labelSmall,
            color = chromeMutedContentColor.copy(alpha = 0.8f),
        )

        achievements.forEach { ach ->
            RaAchievementCard(
                achievement = ach,
                useHardcoreRarity = true,
                pendingSync = ach.id in pendingIds,
            )
        }

        if (leaderboards.isNotEmpty()) {
            Text(
                text = stringResource(R.string.ra_menu_leaderboards_section),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            )
            leaderboards.forEach { lb ->
                RaLeaderboardCard(leaderboard = lb)
            }
        }
    }
}

@Composable
private fun GameDetailsAddonsContent(
    modifier: Modifier,
    state: GameDetailsViewModel.SwitchAddonsState,
    onToggle: (SwitchContentFile, Boolean) -> Unit,
) {
    val message =
        when {
            !state.titleKnown -> R.string.switch_addons_title_unknown
            state.addons.isEmpty() -> R.string.switch_addons_empty
            else -> null
        }
    if (message != null) {
        Box(modifier = modifier.padding(16.dp), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(message),
                style = MaterialTheme.typography.bodyMedium,
                color = chromeMutedContentColor,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    Column(
        modifier = modifier.padding(top = 2.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.switch_addons_hint),
            style = MaterialTheme.typography.labelSmall,
            color = chromeMutedContentColor.copy(alpha = 0.8f),
        )
        state.addons.forEach { addon ->
            SwitchAddonRow(addon = addon, onToggle = { onToggle(addon, it) })
        }
    }
}

internal val ADDON_FILE_TAG = Regex("""\s*[\[(][^\])]*[\])]""")

@Composable
private fun SwitchAddonRow(
    addon: SwitchContentFile,
    onToggle: (Boolean) -> Unit,
) {
    val baseName = addon.fileName.substringBeforeLast('.')
    val name = remember(addon.fileName) { baseName.replace(ADDON_FILE_TAG, "").trim().ifBlank { baseName } }
    val kind =
        stringResource(
            if (addon.kind == SwitchContent.Kind.UPDATE) R.string.switch_addon_update else R.string.switch_addon_dlc,
        )
    val subtitle = listOfNotNull(kind, addon.version?.let { "v$it" }, addon.titleId).joinToString(" · ")
    AddonRow(name = name, subtitle = subtitle, checked = addon.isEnabled, onToggle = onToggle)
}

/** One file of the game that can be turned on or off. */
@Composable
internal fun AddonRow(
    name: String,
    subtitle: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val shape = DetailsActionCorner
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .controllerFocusGlow(shape)
                .clip(shape)
                .background(chromeColors.panel.copy(alpha = 0.16f))
                .border(1.dp, chromeColors.content.copy(alpha = 0.08f), shape)
                .toggleable(value = checked, role = Role.Switch, onValueChange = onToggle)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                color = chromeColors.content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = chromeMutedContentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors =
                SwitchDefaults.colors(
                    checkedTrackColor = libraryAccentColor,
                    checkedThumbColor = onLibraryAccentColor,
                ),
        )
    }
}

@Composable
private fun GameDetailsTabs(
    tabs: List<GameDetailsTab>,
    selectedTab: GameDetailsTab,
    onTabSelected: (GameDetailsTab) -> Unit,
) {
    val shape = DetailsActionCorner
    val tabShape = RoundedCornerShape(DetailsActionCornerRadius - DetailsTabPadding)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(chromeColors.panel.copy(alpha = 0.16f))
                .border(1.dp, chromeColors.content.copy(alpha = 0.08f), shape)
                .horizontalScroll(rememberScrollState())
                .selectableGroup()
                .padding(DetailsTabPadding),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEach { tab ->
            val selected = selectedTab == tab
            val label =
                stringResource(
                    when (tab) {
                        GameDetailsTab.Info -> R.string.game_info
                        GameDetailsTab.Achievements -> R.string.game_achievements
                        GameDetailsTab.Addons -> R.string.game_switch_addons
                        GameDetailsTab.ChildChds -> R.string.game_child_chds
                    },
                )
            Row(
                modifier =
                    Modifier
                        .height(36.dp)
                        .controllerFocusGlow(tabShape)
                        .clip(tabShape)
                        .background(if (selected) chromeColors.panelSelected else Color.Transparent)
                        .border(
                            1.dp,
                            if (selected) chromeColors.content.copy(alpha = 0.12f) else Color.Transparent,
                            tabShape,
                        ).selectable(selected = selected, role = Role.Tab, onClick = { onTabSelected(tab) })
                        .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector =
                        when (tab) {
                            GameDetailsTab.Info -> Icons.Outlined.Info
                            GameDetailsTab.Achievements -> Icons.Outlined.EmojiEvents
                            GameDetailsTab.Addons -> Icons.Outlined.Extension
                            GameDetailsTab.ChildChds -> Icons.Outlined.Album
                        },
                    contentDescription = null,
                    tint = if (selected) libraryAccentColor else chromeMutedContentColor,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) chromeColors.content else chromeMutedContentColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun GameDetailsInfoContent(
    modifier: Modifier,
    game: Game,
    state: GameDetailsViewModel.UiState,
    systemName: String,
) {
    Column(modifier = modifier) {
        Text(
            text = systemName,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            GameStat(
                modifier = Modifier.weight(1f),
                label = stringResource(R.string.game_play_time),
                value = formatPlayTime(state.playTimeMs),
            )
            GameStat(
                modifier = Modifier.weight(1f),
                label = stringResource(R.string.game_last_played),
                value = formatLastPlayed(game.lastPlayedAt),
            )
        }
        GameStat(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp),
            label = stringResource(R.string.game_sessions),
            value = localizedNumber(state.sessionCount),
        )
        listOf(
            R.string.game_metadata_developer to game.developer,
            R.string.game_metadata_publisher to state.metadata.publisher,
            R.string.game_metadata_genre to state.metadata.genre,
            R.string.game_metadata_release_date to state.metadata.releaseDate,
            R.string.game_metadata_rating to state.metadata.rating,
        ).forEach { (label, value) ->
            if (!value.isNullOrBlank()) {
                GameStat(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    label = stringResource(label),
                    value = value,
                )
            }
        }
        state.metadata.description?.takeIf { it.isNotBlank() }?.let { description ->
            Text(
                text = description,
                // Comes from the catalog in English, whatever the app's language.
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
        }
        if (state.metadata != GameRemoteMetadata()) {
            Text(
                text = stringResource(R.string.metadata_attribution),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun GameDetailsActions(
    isFavorite: Boolean,
    onPlay: () -> Unit,
    onFavoriteToggle: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val playButton: @Composable (Modifier) -> Unit = { modifier ->
        Surface(
            onClick = onPlay,
            modifier =
                modifier
                    .height(DetailsActionHeight)
                    .controllerFocusGlow(DetailsActionCorner),
            shape = DetailsActionCorner,
            color = libraryAccentColor,
            shadowElevation = 6.dp,
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val showLabel = maxWidth >= 76.dp
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = if (showLabel) null else stringResource(R.string.game_play),
                        tint = onLibraryAccentColor,
                        modifier = Modifier.size(22.dp),
                    )
                    if (showLabel) {
                        Text(
                            text = stringResource(R.string.game_play),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = onLibraryAccentColor,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
    val secondaryButtons: @Composable () -> Unit = {
        Surface(
            onClick = onFavoriteToggle,
            modifier =
                Modifier
                    .size(DetailsActionHeight)
                    .controllerFocusGlow(DetailsActionCorner),
            shape = DetailsActionCorner,
            color = chromeColors.iconButton,
            border = BorderStroke(1.dp, chromeColors.iconButtonBorder),
            shadowElevation = 6.dp,
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription =
                        stringResource(
                            if (isFavorite) {
                                R.string.game_context_menu_remove_from_favorites
                            } else {
                                R.string.game_context_menu_add_to_favorites
                            },
                        ),
                    tint = if (isFavorite) libraryAccentColor else chromeColors.muted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Surface(
            onClick = onOpenSettings,
            modifier =
                Modifier
                    .size(DetailsActionHeight)
                    .controllerFocusGlow(DetailsActionCorner),
            shape = DetailsActionCorner,
            color = chromeColors.iconButton,
            border = BorderStroke(1.dp, chromeColors.iconButtonBorder),
            shadowElevation = 6.dp,
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.game_settings),
                    tint = chromeColors.muted,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        playButton(Modifier.weight(1f))
        secondaryButtons()
    }
}

@Composable
private fun GameStat(
    modifier: Modifier,
    label: String,
    value: String,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun formatPlayTime(playTimeMs: Long): String {
    if (playTimeMs <= 0L) return stringResource(R.string.game_never_played)
    val hours = TimeUnit.MILLISECONDS.toHours(playTimeMs)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(playTimeMs) % 60
    return when {
        hours > 0 -> stringResource(R.string.game_play_time_hours, hours, minutes)
        minutes > 0 -> stringResource(R.string.game_play_time_minutes, minutes)
        else -> stringResource(R.string.game_play_time_minutes, 1)
    }
}

@Composable
private fun formatLastPlayed(lastPlayedAt: Long?): String {
    if (lastPlayedAt == null) return stringResource(R.string.game_never_played)
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastPlayedAt))
}
