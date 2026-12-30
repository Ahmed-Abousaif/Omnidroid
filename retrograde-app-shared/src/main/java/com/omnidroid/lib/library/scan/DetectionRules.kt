package com.omnidroid.lib.library.scan

import com.omnidroid.common.kotlin.ArchiveFormat
import com.omnidroid.lib.library.SystemID

data class ScanInput(
    val name: String,
    val size: Long,
    val path: String?,
    val open: () -> RandomAccessBytes?,
    val openNamed: (String) -> RandomAccessBytes? = { null },
    val openChd: ChdOpener? = null,
    val openNamedChd: (String) -> ChdOpener? = { null },
    val openArchive: ArchiveOpener? = null,
)

sealed class Detection {
    data class Ready(
        val system: SystemID,
        val key: MetadataKey?,
        val archiveEntry: String? = null,
        val title: String? = null,
        val cover: ByteArray? = null,
    ) : Detection()

    data class HashedBin(
        val crc: String,
        val archiveEntry: String? = null,
    ) : Detection()

    data class Arcade(
        val setName: String,
        val memberCrcs: List<String>,
    ) : Detection()

    data class Rejected(
        val reason: String,
    ) : Detection()
}

object DetectionRules {
    const val CIA_ENCRYPTED_REASON = "This CIA is encrypted. Decrypt it first."
    const val CIA_UPDATE_REASON = "3DS update: install it from its game's DLC & Updates tab"
    const val CIA_DLC_REASON = "3DS DLC: install it from its game's DLC & Updates tab"

    private const val BIN_HASH_LIMIT = 16L * 1024 * 1024

    private val cartridge =
        mapOf(
            "nes" to (SystemID.NES to HashMode.RAW),
            "fds" to (SystemID.NES to HashMode.RAW),
            "smc" to (SystemID.SNES to HashMode.SNES),
            "sfc" to (SystemID.SNES to HashMode.SNES),
            "fig" to (SystemID.SNES to HashMode.SNES),
            "swc" to (SystemID.SNES to HashMode.SNES),
            "bs" to (SystemID.SNES to HashMode.SNES),
            "sg" to (SystemID.SG1000 to HashMode.RAW),
            "mv" to (SystemID.SG1000 to HashMode.RAW),
            "sms" to (SystemID.SMS to HashMode.RAW),
            "gg" to (SystemID.GG to HashMode.RAW),
            "gb" to (SystemID.GB to HashMode.RAW),
            "gbc" to (SystemID.GBC to HashMode.RAW),
            "gba" to (SystemID.GBA to HashMode.RAW),
            "ngp" to (SystemID.NGP to HashMode.RAW),
            "ngc" to (SystemID.NGC to HashMode.RAW),
            "ws" to (SystemID.WS to HashMode.RAW),
            "wsc" to (SystemID.WSC to HashMode.RAW),
            "a26" to (SystemID.ATARI2600 to HashMode.RAW),
            "a78" to (SystemID.ATARI7800 to HashMode.RAW),
            "lnx" to (SystemID.LYNX to HashMode.RAW),
            "pce" to (SystemID.PC_ENGINE to HashMode.RAW),
            "gen" to (SystemID.GENESIS to HashMode.RAW),
            "md" to (SystemID.GENESIS to HashMode.RAW),
            "smd" to (SystemID.GENESIS to HashMode.SMD),
            "32x" to (SystemID.SEGA32X to HashMode.RAW),
            "n64" to (SystemID.N64 to HashMode.N64),
            "z64" to (SystemID.N64 to HashMode.N64),
            "v64" to (SystemID.N64 to HashMode.N64),
        )

    private val fileNameSystems =
        mapOf(
            "cdi" to SystemID.DREAMCAST,
            "gdi" to SystemID.DREAMCAST,
            "lst" to SystemID.DREAMCAST,
            "dosz" to SystemID.DOS,
            "wad" to SystemID.WII,
            "wud" to SystemID.WII_U,
            "wux" to SystemID.WII_U,
            "wua" to SystemID.WII_U,
            "rpx" to SystemID.WII_U,
            "irx" to SystemID.PS2,
            "xci" to SystemID.SWITCH,
            "nsp" to SystemID.SWITCH,
            "nsz" to SystemID.SWITCH,
            "nso" to SystemID.SWITCH,
            "nca" to SystemID.SWITCH,
            "vpk" to SystemID.PSVITA,
        )

