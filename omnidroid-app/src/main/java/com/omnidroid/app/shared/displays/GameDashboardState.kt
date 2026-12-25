package com.omnidroid.app.shared.displays

import android.os.Bundle

/** What the dashboard's buttons ask the running game to do. */
internal enum class GameCommand { MENU, QUICK_SAVE, QUICK_LOAD, SPEED, SOUND, REWIND, SCREENSHOT, QUIT }

/** The game's side of the second-screen dashboard, sent from the game process once a second. */
internal data class GameDashboardState(
    /** False while the game loads or is paused, when only the menu and quitting make sense. */
    val playing: Boolean = false,
    val fps: Double? = null,
    val frameTimeMs: Double? = null,
    val refreshRate: Float = 0f,
    val statesSupported: Boolean = false,
    val speedSupported: Boolean = false,
    val speed: Float = 1f,
    val soundOn: Boolean = true,
    /** False when the core can't rewind, or hardcore achievements forbid it. */
    val rewindSupported: Boolean = false,
    val rewindOn: Boolean = false,
) {
    fun accepts(command: GameCommand): Boolean =
        when (command) {
            GameCommand.MENU, GameCommand.QUIT -> true
            GameCommand.QUICK_SAVE, GameCommand.QUICK_LOAD -> playing && statesSupported
            GameCommand.SPEED -> playing && speedSupported
            GameCommand.REWIND -> playing && rewindSupported
            GameCommand.SOUND, GameCommand.SCREENSHOT -> playing
        }

    fun toBundle() =
        Bundle().apply {
            putBoolean("playing", playing)
            fps?.let { putDouble("fps", it) }
            frameTimeMs?.let { putDouble("frameTime", it) }
            putFloat("refreshRate", refreshRate)
            putBoolean("states", statesSupported)
            putBoolean("speeds", speedSupported)
            putFloat("speed", speed)
            putBoolean("sound", soundOn)
            putBoolean("rewinds", rewindSupported)
            putBoolean("rewind", rewindOn)
        }

    companion object {
        fun fromBundle(data: Bundle) =
            GameDashboardState(
                playing = data.getBoolean("playing"),
                fps = if (data.containsKey("fps")) data.getDouble("fps") else null,
                frameTimeMs = if (data.containsKey("frameTime")) data.getDouble("frameTime") else null,
                refreshRate = data.getFloat("refreshRate"),
                statesSupported = data.getBoolean("states"),
                speedSupported = data.getBoolean("speeds"),
                speed = data.getFloat("speed", 1f),
                soundOn = data.getBoolean("sound", true),
                rewindSupported = data.getBoolean("rewinds"),
                rewindOn = data.getBoolean("rewind"),
            )
    }
}
