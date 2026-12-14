package com.omnidroid.lib.core

import com.omnidroid.lib.library.CoreID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CoreChecksumsTest {
    @get:Rule val temporary = TemporaryFolder()

    /** Fails after a release bump until scripts/generate_core_checksums.py is run. */
    @Test
    fun shippedListCoversEveryCoreOfTheCurrentRelease() {
        val checksums = CoreChecksums.parse(File("src/main/assets/core-checksums.json").readText())
        assertEquals(GithubCoreDownloader.CORES_VERSION, checksums.version)
        CoreID.values().forEach { core ->
            assertNotNull("${core.coreName} is missing", checksums.find("arm64-v8a", core.libretroFileName))
        }
    }

    @Test
    fun blobIdMatchesGit() {
        val file = temporary.newFile().apply { writeText("hello\n") }
        assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", CoreChecksums.gitBlobId(file))
    }
}
