package com.omnidroid.ext.feature.savesync

import android.app.Activity
import com.omnidroid.lib.savesync.CloudSaveFolder
import com.omnidroid.lib.savesync.RemoteSaveFile
import com.omnidroid.lib.savesync.SaveSyncRequest
import com.omnidroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/** A file that fails to sync is left for the next sync; the others still sync and are recorded. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class SaveSyncFailureTest {
    private val directories = DirectoriesManager(RuntimeEnvironment.getApplication())
    private val saves = directories.getSavesDirectory()
    private val cloud = FakeCloud()
    private val engine = SaveSyncManagerImpl(RuntimeEnvironment.getApplication(), directories, listOf(cloud))

    private fun sync() = runBlocking { engine.sync(SaveSyncRequest()).providerResults.single() }

    private fun localSave(
        path: String,
        text: String,
        mtime: Long,
    ) = File(saves, path).apply {
        writeText(text)
        setLastModified(mtime)
    }

    @Test
    fun oneFailedFileDoesNotStopTheRestOrCauseAConflict() {
        listOf("a.srm", "b.srm", "c.srm", "d.srm").forEach {
            cloud.put(it, "first", T1)
            localSave(it, "first", T1)
        }
        sync()
        cloud.put("a.srm", "cloud progress", T2)
        cloud.put("b.srm", "cloud progress", T2)
        localSave("c.srm", "local progress", T2)
        localSave("d.srm", "local progress", T2)
        cloud.failing += setOf("saves/a.srm", "saves/c.srm")

        val first = sync()

        assertEquals(listOf("download saves/b.srm", "upload saves/d.srm"), cloud.transfers)
        assertFalse(first.success)
        assertEquals("saves/a.srm failed", first.error)

        cloud.failing.clear()
        cloud.transfers.clear()
        val second = sync()

        assertTrue(second.success)
        assertEquals(listOf("download saves/a.srm", "upload saves/c.srm"), cloud.transfers)
        assertTrue(engine.getConflicts().isEmpty())
        assertEquals(listOf("a.srm", "b.srm", "c.srm", "d.srm"), saves.list()!!.sorted())
    }

    @Test
    fun folderThatCannotBeListedIsSkippedAndTheOthersStillSync() {
        cloud.put("game.srm", "cloud save", T1)
        File(directories.getProfileDirectory(), "profile.json").writeText("local profile")
        cloud.failing += CloudSaveFolder.PROFILE.remoteName

        val result = sync()

        assertEquals("cloud save", File(saves, "game.srm").readText())
        assertEquals(setOf("saves/game.srm"), cloud.files.keys)
        assertFalse(result.success)
    }

    private class FakeCloud : CloudSaveProvider {
        val files = linkedMapOf<String, Pair<String, Long>>()
        val failing = mutableSetOf<String>()
        val transfers = mutableListOf<String>()

        fun put(
            path: String,
            text: String,
            mtime: Long,
        ) {
            files["saves/$path"] = text to mtime
        }

        override val id = "fake"
        override val displayName = "Fake"

        override fun isConfigured() = true

        override fun getAccountLabel() = ""

        override fun getSignInActivity(): Class<out Activity>? = null

        override fun signOut() = Unit

        override fun listRemote(folder: CloudSaveFolder): List<RemoteSaveFile> {
            if (folder.remoteName in failing) throw IOException("${folder.remoteName} failed")
            return files.filterKeys { it.startsWith("${folder.remoteName}/") }.map { (key, file) -> remote(key, file) }
        }

        override fun upload(
            folder: CloudSaveFolder,
            localFile: File,
            relativePath: String,
            existing: RemoteSaveFile?,
        ): RemoteSaveFile {
            val key = "${folder.remoteName}/$relativePath"
            if (key in failing) throw IOException("$key failed")
            files[key] = localFile.readText() to localFile.lastModified()
            transfers += "upload $key"
            return remote(key, files.getValue(key))
        }

        override fun download(
            remote: RemoteSaveFile,
            dest: File,
        ) {
            if (remote.id in failing) throw IOException("${remote.id} failed")
            dest.parentFile?.mkdirs()
            dest.writeText(files.getValue(remote.id).first)
            dest.setLastModified(remote.modifiedTime)
            transfers += "download ${remote.id}"
        }

        override fun computeRemoteUsage() = RemoteUsage(0, files.size)

        private fun remote(
            key: String,
            file: Pair<String, Long>,
        ) = RemoteSaveFile(key, key.substringAfter('/'), file.first.length.toLong(), file.second)
    }

    private companion object {
        const val T1 = 1_700_000_000_000L
        const val T2 = 1_700_000_100_000L
    }
}
