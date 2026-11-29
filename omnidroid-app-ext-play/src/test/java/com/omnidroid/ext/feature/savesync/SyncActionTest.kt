package com.omnidroid.ext.feature.savesync

import com.omnidroid.common.kotlin.calculateMd5
import com.omnidroid.lib.savesync.RemoteSaveFile
import com.omnidroid.lib.savesync.SnapshotEntry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SyncActionTest {
    @get:Rule
    val dir = TemporaryFolder()

    private fun local(
        content: String,
        mtime: Long,
    ): File =
        dir.newFile().apply {
            writeText(content)
            setLastModified(mtime)
        }

    private fun remote(
        size: Long,
        mtime: Long,
        hash: String? = null,
    ) = RemoteSaveFile(id = "id", relativePath = "game.srm", size = size, modifiedTime = mtime, hash = hash)

    private fun snapshotOf(
        local: File,
        remote: RemoteSaveFile,
    ) = SnapshotEntry(
        localMd5 = local.calculateMd5(),
        localSize = local.length(),
        localMtime = local.lastModified(),
        remoteHash = remote.hash,
        remoteSize = remote.size,
        remoteMtime = remote.modifiedTime,
    )

    @Test
    fun cloudOnlyFileIsDownloaded() {
        assertEquals(SyncAction.DOWNLOAD, syncAction(null, remote(4, T1), null))
    }

    @Test
    fun localOnlyFileIsUploaded() {
        assertEquals(SyncAction.UPLOAD, syncAction(local("save", T1), null, null))
    }

    @Test
    fun nothingChangedSinceLastSync() {
        val local = local("save", T1)
        val remote = remote(4, T1)
        assertEquals(SyncAction.NOTHING, syncAction(local, remote, snapshotOf(local, remote)))
    }

    @Test
    fun localTouchedWithSameContentIsNotAChange() {
        val local = local("save", T1)
        val remote = remote(4, T1)
        val snap = snapshotOf(local, remote)
        local.setLastModified(T2)
        assertEquals(SyncAction.NOTHING, syncAction(local, remote, snap))
    }

    @Test
    fun onlyLocalChangedIsUploaded() {
        val local = local("save", T1)
        val remote = remote(4, T1)
        val snap = snapshotOf(local, remote)
        local.writeText("newer save")
        local.setLastModified(T2)
        assertEquals(SyncAction.UPLOAD, syncAction(local, remote, snap))
    }

    @Test
    fun onlyCloudChangedIsDownloaded() {
        val local = local("save", T1)
        val snap = snapshotOf(local, remote(4, T1))
        assertEquals(SyncAction.DOWNLOAD, syncAction(local, remote(10, T2), snap))
    }

    @Test
    fun bothChangedIsAConflictNotAnOverwrite() {
        val local = local("save", T1)
        val snap = snapshotOf(local, remote(4, T1))
        local.writeText("local progress")
        local.setLastModified(T2)
        assertEquals(SyncAction.CONFLICT, syncAction(local, remote(12, T3), snap))
    }

    @Test
    fun cloudHashChangeAloneIsAChange() {
        val local = local("save", T1)
        val snap = snapshotOf(local, remote(4, T1, hash = "a"))
        assertEquals(SyncAction.DOWNLOAD, syncAction(local, remote(4, T1, hash = "b"), snap))
    }

    @Test
    fun firstSyncNewerLocalIsUploaded() {
        assertEquals(SyncAction.UPLOAD, syncAction(local("local", T2), remote(9, T1), null))
    }

    @Test
    fun firstSyncNewerCloudIsDownloaded() {
        assertEquals(SyncAction.DOWNLOAD, syncAction(local("local", T1), remote(9, T2), null))
    }

    @Test
    fun firstSyncSameSizeAndTimeIsAdopted() {
        assertEquals(SyncAction.ADOPT, syncAction(local("save", T1), remote(4, T1), null))
    }

    @Test
    fun firstSyncMatchingMd5IsAdoptedWhateverTheTimes() {
        val local = local("save", T1)
        assertEquals(SyncAction.ADOPT, syncAction(local, remote(4, T2, hash = local.calculateMd5()), null))
    }

    /** Pins current behaviour: Dropbox and OneDrive hashes are not MD5, so identical files look different. */
    @Test
    fun firstSyncNonMd5HashMakesIdenticalFilesLookDifferent() {
        val local = local("save", T1)
        assertEquals(SyncAction.DOWNLOAD, syncAction(local, remote(4, T2, hash = "dropbox-content-hash"), null))
    }

    /** Pins current behaviour: different sizes with equal times are adopted without a transfer. */
    @Test
    fun firstSyncDifferentSizeSameTimeIsAdopted() {
        assertEquals(SyncAction.ADOPT, syncAction(local("save", T1), remote(99, T1), null))
    }

    private companion object {
        const val T1 = 1_700_000_000_000L
        const val T2 = 1_700_000_100_000L
        const val T3 = 1_700_000_200_000L
    }
}
