package com.omnidroid.lib.library.scan

import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DetectionRulesTest {
    @Test
    fun romHashMatchesTheBundledDatabase() {
        assertEquals(2321860806577408022L, ScanKeys.romHash("Tony Hawk's Pro Skater 4 (Europe).cue"))
    }

    @Test
    fun playstationSerialMatchesTheDatabaseForm() {
        assertEquals("SLUS-00594", ScanKeys.playstationSerial("BOOT = cdrom:\\SLUS_005.94;1"))
        assertEquals("SLPM-65002", ScanKeys.playstationSerial("SLPM-65002-0"))
    }

    @Test
    fun n64ByteSwapHashesToBigEndian() {
        val little = byteArrayOf(0x40, 0x12, 0x37, 0x80.toByte(), 0x11, 0x22, 0x33, 0x44)
        val big = byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40, 0x44, 0x33, 0x22, 0x11)
        val swapped = CartridgeHasher.hash(ByteArraySource(little), HashMode.N64)
        val raw = CartridgeHasher.hash(ByteArraySource(big), HashMode.RAW)
        assertEquals(raw, swapped)
    }

    @Test
    fun snesCopierHeaderIsSkipped() {
        val body = ByteArray(1024) { 0x11 }
        val headered = ByteArray(512) { 0x22 } + body
        assertEquals(
            CartridgeHasher.hash(ByteArraySource(body), HashMode.RAW),
            CartridgeHasher.hash(ByteArraySource(headered), HashMode.SNES),
        )
    }

    @Test
    fun playstationDiscIsIdentifiedFromSystemCnf() {
        val image = playstationImage("BOOT = cdrom:\\SLUS_005.94;1\n")
        val hit =
            DiscIdentifier.identify(
                DiscImages.userSectors(ByteArraySource(image), DiscImages.layout(ByteArraySource(image))),
            )
        assertEquals(SystemID.PSX, hit?.system)
        assertEquals("SLUS-00594", hit?.serial)
    }

    @Test
    fun boot2MarksPs2() {
        val image = playstationImage("BOOT2 = cdrom0:\\SLUS_200.02;1\n")
        val source = ByteArraySource(image)
        val hit = DiscIdentifier.identify(DiscImages.userSectors(source, DiscImages.layout(source)))
        assertEquals(SystemID.PS2, hit?.system)
        assertEquals("SLUS-20002", hit?.serial)
    }

    @Test
    fun compressedCsoIsDetectedAsPsp() {
        val image = ByteArray(17 * 2048)
        val pvd = 16 * 2048
        image[pvd] = 1
        "CD001".toByteArray().copyInto(image, pvd + 1)
        image[pvd + 6] = 1
        "PSP GAME".toByteArray().copyInto(image, pvd + 8)
        val cso = csoImage(image)

        val result = DetectionRules.identify(ScanInput("game.cso", cso.size.toLong(), null, { ByteArraySource(cso) }))

        assertEquals(SystemID.PSP, (result as Detection.Ready).system)
    }

    @Test
    fun compressedCsoIsDetectedAsPs2AndKeepsItsSerial() {
        val cso = csoImage(playstationImage("BOOT2 = cdrom0:\\SLUS_200.02;1\n"))

        val result = DetectionRules.identify(ScanInput("game.cso", cso.size.toLong(), null, { ByteArraySource(cso) }))

        val ready = result as Detection.Ready
        assertEquals(SystemID.PS2, ready.system)
        assertEquals("SLUS-20002", ready.key?.value)
    }

    @Test
    fun gamecubeMagicAndCode() {
        val header = ByteArray(0x20)
        header[0] = 'G'.code.toByte()
        header[1] = 'W'.code.toByte()
        header[2] = '7'.code.toByte()
        header[3] = 'P'.code.toByte()
        header[0x1C] = 0xC2.toByte()
        header[0x1D] = 0x33
        header[0x1E] = 0x9F.toByte()
        header[0x1F] = 0x3D
        val id = NintendoDisc.fromHeader(header)
        assertEquals(SystemID.GAMECUBE, id?.system)
        assertEquals("GW7P", id?.code)
    }

    @Test
    fun wiiMagic() {
        val header = ByteArray(0x20)
        header[0] = 'S'.code.toByte()
        header[1] = 'P'.code.toByte()
        header[2] = '3'.code.toByte()
        header[3] = 'E'.code.toByte()
        header[0x18] = 0x5D
        header[0x19] = 0x1C
        header[0x1A] = 0x9E.toByte()
        header[0x1B] = 0xA3.toByte()
        assertEquals(SystemID.WII, NintendoDisc.fromHeader(header)?.system)
    }

    @Test
    fun mipsElfIsPs2AndPowerPcNeedsAFolder() {
        val mips = elf(ElfHeader.MACHINE_MIPS)
        val ppc = elf(ElfHeader.MACHINE_PPC)
        val mipsResult =
            DetectionRules.identify(
                ScanInput("game.elf", mips.size.toLong(), null, { ByteArraySource(mips) }),
            )
        val ppcResult =
            DetectionRules.identify(
                ScanInput("game.elf", ppc.size.toLong(), "storage/wiiu/game.elf", {
                    ByteArraySource(ppc)
                }),
            )
        val ppcLoose =
            DetectionRules.identify(
                ScanInput("game.elf", ppc.size.toLong(), "storage/roms/game.elf", {
                    ByteArraySource(ppc)
                }),
            )
        assertEquals(SystemID.PS2, (mipsResult as Detection.Ready).system)
        assertEquals(SystemID.WII_U, (ppcResult as Detection.Ready).system)
        assertTrue(ppcLoose is Detection.Rejected)
    }

    @Test
    fun dolRequiresAConsoleFolder() {
        val bytes = ByteArray(16)
        val missing = DetectionRules.identify(ScanInput("game.dol", 16, "games/game.dol", { ByteArraySource(bytes) }))
        val hinted =
            DetectionRules.identify(
                ScanInput("game.dol", 16, "games/gamecube/game.dol", { ByteArraySource(bytes) }),
            )
        assertTrue(missing is Detection.Rejected)
        assertEquals(SystemID.GAMECUBE, (hinted as Detection.Ready).system)
    }

    @Test
    fun folderHintUsesWholeSegments() {
        assertEquals(SystemID.PSX, FolderHints.system("primary/Games/PS1/game.iso"))
        assertEquals(SystemID.GENESIS, FolderHints.system("primary/Genesis/game.nes"))
        assertNull(FolderHints.system("primary/roms/game.nes"))
    }

    @Test
    fun chdHeaderRejectsOtherVersions() {
        val header = ByteArray(64)
        "MComprHD".toByteArray().copyInto(header)
        header[12] = 0
        header[13] = 0
        header[14] = 0
        header[15] = 5
        header[56] = 0
        header[57] = 0
        header[58] = 0x80.toByte()
        header[59] = 0
        assertTrue(ChdHeader.isVersion5(ByteArraySource(header)))
        header[58] = 0x4C
        header[59] = 0x80.toByte()
        assertTrue(ChdHeader.isVersion5(ByteArraySource(header)))
        header[15] = 4
        assertTrue(!ChdHeader.isVersion5(ByteArraySource(header)))
    }

    @Test
    fun zipWithTwoRomsUsesTheEntryNamedLikeTheArchive() {
        val keep = "keep-me".toByteArray()
        val other = "other-dump".toByteArray()
        val zip =
            zipOf(
                "Pokemon - Emerald Version (U).gba" to keep,
                "1986 - Pokemon Emerald (U)(TrashMan).gba" to other,
            )
        val detection =
            DetectionRules.identify(
                ScanInput("Pokemon - Emerald Version (U).zip", zip.size.toLong(), null, { ByteArraySource(zip) }),
            )
        val ready = detection as Detection.Ready
        assertEquals(SystemID.GBA, ready.system)
        assertEquals(crc(keep), ready.key?.value)
        assertEquals("Pokemon - Emerald Version (U).gba", ready.archiveEntry)
    }

    @Test
    fun zipOfNdsReadsTheGameCode() {
        val rom = ByteArray(32)
        "ASME".toByteArray().copyInto(rom, 0x0C)
        val zip = zipOf("New Super Mario Bros. (USA).nds" to rom)
        val detection =
            DetectionRules.identify(
                ScanInput("New Super Mario Bros. (USA).zip", zip.size.toLong(), null, { ByteArraySource(zip) }),
            )
        val ready = detection as Detection.Ready
        assertEquals(SystemID.NDS, ready.system)
        assertEquals("ASME", ready.key?.value)
        assertEquals("New Super Mario Bros. (USA).nds", ready.archiveEntry)
    }

    @Test
    fun zipOfRvzReadsTheWiiHeader() {
        val rom = ByteArray(0xD8)
        "RVZ".toByteArray().copyInto(rom, 0)
        "RMGE".toByteArray().copyInto(rom, 0x58)
        rom[0x70] = 0x5D
        rom[0x71] = 0x1C
        rom[0x72] = 0x9E.toByte()
        rom[0x73] = 0xA3.toByte()
        val zip = zipOf("Super Paper Mario (USA).rvz" to rom)
        val detection =
            DetectionRules.identify(
                ScanInput("Super Paper Mario (USA).zip", zip.size.toLong(), null, { ByteArraySource(zip) }),
            )
        val ready = detection as Detection.Ready
        assertEquals(SystemID.WII, ready.system)
        assertEquals("RMGE", ready.key?.value)
    }

    @Test
    fun uniqueExtensionsAreScanned() {
        val scanned = GameSystem.getSupportedExtensions().map { it.lowercase() }.toSet()
        GameSystem.all().forEach { system ->
            system.uniqueExtensions.forEach { extension ->
                assertTrue(
                    "${system.id.dbname} .$extension is not scanned",
                    extension.lowercase() in scanned && LibraryFileFilter.accept("game.$extension", 1024),
                )
            }
        }
    }

    @Test
    fun headered7800AndPcEngineFilesIdentifyTheirSystem() {
        val rom = byteArrayOf(1, 2, 3, 4)
        val a78 =
            DetectionRules.identify(
                ScanInput("Donkey Kong.a78", rom.size.toLong(), null, { ByteArraySource(rom) }),
            )
        val pce =
            DetectionRules.identify(
                ScanInput("Bonk.pce", rom.size.toLong(), null, { ByteArraySource(rom) }),
            )
        assertEquals(SystemID.ATARI7800, (a78 as Detection.Ready).system)
        assertEquals(SystemID.PC_ENGINE, (pce as Detection.Ready).system)
    }

    @Test
    fun genesisHeaderMarksBinAsGenesis() {
        val rom = ByteArray(0x120)
        "SEGA GENESIS".toByteArray(StandardCharsets.US_ASCII).copyInto(rom, 0x100)
        val detection =
            DetectionRules.identify(
                ScanInput("The Lion King.bin", rom.size.toLong(), null, { ByteArraySource(rom) }),
            )
        assertEquals(SystemID.GENESIS, (detection as Detection.Ready).system)
    }

    @Test
    fun zipWithZeroCrcHashesTheEntry() {
        val payload = ByteArray(1024) { 0x42 }
        val zip = storedZip("game.gba", payload, crcValue = 0)
        val entries = ZipDirectory.read(ByteArraySource(zip))!!
        assertEquals("00000000", entries[0].crc)
        val detection =
            DetectionRules.identify(
                ScanInput("game.zip", zip.size.toLong(), null, { ByteArraySource(zip) }),
            )
        val ready = detection as Detection.Ready
        assertEquals(SystemID.GBA, ready.system)
        assertEquals(crc(payload), ready.key?.value)
    }

    @Test
    fun zipDominantEntryUsesTheCentralDirectoryCrc() {
        val payload = "hello".toByteArray()
        val zip = storedZip("game.nes", payload)
        val entries = ZipDirectory.read(ByteArraySource(zip))!!
        assertEquals(1, entries.size)
        assertEquals(crc(payload), entries[0].crc)
        val detection =
            DetectionRules.identify(
                ScanInput("game.zip", zip.size.toLong(), null, { ByteArraySource(zip) }),
            )
        val ready = detection as Detection.Ready
        assertEquals(SystemID.NES, ready.system)
        assertEquals(crc(payload), ready.key?.value)
    }

    @Test
    fun zipArcadeMultiEntryReturnsArcadeDetection() {
        val zip = zipOf("rom.1" to byteArrayOf(1, 2, 3), "rom.2" to byteArrayOf(4, 5, 6))
        val detection =
            DetectionRules.identify(
                ScanInput("double_dragon.zip", zip.size.toLong(), null, { ByteArraySource(zip) }),
            )
        assertTrue(detection is Detection.Arcade)
        val arcade = detection as Detection.Arcade
        assertEquals("double_dragon.zip", arcade.setName)
        assertEquals(2, arcade.memberCrcs.size)
    }

    @Test
    fun cueUsesTheHighDensityTrack() {
        val sheet =
            """
            FILE "track01.bin" BINARY
              TRACK 01 AUDIO
            REM HIGH-DENSITY AREA
            FILE "track02.bin" BINARY
              TRACK 02 MODE1/2352
            """.trimIndent()
        val bin = segaCdSector()
        val result =
            DetectionRules.identify(
                ScanInput(
                    name = "game.cue",
                    size = sheet.length.toLong(),
                    path = null,
                    open = { ByteArraySource(sheet.toByteArray()) },
                    openNamed = { name -> if (name == "track02.bin") ByteArraySource(bin) else null },
                ),
            )
        assertEquals(SystemID.SEGACD, (result as Detection.Ready).system)
    }

    @Test
    fun pcEngineCdCueUsesDataTrackAfterAudioInTheSameFile() {
        val sheet =
            """
            FILE "game.bin" BINARY
              TRACK 01 AUDIO
              INDEX 01 00:00:00
              TRACK 02 MODE1/2352
              INDEX 01 00:02:00
            """.trimIndent().toByteArray()
        val bin = ByteArray(152 * 2352)
        for (frame in 150..151) {
            bin.fill(0xff.toByte(), frame * 2352 + 1, frame * 2352 + 11)
            bin[frame * 2352 + 15] = 1
        }
        "PC Engine CD-ROM SYSTEM".toByteArray().copyInto(bin, 151 * 2352 + 16 + 32)

        val result =
            DetectionRules.identify(
                ScanInput(
                    "game.cue",
                    sheet.size.toLong(),
                    null,
                    { ByteArraySource(sheet) },
                    openNamed = { name -> if (name == "game.bin") ByteArraySource(bin) else null },
                ),
            ) as Detection.Ready
        assertEquals(SystemID.PC_ENGINE_CD, result.system)
        assertEquals(MetadataKey(MetadataKeyType.ROM_BASE, "game"), result.key)
    }

    @Test
    fun pcEngineCdChdUsesTheFirstDataTrack() {
        val header = ByteArray(124)
        "MComprHD".toByteArray().copyInto(header)
        header[15] = 5
        header[58] = 0x4c
        header[59] = 0x80.toByte()
        val sectors =
            object : ChdSectors {
                override val dreamcast = false
                override val firstDataTrackOffset = 3420

                override fun readUserSector(lba: Int) =
                    ByteArray(2048).also {
                        if (lba == firstDataTrackOffset + 1) {
                            "PC Engine CD-ROM SYSTEM".toByteArray().copyInto(it, 32)
                        }
                    }

                override fun close() = Unit
            }
        val result =
            DetectionRules.identify(
                ScanInput("game.chd", header.size.toLong(), null, { ByteArraySource(header) }, openChd = { sectors }),
            ) as Detection.Ready
        assertEquals(SystemID.PC_ENGINE_CD, result.system)
    }

    @Test
    fun cueWithDirectoryPathsAndBackslashesIsSanitized() {
        val sheet =
            """
            FILE "C:\Games\PSX\Tracks\game_track01.bin" BINARY
              TRACK 01 MODE2/2352
              INDEX 01 00:00:00
            """.trimIndent()
        val image = playstationImage("BOOT = cdrom:\\SLUS_005.94;1\n")
        val result =
            DetectionRules.identify(
                ScanInput(
                    name = "game.cue",
                    size = sheet.length.toLong(),
                    path = null,
                    open = { ByteArraySource(sheet.toByteArray()) },
                    openNamed = { name -> if (name == "game_track01.bin") ByteArraySource(image) else null },
                ),
            )
        val ready = result as Detection.Ready
        assertEquals(SystemID.PSX, ready.system)
        assertEquals("SLUS-00594", ready.key?.value)
    }

    @Test
    fun cueWithUnixPathIsSanitized() {
        val sheet =
            """
            FILE "./subfolder/nested/track.bin" BINARY
              TRACK 01 MODE1/2352
            """.trimIndent()
        val bin = segaCdSector()
        val result =
            DetectionRules.identify(
                ScanInput(
                    name = "game.cue",
                    size = sheet.length.toLong(),
                    path = null,
                    open = { ByteArraySource(sheet.toByteArray()) },
                    openNamed = { name -> if (name == "track.bin") ByteArraySource(bin) else null },
                ),
            )
        assertEquals(SystemID.SEGACD, (result as Detection.Ready).system)
    }

    @Test
    fun nrgFileIsRejected() {
        val bytes = ByteArray(64)
        val result = DetectionRules.identify(ScanInput("game.nrg", 64, null, { ByteArraySource(bytes) }))
        assertTrue(result is Detection.Rejected)
    }

    @Test
    fun deflateZipStreamsHeaderForDiscIdentification() {
        val psxIso = playstationImage("BOOT = cdrom:\\SLUS_005.94;1\n")
        val zip = zipOf("Final Fantasy VII (USA).iso" to psxIso)
        val result =
            DetectionRules.identify(
                ScanInput("Final Fantasy VII (USA).zip", zip.size.toLong(), null, { ByteArraySource(zip) }),
            )
        val ready = result as Detection.Ready
        assertEquals(SystemID.PSX, ready.system)
        assertEquals("SLUS-00594", ready.key?.value)
        assertEquals("Final Fantasy VII (USA).iso", ready.archiveEntry)
    }

    private fun csoImage(image: ByteArray): ByteArray {
        val blockSize = 2048
        val blockCount = image.size / blockSize
        val headerSize = 24
        val header = ByteArray(headerSize + (blockCount + 1) * 4)
        "CISO".toByteArray().copyInto(header)
        putLe32(header, 4, headerSize)
        putLe32(header, 8, image.size)
        putLe32(header, 16, blockSize)
        header[20] = 1

        val data = ByteArrayOutputStream()
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        try {
            repeat(blockCount) { block ->
                putLe32(header, headerSize + block * 4, header.size + data.size())
                deflater.reset()
                DeflaterOutputStream(data, deflater).use { it.write(image, block * blockSize, blockSize) }
            }
        } finally {
            deflater.end()
        }
        putLe32(header, headerSize + blockCount * 4, header.size + data.size())
        return header + data.toByteArray()
    }

    private fun playstationImage(config: String): ByteArray {
        val sectors = ByteArray(19 * 2048)
        val pvd = 16 * 2048
        sectors[pvd] = 1
        "CD001".toByteArray().copyInto(sectors, pvd + 1)
        "PLAYSTATION".toByteArray().copyInto(sectors, pvd + 8)
        val root = pvd + 156
        sectors[root] = 34
        putLe32(sectors, root + 2, 17)
        putLe32(sectors, root + 10, 2048)
        sectors[root + 32] = 1
        val directory = 17 * 2048
        val record = directory
        val name = "SYSTEM.CNF;1".toByteArray()
        sectors[record] = (33 + name.size).toByte()
        putLe32(sectors, record + 2, 18)
        putLe32(sectors, record + 10, config.length)
        sectors[record + 32] = name.size.toByte()
        name.copyInto(sectors, record + 33)
        config.toByteArray().copyInto(sectors, 18 * 2048)
        return sectors
    }

    private fun segaCdSector(): ByteArray {
        val sector = ByteArray(2352)
        sector[0] = 0
        repeat(10) { sector[1 + it] = 0xFF.toByte() }
        sector[11] = 0
        "SEGADISCSYSTEM".toByteArray().copyInto(sector, 16)
        "T-12345-00".toByteArray().copyInto(sector, 16 + 0x183)
        return sector
    }

    private fun elf(machine: Int): ByteArray {
        val bytes = ByteArray(20)
        bytes[0] = 0x7F
        bytes[1] = 'E'.code.toByte()
        bytes[2] = 'L'.code.toByte()
        bytes[3] = 'F'.code.toByte()
        bytes[4] = 1
        bytes[5] = 1
        bytes[18] = (machine and 0xFF).toByte()
        bytes[19] = ((machine shr 8) and 0xFF).toByte()
        return bytes
    }

    private fun storedZip(
        name: String,
        payload: ByteArray,
        crcValue: Int = crc(payload).toLong(16).toInt(),
    ): ByteArray {
        val nameBytes = name.toByteArray(StandardCharsets.UTF_8)
        val local = ByteArray(30 + nameBytes.size + payload.size)
        putLe32(local, 0, 0x04034b50)
        putLe32(local, 14, crcValue)
        putLe32(local, 18, payload.size)
        putLe32(local, 22, payload.size)
        local[26] = nameBytes.size.toByte()
        nameBytes.copyInto(local, 30)
        payload.copyInto(local, 30 + nameBytes.size)
        val central = ByteArray(46 + nameBytes.size)
        putLe32(central, 0, 0x02014b50)
        putLe32(central, 16, crcValue)
        putLe32(central, 20, payload.size)
        putLe32(central, 24, payload.size)
        central[28] = nameBytes.size.toByte()
        nameBytes.copyInto(central, 46)
        val eocd = ByteArray(22)
        putLe32(eocd, 0, 0x06054b50)
        eocd[8] = 1
        eocd[10] = 1
        putLe32(eocd, 12, central.size)
        putLe32(eocd, 16, local.size)
        return local + central + eocd
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, payload) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(payload)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun crc(bytes: ByteArray): String {
        val crc = CRC32()
        crc.update(bytes)
        return "%08X".format(crc.value)
    }

    private fun putLe32(
        bytes: ByteArray,
        offset: Int,
        value: Int,
    ) {
        bytes[offset] = value.toByte()
        bytes[offset + 1] = (value ushr 8).toByte()
        bytes[offset + 2] = (value ushr 16).toByte()
        bytes[offset + 3] = (value ushr 24).toByte()
    }

    @Test
    fun switchRomsAreIdentifiedByExtension() {
        val xciResult = DetectionRules.identify(ScanInput("SuperMarioOdyssey.xci", 1024, null, { null }))
        assertTrue(xciResult is Detection.Ready)
        assertEquals(SystemID.SWITCH, (xciResult as Detection.Ready).system)

        val nspResult = DetectionRules.identify(ScanInput("ZeldaTearsOfTheKingdom.nsp", 1024, null, { null }))
        assertTrue(nspResult is Detection.Ready)
        assertEquals(SystemID.SWITCH, (nspResult as Detection.Ready).system)

        val nsoResult = DetectionRules.identify(ScanInput("homebrew.nso", 1024, null, { null }))
        assertTrue(nsoResult is Detection.Ready)
        assertEquals(SystemID.SWITCH, (nsoResult as Detection.Ready).system)

        val ncaResult = DetectionRules.identify(ScanInput("archive.nca", 1024, null, { null }))
        assertTrue(ncaResult is Detection.Ready)
        assertEquals(SystemID.SWITCH, (ncaResult as Detection.Ready).system)
    }

    @Test
    fun switchSystemSettingsAndAspectAreConfigured() {
        val switchSystem = GameSystem.findById("switch")
        assertEquals(SystemID.SWITCH, switchSystem.id)
        assertEquals(16f / 9f, switchSystem.aspectRatio)
        assertTrue(switchSystem.supportedExtensions.contains("xci"))
        assertTrue(switchSystem.supportedExtensions.contains("nsp"))
        assertTrue(switchSystem.supportedExtensions.contains("nsz"))

        val coreConfig = switchSystem.systemCoreConfigs.first()
        assertEquals(com.omnidroid.lib.library.CoreID.SWITCH, coreConfig.coreID)
        assertEquals(setOf("arm64-v8a"), coreConfig.supportedOnlyArchitectures)
    }

    @Test
    fun sevenZipIsAcceptedByFilterAndIdentifiesCartridgeAndDiscEntries() {
        assertTrue(LibraryFileFilter.accept("Super Mario World.7z", 1024))

        val gbaPayload = "gba-rom".toByteArray()
        val gbaCrc = crc(gbaPayload)
        val cartridgeDetection =
            DetectionRules.identify(
                ScanInput(
                    name = "Pokemon - Emerald Version (U).7z",
                    size = 512L,
                    path = null,
                    open = { null },
                    openArchive = {
                        fakeArchiveReader(
                            "1986 - Pokemon Emerald (U)(TrashMan).gba" to "trash".toByteArray(),
                            "Pokemon - Emerald Version (U).gba" to gbaPayload,
                        )
                    },
                ),
            ) as Detection.Ready
        assertEquals(SystemID.GBA, cartridgeDetection.system)
        assertEquals(gbaCrc, cartridgeDetection.key?.value)
        assertEquals("Pokemon - Emerald Version (U).gba", cartridgeDetection.archiveEntry)

        val ndsRom = ByteArray(0x40)
        "NTRJ".toByteArray().copyInto(ndsRom, 0x0C)
        val ndsDetection =
            DetectionRules.identify(
                ScanInput(
                    name = "New Super Mario Bros. (USA).7z",
                    size = 512L,
                    path = null,
                    open = { null },
                    openArchive = {
                        fakeArchiveReader("nested/New Super Mario Bros. (USA).nds" to ndsRom)
                    },
                ),
            ) as Detection.Ready
        assertEquals(SystemID.NDS, ndsDetection.system)
        assertEquals("NTRJ", ndsDetection.key?.value)
        assertEquals("nested/New Super Mario Bros. (USA).nds", ndsDetection.archiveEntry)
    }

    @Test
    fun rarIsAcceptedByFilterAndIdentifiesEntries() {
        assertTrue(LibraryFileFilter.accept("Super Mario World.rar", 1024))
        assertTrue(LibraryFileFilter.accept("Super Mario World.RAR", 1024))

        val gbaPayload = "gba-rom".toByteArray()
        val detection =
            DetectionRules.identify(
                ScanInput(
                    name = "Pokemon - Emerald Version (U).rar",
                    size = 512L,
                    path = null,
                    open = { null },
                    openArchive = {
                        fakeArchiveReader("Pokemon - Emerald Version (U).gba" to gbaPayload)
                    },
                ),
            ) as Detection.Ready
        assertEquals(SystemID.GBA, detection.system)
        assertEquals(crc(gbaPayload), detection.key?.value)
        assertEquals("Pokemon - Emerald Version (U).gba", detection.archiveEntry)
    }

    @Test
    fun sevenZipRejectsEncryptedUnsupportedAndArcadeOnlyArchives() {
        val encrypted =
            DetectionRules.identify(
                ScanInput(
                    name = "encrypted.7z",
                    size = 512L,
                    path = null,
                    open = { null },
                    openArchive = {
                        fakeArchiveReaderWithFlags(
                            ArchiveScanEntry(
                                index = 0,
                                name = "Mario.nes",
                                size = 1024L,
                                crc = "12345678",
                                isDirectory = false,
                                isEncrypted = true,
                                isSupportedCoder = false,
                            ),
                        )
                    },
                ),
            )
        assertTrue(encrypted is Detection.Rejected)

        val unsupported =
            DetectionRules.identify(
                ScanInput(
                    name = "bcj.7z",
                    size = 512L,
                    path = null,
                    open = { null },
                    openArchive = {
                        fakeArchiveReaderWithFlags(
                            ArchiveScanEntry(
                                index = 0,
                                name = "Mario.nes",
                                size = 1024L,
                                crc = "12345678",
                                isDirectory = false,
                                isEncrypted = false,
                                isSupportedCoder = false,
                            ),
                        )
                    },
                ),
            )
        assertTrue(unsupported is Detection.Rejected)

        val arcadeOnly =
            DetectionRules.identify(
                ScanInput(
                    name = "ddragon.7z",
                    size = 512L,
                    path = null,
                    open = { null },
                    openArchive = {
                        fakeArchiveReader("rom.1" to byteArrayOf(1, 2, 3), "rom.2" to byteArrayOf(4, 5, 6))
                    },
                ),
            )
        assertTrue(arcadeOnly is Detection.Rejected)
    }

    private fun fakeArchiveReader(vararg items: Pair<String, ByteArray>): ArchiveReader {
        val entries =
            items.mapIndexed { idx, (name, bytes) ->
                ArchiveScanEntry(
                    index = idx,
                    name = name,
                    size = bytes.size.toLong(),
                    crc = crc(bytes),
                    isDirectory = false,
                    isEncrypted = false,
                    isSupportedCoder = true,
                )
            }
        val payloads = items.map { it.second }
        return object : ArchiveReader {
            override fun entries(): List<ArchiveScanEntry> = entries

            override fun openEntryHeader(
                index: Int,
                maxBytes: Long,
            ): RandomAccessBytes? = payloads.getOrNull(index)?.let { ByteArraySource(it) }

            override fun computeEntryCrc(
                index: Int,
                mode: HashMode,
            ): String? =
                payloads.getOrNull(index)?.let {
                    CartridgeHasher.hash(ByteArraySource(it), mode)
                }

            override fun close() = Unit
        }
    }

    private fun fakeArchiveReaderWithFlags(vararg entries: ArchiveScanEntry): ArchiveReader =
        object : ArchiveReader {
            override fun entries(): List<ArchiveScanEntry> = entries.toList()

            override fun openEntryHeader(
                index: Int,
                maxBytes: Long,
            ): RandomAccessBytes? = null

            override fun computeEntryCrc(
                index: Int,
                mode: HashMode,
            ): String? = null

            override fun close() = Unit
        }
}
