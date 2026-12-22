package com.omnidroid.lib.library.delete

import com.omnidroid.lib.launch.FileUriNormalizer

/**
 * Works out which files belong to one game only.
 *
 * The library also attaches files found by name in other folders, and those may be another game's, so
 * its list is a starting point and not the answer. When in doubt, a file is kept.
 */
class GameFileSet private constructor(
    /** Addresses to delete. The main file is last, so the game stays playable or at least visible until the end. */
    val files: List<String>,
    /** Files the library uses for this game that must stay. */
    val kept: List<String>,
) {
    companion object {
        private val DESCRIPTORS = setOf("cue", "m3u", "gdi")
        private val CUE_FILE = Regex("""^\s*FILE\s+(?:"([^"]+)"|(\S+))""", RegexOption.IGNORE_CASE)
        private val GDI_TRACK = Regex("""^\s*\d+\s+\d+\s+\d+\s+\d+\s+(?:"([^"]+)"|(\S+))""")

        /**
         * @param usedByOthers keys, from [key], of every file that another game uses
         * @param isProtected whether a file with this name must stay, such as a BIOS
         * @return null when the main file itself must stay
         */
        fun collect(
            main: String,
            companions: List<String>,
            usedByOthers: Set<String>,
            isProtected: (name: String) -> Boolean,
            readLines: (uri: String) -> List<String>,
            sibling: (uri: String, name: String) -> String?,
        ): GameFileSet? {
            fun mustStay(uri: String) = key(uri) in usedByOthers || isProtected(name(uri))
            if (mustStay(main)) return null

            val accepted = linkedMapOf(key(main) to main)
            val referenced = mutableSetOf<String>()
            val folder = folder(main)
            val waiting = companions.distinctBy(::key).filterNot { key(it) == key(main) }.toMutableList()

            fun follow(descriptor: String) {
                if (extension(descriptor) !in DESCRIPTORS) return
                val names = references(extension(descriptor), readLines(descriptor))
                referenced += names.mapNotNull { resolve(descriptor, it) }
                // The library doesn't record the tracks of a GDI.
                if (extension(descriptor) == "gdi") {
                    waiting += names.mapNotNull { sibling(descriptor, it) }.filterNot { key(it) in accepted }
                }
            }

            fun belongs(uri: String): Boolean {
                val itsFolder = folder(uri) ?: return false
                return itsFolder == folder ||
                    key(uri) in referenced ||
                    accepted.values.any {
                        extension(it) in SAME_NAME_OWNERS &&
                            folder(it) == itsFolder &&
                            stem(it) == stem(uri)
                    }
            }

            follow(main)
            do {
                val next = waiting.filter { !mustStay(it) && belongs(it) }.distinctBy(::key)
                waiting.removeAll { uri -> next.any { key(it) == key(uri) } }
                next.forEach { accepted[key(it)] = it }
                next.forEach(::follow)
            } while (next.isNotEmpty())

            val files = accepted.values.drop(1) + main
            return GameFileSet(files, waiting.distinctBy(::key).filterNot { key(it) in accepted })
        }

        /** Descriptors whose images carry the same name instead of being listed. */
        private val SAME_NAME_OWNERS = setOf("ccd", "mds")

        /** Keys of the files that the descriptor at [uri] lists. */
        fun referencedKeys(
            uri: String,
            lines: List<String>,
        ): Set<String> = references(extension(uri), lines).mapNotNullTo(mutableSetOf()) { resolve(uri, it) }

        fun isDescriptor(uri: String) = extension(uri) in DESCRIPTORS

        /** The same for every address of one file. Shared storage ignores case, so this does too. */
        fun key(uri: String): String = (FileUriNormalizer.getCanonicalPath(uri) ?: uri).lowercase()

        fun folder(uri: String): String? =
            FileUriNormalizer.getCanonicalPath(uri)?.lowercase()?.substringBeforeLast('/')

        fun name(uri: String): String = FileUriNormalizer.extractFileName(uri).orEmpty()

        private fun extension(uri: String) = name(uri).substringAfterLast('.', "").lowercase()

        private fun stem(uri: String) = name(uri).substringBeforeLast('.').lowercase()

        private fun references(
            extension: String,
            lines: List<String>,
        ): List<String> =
            when (extension) {
                "cue" -> lines.mapNotNull { CUE_FILE.find(it)?.quotedOrPlain() }
                "gdi" -> lines.mapNotNull { GDI_TRACK.find(it)?.quotedOrPlain() }
                "m3u" ->
                    lines
                        .map {
                            it.trim().removePrefix(
                                "\uFEFF",
                            )
                        }.filter { it.isNotEmpty() && !it.startsWith("#") }
                else -> emptyList()
            }

        private fun MatchResult.quotedOrPlain() = groupValues[1].ifEmpty { groupValues[2] }

        private fun resolve(
            descriptor: String,
            reference: String,
        ): String? {
            val path = reference.replace('\\', '/')
            if (path.startsWith("/")) return key(path)
            return folder(descriptor)?.let { key("$it/$path") }
        }
    }
}
