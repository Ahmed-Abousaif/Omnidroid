package com.omnidroid.app.shared.game

import android.content.SharedPreferences
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import com.omnidroid.app.shared.game.viewmodel.DualScreenSplit
import com.omnidroid.lib.library.SystemID
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager.Orientation
import kotlin.math.roundToInt

internal enum class GameScreenPreset(
    val id: String,
    val aspect: Float? = null,
) {
    DEFAULT("default"),
    FULL_SCREEN("full"),
    FOUR_THREE("4:3", 4f / 3f),
    SIXTEEN_NINE("16:9", 16f / 9f),
}

/** Percentages in tenths, so touch and controller edits share the same steps. */
internal data class GameScreenSettings(
    val preset: GameScreenPreset = GameScreenPreset.DEFAULT,
    val size: Int = 1000,
    val horizontal: Int = 500,
    val vertical: Int = 500,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    val marginsEnabled: Boolean = left != 0 || top != 0 || right != 0 || bottom != 0,
    /** Space between the two screens of a dual-screen console, in tenths of a percent of the area. */
    val gap: Int = 0,
) {
    private val hasMargins get() = marginsEnabled && (left != 0 || top != 0 || right != 0 || bottom != 0)
    val usesDefaultArea get() = preset == GameScreenPreset.DEFAULT && size == 1000 && !hasMargins

    /** The gap is left out while it is zero, so other settings are stored as they always were. */
    fun encode(): String {
        val fields = listOf(preset.id, size, horizontal, vertical, left, top, right, bottom, marginsEnabled)
        return (if (gap == 0) fields else fields + gap).joinToString("|")
    }

    /** These settings with the picture moved by [x] and [y] pixels from where [placement] has it. */
    fun movedBy(
        x: Float,
        y: Float,
        placement: GameScreenPlacement,
    ) = copy(
        horizontal = moved(horizontal, x, placement.area.width - placement.image.width),
        vertical = moved(vertical, y, placement.area.height - placement.image.height),
    )

    private fun moved(
        position: Int,
        distance: Float,
        room: Float,
    ) = if (room > MIN_ROOM) (position + distance * 1000f / room).roundToInt().coerceIn(0, 1000) else position

    companion object {
        const val MIN_SIZE = 250
        const val MAX_MARGIN_SUM = 500
        const val MAX_GAP = 500

        /** Pixels the picture needs on an axis before it can move there. */
        const val MIN_ROOM = 0.5f

        fun decode(value: String?): GameScreenSettings? {
            val fields = value?.split('|') ?: return null
            if (fields.size !in 8..10) return null
            val preset = GameScreenPreset.entries.find { it.id == fields.first() } ?: return null
            val values = fields.subList(1, 8).map { it.toIntOrNull() ?: return null }
            val left = values[3].coerceIn(0, MAX_MARGIN_SUM)
            val top = values[4].coerceIn(0, MAX_MARGIN_SUM)
            val right = values[5].coerceIn(0, MAX_MARGIN_SUM - left)
            val bottom = values[6].coerceIn(0, MAX_MARGIN_SUM - top)
            val settings =
                GameScreenSettings(
                    preset,
                    values[0].coerceIn(MIN_SIZE, 1000),
                    values[1].coerceIn(0, 1000),
                    values[2].coerceIn(0, 1000),
                    left,
                    top,
                    right,
                    bottom,
                )
            val marginsEnabled = fields.getOrNull(8)?.toBooleanStrictOrNull() ?: return settings
            val gap = fields.getOrNull(9)?.toIntOrNull() ?: 0
            return settings.copy(marginsEnabled = marginsEnabled, gap = gap.coerceIn(0, MAX_GAP))
        }

        fun fromLegacy(vertical: Float?) =
            GameScreenSettings(
                vertical =
                    vertical
                        ?.takeIf(Float::isFinite)
                        ?.coerceIn(0f, 1f)
                        ?.times(1000)
                        ?.roundToInt() ?: 500,
            )
    }
}

internal data class GameScreenPlacement(
    val area: Rect,
    /** Everything that is drawn, with the gap between the screens. */
    val image: Rect,
    /** The two screens of a dual-screen frame, empty when the frame has only one. */
    val parts: List<GameScreenPart> = emptyList(),
)

