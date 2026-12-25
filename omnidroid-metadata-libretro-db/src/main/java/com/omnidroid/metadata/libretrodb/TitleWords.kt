package com.omnidroid.metadata.libretrodb

import java.text.Normalizer
import java.util.Locale

/**
 * Compares titles by the words that tell games apart.
 *
 * "Mega Man" and "Mega Man X" are different games, so every word has to be in both titles. Region
 * words, articles and "version" don't count, numbers match in either notation, and one long word may
 * have a typo.
 */
internal object TitleWords {
    private val IGNORED =
        setOf(
            "the",
            "a",
            "an",
            "and",
            "of",
            "in",
            "to",
            "for",
            "with",
            "version",
            "ver",
            "usa",
            "us",
            "europe",
            "eu",
            "japan",
            "jp",
            "world",
            "asia",
            "australia",
            "brazil",
            "korea",
            "china",
            "germany",
            "france",
            "spain",
            "italy",
            "sweden",
            "netherlands",
            "en",
            "ja",
        )

    /** Without X, which is a name in "Mega Man X" and "Pokemon X". */
    private val NUMBERS =
        mapOf(
            "i" to "1",
            "ii" to "2",
            "iii" to "3",
            "iv" to "4",
            "v" to "5",
            "vi" to "6",
            "vii" to "7",
            "viii" to "8",
            "ix" to "9",
            "xi" to "11",
            "xii" to "12",
            "xiii" to "13",
            "xiv" to "14",
            "xv" to "15",
            "xvi" to "16",
            "xvii" to "17",
            "xviii" to "18",
            "xix" to "19",
            "one" to "1",
            "two" to "2",
            "three" to "3",
        )

    /** "Vol. 1" is not the same as "Vol." with its number missing. */
    private val COUNTED = setOf("vol", "volume", "no", "part", "episode", "chapter")
    private val ACCENTS = Regex("""\p{Mn}+""")
    private val JOINED = Regex("""['’`.]""")
    private val WORD = Regex("""[\p{L}\p{N}]+""")

    fun of(title: String): List<String> {
        val plain =
            Normalizer
                .normalize(LibretroTitleMatching.stripTags(title).lowercase(Locale.US), Normalizer.Form.NFD)
                .replace(ACCENTS, "")
                .replace("&", " and ")
                .replace(JOINED, "")
        val all =
            WORD
                .findAll(plain)
                .map { it.value }
                .map { word ->
                    NUMBERS[word]
                        ?: if (word.all(Char::isDigit)) word.trimStart('0').ifEmpty { "0" } else word
                }.toList()
        val words = all.filterNot { it in IGNORED }.ifEmpty { all }
        // The first game of a series is often written with or without its number.
        val isFirstGame = words.size > 1 && words.last() == "1" && words[words.size - 2] !in COUNTED
        return if (isFirstGame) words.dropLast(1) else words
    }

    /** "Disney's DuckTales" is usually called "DuckTales". */
    fun withoutBrand(words: List<String>): List<String> =
        if (words.size > 1 && words.first() == "disneys") words.drop(1) else words

    fun startAlike(
        first: String,
        second: String,
    ): Boolean = of(first).firstOrNull() == of(second).firstOrNull()

    /** The same words in any order, or the same letters with other spaces, like "Bomber Man". */
    fun areEqual(
        first: List<String>,
        second: List<String>,
    ): Boolean = first.sorted() == second.sorted() || first.joinToString("") == second.joinToString("")

    /** The same title apart from a typo in one long word. */
    fun areClose(
        first: List<String>,
        second: List<String>,
    ): Boolean {
        val onlyFirst = first.toMutableList().also { left -> second.forEach(left::remove) }
        val onlySecond = second.toMutableList().also { left -> first.forEach(left::remove) }
        return onlyFirst.size == 1 && onlySecond.size == 1 && isTypo(onlyFirst.single(), onlySecond.single())
    }

    private fun isTypo(
        first: String,
        second: String,
    ): Boolean {
        val shortest = minOf(first.length, second.length)
        if (shortest < 6 || first.any(Char::isDigit) || second.any(Char::isDigit)) return false
        // "Alien" and "Aliens" can be two games.
        if (first + "s" == second || second + "s" == first) return false
        return TokenMatcher.levenshteinDistance(first, second) <= if (shortest >= 10) 2 else 1
    }
}
