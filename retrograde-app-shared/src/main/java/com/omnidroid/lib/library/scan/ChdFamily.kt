package com.omnidroid.lib.library.scan

import com.omnidroid.lib.library.db.entity.ChdFile

/** How the CHDs of the library build on each other, by the hashes in their headers. */
class ChdFamily(
    files: List<ChdFile>,
) {
    private val byUri = files.associateBy { it.fileUri }
    private val bySha1 = files.filter { it.sha1.isNotEmpty() }.groupBy { it.sha1 }
    private val byParent = files.filter { it.parentSha1 != null }.groupBy { it.parentSha1 }

    /** Every child of the CHD at [fileUri], and theirs, by name. */
    fun childrenOf(fileUri: String): List<ChdFile> {
        val root = byUri[fileUri]?.takeIf { it.sha1.isNotEmpty() } ?: return emptyList()
        val seen = mutableSetOf(root.sha1)
        val found = mutableListOf<ChdFile>()
        var parents = setOf(root.sha1)
        while (parents.isNotEmpty()) {
            val children = parents.flatMap { byParent[it].orEmpty() }.filter { it.sha1 !in seen }
            found += children
            parents = children.mapTo(mutableSetOf()) { it.sha1 }
            seen += parents
        }
        return found.sortedBy { it.fileName.lowercase() }
    }

    /** [child] followed by its parent, that one's parent, and so on. Null when one of them is missing. */
    fun chainOf(child: ChdFile): List<ChdFile>? {
        val chain = mutableListOf(child)
        while (true) {
            val parentSha1 = chain.last().parentSha1 ?: return chain
            if (chain.any { it.sha1 == parentSha1 }) return null
            chain += bySha1[parentSha1]?.first() ?: return null
        }
    }

    /**
     * The files that make up the disc at [fileUri] while one of its children is enabled, child first. Null
     * when the file is used as it is.
     */
    fun enabledChain(fileUri: String): List<ChdFile>? {
        val file = byUri[fileUri] ?: return null
        val used = childrenOf(fileUri).firstOrNull { it.isEnabled } ?: file.takeIf { it.parentSha1 != null }
        return used?.let(::chainOf)
    }
}
