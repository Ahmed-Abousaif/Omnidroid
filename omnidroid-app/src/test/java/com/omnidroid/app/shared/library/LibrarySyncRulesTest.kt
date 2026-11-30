package com.omnidroid.app.shared.library

import androidx.work.WorkInfo
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.MetaSystemID
import com.omnidroid.lib.library.SystemID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class LibrarySyncRulesTest {
    private fun work(vararg states: WorkInfo.State) = states.map { WorkInfo(UUID.randomUUID(), it, emptySet()) }

    @Test
    fun oneOffWorkIsBusyWhileRunningOrQueued() {
        assertTrue(isOperationBusy(work(WorkInfo.State.RUNNING), isPeriodic = false))
        // Includes a retry's backoff wait, which WorkManager reports as ENQUEUED.
        assertTrue(isOperationBusy(work(WorkInfo.State.ENQUEUED), isPeriodic = false))
    }

    @Test
    fun blockedAndFinishedWorkIsNotBusy() {
        val idle =
            work(
                WorkInfo.State.BLOCKED,
                WorkInfo.State.SUCCEEDED,
                WorkInfo.State.FAILED,
                WorkInfo.State.CANCELLED,
            )
        assertFalse(isOperationBusy(idle, isPeriodic = false))
        assertFalse(isOperationBusy(emptyList(), isPeriodic = false))
    }

    @Test
    fun periodicWorkIsOnlyBusyWhileRunning() {
        assertFalse(isOperationBusy(work(WorkInfo.State.ENQUEUED), isPeriodic = true))
        assertTrue(isOperationBusy(work(WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING), isPeriodic = true))
    }

    private val cores =
        mapOf(
            SystemID.NES to CoreID.FCEUMM,
            SystemID.SNES to CoreID.SNES9X,
            SystemID.GB to CoreID.GAMBATTE,
            SystemID.GBC to CoreID.GAMBATTE,
        )

    private fun required(
        systems: List<SystemID>,
        uninstalled: Set<MetaSystemID> = emptySet(),
    ): List<CoreID> =
        runBlocking {
            requiredCoreIds(systems.map { GameSystem.findById(it.dbname) }, uninstalled) {
                cores.getValue(it.id)
            }
        }

    @Test
    fun eachSystemNeedsItsCoreOnce() {
        assertEquals(
            listOf(CoreID.SNES9X, CoreID.FCEUMM),
            required(listOf(SystemID.SNES, SystemID.NES, SystemID.SNES)),
        )
    }

    @Test
    fun systemsSharingACoreNeedItOnce() {
        assertEquals(listOf(CoreID.GAMBATTE), required(listOf(SystemID.GB, SystemID.GBC)))
    }

    @Test
    fun uninstalledConsolesNeedNoCore() {
        assertEquals(
            listOf(CoreID.FCEUMM),
            required(listOf(SystemID.SNES, SystemID.NES), uninstalled = setOf(MetaSystemID.SNES)),
        )
    }
}
