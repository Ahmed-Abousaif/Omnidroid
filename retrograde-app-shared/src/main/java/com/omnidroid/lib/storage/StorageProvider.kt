/*
 * GameLibraryProvider.kt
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

package com.omnidroid.lib.storage

import android.net.Uri
import androidx.leanback.preference.LeanbackPreferenceFragment
import com.omnidroid.common.kotlin.ArchiveFormat
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.scan.ArchiveReader
import com.omnidroid.lib.library.scan.ChdSectors
import kotlinx.coroutines.flow.Flow
import java.io.InputStream

interface StorageProvider {
    val id: String

    val name: String

    val uriSchemes: List<String>

    val prefsFragmentClass: Class<out LeanbackPreferenceFragment>?

    val enabledByDefault: Boolean

    fun listBaseStorageFiles(options: StorageListOptions = StorageListOptions()): Flow<List<BaseStorageFile>>

    /** False when the configured library root cannot be opened (unplugged, permission lost). */
    fun isLibraryRootReadable(): Boolean = true

    /** Document IDs skipped via directory mtime cache during the last listing (SAF). */
    fun lastSkippedDocumentIds(): Set<String> = emptySet()

    /** True when part of the last file listing could not be read. */
    fun lastListingHadErrors(): Boolean = false

    fun getInputStream(uri: Uri): InputStream?

    fun openRandomAccess(uri: Uri): com.omnidroid.lib.library.scan.RandomAccessBytes?

    fun openChd(uri: Uri): ChdSectors? = null

    fun openArchive(
        uri: Uri,
        format: ArchiveFormat,
    ): ArchiveReader? = null

    /** Fills in the size and modification time of a file known only by its address. */
    fun describe(file: BaseStorageFile): BaseStorageFile = file

    fun getStorageFile(baseStorageFile: BaseStorageFile): StorageFile?

    fun getGameRomFiles(
        game: Game,
        dataFiles: List<DataFile>,
        allowVirtualFiles: Boolean,
    ): RomFiles

    suspend fun getGameRomFilesSuspend(
        game: Game,
        dataFiles: List<DataFile>,
        allowVirtualFiles: Boolean,
        onProgress: ((decodedBytes: Long, totalBytes: Long) -> Unit)? = null,
    ): RomFiles = getGameRomFiles(game, dataFiles, allowVirtualFiles)
}
