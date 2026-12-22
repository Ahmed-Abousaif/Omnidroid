package com.omnidroid.metadata.libretrodb

internal object TokenMatcher {
    private val STOP_WORDS =
        setOf("the", "a", "an", "and", "of", "in", "to", "for", "with", "super", "ultra", "mega", "new")

    fun selectSignificantToken(query: String): String? {
        // Ignore parenthetical/tag fragments like "(usa" or "(enfres)" so region
        // dumps don't pick a useless token and miss the real title match.
        val tokens =
            tokenize(query).filter { token ->
                token.length >= 3 && token.all { it.isLetterOrDigit() || it == '\'' }
            }
        // An accent may be written differently in the database, so another word is a safer pick.
        return tokens
            .filterNot { it in STOP_WORDS }
            .maxWithOrNull(compareBy({ token -> token.all { it.code < 128 } }, { it.length }))
            ?: tokens.maxByOrNull { it.length }
    }

    /** 100 for the same title, 90 when a word may have a typo, and 0 for another game. */
    fun bestScore(
        query: String,
        candidate: String,
    ): Int {
        val first = TitleWords.of(query)
        val second = TitleWords.of(candidate)
        return when {
            first.isEmpty() || second.isEmpty() -> 0
            TitleWords.areEqual(first, second) -> 100
            TitleWords.areClose(first, second) -> 90
            else -> 0
        }
    }

    private fun tokenize(s: String): Set<String> =
        s.lowercase().split(Regex("""\s+""")).filter { it.isNotBlank() }.toSet()

    fun levenshteinDistance(
        a: String,
        b: String,
    ): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                dp[i][j] =
                    minOf(
                        dp[i - 1][j] + 1,
                        dp[i][j - 1] + 1,
                        dp[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1,
                    )
            }
        }
        return dp[a.length][b.length]
    }
}
