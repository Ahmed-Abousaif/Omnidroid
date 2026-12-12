package com.omnidroid.lib.storage

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.edit
import com.omnidroid.lib.R
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import java.io.File

/**
 * The folders scanned for games. Each is a document tree the user picked or, on TVs without a system
 * file picker, a path. Both kinds are stored one per line, which is also how a single folder was stored
 * before there could be several.
 */
class GamesFolders(
    context: Context,
) {
    private val preferences: SharedPreferences = SharedPreferencesHelper.getLegacySharedPreferences(context)
    private val treesKey = context.getString(R.string.pref_key_extenral_folder)
    private val pathsKey = context.getString(R.string.pref_key_legacy_external_folder)

    val trees: List<Uri> get() = parse(preferences.getString(treesKey, null)).map(Uri::parse)

    val directories: List<File> get() = parse(preferences.getString(pathsKey, null)).map(::File)

    fun isEmpty(): Boolean = trees.isEmpty() && directories.isEmpty()

    /** Returns the folders [tree] replaces, because they are inside it and would be scanned twice. */
    fun addTree(tree: Uri): List<Uri> {
        val before = trees
        val after = merge(before, tree, ::treeContains)
        store(treesKey, after.map { it.toString() })
        return before - after.toSet()
    }

    fun addDirectory(directory: File) {
        val after = merge(directories, directory) { parent, child -> child.startsWith(parent) }
        store(pathsKey, after.map { it.path })
    }

    fun removeTree(tree: Uri) = store(treesKey, (trees - tree).map { it.toString() })

    fun removeDirectory(directory: File) = store(pathsKey, (directories - directory).map { it.path })

    private fun store(
        key: String,
        folders: List<String>,
    ) = preferences.edit(commit = true) {
        if (folders.isEmpty()) remove(key) else putString(key, folders.joinToString("\n"))
    }

    companion object {
        fun parse(value: String?): List<String> = value.orEmpty().lines().filter { it.isNotBlank() }

        internal fun <T> merge(
            folders: List<T>,
            added: T,
            contains: (parent: T, child: T) -> Boolean,
        ): List<T> =
            if (folders.any { contains(it, added) }) folders else folders.filterNot { contains(added, it) } + added

        internal fun treeContains(
            parent: Uri,
            child: Uri,
        ): Boolean {
            if (parent == child) return true
            if (parent.authority != child.authority) return false
            return runCatching {
                documentContains(DocumentsContract.getTreeDocumentId(parent), DocumentsContract.getTreeDocumentId(child))
            }.getOrDefault(false)
        }

        /** Storage providers name documents by path, such as `primary:Games/gba`, or `primary:` for all of it. */
        internal fun documentContains(
            parent: String,
            child: String,
        ): Boolean = child == parent || child.startsWith(if (parent.endsWith(':')) parent else "$parent/")
    }
}
