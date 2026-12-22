package com.omnidroid.lib.backend.ps3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class Ps3FilesTest {
    @get:Rule val temporary = TemporaryFolder()

    private val filesDir: File get() = temporary.root

    private val contentId = "UP0001-NPUB30162_00-0000000000000001"

    @Test
    fun recognizesContentIds() {
        assertTrue(Ps3Files.isContentId(contentId))
        assertTrue(Ps3Files.isContentId("EP9000-BCES00001_00-ABCDEF0123456789"))
        assertFalse(Ps3Files.isContentId("NPUB30162"))
        assertFalse(Ps3Files.isContentId("license"))
        assertEquals(contentId, Ps3Files.findContentId("$contentId (1).rap"))
        assertEquals(contentId, Ps3Files.findContentId("${contentId.lowercase()}.RAP"))
        assertNull(Ps3Files.findContentId("game license.rap"))
    }

    @Test
    fun licenseIsSavedUnderItsContentIdWithLowercaseExtension() {
        assertEquals(
            Ps3Files.Check.Valid("$contentId.rap"),
            Ps3Files.checkLicense("$contentId.RAP", ByteArray(16)),
        )
        assertEquals(
            Ps3Files.Check.Valid("$contentId.rap"),
            Ps3Files.checkLicense("$contentId (2).rap", ByteArray(16)),
        )
    }

    @Test
    fun licenseWithoutContentIdIsKeptWithAWarning() {
        assertEquals(
            Ps3Files.Check.Valid("my game.rap", Ps3Files.Warning.RAP_NAME_NOT_CONTENT_ID),
            Ps3Files.checkLicense("my game.RAP", ByteArray(16)),
        )
    }

    @Test
    fun licenseMustBeSixteenBytes() {
        val wrongSize = Ps3Files.Check.Invalid(Ps3Files.Reason.RAP_SIZE)
        assertEquals(wrongSize, Ps3Files.checkLicense("$contentId.rap", ByteArray(15)))
        assertEquals(wrongSize, Ps3Files.checkLicense("$contentId.rap", ByteArray(17)))
    }

    @Test
    fun discKeyAcceptsBinaryAndHexForms() {
        assertEquals(Ps3Files.Check.Valid("Game.key"), Ps3Files.checkDiscKey("Game.key", ByteArray(16)))
        val hex = "0123456789abcdefABCDEF0123456789".toByteArray()
        assertEquals(Ps3Files.Check.Valid("Game.dkey"), Ps3Files.checkDiscKey("Game.dkey", hex))
        assertEquals(Ps3Files.Check.Valid("Game.dkey"), Ps3Files.checkDiscKey("Game.dkey", hex + "\r\n".toByteArray()))
        // A hex key picked as .key is saved as .dkey: the engine reads it by content, not extension.
        assertEquals(Ps3Files.Check.Valid("Game.dkey"), Ps3Files.checkDiscKey("Game.key", hex))
    }

    @Test
    fun discKeyRejectsOtherContent() {
        val invalid = Ps3Files.Check.Invalid(Ps3Files.Reason.DISC_KEY_FORMAT)
        assertEquals(invalid, Ps3Files.checkDiscKey("Game.dkey", "not a key at all, really not one".toByteArray()))
        assertEquals(invalid, Ps3Files.checkDiscKey("Game.dkey", ByteArray(20)))
        assertEquals(invalid, Ps3Files.checkDiscKey("Game.dkey", "0123456789abcdef0123456789abcdef00".toByteArray()))
        assertEquals(invalid, Ps3Files.checkDiscKey("Game.dkey", ByteArray(0)))
    }

    @Test
    fun discKeyForAKnownIsoIsNamedAfterIt() {
        assertEquals(
            Ps3Files.Check.Valid("My Game (USA).key"),
            Ps3Files.checkDiscKey("download.key", ByteArray(16), isoBaseName = "My Game (USA)"),
        )
    }

    @Test
    fun parsesFirmwareVersion() {
        assertEquals("4.91", Ps3Files.parseFirmwareVersion("release:04.9100:\nbuild:12345\n"))
        assertEquals("4.90", Ps3Files.parseFirmwareVersion("release:04.9000:"))
        assertNull(Ps3Files.parseFirmwareVersion("nothing here"))
        File(filesDir, "ps3/config/dev_flash/vsh/etc").mkdirs()
        File(filesDir, "ps3/config/dev_flash/vsh/etc/version.txt").writeText("release:04.9200:")
        assertEquals("4.92", Ps3Files.firmwareVersion(filesDir))
    }

    @Test
    fun readsNpdrmBlockOfASelf() {
        val local = self(contentId, license = 2)
        assertEquals(Ps3Files.Npdrm(contentId, 2), Ps3Files.readNpdrm(local))
        assertTrue(Ps3Files.readNpdrm(local)!!.needsLicense)
        assertTrue(Ps3Files.readNpdrm(self(contentId, license = 1))!!.needsLicense)
        assertFalse(Ps3Files.readNpdrm(self(contentId, license = 3))!!.needsLicense)
    }

    @Test
    fun ignoresDiscSelfsAndElfs() {
        val disc = ByteArray(0x400).also { "SCE".toByteArray().copyInto(it) }
        assertNull(Ps3Files.readNpdrm(disc))
        val elf = self(contentId, 2)
        "\u007FELF".toByteArray().copyInto(elf)
        assertNull(Ps3Files.readNpdrm(elf))
        assertNull(Ps3Files.readNpdrm(ByteArray(2)))
    }

    @Test
    fun diagnosesIsoWithoutKey() {
        assertEquals(
            Ps3Files.BootProblem.MissingDiscKey("My Game"),
            Ps3Files.diagnoseBootFailure(filesDir, "My Game.iso", null),
        )
    }

    @Test
    fun diagnosesIsoWhoseKeyDidNotWork() {
        Ps3Files.discKeyDir(filesDir).mkdirs()
        File(Ps3Files.discKeyDir(filesDir), "My Game.dkey").writeText("0".repeat(32))
        assertEquals(
            Ps3Files.BootProblem.WrongDiscKey("My Game", "My Game.dkey"),
            Ps3Files.diagnoseBootFailure(filesDir, "My Game.ISO", null),
        )
    }

    @Test
    fun diagnosesMissingLicense() {
        val eboot = self(contentId, license = 2)
        assertEquals(
            Ps3Files.BootProblem.MissingLicense(contentId),
            Ps3Files.diagnoseBootFailure(filesDir, "PARAM.SFO", eboot),
        )
        Ps3Files.licenseDir(filesDir).mkdirs()
        File(Ps3Files.licenseDir(filesDir), "$contentId.rap").writeBytes(ByteArray(16))
        assertNull(Ps3Files.diagnoseBootFailure(filesDir, "PARAM.SFO", eboot))
    }

    @Test
    fun noDiagnosisForFreeOrDiscGames() {
        assertNull(Ps3Files.diagnoseBootFailure(filesDir, "PARAM.SFO", self(contentId, license = 3)))
        assertNull(Ps3Files.diagnoseBootFailure(filesDir, "PARAM.SFO", null))
    }

    @Test
    fun listsOnlyImportedLicensesAndKeys() {
        Ps3Files.licenseDir(filesDir).mkdirs()
        Ps3Files.discKeyDir(filesDir).mkdirs()
        File(Ps3Files.licenseDir(filesDir), "$contentId.rap").writeBytes(ByteArray(16))
        File(Ps3Files.licenseDir(filesDir), "$contentId.edat").writeBytes(ByteArray(16))
        File(Ps3Files.discKeyDir(filesDir), "B.key").writeBytes(ByteArray(16))
        File(Ps3Files.discKeyDir(filesDir), "a.dkey").writeText("0".repeat(32))
        File(Ps3Files.discKeyDir(filesDir), "notes.txt").writeText("")
        assertEquals(listOf("$contentId.rap"), Ps3Files.licenses(filesDir).map { it.name })
        assertEquals(listOf("a.dkey", "B.key"), Ps3Files.discKeys(filesDir).map { it.name })
    }

    @Test
    fun removesOnlyFilesInsideTheirFolder() {
        Ps3Files.discKeyDir(filesDir).mkdirs()
        val key = File(Ps3Files.discKeyDir(filesDir), "a.dkey").apply { writeText("0".repeat(32)) }
        val outside = File(filesDir, "a.dkey").apply { writeText("0".repeat(32)) }
        assertFalse(Ps3Files.remove(filesDir, Ps3Files.ImportedFile(Ps3Files.Kind.DISC_KEY, outside)))
        assertTrue(outside.exists())
        assertFalse(Ps3Files.remove(filesDir, Ps3Files.ImportedFile(Ps3Files.Kind.LICENSE, key)))
        assertTrue(Ps3Files.remove(filesDir, Ps3Files.ImportedFile(Ps3Files.Kind.DISC_KEY, key)))
        assertFalse(key.exists())
    }

    @Test
    fun kindComesFromTheExtension() {
        assertEquals(Ps3Files.Kind.LICENSE, Ps3Files.kindOf("x.RAP"))
        assertEquals(Ps3Files.Kind.DISC_KEY, Ps3Files.kindOf("x.dkey"))
        assertEquals(Ps3Files.Kind.DISC_KEY, Ps3Files.kindOf("x.Key"))
        assertNull(Ps3Files.kindOf("x.pkg"))
        assertNull(Ps3Files.kindOf("rap"))
    }

    /** A minimal SELF header with an NPDRM control block placed where real EBOOTs have it. */
    private fun self(
        contentId: String,
        license: Int,
    ): ByteArray {
        val bytes = ByteArray(0x800)
        "SCE".toByteArray().copyInto(bytes)
        val npd = 0x2F0
        "NPD".toByteArray().copyInto(bytes, npd)
        bytes[npd + 7] = 1 // version
        bytes[npd + 11] = license.toByte()
        bytes[npd + 15] = 1 // type
        contentId.toByteArray().copyInto(bytes, npd + 16)
        return bytes
    }
}
