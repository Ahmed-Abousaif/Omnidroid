package com.omnidroid.lib.core

import android.net.Uri
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.storage.RomFiles
import com.omnidroid.lib.storage.StorageProviderRegistry
import dagger.Lazy
import java.io.InputStream

/** Reads the first bytes of a game's ROM through the library's own storage, archives included. */
class GameRomHeaderReader(
    private val storageProviderRegistry: Lazy<StorageProviderRegistry>,
) {
    suspend fun read(
        game: Game,
        length: Int,
    ): ByteArray? {
        val provider = storageProviderRegistry.get().getProvider(game)
        val uri = Uri.parse(game.fileUri)

        // A loose ROM is read straight from the library folder.
        if (isLooseFile(uri.lastPathSegment, game.fileName)) {
            provider.getInputStream(uri)?.use { return it.readUpTo(length) }
        }

        // Zip, 7z and rar entries are extracted to the same cache the game loader uses next.
        val romFiles = provider.getGameRomFilesSuspend(game, emptyList(), allowVirtualFiles = false)
        val file = (romFiles as? RomFiles.Standard)?.files?.firstOrNull() ?: return null
        return file.inputStream().use { it.readUpTo(length) }
    }

    companion object {
        /** True when the file at the game's address is the ROM itself, not an archive holding it. */
        fun isLooseFile(
            lastPathSegment: String?,
            fileName: String,
        ): Boolean {
            val name = fileName.replace('\\', '/').substringAfterLast('/')
            return name.isNotEmpty() && lastPathSegment?.endsWith(name) == true
        }

        private fun InputStream.readUpTo(length: Int): ByteArray {
            val buffer = ByteArray(length)
            var read = 0
            while (read < length) {
                val count = read(buffer, read, length - read)
                if (count < 0) break
                read += count
            }
            return buffer.copyOf(read)
        }
    }
}
