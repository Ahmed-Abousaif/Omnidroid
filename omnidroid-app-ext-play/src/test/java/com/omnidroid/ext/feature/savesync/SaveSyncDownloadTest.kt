package com.omnidroid.ext.feature.savesync

import android.app.Activity
import com.omnidroid.lib.savesync.CloudSaveFolder
import com.omnidroid.lib.savesync.RemoteSaveFile
import com.omnidroid.lib.savesync.SaveSyncRequest
import com.omnidroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/** A download replaces a save only once the whole cloud copy is on disk. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class SaveSyncDownloadTest {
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
    fun cutShortDownloadKeepsTheOldSave() {
        localSave("game.srm", "old save", T1)
        cloud.put("game.srm", "old save", T1)
        sync()
        cloud.put("game.srm", "new progress", T2)
        cloud.write = { text, dest -> dest.writeText(text.take(5)) }

        val result = sync()

        assertEquals("old save", File(saves, "game.srm").readText())
        assertEquals(listOf("game.srm"), saves.list()!!.toList())
        assertFalse(result.success)
    }

    @Test
    fun failedFirstDownloadIsNeitherKeptNorUploaded() {
        cloud.put("psx/game.srm", "cloud save", T1)
        cloud.write = { text, dest ->
            dest.writeText(text.take(5))
            throw IOException("connection reset")
        }

        assertFalse(sync().success)
        assertEquals(emptyList<String>(), File(saves, "psx").list()!!.toList())

        cloud.write = { text, dest -> dest.writeText(text) }
        sync()

        assertEquals("cloud save", File(saves, "psx/game.srm").readText())
        assertEquals("cloud save", cloud.text("psx/game.srm"))
    }

    @Test
    fun completeDownloadReplacesTheSaveWithTheCloudTime() {
        localSave("game.srm", "old save", T1)
        cloud.put("game.srm", "old save", T1)
        sync()
        cloud.put("game.srm", "new progress", T2)
        var saveWhileDownloading = ""
        cloud.write = { text, dest ->
            dest.writeText(text)
            saveWhileDownloading = File(saves, "game.srm").readText()
        }

        sync()

        assertEquals("old save", saveWhileDownloading)
        assertEquals("new progress", File(saves, "game.srm").readText())
        assertEquals(T2, File(saves, "game.srm").lastModified())
        assertEquals(listOf("game.srm"), saves.list()!!.toList())
    }

    @Test
    fun saveChangedDuringTheDownloadIsKept() {
        localSave("game.srm", "old save", T1)
        cloud.put("game.srm", "old save", T1)
        sync()
        cloud.put("game.srm", "new progress", T2)
        cloud.write = { text, dest ->
            dest.writeText(text)
            localSave("game.srm", "saved in game", T3)
        }

        val result = sync()

        assertEquals("saved in game", File(saves, "game.srm").readText())
        assertEquals(listOf("game.srm"), saves.list()!!.toList())
        assertFalse(result.success)
    }

    @Test
    fun leftoverPartFileIsNotUploaded() {
        localSave(".cloud-download.part", "half a save", T1)
        localSave("game.srm", "save", T1)

        sync()

        assertEquals(setOf("saves/game.srm"), cloud.files.keys)
    }

    @Test
    fun leftoverPartFileIsNeverSwappedIn() {
        localSave("game.srm", "old save", T1)
        cloud.put("game.srm", "old save", T1)
        sync()
        cloud.put("game.srm", "new progress", T2)
        localSave(".cloud-download.part", "stale bytes!", T1)
        // Like Google Drive's download when it can't get a token: it returns without writing.
        cloud.write = { _, _ -> }

        val result = sync()

        assertEquals("old save", File(saves, "game.srm").readText())
        assertEquals(listOf("game.srm"), saves.list()!!.toList())
        assertFalse(result.success)
    }

    private class FakeCloud : CloudSaveProvider {
        val files = linkedMapOf<String, Pair<String, Long>>()
        var write: (String, File) -> Unit = { text, dest -> dest.writeText(text) }

        fun put(
            path: String,
            text: String,
            mtime: Long,
        ) {
            files["saves/$path"] = text to mtime
        }

        fun text(path: String) = files["saves/$path"]?.first

        override val id = "fake"
        override val displayName = "Fake"

        override fun isConfigured() = true

        override fun getAccountLabel() = ""

        override fun getSignInActivity(): Class<out Activity>? = null

        override fun signOut() = Unit

        override fun listRemote(folder: CloudSaveFolder) =
            files.filterKeys { it.startsWith("${folder.remoteName}/") }.map { (key, file) -> remote(key, file) }

        override fun upload(
            folder: CloudSaveFolder,
            localFile: File,
            relativePath: String,
            existing: RemoteSaveFile?,
        ): RemoteSaveFile {
            val key = "${folder.remoteName}/$relativePath"
            files[key] = localFile.readText() to localFile.lastModified()
            return remote(key, files.getValue(key))
        }

        override fun download(
            remote: RemoteSaveFile,
            dest: File,
        ) {
            dest.parentFile?.mkdirs()
            write(files.getValue(remote.id).first, dest)
            dest.setLastModified(remote.modifiedTime)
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
        const val T3 = 1_700_000_200_000L
    }
}
