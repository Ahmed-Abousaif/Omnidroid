package com.omnidroid.lib.library

import com.omnidroid.lib.library.scan.ByteArraySource
import com.omnidroid.lib.library.scan.CiaContent
import com.omnidroid.lib.library.scan.CiaFixtures
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ThreeDsTitlesTest {
    @get:Rule val temporary = TemporaryFolder()

    private val saves get() = temporary.root
    private val zeros = "00000000000000000000000000000000"

    @Test
    fun updateLandsWhereAzaharLooksForIt() {
        val bytes = CiaFixtures.update(version = 2080)
        val installed = ThreeDsTitles.install(ByteArraySource(bytes), saves)

        assertEquals(ThreeDsTitles.Installed(CiaFixtures.UPDATE_ID, 2080), installed)
        val content = File(saves, "Azahar/sdmc/Nintendo 3DS/$zeros/$zeros/title/0004000e/00055d00/content")
        val info = CiaContent.read(ByteArraySource(bytes))!!
        assertArrayEquals(
            bytes.copyOfRange(info.tmdOffset.toInt(), (info.tmdOffset + info.tmdSize).toInt()),
            File(content, "00000000.tmd").readBytes(),
        )
        assertArrayEquals(
            CiaFixtures.ncch(programId = CiaFixtures.UPDATE_ID, productCode = "CTR-U-EKJE"),
            File(content, "00000010.app").readBytes(),
        )
        assertTrue(File(saves, "Azahar/nand/dbs/ticket.db/0004000E00055D00.0123456789ABCDEF.tik").isFile)
        assertEquals(installed, ThreeDsTitles.installed(saves, CiaFixtures.UPDATE_ID))
    }

    @Test
    fun dlcContentsGoToTheSubfolderAndSkipMissingOnes() {
        ThreeDsTitles.install(ByteArraySource(CiaFixtures.dlc()), saves)
        val content = File(saves, "Azahar/sdmc/Nintendo 3DS/$zeros/$zeros/title/0004008c/00055d00/content")
        assertTrue(File(content, "00000000.tmd").isFile)
        val apps = File(content, "00000000").list()!!.sorted()
        assertEquals(listOf("00000000.app", "00000001.app", "00000003.app"), apps)
        assertArrayEquals(ByteArray(0x80) { 4 }, File(content, "00000000/00000003.app").readBytes())
    }

    @Test
    fun reinstallingReplacesTheOldVersion() {
        ThreeDsTitles.install(ByteArraySource(CiaFixtures.update(version = 1040)), saves)
        ThreeDsTitles.install(ByteArraySource(CiaFixtures.update(version = 2080)), saves)
        assertEquals(2080, ThreeDsTitles.installed(saves, CiaFixtures.UPDATE_ID)?.version)
        val parent = ThreeDsTitles.titleFolder(saves, CiaFixtures.UPDATE_ID).parentFile!!
        assertEquals(listOf("00055d00"), parent.list()!!.toList())
    }

    @Test
    fun uninstallRemovesTheTitleAndItsTicket() {
        ThreeDsTitles.install(ByteArraySource(CiaFixtures.update()), saves)
        ThreeDsTitles.uninstall(saves, CiaFixtures.UPDATE_ID)
        assertNull(ThreeDsTitles.installed(saves, CiaFixtures.UPDATE_ID))
        assertFalse(ThreeDsTitles.ticketFolder(saves).list()!!.any())
    }

    @Test
    fun gamesAndEncryptedCiasAreNotInstalled() {
        val game = runCatching { ThreeDsTitles.install(ByteArraySource(CiaFixtures.game()), saves) }
        assertTrue(game.exceptionOrNull() is ThreeDsTitles.InstallException)
        val encrypted =
            CiaFixtures.cia(
                CiaFixtures.UPDATE_ID,
                listOf(CiaFixtures.Content(1, 0, CiaFixtures.ncch(), type = CiaContent.TYPE_ENCRYPTED)),
            )
        assertTrue(
            runCatching {
                ThreeDsTitles.install(ByteArraySource(encrypted), saves)
            }.exceptionOrNull() is ThreeDsTitles.InstallException,
        )
        assertNull(ThreeDsTitles.installed(saves, CiaFixtures.UPDATE_ID))
    }

    @Test
    fun backupsCanSkipInstalledUpdatesAndDlc() {
        ThreeDsTitles.install(ByteArraySource(CiaFixtures.update()), saves)
        ThreeDsTitles.install(ByteArraySource(CiaFixtures.dlc()), saves)
        val folders = ThreeDsTitles.addonFolders().map { File(saves, it) }
        assertEquals(2, folders.size)
        assertTrue(folders.all { it.isDirectory })
        assertTrue(ThreeDsTitles.titleFolder(saves, CiaFixtures.UPDATE_ID).startsWith(folders[0]))
        assertTrue(ThreeDsTitles.titleFolder(saves, CiaFixtures.DLC_ID).startsWith(folders[1]))
    }

    @Test
    fun addonsShareTheGamesLowTitleId() {
        assertEquals(listOf(CiaFixtures.UPDATE_ID, CiaFixtures.DLC_ID), ThreeDsTitles.addonIds(CiaFixtures.GAME_ID))
    }
}
