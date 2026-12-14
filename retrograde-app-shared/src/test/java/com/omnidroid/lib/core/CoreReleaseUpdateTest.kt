package com.omnidroid.lib.core

import android.content.ContextWrapper
import android.os.Build
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class CoreReleaseUpdateTest {
    @get:Rule val temporary = TemporaryFolder()
    private val core = CoreID.FCEUMM
    private val directories by lazy {
        DirectoriesManager(
            object : ContextWrapper(null) {
                override fun getFilesDir() = temporary.root
            },
        )
    }
    private val cores get() = directories.getCoresDirectory()

    private class FakeApi(
        private val content: ByteArray?,
    ) : CoreUpdater.CoreManagerApi {
        val urls = mutableListOf<String>()

        override suspend fun downloadFile(url: String): Response<ResponseBody> {
            urls += url
            return Response.success((content ?: throw IOException("offline")).toResponseBody())
        }

        override suspend fun downloadZip(url: String): Response<ResponseBody> = error("Unexpected archive download")
    }

    private fun install(
        release: String,
        content: ByteArray,
        coreID: CoreID = core,
    ) = File(cores, "$release/${coreID.libretroFileName}").apply {
        parentFile!!.mkdirs()
        writeBytes(content)
    }

    private fun checksumsFor(content: ByteArray): CoreChecksums {
        val file = temporary.newFile().apply { writeBytes(content) }
        val path = "${Build.SUPPORTED_ABIS.first()}/${core.libretroFileName}"
        val entry = CoreChecksums.Entry(CoreChecksums.gitBlobId(file), content.size.toLong())
        return CoreChecksums(GithubCoreDownloader.CORES_VERSION, mapOf(path to entry))
    }

    @Test
    fun unchangedCoreMovesToTheNewReleaseWithoutDownloading() =
        runBlocking {
            val content = byteArrayOf(1, 2, 3)
            val old = install("3.9.0", content)
            val api = FakeApi(null)

            val installed = GithubCoreDownloader(directories, api) { checksumsFor(content) }.retrieve(core)

            assertEquals(installed, GithubCoreDownloader.findCached(cores, core))
            assertArrayEquals(content, installed.readBytes())
            assertTrue(api.urls.isEmpty())
            assertFalse("An emptied release folder is removed", old.parentFile!!.exists())
        }

    @Test
    fun failedUpdateKeepsEveryInstalledCore() =
        runBlocking {
            val old = install("3.9.0", byteArrayOf(1, 2, 3))
            val other = install("3.9.0", byteArrayOf(9), CoreID.SNES9X)
            val downloader = GithubCoreDownloader(directories, FakeApi(null)) { checksumsFor(byteArrayOf(4, 5)) }

            assertTrue(runCatching { downloader.retrieve(core) }.isFailure)

            assertTrue("The previous core must still be playable offline", old.isFile)
            assertTrue(other.isFile)
            assertNull(GithubCoreDownloader.findCached(cores, core))
        }

    @Test
    fun changedCoreReplacesOnlyItsOwnOlderCopyAndReportsProgress() =
        runBlocking {
            val old = install("3.9.0", byteArrayOf(1, 2, 3))
            val other = install("3.9.0", byteArrayOf(9), CoreID.SNES9X)
            val content = ByteArray(100_000) { it.toByte() }
            val progress = mutableListOf<Pair<Long, Long>>()

            val installed =
                GithubCoreDownloader(directories, FakeApi(content)) { checksumsFor(content) }
                    .retrieve(core) { done, total -> progress += done to total }

            assertArrayEquals(content, installed.readBytes())
            assertFalse(old.exists())
            assertTrue("Cores that were not updated yet stay installed", other.isFile)
            assertEquals(100_000L to 100_000L, progress.last())
            assertTrue(cores.walkTopDown().none { it.name.endsWith(".part") })
        }

    @Test
    fun downloadThatDiffersFromThePublishedCoreIsRejected() =
        runBlocking {
            val old = install("3.9.0", byteArrayOf(1, 2, 3))
            val downloader =
                GithubCoreDownloader(directories, FakeApi(byteArrayOf(7, 7))) { checksumsFor(byteArrayOf(4, 5)) }

            assertTrue(runCatching { downloader.retrieve(core) }.isFailure)

            assertNull(GithubCoreDownloader.findCached(cores, core))
            assertTrue(old.isFile)
            assertTrue(cores.walkTopDown().none { it.name.endsWith(".part") })
        }

    @Test
    fun outdatedReleasesAreDeletedOnlyWhenAsked() {
        val old = install("3.9.0", byteArrayOf(1))
        val current = install(GithubCoreDownloader.CORES_VERSION, byteArrayOf(2))
        val pinned = install(GithubCoreDownloader.versionFor(CoreID.GEARSYSTEM), byteArrayOf(3), CoreID.GEARSYSTEM)

        GithubCoreDownloader.deleteOutdatedReleases(cores)

        assertFalse(old.exists())
        assertTrue(current.isFile)
        assertTrue(pinned.isFile)
    }
}
