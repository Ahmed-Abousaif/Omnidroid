package com.omnidroid.app.shared.displays

import android.os.Bundle
import android.view.Surface

/** Internal Messenger protocol; the service and helper activity are never exported. */
internal object DisplayProtocol {
    const val UPDATE_HOST = 1
    const val SET_AUTOMATIC = 2
    const val SET_HIDDEN = 3
    const val REFRESH = 4
    const val REMOVE_HOST = 5
    const val STATE = 6
    const val LAUNCH_ACTIVITY = 7
    const val OUTPUT_READY = 8
    const val OUTPUT_GONE = 9
    const val OUTPUT_FAILED = 10
    const val CLOSE_OUTPUT = 11
    const val REQUEST_HOST = 12
    const val OUTPUT_CONTENT = 13
    const val TOGGLE_CONTENT = 14
    const val OUTPUT_SURFACE = 15
    const val OUTPUT_TOUCH = 16
    const val GAME_OUTPUT = 17
    const val GAME_STATE = 18
    const val OUTPUT_COMMAND = 19
    const val GAME_COMMAND = 20
    const val HOSTS = "hosts"
    const val FOREGROUND = "foreground"
    const val ENABLED = "enabled"
    const val HIDDEN = "hidden"
    const val ID = "id"
    const val TOKEN = "token"
    const val SURFACE = "surface"
    const val GAME_SESSION = "gameSession"
    const val GAME_TITLE = "gameTitle"
    const val CONSOLE_ASPECT = "consoleAspect"
    const val METRICS = "metrics"
    const val LIBRARY = "library"
    const val COMMAND = "command"
    const val ACTION = "action"
    const val X = "x"
    const val Y = "y"

    fun encodeContent(state: SecondaryDisplayState) =
        Bundle().apply {
            putInt("mode", state.mode.ordinal)
            putFloat(CONSOLE_ASPECT, state.consoleAspect)
            putString(GAME_TITLE, state.gameTitle)
            putBundle(METRICS, state.game?.toBundle())
        }

    fun decodeContent(data: Bundle) =
        SecondaryDisplayState(
            SecondaryDisplayMode.entries[data.getInt("mode")],
            data.getFloat(CONSOLE_ASPECT),
            data.getString(GAME_TITLE),
            data.getBundle(METRICS)?.let(GameDashboardState::fromBundle),
        )

    fun command(data: Bundle): GameCommand? = GameCommand.entries.getOrNull(data.getInt(COMMAND, -1))

    @Suppress("DEPRECATION")
    fun surface(data: Bundle): Surface? = data.getParcelable(SURFACE)

    fun encode(state: DisplaysState) =
        Bundle().apply {
            putBoolean(ENABLED, state.automatic)
            putParcelableArrayList(
                "entries",
                ArrayList(
                    state.entries.map { entry ->
                        Bundle().apply {
                            val facts = entry.facts
                            putInt(ID, facts.id)
                            putString("name", facts.name)
                            putInt("width", facts.width)
                            putInt("height", facts.height)
                            putInt("density", facts.densityDpi)
                            putInt("rotation", facts.rotation)
                            putInt("flags", facts.flags)
                            putBoolean("awake", facts.awake)
                            putBoolean("presentation", facts.presentation)
                            putBoolean("private", facts.privateDisplay)
                            putBoolean("activity", facts.activityAllowed)
                            putString("status", entry.status.name)
                            putString("output", entry.output?.name)
                        }
                    },
                ),
            )
        }

    @Suppress("DEPRECATION")
    fun decode(data: Bundle) =
        DisplaysState(
            connected = true,
            automatic = data.getBoolean(ENABLED, true),
            entries =
                data.getParcelableArrayList<Bundle>("entries").orEmpty().map { item ->
                    DisplayEntry(
                        DisplayFacts(
                            item.getInt(ID), item.getString("name").orEmpty(),
                            item.getInt("width"), item.getInt("height"), item.getInt("density"),
                            item.getInt("rotation"), item.getInt("flags"), item.getBoolean("awake"),
                            item.getBoolean("presentation"), item.getBoolean("private"), item.getBoolean("activity"),
                        ),
                        DisplayStatus.valueOf(checkNotNull(item.getString("status"))),
                        item.getString("output")?.let(DisplayOutput::valueOf),
                    )
                },
        )
}
