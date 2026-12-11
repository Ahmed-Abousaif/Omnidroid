package com.omnidroid.app.update

import android.content.pm.PackageInstaller
import org.junit.Assert.assertEquals
import org.junit.Test

class InstallFlowDecisionsTest {
    @Test
    fun resumingWhileTheConfirmationDialogIsUpStartsNothing() {
        // #171: every resume during confirmation used to commit another session and stack another dialog.
        repeat(10) {
            assertEquals(
                ResumeAction.NONE,
                ResumeAction.from(UpdateState.Installing, canRequestInstalls = true, activeSessionAlive = true),
            )
        }
    }

    @Test
    fun resumingInAnyOtherStateStartsNothing() {
        listOf(
            UpdateState.Idle,
            UpdateState.Checking,
            UpdateState.Available("2.0.0", ""),
            UpdateState.Downloading(0.5f),
            UpdateState.UpToDate(),
            UpdateState.Error("x"),
        ).forEach { state ->
            assertEquals(state.toString(), ResumeAction.NONE, ResumeAction.from(state, true, false))
        }
    }

    @Test
    fun returningFromUnknownSourcesInstallsOnlyOncePermissionIsGranted() {
        assertEquals(ResumeAction.INSTALL, ResumeAction.from(UpdateState.ReadyToInstall, true, false))
        assertEquals(ResumeAction.NONE, ResumeAction.from(UpdateState.ReadyToInstall, false, false))
    }

    @Test
    fun installingWithNoLiveSessionRecovers() {
        assertEquals(ResumeAction.RECOVER, ResumeAction.from(UpdateState.Installing, true, false))
    }

    @Test
    fun activeSessionResultsAreActedOn() {
        assertEquals(
            InstallResultAction.CONFIRM_WITH_USER,
            InstallResultAction.from(PackageInstaller.STATUS_PENDING_USER_ACTION, 7, 7),
        )
        assertEquals(InstallResultAction.INSTALLED, InstallResultAction.from(PackageInstaller.STATUS_SUCCESS, 7, 7))
        assertEquals(InstallResultAction.FAILED, InstallResultAction.from(PackageInstaller.STATUS_FAILURE, 7, 7))
        assertEquals(
            InstallResultAction.FAILED,
            InstallResultAction.from(PackageInstaller.STATUS_FAILURE_CONFLICT, 7, 7),
        )
    }

    @Test
    fun cancellingTheActiveSessionIsNotAFailure() {
        assertEquals(
            InstallResultAction.CANCELLED,
            InstallResultAction.from(PackageInstaller.STATUS_FAILURE_ABORTED, 7, 7),
        )
    }

    @Test
    fun staleSessionsNeitherPromptNorReportFailure() {
        assertEquals(
            InstallResultAction.DISCARD_STALE,
            InstallResultAction.from(PackageInstaller.STATUS_PENDING_USER_ACTION, 3, 7),
        )
        assertEquals(
            InstallResultAction.IGNORE,
            InstallResultAction.from(PackageInstaller.STATUS_FAILURE_ABORTED, 3, 7),
        )
        assertEquals(InstallResultAction.IGNORE, InstallResultAction.from(PackageInstaller.STATUS_FAILURE, 3, null))
        assertEquals(
            InstallResultAction.DISCARD_STALE,
            InstallResultAction.from(PackageInstaller.STATUS_PENDING_USER_ACTION, 3, null),
        )
    }

    @Test
    fun successIsReportedUnlessAnotherSessionIsActive() {
        assertEquals(InstallResultAction.INSTALLED, InstallResultAction.from(PackageInstaller.STATUS_SUCCESS, 3, null))
        assertEquals(InstallResultAction.IGNORE, InstallResultAction.from(PackageInstaller.STATUS_SUCCESS, 3, 7))
    }
}
