/*
 * LocalGameLibraryProvider.kt
 *
 * Copyright (C) 2017 Retrograde Project
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.omnidroid.lib.storage.local

import kotlinx.coroutines.flow.emitAll
import com.omnidroid.lib.storage.GamesFolders
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import androidx.leanback.preference.LeanbackPreferenceFragment
import com.omnidroid.archive.ArchiveExtractor
import com.omnidroid.common.kotlin.ArchiveFormat
import com.omnidroid.common.kotlin.archiveFormat
import com.omnidroid.common.kotlin.extractEntryToFile
import com.omnidroid.common.kotlin.isZipped
import com.omnidroid.lib.R
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.scan.ArchiveReader
import com.omnidroid.lib.library.scan.ChdSectors
import com.omnidroid.lib.library.scan.LibraryFileFilter
import com.omnidroid.lib.library.scan.RandomAccessBytes
import com.omnidroid.lib.storage.BaseStorageFile
import com.omnidroid.lib.storage.DirectoriesManager
import com.omnidroid.lib.storage.RomFiles
import com.omnidroid.lib.storage.StorageFile
import com.omnidroid.lib.storage.StorageProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

class LocalStorageProvider(
    private val context: Context,
    private val directoriesManager: DirectoriesManager,
) : StorageProvider {
    override val id: String = "local"

    override val name: String = context.getString(R.string.local_storage)

    override val uriSchemes = listOf("file")

    override val prefsFragmentClass: Class<LeanbackPreferenceFragment>? = null

    override val enabledByDefault = true

    private var listingHadErrors = false

    override fun lastListingHadErrors(): Boolean = listingHadErrors

    override fun listBaseStorageFiles(
        options: com.omnidroid.lib.storage.StorageListOptions,
    ): Flow<List<BaseStorageFile>> =
        flow {
            listingHadErrors = false
            for (root in roots()) {
                if (root.canRead()) emitAll(walkDirectory(root)) else listingHadErrors = true
            }
            val installed = File(context.filesDir, "ps3/config/dev_hdd0/game")
            val descriptors =
                installed.listFiles().orEmpty().filter { it.isDirectory }.flatMap { title ->
                    listOf(File(title, "PARAM.SFO"), File(title, "ICON0.PNG")).filter { it.isFile }
                }
            emit(descriptors.map { BaseStorageFile(it.name, it.length(), it.toUri(), it.path, it.lastModified()) })
        }

    override fun isLibraryRootReadable(): Boolean = roots().any { it.canRead() }

    private fun roots(): List<File> =
        GamesFolders(context).directories.ifEmpty { listOf(directoriesManager.getInternalRomsDirectory()) }

    override fun openRandomAccess(uri: Uri): RandomAccessBytes? = ChannelBytes.open(context, uri)

    override fun openChd(uri: Uri): ChdSectors? = ChdImages.open(context, uri)

    override fun openArchive(
        uri: Uri,
        format: ArchiveFormat,
    ): ArchiveReader? = ArchiveBackends.opener(format)?.let { NativeArchiveImages.open(context, uri, it) }

    override fun describe(file: BaseStorageFile): BaseStorageFile {
        val local = File(file.uri.path ?: return file)
        return file.copy(size = local.length(), lastModified = local.lastModified(), path = local.path)
    }

    override fun getStorageFile(baseStorageFile: BaseStorageFile): StorageFile? =
        DocumentFileParser.parseDocumentFile(context, baseStorageFile)

    private fun walkDirectory(rootDirectory: File): Flow<List<BaseStorageFile>> =
        flow {
            val directories = mutableListOf(rootDirectory)

            while (directories.isNotEmpty()) {
                val directory = directories.removeAt(0)
                val files = directory.listFiles()
                if (files == null) {
                    listingHadErrors = true
                    continue
                }
                val groups =
                    files
                        .filterNot { it.name.startsWith(".") }
                        .groupBy { it.isDirectory }

                val newDirectories = groups[true] ?: listOf()
                val newFiles = groups[false] ?: listOf()

                directories.addAll(newDirectories)
                val accepted =
                    newFiles.filter { LibraryFileFilter.accept(it.name, it.length()) }
                emit(
                    accepted.map {
                        BaseStorageFile(it.name, it.length(), it.toUri(), it.path, it.lastModified())
                    },
                )
            }
        }

    // There is no need to handle anything. Data file have to be in the same directory for detection we expect them
    // to still be there.
    private fun getDataFile(dataFile: DataFile): File {
        val dataFilePath = Uri.parse(dataFile.fileUri).path
        return File(dataFilePath)
    }

    private fun getGameRom(game: Game): File {
        val gamePath = Uri.parse(game.fileUri).path
        val originalFile = File(gamePath)
        val nativeOpener = ArchiveBackends.opener(originalFile.archiveFormat())
        if (nativeOpener != null) {
            val cacheFile = GameCacheUtils.getCacheFileForGame(LOCAL_STORAGE_CACHE_SUBFOLDER, context, game)
            if (isUsable(cacheFile, originalFile)) {
                return cacheFile
            }
            ArchiveExtractor.extractEntryToFileBlocking(
                opener = nativeOpener,
                openSourceFd = { ParcelFileDescriptor.open(originalFile, ParcelFileDescriptor.MODE_READ_ONLY) },
                entryName = game.fileName,
                destFile = cacheFile,
            )
            return cacheFile
        }
        if (!originalFile.isZipped() || originalFile.name == game.fileName) {
            return originalFile
        }

        val cacheFile = GameCacheUtils.getCacheFileForGame(LOCAL_STORAGE_CACHE_SUBFOLDER, context, game)
        if (isUsable(cacheFile, originalFile)) {
            return cacheFile
        }

        GameFileCache.reserveSpace(context, cacheFile.parentFile!!, originalFile.length())
        if (game.fileName.endsWith(".zip", ignoreCase = true)) {
            GameFileCache.copy(originalFile.inputStream(), cacheFile, originalFile.length())
        } else {
            GameFileCache.replace(cacheFile) { partial ->
                ZipInputStream(originalFile.inputStream()).extractEntryToFile(game.fileName, partial)
            }
        }
        return cacheFile
    }

    /** Extracted games have their own size, so only the archive's date can say the copy is out of date. */
    private fun isUsable(
        copy: File,
        archive: File,
    ) = GameFileCache.isUsable(copy, 0L, archive.lastModified())

    /** Standard files for a game; a copy in the cache is dated so the cleanup keeps the last game played. */
    private fun romFiles(
        game: Game,
        rom: File,
        dataFiles: List<DataFile>,
    ): RomFiles {
        val bios = copyArcadeBios(game, rom)
        if (rom.startsWith(context.cacheDir)) GameFileCache.markPlayed(listOf(rom) + bios)
        return RomFiles.Standard(listOf(rom) + dataFiles.map { getDataFile(it) } + bios)
    }

    /** A game opened in place already has its BIOS beside it. */
    private fun copyArcadeBios(
        game: Game,
        rom: File,
    ): List<File> {
        val folder = Uri.parse(game.fileUri).path?.let { File(it).parentFile }
        if (!ArcadeBios.isUsedBy(game) || folder == null || folder == rom.parentFile) return emptyList()
        return ArcadeBios.copyBeside(context, rom) {
            folder.listFiles { _, name -> ArcadeBios.isBios(name) }.orEmpty().filter { it.isFile }.map { file ->
                ArcadeBios.Source(file.name, file.length(), file.lastModified()) { file.inputStream() }
            }
        }
    }

    override fun getGameRomFiles(
        game: Game,
        dataFiles: List<DataFile>,
        allowVirtualFiles: Boolean,
    ): RomFiles = romFiles(game, getGameRom(game), dataFiles)

    override suspend fun getGameRomFilesSuspend(
        game: Game,
        dataFiles: List<DataFile>,
        allowVirtualFiles: Boolean,
        onProgress: ((decodedBytes: Long, totalBytes: Long) -> Unit)?,
    ): RomFiles {
        val gamePath = Uri.parse(game.fileUri).path
        val originalFile = gamePath?.let { File(it) }
        val nativeOpener = ArchiveBackends.opener(originalFile?.archiveFormat())
        if (originalFile != null && nativeOpener != null) {
            val cacheFile = GameCacheUtils.getCacheFileForGame(LOCAL_STORAGE_CACHE_SUBFOLDER, context, game)
            if (!isUsable(cacheFile, originalFile)) {
                GameFileCache.reserveSpace(context, cacheFile.parentFile!!, originalFile.length())
                ArchiveExtractor.extractEntryToFile(
                    opener = nativeOpener,
                    openSourceFd = { ParcelFileDescriptor.open(originalFile, ParcelFileDescriptor.MODE_READ_ONLY) },
                    entryName = game.fileName,
                    destFile = cacheFile,
                    onProgress = onProgress,
                )
            }
            return romFiles(game, cacheFile, dataFiles)
        }
        return getGameRomFiles(game, dataFiles, allowVirtualFiles)
    }

    override fun getInputStream(uri: Uri): InputStream = File(uri.path).inputStream()

    companion object {
        const val LOCAL_STORAGE_CACHE_SUBFOLDER = "local-storage-games"
    }
}
