package com.omnidroid.app.shared.displays

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.FastRewind
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.ui.AccentPreset
import com.omnidroid.app.mobile.shared.compose.ui.BatteryLevelIcon
import com.omnidroid.app.mobile.shared.compose.ui.BatteryLowRed
import com.omnidroid.app.mobile.shared.compose.ui.ConnectionStatusIcon
import com.omnidroid.app.mobile.shared.compose.ui.chromeColors
import com.omnidroid.app.mobile.shared.compose.ui.homeChromeBackground
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor
import com.omnidroid.app.mobile.shared.compose.ui.onLibraryAccentColor
import com.omnidroid.app.mobile.shared.compose.ui.rememberBatteryStatus
import com.omnidroid.app.mobile.shared.compose.ui.rememberConnectionStatus
import com.omnidroid.app.mobile.shared.compose.ui.rememberCurrentTime
import com.omnidroid.app.shared.performance.DeviceMetrics
import com.omnidroid.app.shared.performance.DeviceMetricsReader
import com.omnidroid.app.shared.performance.Reading
import com.omnidroid.app.shared.performance.TemperatureReading
import com.omnidroid.app.shared.performance.TemperatureSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import kotlin.math.roundToInt

/** The layout is drawn at this size and scaled to the display, so it fits small and large screens alike. */
private const val DESIGN_WIDTH = 560f
private const val DESIGN_HEIGHT = 520f

private const val HOT_CPU_CELSIUS = 80f
private const val HOT_BATTERY_CELSIUS = 45f

/** Where the temperature dials end. */
private const val MAX_CPU_CELSIUS = 100f
private const val MAX_BATTERY_CELSIUS = 60f
private const val LOAD_CONFIRM_MS = 3000L

private val CardShape = RoundedCornerShape(12.dp)
private val TileShape = RoundedCornerShape(14.dp)

/** One colour per dial, from the app's own accent palette. */
private object DialColors {
    val temperature = AccentPreset.ORANGE.dark
    val clock = AccentPreset.BLUE.dark
    val power = AccentPreset.YELLOW.dark
    val ram = AccentPreset.TEAL.dark
}

/** A running game's metrics and quick settings. */
@Composable
internal fun SecondaryDashboard(
    state: SecondaryDisplayState,
    onCommand: (GameCommand) -> Unit,
    onShowTouchScreen: (() -> Unit)?,
    device: DeviceMetrics = rememberDeviceMetrics().value,
) {
    val game = state.game ?: GameDashboardState()
    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxSize()
                .homeChromeBackground()
                // This window never has focus, so it can't hide the display's own bars.
                .windowInsetsPadding(WindowInsets.systemBars),
    ) {
        val scale = minOf(maxWidth.value / DESIGN_WIDTH, maxHeight.value / DESIGN_HEIGHT).coerceIn(0.4f, 3f)
        CompositionLocalProvider(
            // The scale already fits the text to the screen; a larger system font would cut it off.
            LocalDensity provides Density(LocalDensity.current.density * scale, fontScale = 1f),
            LocalContentColor provides chromeColors.content,
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusRow(state.gameTitle, device.batteryMinutesLeft)
                Row(Modifier.weight(3.4f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FrameRateCard(game, Modifier.weight(1f))
                    QuickSettingsCard(game, onCommand, Modifier.weight(2.2f))
                }
                DialsCard(device, Modifier.weight(2f))
                BottomBar(onCommand, onShowTouchScreen)
            }
        }
    }
}

@Composable
private fun rememberDeviceMetrics(): State<DeviceMetrics> {
    val context = LocalContext.current
    val reader = remember(context) { DeviceMetricsReader(context) }
    return produceState(DeviceMetrics(), reader) {
        while (true) {
            value = withContext(Dispatchers.IO) { reader.read() }
            delay(DeviceMetricsReader.POLL_INTERVAL_MS)
        }
    }
}

