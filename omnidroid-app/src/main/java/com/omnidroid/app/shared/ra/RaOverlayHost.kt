package com.omnidroid.app.shared.ra

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.ui.CutoutClearance
import com.omnidroid.app.mobile.shared.compose.ui.LanguageDirection
import com.omnidroid.app.mobile.shared.compose.ui.rememberHuggingCutoutInsets
import com.omnidroid.app.shared.game.BaseGameScreenViewModel
import com.omnidroid.app.utils.android.settings.booleanPreferenceState
import com.omnidroid.app.utils.android.settings.stringPreferenceState
import com.omnidroid.lib.ra.RaAchievement
import com.omnidroid.lib.ra.RaLeaderboardTracker
import com.omnidroid.lib.ra.RaNotificationPosition
import com.omnidroid.lib.ra.RetroAchievementsEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

private data class RaBannerNotification(
    val title: String,
    val subtitle: String,
    val badgeUrl: String = "",
    val isMastery: Boolean = false,
    val isError: Boolean = false,
    val isLeaderboard: Boolean = false,
)

/**
 * Non-intercepting in-game RetroAchievements HUD displaying a FIFO toast queue, active
 * challenge badges, measured progress pills, leaderboard trackers, and offline warning state.
 */
@Composable
fun RaOverlayHost(
    viewModel: BaseGameScreenViewModel,
    topControlsHeight: Dp = 0.dp,
) {
    val context = LocalContext.current
    val raEnabled = booleanPreferenceState(R.string.pref_key_ra_enabled, false).value
    val notificationsEnabled by rememberUpdatedState(
        booleanPreferenceState(R.string.pref_key_ra_notifications, true).value,
    )
    val positionKey = stringPreferenceState(R.string.pref_key_ra_notification_position, "top_left").value
    val soundsEnabled by rememberUpdatedState(booleanPreferenceState(R.string.pref_key_ra_sounds, true).value)

    val engine = viewModel.raEngine
    val sessionState by viewModel.hardcorePolicy.sessionState.collectAsState()
    val isDisconnected by engine.isDisconnected.collectAsState()

    if (!raEnabled && !sessionState.moduleLoaded) return

    val bannerQueue = remember(engine) { Channel<RaBannerNotification>(Channel.UNLIMITED) }
    var currentBanner by remember { mutableStateOf<RaBannerNotification?>(null) }
    val activeChallenges = remember { mutableStateMapOf<Int, RaAchievement>() }
    val activeProgress = remember { mutableStateMapOf<Int, RaAchievement>() }
    val activeTrackers = remember { mutableStateMapOf<Int, RaLeaderboardTracker>() }

    LaunchedEffect(engine) {
        engine.events.collect { event ->
            when (event) {
                is RetroAchievementsEvent.AchievementTriggered -> {
                    activeChallenges.remove(event.achievement.id)
                    activeProgress.remove(event.achievement.id)
                    if (notificationsEnabled) {
                        bannerQueue.trySend(
                            RaBannerNotification(
                                title =
                                    context.getString(
                                        R.string.ra_banner_unlocked,
                                        event.achievement.points,
                                    ),
                                subtitle = event.achievement.title,
                                badgeUrl = event.achievement.badgeUrl,
                            ),
                        )
                    }
                    if (soundsEnabled && notificationsEnabled) {
                        launch { RaSoundPlayer.playUnlockChime() }
                    }
                }

                is RetroAchievementsEvent.GameCompleted -> {
                    val isHardcore = viewModel.hardcorePolicy.isHardcoreActive
                    if (notificationsEnabled) {
                        val activeTitle =
                            engine.activeGame
                                .value
                                ?.title
                                .orEmpty()
                        val activeBadge =
                            engine.activeGame
                                .value
                                ?.badgeUrl
                                .orEmpty()
                        bannerQueue.trySend(
                            RaBannerNotification(
                                title =
                                    context.getString(
                                        if (isHardcore) R.string.ra_banner_mastered else R.string.ra_banner_completed,
                                    ),
                                subtitle = activeTitle,
                                badgeUrl = activeBadge,
                                isMastery = true,
                            ),
                        )
                    }
                    if (soundsEnabled && notificationsEnabled) {
                        launch { RaSoundPlayer.playMasteryChime() }
                    }
                }

                is RetroAchievementsEvent.SubsetCompleted -> {
                    if (notificationsEnabled) {
                        val activeTitle =
                            engine.activeGame
                                .value
                                ?.title
                                .orEmpty()
                        bannerQueue.trySend(
                            RaBannerNotification(
                                title = context.getString(R.string.ra_banner_subset_completed, event.subset.title),
                                subtitle = activeTitle,
                                badgeUrl = event.subset.badgeUrl,
                                isMastery = true,
                            ),
                        )
                    }
                }

                is RetroAchievementsEvent.LeaderboardSubmitted -> {
                    if (notificationsEnabled) {
                        bannerQueue.trySend(
                            RaBannerNotification(
                                title = event.leaderboard.title,
                                subtitle = event.leaderboard.description,
                                isLeaderboard = true,
                            ),
                        )
                    }
                }

                is RetroAchievementsEvent.LeaderboardScoreboard -> {
                    if (notificationsEnabled) {
                        val activeTitle =
                            engine.activeGame
                                .value
                                ?.title
                                .orEmpty()
                        bannerQueue.trySend(
                            RaBannerNotification(
                                title =
                                    context.getString(
                                        R.string.ra_banner_leaderboard_submitted,
                                        event.scoreboard.newRank,
                                        event.scoreboard.submittedScore,
                                    ),
                                subtitle = activeTitle,
                                isLeaderboard = true,
                            ),
                        )
                    }
                }

                is RetroAchievementsEvent.ServerWarning -> {
                    if (notificationsEnabled) {
                        bannerQueue.trySend(
                            RaBannerNotification(
                                title = event.title,
                                subtitle = event.description,
                                badgeUrl = event.badgeUrl,
                                isError = true,
                            ),
                        )
                    }
                }

                is RetroAchievementsEvent.ServerError -> {
                    if (notificationsEnabled) {
                        bannerQueue.trySend(
                            RaBannerNotification(
                                title = "RetroAchievements (${event.error.api})",
                                subtitle = event.error.errorMessage,
                                isError = true,
                            ),
                        )
                    }
                }

                is RetroAchievementsEvent.ChallengeIndicatorShow -> {
                    activeChallenges[event.achievement.id] = event.achievement
                }

                is RetroAchievementsEvent.ChallengeIndicatorHide -> {
                    activeChallenges.remove(event.achievement.id)
                }

                is RetroAchievementsEvent.ProgressIndicatorShow,
                is RetroAchievementsEvent.ProgressIndicatorUpdate,
                -> {
                    val ach =
                        when (event) {
                            is RetroAchievementsEvent.ProgressIndicatorShow -> event.achievement
                            is RetroAchievementsEvent.ProgressIndicatorUpdate -> event.achievement
                            else -> null
                        }
                    if (ach != null) {
                        activeProgress[ach.id] = ach
                    }
                }

                is RetroAchievementsEvent.ProgressIndicatorHide -> {
                    activeProgress.remove(event.achievement.id)
                }

                is RetroAchievementsEvent.LeaderboardTrackerShow -> {
                    activeTrackers[event.tracker.id] = event.tracker
                }

                is RetroAchievementsEvent.LeaderboardTrackerUpdate -> {
                    activeTrackers[event.tracker.id] = event.tracker
                }

                is RetroAchievementsEvent.LeaderboardTrackerHide -> {
                    activeTrackers.remove(event.tracker.id)
                }

                else -> Unit
            }
        }
    }

    LaunchedEffect(bannerQueue) {
        for (banner in bannerQueue) {
            if (!notificationsEnabled) continue
            currentBanner = banner
            delay(3600L)
            currentBanner = null
            delay(180L)
        }
    }

    val cutoutInsets =
        rememberHuggingCutoutInsets(
            WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical,
            CutoutClearance.InGame,
        )
    val bannerPos = RaNotificationPosition.fromKey(positionKey)
    val bannerAlignment =
        when (bannerPos) {
            RaNotificationPosition.TOP_LEFT -> Alignment.TopStart
            RaNotificationPosition.TOP_CENTER -> Alignment.TopCenter
            RaNotificationPosition.TOP_RIGHT -> Alignment.TopEnd
            RaNotificationPosition.BOTTOM_LEFT -> Alignment.BottomStart
            RaNotificationPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
        }
    val isTopBanner =
        bannerPos == RaNotificationPosition.TOP_LEFT ||
            bannerPos == RaNotificationPosition.TOP_CENTER ||
            bannerPos == RaNotificationPosition.TOP_RIGHT

    val secondaryCorner =
        if (bannerPos == RaNotificationPosition.BOTTOM_RIGHT) {
            Alignment.BottomStart
        } else {
            Alignment.BottomEnd
        }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(cutoutInsets)
                .padding(12.dp),
    ) {
        AnimatedVisibility(
            visible = currentBanner != null && notificationsEnabled,
            enter = fadeIn() + slideInVertically { if (isTopBanner) -it / 2 else it / 2 },
            exit = fadeOut() + slideOutVertically { if (isTopBanner) -it / 2 else it / 2 },
            modifier = Modifier.align(bannerAlignment).padding(top = if (isTopBanner) topControlsHeight else 0.dp),
        ) {
            currentBanner?.let { banner ->
                LanguageDirection { RaBannerCard(banner) }
            }
        }

        Column(
            modifier = Modifier.align(secondaryCorner),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment =
                if (secondaryCorner == Alignment.BottomEnd) Alignment.End else Alignment.Start,
        ) {
            if (isDisconnected) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xCC5C1B1B),
                    border = BorderStroke(1.dp, Color(0xFFE57373)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudOff,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = stringResource(R.string.ra_disconnected_warning),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                    }
                }
            }

            if (notificationsEnabled && activeProgress.isNotEmpty()) {
                activeProgress.values.take(2).forEach { ach ->
                    RaProgressPill(ach)
                }
            }

            if (notificationsEnabled && activeTrackers.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    activeTrackers.values.take(3).forEach { tracker ->
                        RaTrackerPill(tracker)
                    }
                }
            }

            if (notificationsEnabled && activeChallenges.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    activeChallenges.values.take(4).forEach { ach ->
                        RaChallengeBadge(ach)
                    }
                }
            }
        }
    }
}

