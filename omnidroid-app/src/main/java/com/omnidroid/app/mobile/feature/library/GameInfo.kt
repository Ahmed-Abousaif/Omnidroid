package com.omnidroid.app.mobile.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.gamedetails.PlayTimeStore
import com.omnidroid.app.mobile.shared.compose.ui.chromeColors
import com.omnidroid.app.mobile.shared.compose.ui.localizedNumber
import com.omnidroid.app.shared.library.GameStatsCache
import com.omnidroid.app.utils.games.GameUtils
import com.omnidroid.lib.library.db.dao.GamePlayStats
import com.omnidroid.lib.library.db.entity.Game
import java.util.concurrent.TimeUnit

@Composable
internal fun LibraryGameSubtext(
    game: Game,
    modifier: Modifier = Modifier,
    tint: Color = chromeColors.muted,
    hasShadow: Boolean = false,
    showConsoleName: Boolean = true,
) {
    val context = LocalContext.current
    val subtitle =
        remember(game.id, game.systemId, game.developer, showConsoleName) {
            if (showConsoleName) {
                GameUtils.getGameSubtitle(context, game).trim()
            } else {
                game.developer?.trim().orEmpty()
            }
        }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                text = "-",
                style = MaterialTheme.typography.labelMedium,
                color = tint,
            )
        }
        ConsoleGameStats(
            game = game,
            tint = tint,
            hasShadow = hasShadow,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        )
    }
}

@Composable
internal fun ConsoleGameStats(
    game: Game,
    tint: Color,
    modifier: Modifier = Modifier,
    hasShadow: Boolean = false,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(10.dp),
) {
    val context = LocalContext.current
    val playTimeStore = remember(context) { PlayTimeStore(context) }
    val initialPlayTime = remember(game.id) { playTimeStore.get(game.id) }
    // One shared query for all rows instead of a Room observer per visible row.
    val allStats by remember(context) { GameStatsCache.observe(context) }.collectAsState()
    val stats = allStats[game.id] ?: GamePlayStats(totalDurationMs = initialPlayTime)

    val totalPlayTimeMs = maxOf(stats.totalDurationMs, initialPlayTime)
    val sessionCount = maxOf(stats.sessionCount, if (totalPlayTimeMs > 0L) 1 else 0)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = horizontalArrangement,
    ) {
        ConsoleStatItem(
            icon = Icons.Outlined.SportsEsports,
            text = localizedNumber(sessionCount),
            tint = tint,
            hasShadow = hasShadow,
        )
        ConsoleStatItem(
            icon = Icons.Outlined.Timer,
            text = formatPlayTime(totalPlayTimeMs),
            tint = tint,
            hasShadow = hasShadow,
        )
        ConsoleStatItem(
            icon = Icons.Outlined.EmojiEvents,
            text = "${localizedNumber(0)}/${localizedNumber(0)}",
            tint = tint,
            hasShadow = hasShadow,
        )
    }
}

@Composable
internal fun ConsoleStatItem(
    icon: ImageVector,
    text: String,
    tint: Color,
    modifier: Modifier = Modifier,
    hasShadow: Boolean = false,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = text,
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Medium,
                    shadow =
                        if (hasShadow) {
                            Shadow(
                                color = Color.Black,
                                offset = Offset(0f, 1f),
                                blurRadius = 4f,
                            )
                        } else {
                            null
                        },
                ),
            color = tint,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
internal fun formatPlayTime(playTimeMs: Long): String {
    if (playTimeMs <= 0L) return stringResource(R.string.play_time_short_minutes, 0)
    val hours = TimeUnit.MILLISECONDS.toHours(playTimeMs)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(playTimeMs) % 60
    return when {
        hours > 0 && minutes > 0 -> stringResource(R.string.play_time_short, hours, minutes)
        hours > 0 -> stringResource(R.string.play_time_short_hours, hours)
        minutes > 0 -> stringResource(R.string.play_time_short_minutes, minutes)
        else -> stringResource(R.string.play_time_short_under_minute)
    }
}