/** One screen of a dual-screen frame: [source] is its place in the frame, from 0 to 1. */
data class GameScreenPart(
    val source: Rect,
    val bounds: Rect,
    val isTouchScreen: Boolean,
)

internal class GameScreenPreferences(
    private val preferences: SharedPreferences,
    private val system: SystemID,
) {
    fun read(orientation: Orientation): GameScreenSettings? =
        GameScreenSettings.decode(preferences.all[key(orientation)] as? String)

    fun save(
        orientation: Orientation,
        settings: GameScreenSettings,
    ) {
        preferences.edit().putString(key(orientation), settings.encode()).apply()
    }

    private fun key(orientation: Orientation) = "game_screen_${system.dbname}_${orientation.name.lowercase()}"
}

internal fun GameScreenSettings.placeIn(
    area: Rect,
    defaultAspect: Float,
    split: DualScreenSplit? = null,
): GameScreenPlacement {
    val inner =
        if (marginsEnabled) {
            Rect(
                area.left + area.width * left / 1000f,
                area.top + area.height * top / 1000f,
                area.right - area.width * right / 1000f,
                area.bottom - area.height * bottom / 1000f,
            )
        } else {
            area
        }
    val aspect = if (preset == GameScreenPreset.DEFAULT) defaultAspect else preset.aspect
    val fitted = fitGameScreen(inner, aspect)
    var width = fitted.width * size / 1000f
    var height = fitted.height * size / 1000f
    var gapX = 0f
    var gapY = 0f
    if (split != null && gap > 0) {
        // The screens shrink only when the gap doesn't fit beside them.
        if (split.stacked) {
            gapY = inner.height * gap / 1000f
            val scale = minOf(1f, (inner.height - gapY) / height)
            height *= scale
            if (aspect != null) width *= scale
        } else {
            gapX = inner.width * gap / 1000f
            val scale = minOf(1f, (inner.width - gapX) / width)
            width *= scale
            if (aspect != null) height *= scale
        }
    }
    val x = inner.left + (inner.width - width - gapX) * horizontal / 1000f
    val y = inner.top + (inner.height - height - gapY) * vertical / 1000f
    val frame = Rect(x, y, x + width, y + height)
    val parts =
        split?.regions.orEmpty().map { region ->
            val source = Rect(region.left, region.top, region.right, region.bottom)
            // Only the lower or right screen moves away from the other one.
            val moveX = if (source.left >= SECOND_SCREEN) gapX else 0f
            val moveY = if (source.top >= SECOND_SCREEN) gapY else 0f
            GameScreenPart(source, source.inside(frame).translate(moveX, moveY), region == split?.touch)
        }
    return GameScreenPlacement(inner, Rect(x, y, x + width + gapX, y + height + gapY), parts)
}

/** The first screen always starts at the edge of the frame, and the second one at its middle or later. */
private const val SECOND_SCREEN = 0.5f

internal fun fitGameScreen(
    area: Rect,
    aspect: Float?,
): Rect {
    if (area.isEmpty || aspect == null || !aspect.isFinite() || aspect <= 0f) return area
    val width = minOf(area.width, area.height * aspect)
    val height = minOf(area.height, area.width / aspect)
    val left = area.left + (area.width - width) / 2
    val top = area.top + (area.height - height) / 2
    return Rect(left, top, left + width, top + height)
}

/** Destination relative to the host view, with a stable source size for native child surfaces. */
data class GameViewport(
    val bounds: Rect,
    val stretch: Boolean,
    val nativeBufferSize: IntSize,
    /** Screens to draw apart from each other inside [bounds]. Empty draws the frame in one piece. */
    val parts: List<GameScreenPart> = emptyList(),
) {
    /** [parts] the way the renderer takes them: source x, y, width and height, then the same for the place. */
    internal fun screenPartValues(): FloatArray =
        parts
            .flatMap { listOf(it.source, it.bounds) }
            .flatMap { listOf(it.left, it.top, it.width, it.height) }
            .toFloatArray()
}

internal fun Rect.relativeTo(host: Rect) =
    Rect(
        (left - host.left) / host.width,
        (top - host.top) / host.height,
        (right - host.left) / host.width,
        (bottom - host.top) / host.height,
    )

internal fun Rect.inside(host: Rect) =
    Rect(
        host.left + left * host.width,
        host.top + top * host.height,
        host.left + right * host.width,
        host.top + bottom * host.height,
    )
