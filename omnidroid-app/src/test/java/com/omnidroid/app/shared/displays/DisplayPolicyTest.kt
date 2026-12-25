package com.omnidroid.app.shared.displays

import android.view.Display
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayPolicyTest {
    @Test fun singleScreenDoesNotNeedACoordinatorRegardlessOfItsId() {
        assertFalse(DisplayPolicy.needsCoordinator(setOf(0), setOf(0)))
        assertFalse(DisplayPolicy.needsCoordinator(setOf(7), setOf(7)))
        assertFalse(DisplayPolicy.needsCoordinator(emptySet(), setOf(0)))
    }

    @Test fun anotherAvailableDisplayActivatesTheCoordinator() {
        assertTrue(DisplayPolicy.needsCoordinator(setOf(0, 7), setOf(0)))
        assertTrue(DisplayPolicy.needsCoordinator(setOf(0, 7, 8), setOf(7)))
    }

    @Test fun externalHostDoesNotUseTheDefaultDisplayForOutput() {
        val phoneDisplay = Display.DEFAULT_DISPLAY
        val externalDisplay = 7
        val hosts = setOf(externalDisplay)

        assertFalse(DisplayPolicy.needsCoordinator(setOf(phoneDisplay, externalDisplay), hosts))
        assertNull(evaluate(display(phoneDisplay, presentation = false, activity = true), hosts = hosts))
        assertNull(evaluate(display(phoneDisplay, presentation = true, activity = true), hosts = hosts))
        assertEquals(DisplayOutput.ACTIVITY, evaluate(display(8, false, true), hosts = hosts)?.output)
    }

    @Test fun backgroundOrFullyOccupiedDisplaysDoNotNeedACoordinator() {
        assertFalse(DisplayPolicy.needsCoordinator(setOf(0, 7), emptySet()))
        assertFalse(DisplayPolicy.needsCoordinator(setOf(0, 7), setOf(0, 7)))
    }

    @Test fun aRunningGameComesBeforeTheLibraryAndEverythingElseSaysLookUp() {
        fun content(
            game: Boolean = false,
            console: Boolean = false,
            dashboard: Boolean = false,
            library: Boolean = false,
        ) = DisplayPolicy.content(game, console, dashboard, library)

        assertEquals(SecondaryDisplayMode.LOOK_UP, content())
        assertEquals(SecondaryDisplayMode.DETAILS, content(library = true))
        assertEquals(SecondaryDisplayMode.DASHBOARD, content(game = true, library = true))
        assertEquals(SecondaryDisplayMode.CONSOLE, content(game = true, console = true))
        assertEquals(SecondaryDisplayMode.DASHBOARD, content(game = true, console = true, dashboard = true))
        assertEquals(SecondaryDisplayMode.LOOK_UP, content(console = true, dashboard = true))
    }

    private fun display(
        id: Int = 1,
        presentation: Boolean = true,
        activity: Boolean = false,
    ) = DisplayFacts(
        id = id,
        name = "Screen $id",
        width = 1080,
        height = 1240,
        densityDpi = 320,
        rotation = 0,
        flags = 0,
        awake = true,
        presentation = presentation,
        privateDisplay = false,
        activityAllowed = activity,
    )

    private fun evaluate(
        facts: DisplayFacts = display(),
        hosts: Set<Int> = setOf(0),
        foreground: Boolean = true,
        automatic: Boolean = true,
        hidden: Boolean = false,
        showing: Boolean = false,
        failed: Boolean = false,
    ) = DisplayPolicy.evaluate(facts, hosts, foreground, automatic, hidden, showing, failed)

    @Test fun currentAppScreenIsExcludedEvenWhenItIsNotTheDefaultDisplay() {
        assertNull(evaluate(display(7), hosts = setOf(7)))
        assertNull(evaluate(display(0), hosts = setOf(0)))
        assertNull(evaluate(display(7), hosts = setOf(0, 7)))
    }

    @Test fun presentationAndActivityDisplaysCanCoexist() {
        val displays = listOf(display(0), display(1), display(2, false, true))
        val entries = displays.mapNotNull { evaluate(it) }
        assertEquals(listOf(1, 2), entries.map { it.facts.id })
        assertEquals(listOf(DisplayOutput.PRESENTATION, DisplayOutput.ACTIVITY), entries.map { it.output })
    }

    @Test fun presentationSupportDoesNotImplyActivityOrTouchSupport() {
        val entry = checkNotNull(evaluate())
        assertEquals(DisplayOutput.PRESENTATION, entry.output)
        assertFalse(entry.facts.activityAllowed)
        assertEquals(DisplayStatus.READY, entry.status)
        assertFalse(DisplaysState(true, true, listOf(entry)).hasOutput)
        assertTrue(DisplaysState(true, true, listOf(entry.copy(status = DisplayStatus.SHOWING))).hasOutput)
    }

    @Test fun privateFlagDoesNotReplaceThePlatformsOwnershipAndAccessChecks() {
        assertEquals(DisplayOutput.PRESENTATION, evaluate(display().copy(privateDisplay = true))?.output)
        assertEquals(DisplayStatus.UNAVAILABLE, evaluate(display().copy(privateDisplay = true), failed = true)?.status)
        assertNull(evaluate(display(presentation = false).copy(privateDisplay = true))?.output)
        assertEquals(DisplayStatus.UNAVAILABLE, evaluate(display(presentation = false))?.status)
    }

    @Test fun sleepingDisabledHiddenAndBackgroundStatesSuppressOutput() {
        assertEquals(DisplayStatus.SLEEPING, evaluate(display().copy(awake = false), showing = true)?.status)
        assertEquals(DisplayStatus.HIDDEN, evaluate(automatic = false, showing = true)?.status)
        assertEquals(DisplayStatus.HIDDEN, evaluate(hidden = true, showing = true)?.status)
        assertEquals(DisplayStatus.PAUSED, evaluate(foreground = false, showing = true)?.status)
    }

    @Test fun rejectedOutputIsNotReportedAsActiveOrAutomaticallyRetried() {
        assertEquals(DisplayStatus.UNAVAILABLE, evaluate(showing = true, failed = true)?.status)
        assertFalse(DisplaysState(true, true, listOf(checkNotNull(evaluate(failed = true)))).hasOutput)
        assertEquals(DisplayStatus.READY, evaluate(failed = false)?.status)
    }

    @Test fun wakingAndMovingTheAppRecomputeEligibilityFromCurrentFacts() {
        val sleeping = display().copy(awake = false)
        assertEquals(DisplayStatus.SLEEPING, evaluate(sleeping)?.status)
        assertEquals(DisplayStatus.READY, evaluate(sleeping.copy(awake = true))?.status)
        assertNull(evaluate(sleeping.copy(awake = true), hosts = setOf(1)))
        assertEquals(DisplayStatus.READY, evaluate(display(2), hosts = setOf(1))?.status)
    }

    @Test fun settingsOpenOnTheOtherScreenOfADualScreenDeviceOnly() {
        val other = checkNotNull(evaluate(display(2, activity = true), showing = true))
        assertEquals(2, DisplayPolicy.settingsDisplay(listOf(other), builtInTouchscreens = 2))
        assertNull(DisplayPolicy.settingsDisplay(listOf(other), builtInTouchscreens = 1))
        assertNull(DisplayPolicy.settingsDisplay(emptyList(), builtInTouchscreens = 2))

        val noActivities = checkNotNull(evaluate(display(2), showing = true))
        assertNull(DisplayPolicy.settingsDisplay(listOf(noActivities), builtInTouchscreens = 2))
        val hidden = checkNotNull(evaluate(display(2, activity = true), hidden = true))
        assertNull(DisplayPolicy.settingsDisplay(listOf(hidden), builtInTouchscreens = 2))
    }
}