@Composable
private fun StatusRow(
    title: String?,
    minutesLeft: Int?,
) {
    val battery = rememberBatteryStatus()
    val connection = rememberConnectionStatus()
    val batteryColor =
        when {
            battery.charging -> libraryAccentColor
            battery.percent <= 15 -> BatteryLowRed
            else -> chromeColors.content
        }
    Row(
        modifier = Modifier.fillMaxWidth().height(24.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Label(rememberCurrentTime(), 15.sp, weight = FontWeight.Medium)
        Label(
            text = title.orEmpty(),
            size = 13.sp,
            color = chromeColors.muted,
            align = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        ConnectionStatusIcon(connection)
        BatteryLevelIcon(
            percent = battery.percent,
            charging = battery.charging,
            color = batteryColor,
            contentDescription = stringResource(R.string.displays_metrics_battery),
            modifier = Modifier.size(24.dp, 13.dp),
        )
        val percent = stringResource(R.string.displays_metrics_percent, battery.percent)
        val left = minutesLeft?.takeIf { !battery.charging }?.let { formatMinutes(it) }
        Label(
            text = listOfNotNull(percent, left).joinToString(" · "),
            size = 15.sp,
            color = batteryColor,
            weight = FontWeight.Medium,
        )
    }
}

@Composable
private fun formatMinutes(minutes: Int): String =
    if (minutes >= 60) {
        stringResource(R.string.play_time_short, minutes / 60, minutes % 60)
    } else {
        stringResource(R.string.play_time_short_minutes, minutes)
    }

@Composable
private fun FrameRateCard(
    game: GameDashboardState,
    modifier: Modifier,
) {
    Card(modifier) {
        Box(Modifier.fillMaxSize().padding(12.dp)) {
            if (game.refreshRate > 0f) {
                Label(
                    text = stringResource(R.string.displays_refresh_rate, game.refreshRate.roundToInt()),
                    size = 13.sp,
                    color = libraryAccentColor,
                    weight = FontWeight.Medium,
                    modifier =
                        Modifier
                            .align(Alignment.TopCenter)
                            .background(chromeColors.iconButton, CircleShape)
                            .border(1.dp, chromeColors.iconButtonBorder, CircleShape)
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                )
            }
            Row(Modifier.align(Alignment.Center)) {
                Label(
                    text = game.fps?.let { number(it, 0) } ?: stringResource(R.string.displays_metrics_unavailable),
                    size = 56.sp,
                    weight = FontWeight.SemiBold,
                    modifier = Modifier.alignByBaseline(),
                )
                Label(
                    text = stringResource(R.string.displays_fps),
                    size = 16.sp,
                    modifier = Modifier.alignByBaseline().padding(start = 6.dp),
                )
            }
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                Label(
                    text =
                        game.frameTimeMs?.let { stringResource(R.string.displays_metrics_frame_time_value, it) }
                            ?: stringResource(R.string.displays_metrics_unavailable),
                    size = 18.sp,
                    weight = FontWeight.Medium,
                )
                Label(stringResource(R.string.displays_metrics_frame_time), 12.sp, color = chromeColors.muted)
            }
        }
    }
}

@Composable
private fun QuickSettingsCard(
    game: GameDashboardState,
    onCommand: (GameCommand) -> Unit,
    modifier: Modifier,
) {
    // Loading throws away play since the last save, so a stray tap must not be enough.
    var confirmLoad by remember { mutableStateOf(false) }
    LaunchedEffect(confirmLoad) {
        if (confirmLoad) {
            delay(LOAD_CONFIRM_MS)
            confirmLoad = false
        }
    }
    val speed = stringResource(R.string.game_playback_speed, number(game.speed.toDouble(), 2))
    Card(modifier) {
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.SpaceEvenly) {
            Row(Modifier.fillMaxWidth()) {
                Tile(
                    icon = Icons.Outlined.Save,
                    label = stringResource(R.string.game_menu_save),
                    enabled = game.accepts(GameCommand.QUICK_SAVE),
                ) { onCommand(GameCommand.QUICK_SAVE) }
                Tile(
                    icon = Icons.Outlined.Download,
                    label =
                        stringResource(if (confirmLoad) R.string.displays_tap_again else R.string.game_menu_load),
                    active = confirmLoad,
                    enabled = game.accepts(GameCommand.QUICK_LOAD),
                ) {
                    if (confirmLoad) onCommand(GameCommand.QUICK_LOAD)
                    confirmLoad = !confirmLoad
                }
                Tile(
                    icon = Icons.Outlined.FastForward,
                    label = stringResource(R.string.game_speed) + " " + speed,
                    active = game.speed != 1f,
                    enabled = game.accepts(GameCommand.SPEED),
                ) { onCommand(GameCommand.SPEED) }
            }
            Row(Modifier.fillMaxWidth()) {
                Tile(
                    icon =
                        if (game.soundOn) {
                            Icons.AutoMirrored.Outlined.VolumeUp
                        } else {
                            Icons.AutoMirrored.Outlined.VolumeOff
                        },
                    label = stringResource(if (game.soundOn) R.string.displays_sound else R.string.displays_muted),
                    active = game.soundOn,
                    enabled = game.accepts(GameCommand.SOUND),
                ) { onCommand(GameCommand.SOUND) }
                Tile(
                    icon = Icons.Outlined.FastRewind,
                    label = stringResource(R.string.game_shortcut_rewind),
                    active = game.rewindOn && game.rewindSupported,
                    enabled = game.accepts(GameCommand.REWIND),
                ) { onCommand(GameCommand.REWIND) }
                Tile(
                    icon = Icons.Outlined.PhotoCamera,
                    label = stringResource(R.string.displays_screenshot),
                    enabled = game.accepts(GameCommand.SCREENSHOT),
                ) { onCommand(GameCommand.SCREENSHOT) }
            }
        }
    }
}

