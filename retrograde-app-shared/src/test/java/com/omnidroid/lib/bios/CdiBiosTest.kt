package com.omnidroid.lib.bios

import android.content.Context
import android.content.ContextWrapper
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.storage.DirectoriesManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class CdiBiosTest {
    @get:Rule val temporary = TemporaryFolder()
    private val context: Context get() =
        object : ContextWrapper(null) {
            override fun getFilesDir() = temporary.root
        }
    private val directories get() = DirectoriesManager(context)

    private fun missing(id: String): List<String> {
        val game =
            Game(
                fileName = "game",
                fileUri = "file:///game",
                title = "Game",
                systemId = id,
                developer = null,
                coverFrontUrl = null,
                lastIndexedAt = 0,
            )
        return BiosManager(directories).getMissingBiosFiles(GameSystem.findById(id).systemCoreConfigs.single(), game)
    }

    @Test fun oneMonoIBiosIsRequiredAndEachAlternativeCanSatisfyIt() {
        val dir = directories.getSystemDirectory()
        assertEquals(listOf("cdi220b.rom"), missing("cdi"))
        listOf("cdi220b.rom", "cdi200.rom", "cdi.rom", "cdimono1.zip", "cdibios.zip").forEach { name ->
            val file = File(dir, name)
            file.writeText("user firmware")
            assertTrue(missing("cdi").isEmpty())
            file.delete()
        }
        File(dir, "vmpega.rom").writeText("optional DVC")
        assertEquals(listOf("cdi220b.rom"), missing("cdi"))
        listOf(
            "CDI220B.ROM",
            "cdi200.rom",
            "CDI.ROM",
            "vmpega.rom",
        ).forEach { assertTrue(BiosManager.isKnownBiosName(it)) }
    }
}