    fun identify(
        input: ScanInput,
        beforeExpensiveHash: (SystemID) -> Unit = {},
    ): Detection =
        runCatching { identifyUnsafe(input, beforeExpensiveHash) }
            .getOrElse { Detection.Rejected("Could not read ${input.name}") }

    private fun identifyUnsafe(
        input: ScanInput,
        beforeExpensiveHash: (SystemID) -> Unit,
    ): Detection {
        val extension = ScanKeys.extension(input.name)
        cartridge[extension]?.let { (system, mode) ->
            return hashLoose(input, system, mode, beforeExpensiveHash)
        }
        fileNameSystems[extension]?.let { system ->
            return Detection.Ready(system, romBase(input.name))
        }
        if (extension in LegacyContent.extensions && extension !in setOf("bin", "iso", "cue", "chd", "m3u")) {
            val system =
                LegacyContent.resolve(input.path, extension)
                    ?: return Detection.Rejected("Needs a console folder: .$extension is shared by multiple systems")
            return hashLoose(input, system, HashMode.RAW, beforeExpensiveHash)
        }
        return when (extension) {
            "nds" -> headerSerial(input, SystemID.NDS) { it.ascii(0x0C, 4).takeIf(::isCode) }
            "3ds", "cci", "zcci", "cxi", "3dsx" ->
                headerSerial(input, SystemID.NINTENDO_3DS) {
                    it.ascii(0x1150, 10).ifBlank { null }
                }
            "cia" -> cia(input)
            "gcm" -> nintendo(input) { NintendoDisc.fromIso(it) }
            "tgc" -> nintendo(input) { NintendoDisc.fromTgc(it) }
            "wbfs" -> nintendo(input) { NintendoDisc.fromWbfs(it) }
            "gcz" -> nintendo(input) { NintendoDisc.fromGcz(it) }
            "rvz", "wia" -> nintendo(input) { NintendoDisc.fromRvz(it) }
            "ciso" -> nintendo(input) { NintendoDisc.fromCiso(it) }
            "iso" -> iso(input)
            "sfo" -> if (VitaContent.isDescriptorPath(input.path)) vitaFolder(input) else ps3Folder(input)
            "bin" -> bin(input)
            "cue" -> cue(input)
            "chd" -> chd(input)
            "cso", "zso" -> compressedDisc(input)
            "gz" -> gzipDisc(input)
            "mdf" -> flatDisc(input, 0)
            "pbp" -> pbp(input)
            "m3u" -> m3u(input, beforeExpensiveHash)
            "elf" -> elf(input)
            "dol" -> folderOnly(input, setOf(SystemID.GAMECUBE, SystemID.WII), ".dol can be GameCube or Wii")
            "zip" -> zip(input, beforeExpensiveHash)
            in ArchiveFormat.nativeExtensions -> nativeArchive(input, extension, beforeExpensiveHash)
            else -> Detection.Rejected("Unsupported file")
        }
    }

    private fun hashLoose(
        input: ScanInput,
        system: SystemID,
        mode: HashMode,
        beforeExpensiveHash: (SystemID) -> Unit,
    ): Detection {
        val source = input.open() ?: return Detection.Rejected("Could not open ${input.name}")
        source.use {
            val resolved = segaSystem(it, system, mode)
            beforeExpensiveHash(resolved)
            val crc = CartridgeHasher.hash(it, mode)
            return Detection.Ready(resolved, MetadataKey(MetadataKeyType.CRC, crc))
        }
    }

    private fun headerSerial(
        input: ScanInput,
        system: SystemID,
        readCode: (RandomAccessBytes) -> String?,
    ): Detection {
        val source = input.open() ?: return Detection.Rejected("Could not open ${input.name}")
        source.use {
            val serial = readCode(it)?.trim()?.uppercase()
            return Detection.Ready(system, serial?.let { value -> MetadataKey(MetadataKeyType.SERIAL, value) })
        }
    }

