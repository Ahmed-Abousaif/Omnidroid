package com.omnidroid.ext.feature.savesync

import android.app.Activity
import com.omnidroid.lib.savesync.CloudSaveFolder
import com.omnidroid.lib.savesync.ProviderSyncStateStore
import com.omnidroid.lib.savesync.RemoteSaveFile
import com.omnidroid.lib.savesync.SaveSyncRequest
import com.omnidroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Cancelling the caller (Play anyway, Cancel) stops a sync before it touches any more files. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class SaveSyncStopTest {
    private val directories = DirectoriesManager(RuntimeEnvironment.getApplication())
    private val saves = directories.getSavesDirectory()
    private val cloud = FakeCloud()
    private val engine = SaveSyncManagerImpl(RuntimeEnvironment.getApplication(), directories, listOf(cloud))

    private fun localSave(
        path: String,
        text: String,
        mtime: Long,
    ) = File(saves, path).apply {
        writeText(text)
        setLastModified(mtime)
    }

    @Test
    fun cancelledSyncStopsAfterTheFileInProgress() {
        listOf("c.srm", "a.srm", "b.srm").forEach {
            cloud.put(it, "first", T1)
            localSave(it, "first", T1)
        }
        runBlocking { engine.sync(SaveSyncRequest()) }
        localSave("c.srm", "local progress", T2)
        cloud.put("a.srm", "cloud progress", T2)
        cloud.put("b.srm", "cloud progress", T2)
        cloud.transfers.clear()
        cloud.listed.clear()
        val downloading = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
        cloud.beforeDownload = {
            downloading.countDown()
            cancelled.await(5, TimeUnit.SECONDS)
        }

        runBlocking {
            val sync = launch(Dispatchers.IO) { engine.sync(SaveSyncRequest()) }
            assertTrue(downloading.await(5, TimeUnit.SECONDS))
            sync.cancel()
            cancelled.countDown()
            withTimeout(5_000) { sync.join() }
        }

        assertEquals(listOf("download saves/a.srm"), cloud.transfers)
        assertEquals(listOf("profile", "saves"), cloud.listed)
        assertEquals("cloud progress", File(saves, "a.srm").readText())
        assertEquals("first", File(saves, "b.srm").readText())
        assertNull(ProviderSyncStateStore(RuntimeEnvironment.getApplication()).getLastError(cloud.id))

        cloud.beforeDownload = {}
        cloud.transfers.clear()
        runBlocking { engine.sync(SaveSyncRequest()) }

        assertEquals(listOf("download saves/b.srm", "upload saves/c.srm"), cloud.transfers)
        assertTrue(engine.getConflicts().isEmpty())
    }

    @Test
    fun cancelledSyncStopsBetweenUploadsToo() {
        listOf("a.srm", "b.srm", "c.srm").forEach { localSave(it, "local progress", T1) }
        val uploading = CountDownLatch(1)
        val cancelled = CountDownLatch(1)
        cloud.beforeUpload = {
            uploading.countDown()
            cancelled.await(5, TimeUnit.SECONDS)
        }

        runBlocking {
            val sync = launch(Dispatchers.IO) { engine.sync(SaveSyncRequest()) }
            assertTrue(uploading.await(5, TimeUnit.SECONDS))
            sync.cancel()
            cancelled.countDown()
            withTimeout(5_000) { sync.join() }
        }
        assertEquals(1, cloud.transfers.size)

        runBlocking { engine.sync(SaveSyncRequest()) }
        assertEquals(setOf("saves/a.srm", "saves/b.srm", "saves/c.srm"), cloud.files.keys)
        assertEquals(3, cloud.transfers.size)
        assertTrue(engine.getConflicts().isEmpty())
    }

    @Test
    fun cancelledSyncDoesNotWaitForAnotherOneInProgress() {
        cloud.put("a.srm", "cloud save", T1)
        val downloading = CountDownLatch(1)
        val finish = CountDownLatch(1)
        cloud.beforeDownload = {
            downloading.countDown()
            finish.await(10, TimeUnit.SECONDS)
        }

        runBlocking {
            val background = launch(Dispatchers.IO) { engine.sync(SaveSyncRequest()) }
            assertTrue(downloading.await(5, TimeUnit.SECONDS))
            val preGame = launch(Dispatchers.IO) { engine.sync(SaveSyncRequest()) }
            delay(100)
            withTimeout(2_000) { preGame.cancelAndJoin() }
            assertTrue(background.isActive)
            finish.countDown()
            background.join()
        }

        assertEquals("cloud save", File(saves, "a.srm").readText())
        assertEquals(listOf("download saves/a.srm"), cloud.transfers)
    }

    private class FakeCloud : CloudSaveProvider {
        val files = linkedMapOf<String, Pair<String, Long>>()
        val listed = mutableListOf<String>()
        val transfers = mutableListOf<String>()
        var beforeDownload: () -> Unit = {}
        var beforeUpload: () -> Unit = {}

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
            listed += folder.remoteName
            return files.filterKeys { it.startsWith("${folder.remoteName}/") }.map { (key, file) -> remote(key, file) }
        }

        override fun upload(
            folder: CloudSaveFolder,
            localFile: File,
            relativePath: String,
            existing: RemoteSaveFile?,
        ): RemoteSaveFile {
            beforeUpload()
            val key = "${folder.remoteName}/$relativePath"
            files[key] = localFile.readText() to localFile.lastModified()
            transfers += "upload $key"
            return remote(key, files.getValue(key))
        }

        override fun download(
            remote: RemoteSaveFile,
            dest: File,
        ) {
            beforeDownload()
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