@Composable
private fun RowScope.Tile(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val accent = libraryAccentColor
    Column(
        modifier =
            Modifier
                .weight(1f)
                .clip(TileShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .alpha(if (enabled) 1f else 0.4f)
                .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(54.dp)
                    .background(if (active) lerp(chromeColors.panel, accent, 0.2f) else chromeColors.panel, TileShape)
                    .border(1.dp, if (active) accent.copy(alpha = 0.7f) else chromeColors.panelBorder, TileShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) accent else chromeColors.content,
                modifier = Modifier.size(25.dp),
            )
        }
        Label(label, 13.sp, color = if (active) chromeColors.content else chromeColors.muted)
    }
}

@Composable
private fun DialsCard(
    device: DeviceMetrics,
    modifier: Modifier,
) {
    // Some devices block the CPU's clock but not the GPU's. Any other blocked sensor leaves out its dial.
    val dials =
        listOfNotNull(
            device.temperature?.let { temperatureDial(it) },
            device.cpuGhz?.let {
                Dial(R.string.displays_gauge_cpu, R.string.displays_unit_ghz, it, 2, DialColors.clock)
            } ?: device.gpuMhz?.let {
                Dial(R.string.displays_gauge_gpu, R.string.displays_unit_mhz, it, 0, DialColors.clock)
            },
            device.batteryWatts?.let {
                Dial(R.string.displays_gauge_power, R.string.displays_unit_watts, it, 1, DialColors.power)
            },
            device.ramGb?.let {
                Dial(R.string.displays_gauge_ram, R.string.displays_unit_gb, it, 1, DialColors.ram)
            },
        )
    Card(modifier) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            dials.forEach { dial ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { DialGauge(dial) }
            }
        }
    }
}