    /**
     * A 3DS CIA. Games join the library under their NCCH product code; updates and DLC stay out of
     * it, since they are installed from their game's page rather than played.
     */
    private fun cia(input: ScanInput): Detection {
        val source = input.open() ?: return Detection.Rejected("Could not open ${input.name}")
        source.use {
            val info = CiaContent.read(it) ?: return Detection.Rejected("${input.name} is not a valid CIA")
            return when (info.kind) {
                CiaContent.Kind.UPDATE ->
                    Detection.Rejected("$CIA_UPDATE_REASON (title ${info.titleIdHex})")
                CiaContent.Kind.DLC ->
                    Detection.Rejected("$CIA_DLC_REASON (title ${info.titleIdHex})")
                CiaContent.Kind.OTHER ->
                    Detection.Rejected("${input.name} is not a 3DS game (title ${info.titleIdHex})")
                CiaContent.Kind.GAME ->
                    when {
                        info.encrypted -> Detection.Rejected(CIA_ENCRYPTED_REASON)
                        info.mainContent == null -> Detection.Rejected("${input.name} has no game content")
                        else ->
                            Detection.Ready(
                                SystemID.NINTENDO_3DS,
                                info.productCode?.let { code -> MetadataKey(MetadataKeyType.SERIAL, code) }
                                    ?: romBase(input.name),
                            )
                    }
            }
        }
    }

    private fun nintendo(
        input: ScanInput,
        read: (RandomAccessBytes) -> NintendoDiscId?,
    ): Detection {
        val source = input.open() ?: return Detection.Rejected("Could not open ${input.name}")
        source.use {
            val id = read(it) ?: return Detection.Rejected("${input.name} is not a GameCube or Wii disc")
            return Detection.Ready(id.system, id.code?.let { code -> MetadataKey(MetadataKeyType.CODE, code) })
        }
    }

    private fun iso(input: ScanInput): Detection {
        val source = input.open() ?: return Detection.Rejected("Could not open ${input.name}")
        source.use { bytes ->
            val sectors = DiscImages.userSectors(bytes, SectorLayout(2048, 0))
            Iso9660.readFile(sectors, "PS3_GAME/PARAM.SFO")?.let { sfo ->
                Ps3Content.parse(sfo)?.takeIf { it.playable }?.let { info ->
                    return Detection.Ready(
                        SystemID.PS3,
                        MetadataKey(MetadataKeyType.SERIAL, info.titleId),
                        title = info.title,
                        cover = Iso9660.readFile(sectors, "PS3_GAME/ICON0.PNG"),
                    )
                }
            }
            // Encrypted PS3 images still expose their volume label. Native probing
            // resolves their metadata using the user's disc key before launch.
            if (bytes.ascii(0x8028, 32) == "PS3VOLUME") return Detection.Ready(SystemID.PS3, romBase(input.name))
            NintendoDisc.fromIso(bytes)?.let { id ->
                return Detection.Ready(id.system, id.code?.let { MetadataKey(MetadataKeyType.CODE, it) })
            }
            identifyFlat(bytes, input.name, 0)?.let { return it }
        }
        return folderOrReject(input, ".iso was not a recognised disc")
    }

    /** A dumped PS Vita app folder, identified by its sce_sys/param.sfo. */
    private fun vitaFolder(input: ScanInput): Detection {
        val info =
            input.open()?.use { VitaContent.parse(it.read(0, minOf(input.size, 1024 * 1024L).toInt())) }
                ?: return Detection.Rejected("Invalid PS Vita app descriptor")
        if (!info.playable) return Detection.Rejected("PS Vita patch or add-on content")
        // Artwork comes from the online catalog by title, as for other consoles.
        return Detection.Ready(SystemID.PSVITA, MetadataKey(MetadataKeyType.SERIAL, info.titleId), title = info.title)
    }

    private fun ps3Folder(input: ScanInput): Detection {
        if (!input.name.equals("PARAM.SFO", ignoreCase = true)) return Detection.Rejected("Not a PS3 game descriptor")
        val info =
            input.open()?.use { Ps3Content.parse(it.read(0, minOf(input.size, 1024 * 1024L).toInt())) }
                ?: return Detection.Rejected("Invalid PS3 game descriptor")
        if (!info.playable) return Detection.Rejected("PS3 update, DLC or system content")
        val cover = input.openNamed("ICON0.PNG")?.use { it.read(0, minOf(it.size, 1024 * 1024L).toInt()) }
        return Detection.Ready(
            SystemID.PS3,
            MetadataKey(MetadataKeyType.SERIAL, info.titleId),
            title = info.title,
            cover = cover,
        )
    }

