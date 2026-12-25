package com.omnidroid.metadata.libretrodb

/**
 * The position some people put before a name to sort their games, as in "093 Duck Tales",
 * "22 - Pokemon Emerald" or "336. Wario Land 4".
 *
 * "3 Ninjas Kick Back" and "1942" look the same, so [title] is only for names that aren't a game as they are.
 */
internal class ListNumber private constructor(
    private val digits: String,
    val title: String,
) {
    /** "02 Super Mario Bros" is not "Super Mario Bros. 2", but "007 GoldenEye" is "GoldenEye 007". */
    val canBelongToTitle: Boolean
        get() = digits == "007" || (!digits.startsWith('0') && digits.toInt() > HIGHEST_SEQUEL)

    companion object {
        private const val HIGHEST_SEQUEL = 20

        /** With only a space, four digits are a year as in "2020 Super Baseball", unless they start with 0. */
        private val PREFIX =
            Regex(
                """^\s*(?:#\s*)?(?:(\d{1,4})(?:\s*[-–—:)_]+\s*|\s*\.(?!\d)\s*)|(\d{1,3}|0\d{3})\s+)(?=[\p{L}\p{N}'"(\[])""",
            )

        /** What is left of "3 in 1", "1 on 1" and "22 Games". */
        private val COLLECTION = Regex("""^(?:(?:in|on|vs|em|en)[\s-]*\d.*|games\b.*)""", RegexOption.IGNORE_CASE)

        fun find(name: String): ListNumber? {
            val match = PREFIX.find(name) ?: return null
            val title = name.substring(match.range.last + 1)
            if (COLLECTION.matches(title)) return null
            return ListNumber(match.groupValues[1].ifEmpty { match.groupValues[2] }, title)
        }
    }
}