private fun temperatureDial(reading: TemperatureReading): Dial {
    val battery = reading.source == TemperatureSource.BATTERY
    val hot = if (battery) HOT_BATTERY_CELSIUS else HOT_CPU_CELSIUS
    return Dial(
        label = if (battery) R.string.displays_metrics_battery else R.string.displays_temperature,
        unit = R.string.displays_unit_celsius,
        reading = Reading(reading.celsius, if (battery) MAX_BATTERY_CELSIUS else MAX_CPU_CELSIUS),
        decimals = 0,
        color = if (reading.celsius >= hot) BatteryLowRed else DialColors.temperature,
    )
}

private class Dial(
    val label: Int,
    val unit: Int,
    val reading: Reading,
    val decimals: Int,
    val color: Color,
)

@Composable
private fun DialGauge(dial: Dial) {
    val track = chromeColors.iconButton
    val fraction = dial.reading.fraction ?: 0f
    Box(
        modifier =
            Modifier
                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                .semantics(mergeDescendants = true) {},
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val width = size.minDimension * 0.075f
            val arc = Size(size.width - width, size.height - width)
            val corner = Offset(width / 2, width / 2)
            val stroke = Stroke(width, cap = StrokeCap.Round)
            drawArc(track, 135f, 270f, useCenter = false, topLeft = corner, size = arc, style = stroke)
            if (fraction > 0f) {
                drawArc(
                    color = dial.color,
                    startAngle = 135f,
                    sweepAngle = 270f * fraction,
                    useCenter = false,
                    topLeft = corner,
                    size = arc,
                    style = stroke,
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Label(stringResource(dial.label), 11.sp, color = chromeColors.muted)
            Label(number(dial.reading.value.toDouble(), dial.decimals), 22.sp, weight = FontWeight.Medium)
            Label(stringResource(dial.unit), 10.sp, color = chromeColors.muted)
        }
    }
}

/** The same buttons as on a game's details page. */
@Composable
private fun BottomBar(
    onCommand: (GameCommand) -> Unit,
    onShowTouchScreen: (() -> Unit)?,
) {
    Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BarButton(
            icon = Icons.Outlined.Settings,
            label = stringResource(R.string.game_settings),
            modifier = Modifier.weight(1.6f),
            primary = true,
        ) { onCommand(GameCommand.MENU) }
        onShowTouchScreen?.let {
            BarButton(
                icon = Icons.Outlined.TouchApp,
                label = stringResource(R.string.displays_touch_screen),
                modifier = Modifier.weight(1.2f),
                onClick = it,
            )
        }
        BarButton(
            icon = Icons.AutoMirrored.Outlined.ExitToApp,
            label = stringResource(R.string.game_menu_quit),
            modifier = Modifier.weight(1f),
        ) { onCommand(GameCommand.QUIT) }
    }
}

@Composable
private fun BarButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val content = if (primary) onLibraryAccentColor else chromeColors.content
    Row(
        modifier =
            modifier
                .fillMaxHeight()
                .clip(CardShape)
                .background(if (primary) libraryAccentColor else chromeColors.iconButton)
                .border(1.dp, if (primary) Color.Transparent else chromeColors.iconButtonBorder, CardShape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(20.dp),
        )
        Label(label, 14.sp, color = content, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun Card(
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxHeight()
                .clip(CardShape)
                .background(chromeColors.listRow)
                .border(1.dp, chromeColors.progressBarBorder, CardShape),
        content = content,
    )
}

@Composable
private fun Label(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = chromeColors.content,
    weight: FontWeight = FontWeight.Normal,
    align: TextAlign? = null,
    lines: Int = 1,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        textAlign = align,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        // Same-width digits, so values don't shift as they change.
        style = TextStyle(fontSize = size, fontWeight = weight, fontFeatureSettings = "tnum"),
    )
}

@Composable
private fun number(
    value: Double,
    decimals: Int,
): String =
    remember(value, decimals) {
        NumberFormat.getNumberInstance().apply { maximumFractionDigits = decimals }.format(value)
    }