    private fun bin(input: ScanInput): Detection {
        val source = input.open() ?: return Detection.Rejected("Could not open ${input.name}")
        source.use { bytes ->
            if (isDisc(bytes)) {
                identifyFlat(bytes, input.name, 0)?.let { return it }
                return folderOrReject(input, ".bin was not a recognised disc")
            }
            if (isGenesis(bytes)) {
                val crc = CartridgeHasher.hash(bytes, HashMode.RAW)
                return Detection.Ready(
                    segaSystem(bytes, SystemID.GENESIS, HashMode.RAW),
                    MetadataKey(MetadataKeyType.CRC, crc),
                )
            }
            if (isInes(bytes)) {
                val crc = CartridgeHasher.hash(bytes, HashMode.RAW)
                return Detection.Ready(SystemID.NES, MetadataKey(MetadataKeyType.CRC, crc))
            }
            if (input.size > BIN_HASH_LIMIT) {
                return folderOrReject(input, ".bin over 16 MB was not a disc image")
            }
            val crc = CartridgeHasher.hash(bytes, HashMode.RAW)
            LegacyContent.hinted(input.path, "bin")?.let {
                return Detection.Ready(it, MetadataKey(MetadataKeyType.CRC, crc))
            }
            return Detection.HashedBin(crc)
        }
    }

    private fun isGenesis(source: RandomAccessBytes): Boolean {
        val name = source.ascii(0x100, 16).uppercase()
        return name.startsWith("SEGA GENESIS") || name.startsWith("SEGA MEGA DRIVE") || name.startsWith("SEGA 32X")
    }

    private fun segaSystem(
        source: RandomAccessBytes,
        fallback: SystemID,
        mode: HashMode,
    ): SystemID {
        if (fallback != SystemID.GENESIS) return fallback
        return if (SegaCartridge.is32x(source, mode == HashMode.SMD)) SystemID.SEGA32X else fallback
    }

    private fun isInes(source: RandomAccessBytes): Boolean {
        val head = source.read(0, 4)
        return head.size >= 4 &&
            head[0] == 'N'.code.toByte() &&
            head[1] == 'E'.code.toByte() &&
            head[2] == 'S'.code.toByte() &&
            head[3] == 0x1A.toByte()
    }

    private fun isDisc(source: RandomAccessBytes): Boolean {
        val head = source.read(0, 12)
        if (head.size >= 12 && head[0] == 0.toByte() && head[1] == 0xFF.toByte()) return true
        if (source.ascii(0, 16).startsWith("SEGA SEGASATURN")) return true
        if (head.size >= 7 &&
            head[0] == 1.toByte() &&
            (1..5).all { head[it] == 0x5a.toByte() } &&
            head[6] == 1.toByte()
        ) {
            return true
        }
        val layout = DiscImages.layout(source)
        val marker = source.read(16L * layout.sectorSize + layout.userOffset + 1, 5)
        return marker.size >= 5 && (marker.startsWithAscii("CD001") || marker.startsWithAscii("CD-I "))
    }

    private fun cue(input: ScanInput): Detection {
        val sheet =
            input.open()?.use { it.read(0, minOf(it.size, 256 * 1024).toInt()).toString(Charsets.UTF_8) }
                ?: return Detection.Rejected("Could not read cue sheet")
        val track = cueDataTrack(sheet) ?: return Detection.Rejected("Cue sheet has no data track")
        val bin = input.openNamed(track.name) ?: return Detection.Rejected("Cue data track ${track.name} is missing")
        bin.use {
            identifyFlat(it, input.name, track.offset)?.let { return it }
            if (track.offset != 0L) identifyFlat(it, input.name, 0)?.let { result -> return result }
        }
        if (FolderHints.system(input.path) == SystemID.PC_ENGINE_CD) {
            return Detection.Ready(SystemID.PC_ENGINE_CD, romBase(input.name))
        }
        return Detection.Rejected("Cue data track was not a recognised disc")
    }

