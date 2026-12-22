package com.omnidroid.lib.savesync

import android.content.Context
import com.fredporciuncula.flow.preferences.FlowSharedPreferences
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import kotlinx.coroutines.flow.map
import kotlin.math.abs

/** Game speed multipliers offered to the player. Speeds below 1 are slow motion. */
object GameSpeed {
    const val NORMAL = 1f
    val PRESETS = listOf(0.5f, 1f, 1.5f, 2f, 4f, 8f)

    /** The matching preset, or [NORMAL] when [speed] is not one. */
    fun sanitize(speed: Float): Float = PRESETS.firstOrNull { abs(it - speed) < 0.01f } ?: NORMAL

    /** "0.5", "1", "1.5"… without a trailing ".0". */
    fun format(speed: Float): String = if (speed % 1f == 0f) speed.toInt().toString() else speed.toString()

    private val CYCLE = listOf(1f, 2f, 4f)

    /** The speed after [speed] when tapping through them. Any speed picked elsewhere goes back to normal first. */
    fun next(speed: Float): Float {
        val index = CYCLE.indexOf(speed)
        return if (index < 0) CYCLE.first() else CYCLE[(index + 1) % CYCLE.size]
    }
}

class GameFrameSpeedPreferences(context: Context) {
    private val prefs = SharedPreferencesHelper.getSharedPreferences(context)

    fun observe(gameId: Int) =
        FlowSharedPreferences(prefs).getFloat(key(gameId), legacy(gameId)).asFlow().map(GameSpeed::sanitize)

    fun get(gameId: Int): Float = GameSpeed.sanitize(prefs.getFloat(key(gameId), legacy(gameId)))

    fun set(
        gameId: Int,
        speed: Float,
    ) {
        prefs.edit().putFloat(key(gameId), GameSpeed.sanitize(speed)).remove(legacyKey(gameId)).apply()
    }

    /** Speeds used to be whole multipliers stored as Int; 16x is no longer offered, so it becomes 8x. */
    private fun legacy(gameId: Int): Float =
        prefs.getInt(legacyKey(gameId), 1).toFloat().coerceAtMost(GameSpeed.PRESETS.last())

    private fun key(gameId: Int) = "game_speed_$gameId"

    private fun legacyKey(gameId: Int) = "frame_speed_$gameId"
}
