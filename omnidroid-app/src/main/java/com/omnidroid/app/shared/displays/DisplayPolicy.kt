package com.omnidroid.app.shared.displays

import android.view.Display

/** Facts are deliberately independent of device model names and touchscreen assumptions. */
data class DisplayFacts(
    val id: Int,
    val name: String,
    val width: Int,
    val height: Int,
    val densityDpi: Int,
    val rotation: Int,
    val flags: Int,
    val awake: Boolean,
    val presentation: Boolean,
    val privateDisplay: Boolean,
    val activityAllowed: Boolean,
)

enum class DisplayOutput { PRESENTATION, ACTIVITY }

enum class DisplayStatus { READY, SHOWING, SLEEPING, HIDDEN, PAUSED, UNAVAILABLE }

data class DisplayEntry(
    val facts: DisplayFacts,
    val status: DisplayStatus,
    val output: DisplayOutput?,
)

data class DisplaysState(
    /** A ready inventory can come from the single-screen watcher without a service connection. */
    val connected: Boolean = false,
    val automatic: Boolean = true,
    val entries: List<DisplayEntry> = emptyList(),
) {
    val hasOutput: Boolean get() = entries.any { it.status == DisplayStatus.SHOWING }
}

/** Pure policy: an advertised capability is only a candidate, never a successful output. */
object DisplayPolicy {
    // Leave the default display available for system input such as the DeX touchpad.
    private fun isOutputTarget(
        id: Int,
        hostDisplays: Set<Int>,
    ): Boolean = id != Display.DEFAULT_DISPLAY && id !in hostDisplays

    fun needsCoordinator(
        displayIds: Set<Int>,
        hostDisplays: Set<Int>,
    ): Boolean = hostDisplays.isNotEmpty() && displayIds.any { isOutputTarget(it, hostDisplays) }

    /**
     * What an extra display shows. A running game comes first; without one, the library's selected
     * game; anywhere else, only a hint to look at the main display. [consoleTarget] is the display
     * that carries a DS, 3DS or Wii U game's touch screen.
     */
    internal fun content(
        gameRunning: Boolean,
        consoleTarget: Boolean,
        dashboardChosen: Boolean,
        libraryVisible: Boolean,
    ): SecondaryDisplayMode =
        when {
            gameRunning && consoleTarget && !dashboardChosen -> SecondaryDisplayMode.CONSOLE
            gameRunning -> SecondaryDisplayMode.DASHBOARD
            libraryVisible -> SecondaryDisplayMode.DETAILS
            else -> SecondaryDisplayMode.LOOK_UP
        }

    /**
     * The extra display that opens settings, or null for the main one. Settings need touch, and Android
     * doesn't say which display a touchscreen belongs to. A second built-in touchscreen means a
     * dual-screen device; a phone connected to a TV has only one.
     */
    internal fun settingsDisplay(
        entries: List<DisplayEntry>,
        builtInTouchscreens: Int,
    ): Int? =
        entries
            .firstOrNull { it.status == DisplayStatus.SHOWING && it.facts.activityAllowed }
            ?.facts
            ?.id
            ?.takeIf { builtInTouchscreens > 1 }

    fun evaluate(
        facts: DisplayFacts,
        hostDisplays: Set<Int>,
        foreground: Boolean,
        automatic: Boolean,
        hidden: Boolean,
        showing: Boolean,
        failed: Boolean,
    ): DisplayEntry? {
        if (!isOutputTarget(facts.id, hostDisplays)) return null
        val output =
            when {
                facts.presentation -> DisplayOutput.PRESENTATION
                facts.activityAllowed -> DisplayOutput.ACTIVITY
                else -> null
            }
        val status =
            when {
                !automatic || hidden -> DisplayStatus.HIDDEN
                !facts.awake -> DisplayStatus.SLEEPING
                !foreground -> DisplayStatus.PAUSED
                failed || output == null -> DisplayStatus.UNAVAILABLE
                showing -> DisplayStatus.SHOWING
                else -> DisplayStatus.READY
            }
        return DisplayEntry(facts, status, output)
    }
}
