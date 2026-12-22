package com.omnidroid.app.testing

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.shared.library.LibraryIndexScheduler
import com.omnidroid.app.shared.library.WaitingDownloads
import com.omnidroid.app.shared.library.WaitingFor
import com.omnidroid.lib.R
import com.omnidroid.lib.core.BackgroundDownloads
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Turns Wi-Fi and mobile data off and on, with the app's real work queue. Only for an emulator, whose adb
 * connection doesn't need a network. Emulators that offer no metered mobile data skip two of the tests.
 */
@RunWith(AndroidJUnit4::class)
class DownloadsWaitForNetworkTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val wifiOnlyKey = context.getString(R.string.pref_key_background_wifi_only)
    private val preferences = SharedPreferencesHelper.getSharedPreferences(context)
    private val wasWifiOnly = BackgroundDownloads.onlyOnWifi(context)

    @Before
    fun startOnWifi() {
        assumeTrue("Needs an emulator that is on Wi-Fi", BackgroundDownloads.isUnmetered(context))
        preferences.edit().putBoolean(wifiOnlyKey, true).commit()
    }

    @After
    fun restore() {
        preferences.edit().putBoolean(wifiOnlyKey, wasWifiOnly).commit()
        shell("svc data enable")
        shell("svc wifi enable")
        waitUntil { BackgroundDownloads.isUnmetered(context) }
    }

    @Test
    fun offlineWorkStartsWhenWifiIsBack() {
        goOffline()
        LibraryIndexScheduler.scheduleDeferredCoreUpdate(context)
        val work = queued()
        awaitNotice(WaitingFor.INTERNET)
        assertEquals(WorkInfo.State.ENQUEUED, state(work))

        shell("svc wifi enable")

        assertTrue("Wi-Fi did not come back", waitUntil { BackgroundDownloads.isUnmetered(context) })
        assertTrue("The work did not start", waitUntil { hasStarted(work) })
        awaitNotice(null)
    }

    @Test
    fun onMobileDataEmulatorsWaitForWifi() {
        goOffline()
        LibraryIndexScheduler.scheduleDeferredCoreUpdate(context)
        val work = queued()

        goToMobileData()

        awaitNotice(WaitingFor.WIFI)
        assertEquals(WorkInfo.State.ENQUEUED, state(work))
    }

    @Test
    fun titleDataDoesNotWaitForWifi() {
        goOffline()
        LibraryIndexScheduler.scheduleDeferredCoreUpdate(context, onlyTitles = true)
        val work = queued()

        goToMobileData()

        assertTrue("The work did not start", waitUntil { hasStarted(work) })
    }

    private fun goOffline() {
        shell("svc wifi disable")
        shell("svc data disable")
        assertTrue("Still online", waitUntil { !BackgroundDownloads.isOnline(context) })
    }

    private fun goToMobileData() {
        shell("svc data enable")
        val isOnline = waitUntil { BackgroundDownloads.isOnline(context) }
        assumeTrue("No metered mobile data here", isOnline && !BackgroundDownloads.isUnmetered(context))
    }

    private fun queued(): UUID =
        WorkManager
            .getInstance(context)
            .getWorkInfosForUniqueWork(LibraryIndexScheduler.DEFERRED_CORE_UPDATE_WORK_ID)
            .get()
            .single { !it.state.isFinished }
            .id

    private fun state(work: UUID) =
        WorkManager
            .getInstance(context)
            .getWorkInfoById(work)
            .get()
            ?.state

    private fun hasStarted(work: UUID) =
        state(work).let {
            it == WorkInfo.State.RUNNING ||
                it == WorkInfo.State.SUCCEEDED
        }

    private fun awaitNotice(expected: WaitingFor?) {
        val database = (context.applicationContext as OmnidroidApplication).retrogradeDb
        runBlocking {
            withTimeout(TIMEOUT_MS) { WaitingDownloads(context, database).observe().first { it == expected } }
        }
    }

    private fun waitUntil(condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + TIMEOUT_MS
        while (System.currentTimeMillis() < end) {
            if (condition()) return true
            Thread.sleep(250)
        }
        return condition()
    }

    private fun shell(command: String) {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }

    private companion object {
        const val TIMEOUT_MS = 60_000L
    }
}