    private fun chd(input: ScanInput): Detection {
        val supported = input.open()?.use { ChdHeader.isVersion5(it) } ?: false
        if (!supported) return Detection.Rejected("Only CHD version 5 is supported")
        // The library attaches a child to its parent's game before this, so here the parent is missing.
        if (input.open()?.use { ChdHeader.hashes(it) }?.parentSha1 != null) {
            return Detection.Rejected("Child CHD: its parent CHD is not in the library")
        }
        val chd = input.openChd?.open() ?: return Detection.Rejected("CHD could not be opened")
        chd.use { sectors ->
            if (sectors.dreamcast) {
                return Detection.Ready(SystemID.DREAMCAST, romBase(input.name))
            }
            val hit =
                DiscIdentifier.identify(sectors)
                    ?: DiscIdentifier.identify(
                        object : UserSectors {
                            override fun readUserSector(lba: Int): ByteArray? = sectors.readUserSector(lba + 150)
                        },
                    )
            hit?.let { return it.toDetection(input.name) }
            val dataOffset = sectors.firstDataTrackOffset
            if (dataOffset > 0 && dataOffset != 150) {
                val dataTrack =
                    DiscIdentifier.identify(
                        object : UserSectors {
                            override fun readUserSector(lba: Int): ByteArray? = sectors.readUserSector(lba + dataOffset)
                        },
                    )
                dataTrack?.let { return it.toDetection(input.name) }
            }
            if (FolderHints.system(input.path) == SystemID.PC_ENGINE_CD) {
                return Detection.Ready(SystemID.PC_ENGINE_CD, romBase(input.name))
            }
            return Detection.Rejected("CHD was not a recognised disc")
        }
    }

    private fun compressedDisc(input: ScanInput): Detection {
        val source = input.open() ?: return Detection.Rejected("Could not open ${input.name}")
        source.use { bytes ->
            val sectors = CsoImage.open(bytes) ?: return Detection.Rejected("${input.name} is not a CSO or ZSO image")
            return DiscIdentifier.identify(sectors)?.toDetection(input.name)
                ?: Detection.Rejected("${input.name} was not a recognised disc")
        }
    }

    private fun gzipDisc(input: ScanInput): Detection {
        val source = input.open() ?: return Detection.Rejected("Could not open ${input.name}")
        source.use { bytes ->
            val decoded = GzipImage.open(bytes) ?: return Detection.Rejected("${input.name} is not a gzip disc")
            decoded.use { identifyFlat(it, input.name, 0)?.let { hit -> return hit } }
        }
        return Detection.Rejected("${input.name} was not a recognised disc")
    }

    private fun flatDisc(
        input: ScanInput,
        offset: Long,
    ): Detection {
        val source = input.open() ?: return Detection.Rejected("Could not open ${input.name}")
        source.use {
            return identifyFlat(it, input.name, offset)
                ?: Detection.Rejected("${input.name} was not a recognised disc")
        }
    }

    private fun identifyFlat(
        source: RandomAccessBytes,
        fileName: String,
        offset: Long,
    ): Detection? {
        val layout = DiscImages.layout(source, offset)
        val sectors = DiscImages.userSectors(source, layout)
        val hit = DiscIdentifier.identify(sectors) ?: return null
        if (hit.system == SystemID.PC_ENGINE_CD && ScanKeys.extension(fileName) != "cue") return null
        return hit.toDetection(fileName)
    }

    private fun pbp(input: ScanInput): Detection {
        val source = input.open() ?: return Detection.Rejected("Could not open ${input.name}")
        source.use { bytes ->
            val info = PbpReader.read(bytes) ?: return Detection.Rejected("${input.name} is not a PBP")
            return Detection.Ready(info.system, info.serial?.let { MetadataKey(MetadataKeyType.SERIAL, it) })
        }
    }

