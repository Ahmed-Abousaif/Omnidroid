package com.omnidroid.lib.backend.ps3

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import com.omnidroid.lib.R
import com.omnidroid.lib.backend.RequirementAction
import com.omnidroid.lib.backend.RequirementSeverity
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.SystemCoreConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class Ps3RequirementsTest {
    @get:Rule val temporary = TemporaryFolder()

    /** Resolves strings to their resource names so summaries can be checked without app resources. */
    private val context: Context by lazy {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val names =
            mapOf(
                R.string.requirement_installed to "installed",
                R.string.requirement_installed_version to "installed %s",
                R.string.requirement_ps3_firmware_missing to "firmware missing",
                R.string.requirement_ps3_not_needed to "not needed",
                R.string.requirement_ps3_installed_count to "installed: %d",
                R.string.requirement_ps3_imported_count to "imported: %d",
            )

        @Suppress("DEPRECATION")
        val resources =
            object : Resources(base.assets, base.resources.displayMetrics, base.resources.configuration) {
                override fun getString(id: Int) = names.getValue(id)

                override fun getString(
                    id: Int,
                    vararg formatArgs: Any?,
                ) = String.format(names.getValue(id), *formatArgs)
            }
        object : ContextWrapper(base) {
            override fun getFilesDir() = temporary.root

            override fun getResources() = resources
        }
    }

    private val items get() =
        Ps3BackendDescriptor().requirementsFor(SystemCoreConfig(CoreID.ARMSX3, hashMapOf())).items

    private fun item(id: String) = items.single { it.id == id }

    private fun status(id: String) = item(id).statusSummary!!.invoke(context)

    @Test
    fun firmwareIsTheOnlyRequiredItemAndTheOtherThreeAreSeparate() {
        assertEquals(listOf("ps3_firmware", "ps3_package", "ps3_license", "ps3_disc_key"), items.map { it.id })
        assertEquals(
            listOf(
                RequirementSeverity.REQUIRED,
                RequirementSeverity.OPTIONAL,
                RequirementSeverity.OPTIONAL,
                RequirementSeverity.OPTIONAL,
            ),
            items.map { it.severity },
        )
        val operations = items.map { (it.action as RequirementAction.BackendImport).operation }
        assertEquals(listOf("firmware", "package", "license", "disckey"), operations)
    }

    @Test
    fun packageTitleIsNotSharedWithVita() {
        assertNotEquals(R.string.requirement_install_content_title, item("ps3_package").title)
    }

    @Test
    fun optionalItemsAreNotFulfilledUntilSomethingIsAdded() {
        listOf("ps3_package", "ps3_license", "ps3_disc_key").forEach {
            assertFalse(it, item(it).isFulfilled(context))
            assertEquals(it, "not needed", status(it))
        }
    }

    @Test
    fun optionalItemsCountWhatWasAdded() {
        Ps3Files.licenseDir(temporary.root).mkdirs()
        File(Ps3Files.licenseDir(temporary.root), "UP0001-NPUB30162_00-0000000000000001.rap").writeBytes(ByteArray(16))
        File(Ps3Files.licenseDir(temporary.root), "UP0001-NPUB30163_00-0000000000000001.rap").writeBytes(ByteArray(16))
        Ps3Files.discKeyDir(temporary.root).mkdirs()
        File(Ps3Files.discKeyDir(temporary.root), "Game.dkey").writeText("0".repeat(32))
        File(Ps3Files.installedGamesDir(temporary.root), "NPUB30162").mkdirs()
        File(Ps3Files.installedGamesDir(temporary.root), "NPUB30162/PARAM.SFO").writeBytes(ByteArray(4))

        assertTrue(item("ps3_license").isFulfilled(context))
        assertEquals("imported: 2", status("ps3_license"))
        assertEquals("imported: 1", status("ps3_disc_key"))
        assertEquals("installed: 1", status("ps3_package"))
    }

    @Test
    fun firmwareShowsItsVersion() {
        assertFalse(item("ps3_firmware").isFulfilled(context))
        assertEquals("firmware missing", status("ps3_firmware"))
        val flash = File(temporary.root, "ps3/config/dev_flash/vsh")
        File(flash, "module").mkdirs()
        File(flash, "module/vsh.self").writeBytes(ByteArray(1))
        assertTrue(item("ps3_firmware").isFulfilled(context))
        assertEquals("installed", status("ps3_firmware"))
        File(flash, "etc").mkdirs()
        File(flash, "etc/version.txt").writeText("release:04.9100:")
        assertEquals("installed 4.91", status("ps3_firmware"))
    }

    @Test
    fun actionsForAGameAskForOneFileNamedForIt() {
        val key = Ps3BackendDescriptor.discKeyAction("My Game")
        assertEquals("My Game", key.target)
        assertFalse(key.allowsMultiple)
        assertTrue(Ps3BackendDescriptor.discKeyAction().allowsMultiple)
        val contentId = "UP0001-NPUB30162_00-0000000000000001"
        assertEquals(contentId, Ps3BackendDescriptor.licenseAction(contentId).target)
    }
}
