package com.omnidroid.app.mobile.shared.compose.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.controller.reportControllerGame
import com.omnidroid.app.utils.games.GameUtils
import com.omnidroid.lib.library.db.entity.Game

const val LibraryGameCardAspectRatio = 2f / 3f

enum class GameCardInfoStyle {
    BELOW,
    OVERLAY,
    MINIMAL,
}

internal val LibraryCardCaptionHeight = 52.dp

/** False inside a single console's library, where every card would repeat the same console name. */
val LocalShowConsoleName = staticCompositionLocalOf { true }

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun OmnidroidGameCard(
    modifier: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
    game: Game,
    badge: String? = null,
    continueAction: Boolean = false,
    showTitles: Boolean = true,
    infoStyle: GameCardInfoStyle = GameCardInfoStyle.OVERLAY,
    fillCard: Boolean = false,
    cornerRadius: androidx.compose.ui.unit.Dp = 4.dp,
    decodeWidth: androidx.compose.ui.unit.Dp = 160.dp,
    onClick: () -> Unit = { },
    onLongClick: () -> Unit = { },
) {
    val cardShape = RoundedCornerShape(cornerRadius)
    if (fillCard && infoStyle == GameCardInfoStyle.BELOW) {
        CaptionBelowGameCard(
            modifier = modifier,
            coverModifier = coverModifier,
            game = game,
            continueAction = continueAction,
            cornerRadius = cornerRadius,
            decodeWidth = decodeWidth,
            onClick = onClick,
            onLongClick = onLongClick,
        )
        return
    }

    val availabilityAlpha = if (game.isAvailable) 1f else 0.45f
    Surface(
        modifier =
            modifier
                .alpha(availabilityAlpha)
                .gameFocusGlow(cornerRadius)
                .reportControllerGame(game)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = stringResource(R.string.game_card_options_label),
                ),
        shape = cardShape,
        // Was hardcoded #161616 (black boxes in light mode); listRow is that color in dark mode.
        color = chromeColors.listRow,
        shadowElevation = 4.dp,
        tonalElevation = 0.dp,
    ) {
        Box(modifier = if (fillCard) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
            OmnidroidGameImage(
                modifier =
                    (if (fillCard) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                        .then(coverModifier),
                game = game,
                aspectRatio = if (fillCard) null else LibraryGameCardAspectRatio,
                decodeWidth = decodeWidth,
                contentDescription =
                    if (infoStyle == GameCardInfoStyle.OVERLAY && showTitles && !continueAction) null else game.displayName,
            )
            CoverForeground(
                game = game,
                badge = if (!game.isAvailable) stringResource(R.string.game_unavailable_badge) else badge,
                continueAction = continueAction,
                infoStyle = infoStyle,
                showTitles = showTitles,
            )
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun CaptionBelowGameCard(
    modifier: Modifier,
    coverModifier: Modifier = Modifier,
    game: Game,
    continueAction: Boolean,
    cornerRadius: androidx.compose.ui.unit.Dp = 4.dp,
    decodeWidth: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(cornerRadius)
    val availabilityAlpha = if (game.isAvailable) 1f else 0.45f
    BoxWithConstraints(modifier = modifier) {
        val coverHeight = (maxHeight - LibraryCardCaptionHeight).coerceAtLeast(48.dp)
        val coverWidth = coverHeight * LibraryGameCardAspectRatio
        Surface(
            modifier =
                Modifier
                    .width(coverWidth)
                    .fillMaxHeight()
                    .alpha(availabilityAlpha)
                    .gameFocusGlow(cornerRadius)
                    .reportControllerGame(game)
                    .combinedClickable(
                        onClick = onClick,
                        onLongClick = onLongClick,
                        onLongClickLabel = stringResource(R.string.game_card_options_label),
                    ),
            shape = cardShape,
            color = chromeColors.panel,
            shadowElevation = 4.dp,
            tonalElevation = 0.dp,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                ) {
                    OmnidroidGameImage(
                        modifier = Modifier.fillMaxSize().then(coverModifier),
                        game = game,
                        aspectRatio = null,
                        decodeWidth = decodeWidth,
                        contentDescription = if (continueAction) game.displayName else null,
                    )
                    if (game.isFavorite) {
                        FavoriteChip(modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                    }
                }
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    // The hidden caption keeps this card's cover the same height as its neighbours'.
                    GameCardInfo(
                        game = game,
                        overlay = false,
                        modifier = if (continueAction) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier,
                    )
                    if (continueAction) {
                        ContinueChip(
                            modifier = Modifier.fillMaxWidth().align(Alignment.Center),
                            height = 34.dp,
                            fillWidth = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.CoverForeground(
    game: Game,
    badge: String?,
    continueAction: Boolean,
    infoStyle: GameCardInfoStyle,
    showTitles: Boolean,
) {
    val showOverlayInfo = infoStyle == GameCardInfoStyle.OVERLAY && showTitles && !continueAction
    val showContinue =
        continueAction &&
            ((infoStyle == GameCardInfoStyle.OVERLAY && showTitles) || infoStyle == GameCardInfoStyle.MINIMAL)
    if (showOverlayInfo) {
        val scrim = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.88f))
        Box(
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(scrim)
                    .padding(horizontal = 10.dp, vertical = 10.dp),
        ) {
            GameCardInfo(game = game, overlay = true)
        }
    }
    if (showContinue) {
        // Spans the cover's foot so the word fits whenever there is room; small covers show the icon.
        val large = infoStyle == GameCardInfoStyle.OVERLAY
        ContinueChip(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(if (large) 8.dp else 6.dp),
            height = if (large) 32.dp else 26.dp,
            fillWidth = true,
        )
    }
    if (game.isFavorite) {
        FavoriteChip(
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
        )
    }
    if (badge != null && !continueAction) {
        Surface(
            modifier =
                Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primary,
        ) {
            Text(
                text = badge,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

@Composable
private fun GameCardInfo(
    game: Game,
    overlay: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val showConsoleName = LocalShowConsoleName.current
    val consoleName =
        remember(game.systemId) {
            GameUtils.getSystemShortName(context, game)
        }
    val textShadow =
        if (overlay) {
            Shadow(
                color = Color.Black.copy(alpha = 0.85f),
                blurRadius = 8f,
            )
        } else {
            Shadow(color = Color.Transparent)
        }
    val titleColor = if (overlay) Color.White else chromeContentColor
    val subtitleColor = if (overlay) Color(0xFFBDBDBD) else chromeMutedContentColor
    Column(modifier = modifier.fillMaxWidth()) {
        if (showConsoleName) {
            Text(
                text = consoleName,
                style =
                    MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium,
                        shadow = textShadow,
                    ),
                color = subtitleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = isolatedText(game.displayName),
            style =
                MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    shadow = textShadow,
                ),
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