@Composable
private fun RaBannerCard(banner: RaBannerNotification) {
    val accent =
        when {
            banner.isError -> Color(0xFFE57373)
            banner.isMastery -> Color(0xFFFFD54F)
            else -> Color(0xFF81C784)
        }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xDD14171D),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.7f)),
        shadowElevation = 6.dp,
        modifier = Modifier.widthIn(min = 200.dp, max = 330.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val fallbackIcon =
                when {
                    banner.isLeaderboard -> Icons.Outlined.Leaderboard
                    banner.isMastery -> Icons.Outlined.MilitaryTech
                    else -> Icons.Outlined.EmojiEvents
                }
            RaBadgeImage(
                badgeUrl = banner.badgeUrl,
                contentDescription = banner.subtitle.ifBlank { banner.title },
                size = 40.dp,
                cornerRadius = 8.dp,
                fallbackIcon = fallbackIcon,
                fallbackTint = accent,
                fallbackSize = 28.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = banner.title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (banner.subtitle.isNotBlank()) {
                    Text(
                        text = banner.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun RaChallengeBadge(ach: RaAchievement) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xCC14171D),
        border = BorderStroke(1.dp, Color(0xFFFFD54F)),
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            RaBadgeImage(
                badgeUrl = ach.badgeUrl,
                contentDescription = ach.title,
                size = 26.dp,
                cornerRadius = 6.dp,
                fallbackIcon = Icons.Outlined.Verified,
                fallbackTint = Color(0xFFFFD54F),
                fallbackSize = 20.dp,
            )
        }
    }
}

