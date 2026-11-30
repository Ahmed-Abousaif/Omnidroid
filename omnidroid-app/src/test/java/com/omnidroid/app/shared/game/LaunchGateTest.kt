package com.omnidroid.app.shared.game

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchGateTest {
    private fun mustWait(
        savesSyncing: Boolean,
        libraryBusy: Boolean,
        coreInstalled: Boolean,
    ): Boolean = runBlocking { mustWaitToLaunch({ savesSyncing }, libraryBusy) { coreInstalled } }

    @Test
    fun launchesWhenIdle() {
        assertFalse(mustWait(savesSyncing = false, libraryBusy = false, coreInstalled = true))
    }

    @Test
    fun libraryWorkDoesNotHoldBackAGameWhoseCoreIsInstalled() {
        assertFalse(mustWait(savesSyncing = false, libraryBusy = true, coreInstalled = true))
    }

    @Test
    fun libraryWorkHoldsBackAGameWhoseCoreIsMissing() {
        assertTrue(mustWait(savesSyncing = false, libraryBusy = true, coreInstalled = false))
    }

    @Test
    fun saveSyncHoldsBackEveryGame() {
        assertTrue(mustWait(savesSyncing = true, libraryBusy = true, coreInstalled = true))
        assertTrue(mustWait(savesSyncing = true, libraryBusy = false, coreInstalled = true))
    }

    @Test
    fun coreIsOnlyLookedUpWhileLibraryWorkIsPending() {
        var lookedUp = false
        runBlocking {
            mustWaitToLaunch(savesSyncing = { false }, libraryBusy = false) {
                lookedUp = true
                true
            }
        }
        assertFalse(lookedUp)
    }

    @Test
    fun waitsIfSaveSyncStartsDuringCoreLookup() {
        var savesSyncing = false
        val blocked =
            runBlocking {
                mustWaitToLaunch(savesSyncing = { savesSyncing }, libraryBusy = true) {
                    savesSyncing = true
                    true
                }
            }
        assertTrue(blocked)
    }
}