    private fun m3u(
        input: ScanInput,
        beforeExpensiveHash: (SystemID) -> Unit,
    ): Detection {
        val text =
            input.open()?.use { it.read(0, minOf(it.size, 64 * 1024).toInt()).toString(Charsets.UTF_8) }
                ?: return Detection.Rejected("Could not read playlist")
        val first =
            text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                ?: return Detection.Rejected("Playlist is empty")
        val name = first.substringAfterLast('/').substringAfterLast('\\')
        val child = input.openNamed(name) ?: return Detection.Rejected("Playlist entry $name is missing")
        return identify(
            ScanInput(
                name = name,
                size = child.size,
                path = input.path,
                open = { child },
                openNamed = input.openNamed,
                openChd = input.openNamedChd(name),
                openNamedChd = input.openNamedChd,
            ),
            beforeExpensiveHash,
        )
    }

    private fun elf(input: ScanInput): Detection {
        val source = input.open() ?: return Detection.Rejected("Could not open ${input.name}")
        val machine = source.use { ElfHeader.machine(it) }
        return when (machine) {
            ElfHeader.MACHINE_MIPS -> Detection.Ready(SystemID.PS2, romBase(input.name))
            ElfHeader.MACHINE_PPC ->
                folderOnly(
                    input,
                    setOf(SystemID.GAMECUBE, SystemID.WII, SystemID.WII_U),
                    "PowerPC .elf can be GameCube, Wii or Wii U",
                )
            else -> Detection.Rejected("${input.name} is not a recognised ELF")
        }
    }

    private val archiveExtensions =
        cartridge.keys +
            fileNameSystems.keys +
            setOf(
                "nds",
                "3ds",
                "cci",
                "zcci",
                "cxi",
                "cia",
                "gcm",
                "tgc",
                "wbfs",
                "gcz",
                "rvz",
                "wia",
                "ciso",
                "iso",
                "cso",
                "zso",
                "gz",
                "mdf",
                "pbp",
                "elf",
                "dol",
            )

    private fun zip(
        input: ScanInput,
        beforeExpensiveHash: (SystemID) -> Unit,
    ): Detection {
        val source = input.open() ?: return Detection.Rejected("Could not open ${input.name}")
        source.use { bytes ->
            val entries = ZipDirectory.read(bytes) ?: return Detection.Rejected("${input.name} is not a zip archive")
            // A zipped PS Vita dump: metadata is read from the archive when the game is saved.
            if (VitaContent.descriptorPrefix(entries.map { it.name }) != null) {
                return Detection.Ready(SystemID.PSVITA, romBase(input.name))
            }
            val game =
                chooseArchiveCandidate(
                    entries = entries,
                    archiveName = input.name,
                    archivePath = input.path,
                    isDir = { it.name.endsWith("/") },
                    sizeOf = { it.uncompressedSize },
                    extensionOf = { it.extension },
                    nameOf = { it.name },
                )
            if (game != null) {
                return identifyArchiveEntry(input, bytes, game, beforeExpensiveHash)
            }
            val setName =
                input.name
                    .substringAfterLast('/')
                    .substringAfterLast('\\')
                    .lowercase()
            val crcs = entries.map { it.crc }.distinct()
            return Detection.Arcade(setName, crcs)
        }
    }

    /** Archives decoded by a native backend; [label] is the archive extension, used in messages. */
    private fun nativeArchive(
        input: ScanInput,
        label: String,
        beforeExpensiveHash: (SystemID) -> Unit,
    ): Detection {
        val reader = input.openArchive?.open() ?: return Detection.Rejected("Could not open ${input.name}")
        return reader.use { archive ->
            val entries = archive.entries()
            if (entries.isEmpty()) {
                return@use Detection.Rejected("${input.name} is not a valid or supported $label archive")
            }
            if (VitaContent.descriptorPrefix(entries.map { it.name }) != null) {
                val info = VitaContent.fromArchiveReader(archive)
                return@use Detection.Ready(
                    SystemID.PSVITA,
                    info?.let { MetadataKey(MetadataKeyType.SERIAL, it.titleId) } ?: romBase(input.name),
                    title = info?.title,
                )
            }
            val game =
                chooseArchiveCandidate(
                    entries = entries,
                    archiveName = input.name,
                    archivePath = input.path,
                    isDir = { it.isDirectory },
                    sizeOf = { it.size },
                    extensionOf = { it.extension },
                    nameOf = { it.name },
                ) ?: return@use Detection.Rejected(
                    "No supported ROM found in ${input.name} (arcade sets require .zip)",
                )

            if (game.isEncrypted) {
                return@use Detection.Rejected("${input.name} is encrypted")
            }
            if (!game.isSupportedCoder) {
                return@use Detection.Rejected("${input.name} uses an unsupported $label compression method")
            }

            identifyNativeArchiveEntry(input, archive, game, beforeExpensiveHash)
        }
    }

