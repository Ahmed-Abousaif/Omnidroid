package com.omnidroid.app.shared.game

import android.content.SharedPreferences
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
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
) {
    private val hasMargins get() = marginsEnabled && (left != 0 || top != 0 || right != 0 || bottom != 0)
    val usesDefaultArea get() = preset == GameScreenPreset.DEFAULT && size == 1000 && !hasMargins

    fun encode() =
        listOf(preset.id, size, horizontal, vertical, left, top, right, bottom, marginsEnabled).joinToString("|")

    companion object {
        const val MIN_SIZE = 250
        const val MAX_MARGIN_SUM = 500

        fun decode(value: String?): GameScreenSettings? {
            val fields = value?.split('|') ?: return null
            if (fields.size !in 8..9) return null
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
            return settings.copy(marginsEnabled = marginsEnabled)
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
    val image: Rect,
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
    val width = fitted.width * size / 1000f
    val height = fitted.height * size / 1000f
    val x = inner.left + (inner.width - width) * horizontal / 1000f
    val y = inner.top + (inner.height - height) * vertical / 1000f
    return GameScreenPlacement(inner, Rect(x, y, x + width, y + height))
}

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
)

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
