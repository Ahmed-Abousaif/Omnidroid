package com.omnidroid.app.shared.settings

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.omnidroid.R
import com.omnidroid.lib.storage.GamesFolders
import java.io.File

/** One of the [GamesFolders], as settings show it. */
sealed interface GamesFolder {
    data class Tree(val uri: Uri) : GamesFolder

    data class Directory(val file: File) : GamesFolder

    /** Where the folder is, such as "Internal storage/Games" or "SD card/Roms". */
    fun path(context: Context): String =
        when (this) {
            is Directory -> file.path
            is Tree -> {
                val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: uri.toString()
                val volume = if (id.startsWith("primary:")) R.string.storage_internal else R.string.storage_external
                listOf(context.getString(volume), id.substringAfter(':')).filter { it.isNotEmpty() }.joinToString("/")
            }
        }

    companion object {
        fun all(context: Context): List<GamesFolder> =
            GamesFolders(context).run { trees.map(::Tree) + directories.map(::Directory) }
    }
}