    private fun <T> chooseArchiveCandidate(
        entries: List<T>,
        archiveName: String,
        archivePath: String?,
        isDir: (T) -> Boolean,
        sizeOf: (T) -> Long,
        extensionOf: (T) -> String,
        nameOf: (T) -> String,
    ): T? {
        val files =
            entries.filter {
                !isDir(it) && sizeOf(it) > 0 && extensionOf(it) !in ArchiveFormat.extensions
            }
        val games =
            files.filter {
                extensionOf(it) in archiveExtensions ||
                    extensionOf(it) in LegacyContent.uniqueExtensions ||
                    LegacyContent.hinted(archivePath, extensionOf(it)) != null
            }
        if (games.isNotEmpty()) {
            val archiveBase = ScanKeys.romBase(archiveName.substringAfterLast('/').substringAfterLast('\\'))
            val named =
                games.filter {
                    val simple = nameOf(it).replace('\\', '/').substringAfterLast('/')
                    ScanKeys.romBase(simple) == archiveBase
                }
            return (named.ifEmpty { games }).maxByOrNull { sizeOf(it) }
        }
        val bins = files.filter { extensionOf(it) == "bin" }
        if (bins.size != 1) return null
        val only = bins.first()
        val total = files.sumOf { sizeOf(it) }
        if (files.size == 1 || (total > 0 && sizeOf(only).toDouble() / total.toDouble() > 0.9)) {
            return only
        }
        return null
    }

    private fun identifyNativeArchiveEntry(
        input: ScanInput,
        reader: ArchiveReader,
        entry: ArchiveScanEntry,
        beforeExpensiveHash: (SystemID) -> Unit,
    ): Detection {
        val nestedName = entry.name.replace('\\', '/').substringAfterLast('/')
        val ext = entry.extension
        cartridge[ext]?.let { (system, mode) ->
            val resolved =
                if (system == SystemID.GENESIS) {
                    reader.openEntryHeader(entry.index, 64L * 1024L)?.use { segaSystem(it, system, mode) } ?: system
                } else {
                    system
                }
            beforeExpensiveHash(resolved)
            val crc =
                if (CartridgeHasher.needsNormalisedHash(ext, entry.size) || entry.crc == null) {
                    reader.computeEntryCrc(entry.index, mode)
                } else {
                    entry.crc
                }
            return Detection.Ready(resolved, crc?.let { MetadataKey(MetadataKeyType.CRC, it) }, entry.name)
        }
        val result =
            identify(
                ScanInput(
                    name = nestedName,
                    size = entry.size,
                    path = input.path,
                    open = { reader.openEntryHeader(entry.index, 2L * 1024L * 1024L) },
                    openNamed = input.openNamed,
                    openChd = null,
                    openNamedChd = input.openNamedChd,
                ),
                beforeExpensiveHash,
            )
        return when (result) {
            is Detection.Ready -> result.copy(archiveEntry = entry.name)
            is Detection.HashedBin -> result.copy(archiveEntry = entry.name)
            else -> result
        }
    }

    private fun identifyArchiveEntry(
        input: ScanInput,
        bytes: RandomAccessBytes,
        entry: ZipEntryInfo,
        beforeExpensiveHash: (SystemID) -> Unit,
    ): Detection {
        cartridge[entry.extension]?.let { (system, mode) ->
            val resolved =
                if (system == SystemID.GENESIS) {
                    ZipEntryHasher.open(bytes, entry)?.use { segaSystem(it, system, mode) } ?: system
                } else {
                    system
                }
            beforeExpensiveHash(resolved)
            val crc =
                if (
                    CartridgeHasher.needsNormalisedHash(entry.extension, entry.uncompressedSize) ||
                    entry.crc == "00000000"
                ) {
                    ZipEntryHasher.hash(bytes, entry, mode)
                } else {
                    entry.crc
                }
            return Detection.Ready(resolved, crc?.let { MetadataKey(MetadataKeyType.CRC, it) }, entry.name)
        }
        val nestedName = entry.name.substringAfterLast('/').substringAfterLast('\\')
        val result =
            identify(
                ScanInput(
                    name = nestedName,
                    size = entry.uncompressedSize,
                    path = input.path,
                    open = { ZipEntryHasher.open(bytes, entry) },
                    openNamed = input.openNamed,
                    openChd = null,
                    openNamedChd = input.openNamedChd,
                ),
                beforeExpensiveHash,
            )
        return when (result) {
            is Detection.Ready -> result.copy(archiveEntry = entry.name)
            is Detection.HashedBin -> result.copy(archiveEntry = entry.name)
            else -> result
        }
    }

