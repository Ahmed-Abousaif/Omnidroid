package com.omnidroid.metadata.libretrodb

import com.omnidroid.metadata.libretrodb.db.dao.GameDao
import com.omnidroid.metadata.libretrodb.db.entity.CandidateRom
import com.omnidroid.metadata.libretrodb.db.entity.LibretroRom

/** Finds a game by its file name. No match is better than another game's title and cover. */
internal class LooseTitleFinder(
    private val dao: GameDao,
) {
    suspend fun find(
        systemId: String,
        fallbackTitle: String,
    ): LibretroRom? {
        val variants = LibretroTitleMatching.titleVariants(fallbackTitle)
        if (variants.isEmpty()) return null
        val queryNorm = LibretroTitleMatching.normalizeTitle(fallbackTitle) ?: return null

        // Stage 1: Exact lookups, then the same title with other region or language tags.
        for (normalized in variants) {
            dao.findByNormalizedName(systemId, normalized)?.takeIf { isLibraryTitle(it.name) }?.let { return it }
        }
        for (normalized in variants) {
            pickBestPrefixMatch(systemId, "$normalized (", queryNorm)?.let { return it }
        }

        // Stage 2: The same words written differently, or with a typo.
        val queryCore = LibretroTitleMatching.stripTags(queryNorm).ifBlank { queryNorm }
        val token = TokenMatcher.selectSignificantToken(queryCore) ?: return null
        val titles = variants.map { LibretroTitleMatching.stripTags(it).ifBlank { it } }.distinct()
        val matches =
            dao
                // "Conkers" and "Conker's" are the same word.
                .findCandidatesByToken(systemId, token.removeSuffix("s").removeSuffix("'").ifEmpty { token })
                .filter { isLibraryTitle(it.name) }
                .groupBy { candidate ->
                    titles.maxOf { TokenMatcher.bestScore(it, candidate.normalizedName.orEmpty()) }
                }
        val score = matches.keys.maxOrNull()?.takeIf { it > 0 } ?: return null
        val best = matches.getValue(score)
        // With a typo in the name, two different games can be equally close. Keep the file's own title then.
        val isGuess = score < 100 && best.distinctBy { TitleWords.of(it.normalizedName.orEmpty()) }.size > 1
        if (isGuess) return null
        return best
            .maxWithOrNull(
                compareBy<CandidateRom> { LibretroTitleMatching.regionScore(queryNorm, it.normalizedName.orEmpty()) }
                    .thenByDescending { it.name.orEmpty().length },
            )?.toRom()
    }

    private suspend fun pickBestPrefixMatch(
        systemId: String,
        prefix: String,
        queryNorm: String,
    ): LibretroRom? =
        dao
            .findAllByNormalizedNamePrefix(systemId, prefix)
            // Some names have more words after the tags.
            .filter {
                isLibraryTitle(it.name) &&
                    TokenMatcher.bestScore(prefix.removeSuffix("("), it.normalizedName.orEmpty()) > 0
            }.maxWithOrNull(
                compareBy<LibretroRom> { LibretroTitleMatching.regionScore(queryNorm, it.normalizedName.orEmpty()) }
                    .thenBy { it.normalizedName.orEmpty() }
                    .thenByDescending { it.name.orEmpty().length },
            )

    private fun CandidateRom.toRom() =
        LibretroRom(
            name = name,
            system = system,
            crc32 = null,
            serial = null,
            code = null,
            size = null,
            romHash = romHash,
            normalizedName = normalizedName,
            rawName = rawName,
        )

    companion object {
        fun isLibraryTitle(name: String?): Boolean {
            if (name.isNullOrBlank()) return false
            if (name.length > 200) return false
            return !name.contains(". ") || name.length <= 80
        }
    }
}