@Composable
private fun RaProgressPill(ach: RaAchievement) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xCC14171D),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (ach.badgeUrl.isNotBlank()) {
                RaBadgeImage(
                    badgeUrl = ach.badgeUrl,
                    contentDescription = ach.title,
                    size = 22.dp,
                    cornerRadius = 4.dp,
                )
            }
            Text(
                text =
                    ach.measuredProgress.ifBlank {
                        stringResource(R.string.displays_metrics_percent, ach.measuredPercent.toInt())
                    },
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
            )
        }
    }
}

@Composable
private fun RaTrackerPill(tracker: RaLeaderboardTracker) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xCC14171D),
        border = BorderStroke(1.dp, Color(0xFF64B5F6).copy(alpha = 0.7f)),
    ) {
        Text(
            text = tracker.display,
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

private object RaSoundPlayer {
    private const val SAMPLE_RATE = 22050

    private val unlockChime by lazy { renderNotes(floatArrayOf(587.33f, 880.00f), 110) }
    private val masteryChime by lazy { renderNotes(floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f), 105) }
    private val audioAttributes =
        AudioAttributes
            .Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    private val audioFormat =
        AudioFormat
            .Builder()
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()

    suspend fun playUnlockChime() = withContext(Dispatchers.Default) { play(unlockChime) }

    suspend fun playMasteryChime() = withContext(Dispatchers.Default) { play(masteryChime) }

    private fun renderNotes(
        freqs: FloatArray,
        durationMsPerNote: Int,
    ): ShortArray {
        val samplesPerNote = SAMPLE_RATE * durationMsPerNote / 1000
        val decay = exp(-4.5 / samplesPerNote)
        val pcm = ShortArray(samplesPerNote * freqs.size)
        for (n in freqs.indices) {
            val phaseStep = 2.0 * PI * freqs[n] / SAMPLE_RATE
            val base = n * samplesPerNote
            var amplitude = 9000.0
            for (i in 0 until samplesPerNote) {
                pcm[base + i] = (sin(phaseStep * i) * amplitude).toInt().toShort()
                amplitude *= decay
            }
        }
        return pcm
    }

    private suspend fun play(pcm: ShortArray) {
        try {
            val track =
                AudioTrack
                    .Builder()
                    .setAudioAttributes(audioAttributes)
                    .setAudioFormat(audioFormat)
                    .setBufferSizeInBytes(pcm.size * Short.SIZE_BYTES)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
            try {
                if (track.write(pcm, 0, pcm.size) == pcm.size) {
                    track.play()
                    delay(pcm.size * 1000L / SAMPLE_RATE + 80)
                }
            } finally {
                track.release()
            }
        } catch (_: IllegalArgumentException) {
            // Audio configuration can be rejected by the device.
        } catch (_: IllegalStateException) {
            // The output route can disappear while a chime is playing.
        }
    }
}