    private fun folderOnly(
        input: ScanInput,
        allowed: Set<SystemID>,
        reason: String,
    ): Detection {
        val system =
            FolderHints.systemAmong(input.path, allowed)
                ?: return Detection.Rejected("Needs a console folder: $reason")
        return Detection.Ready(system, romBase(input.name))
    }

    private fun folderOrReject(
        input: ScanInput,
        reason: String,
    ): Detection {
        val system = FolderHints.system(input.path) ?: return Detection.Rejected(reason)
        return Detection.Ready(system, romBase(input.name))
    }

    private fun romBase(name: String): MetadataKey {
        val base = name.substringAfterLast('/').substringAfterLast('\\')
        return MetadataKey(MetadataKeyType.ROM_BASE, ScanKeys.romBase(base))
    }

    private fun isCode(value: String): Boolean = value.length == 4 && value.all { it.isLetterOrDigit() }

    private data class CueTrack(
        val name: String,
        val offset: Long,
    )

    private fun cueDataTrack(sheet: String): CueTrack? {
        val lines = sheet.lines()
        val highDensity = lines.indexOfFirst { it.contains("HIGH-DENSITY AREA", ignoreCase = true) }
        val region = lines.drop(highDensity + 1)
        val file = Regex("^\\s*FILE\\s+(?:\"([^\"]+)\"|(\\S+))\\s+", RegexOption.IGNORE_CASE)
        val track = Regex("^\\s*TRACK\\s+\\d+\\s+MODE[12]/(\\d+)", RegexOption.IGNORE_CASE)
        val dataLine = if (highDensity < 0) region.indexOfFirst { track.containsMatchIn(it) } else -1
        val fileLine =
            if (dataLine < 0) {
                region.indexOfFirst { file.containsMatchIn(it) }
            } else {
                (dataLine downTo 0).firstOrNull { file.containsMatchIn(region[it]) } ?: -1
            }
        if (fileLine < 0) return null
        val match = file.find(region[fileLine]) ?: return null
        val rawName = match.groupValues[1].ifEmpty { match.groupValues[2] }
        val name = rawName.substringAfterLast('/').substringAfterLast('\\')
        if (dataLine < 0) return CueTrack(name, 0)

        val mode = track.find(region[dataLine]) ?: return CueTrack(name, 0)
        val sectorSize = mode.groupValues[1].toLongOrNull() ?: return CueTrack(name, 0)
        val index = Regex("^\\s*INDEX\\s+01\\s+(\\d+):(\\d+):(\\d+)", RegexOption.IGNORE_CASE)
        for (line in region.drop(dataLine + 1)) {
            val entry = line.trimStart()
            if (entry.startsWith("TRACK", ignoreCase = true) || file.containsMatchIn(line)) break
            val time = index.find(line) ?: continue
            val (minutes, seconds, frames) = time.destructured
            return CueTrack(name, ((minutes.toLong() * 60 + seconds.toLong()) * 75 + frames.toLong()) * sectorSize)
        }
        return CueTrack(name, 0)
    }
}

private fun DiscHit.toDetection(fileName: String): Detection {
    val key =
        when {
            serial != null -> MetadataKey(MetadataKeyType.SERIAL, serial)
            system in
                setOf(
                    SystemID.DREAMCAST,
                    SystemID.SATURN,
                    SystemID.THREE_DO,
                    SystemID.PC_ENGINE_CD,
                )
            -> MetadataKey(MetadataKeyType.ROM_BASE, ScanKeys.romBase(fileName))
            else -> null
        }
    return Detection.Ready(system, key)
}
