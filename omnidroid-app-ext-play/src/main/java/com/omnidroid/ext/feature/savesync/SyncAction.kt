package com.omnidroid.ext.feature.savesync

import com.omnidroid.common.kotlin.calculateMd5
import com.omnidroid.lib.savesync.RemoteSaveFile
import com.omnidroid.lib.savesync.SnapshotEntry
import java.io.File

/** What a sync does with one save file. */
internal enum class SyncAction {
    NOTHING,
    DOWNLOAD,
    UPLOAD,

    /** Both sides already agree: only record them as the new snapshot. */
    ADOPT,

    /** Both sides changed since the last sync: keep both copies and let the user choose. */
    CONFLICT,
}

/**
 * Chooses the action for one file from its local copy, its cloud copy and the snapshot taken at the
 * last sync. Without a snapshot (first sync) and with differing copies, the newer one wins.
 */
internal fun syncAction(
    local: File?,
    remote: RemoteSaveFile?,
    snap: SnapshotEntry?,
): SyncAction {
    if (local == null) return if (remote != null) SyncAction.DOWNLOAD else SyncAction.NOTHING
    if (remote == null) return SyncAction.UPLOAD
    val localChanged = snap == null || !localMatches(local, snap)
    val remoteChanged = snap == null || !remoteMatches(remote, snap)
    return when {
        !localChanged && !remoteChanged -> SyncAction.NOTHING
        localChanged && !remoteChanged -> SyncAction.UPLOAD
        !localChanged && remoteChanged -> SyncAction.DOWNLOAD
        snap == null ->
            when {
                !areDifferent(local, remote) -> SyncAction.ADOPT
                remote.modifiedTime < local.lastModified() -> SyncAction.UPLOAD
                remote.modifiedTime > local.lastModified() -> SyncAction.DOWNLOAD
                else -> SyncAction.ADOPT
            }
        else -> SyncAction.CONFLICT
    }
}

private fun localMatches(
    local: File,
    snap: SnapshotEntry,
): Boolean {
    if (local.length() == snap.localSize && local.lastModified() == snap.localMtime) return true
    return local.calculateMd5() == snap.localMd5
}

private fun remoteMatches(
    remote: RemoteSaveFile,
    snap: SnapshotEntry,
): Boolean {
    if (remote.size != snap.remoteSize) return false
    if (remote.modifiedTime != snap.remoteMtime) return false
    if (remote.hash != null && snap.remoteHash != null) return remote.hash == snap.remoteHash
    return true
}

private fun areDifferent(
    local: File,
    remote: RemoteSaveFile,
): Boolean {
    if (remote.modifiedTime == local.lastModified() && remote.size == local.length()) return false
    if (remote.size != local.length()) return true
    return remote.hash != null && remote.hash != local.calculateMd5()
}
