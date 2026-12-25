package com.omnidroid.metadata.libretrodb

/** Writes the numbers of a title the other way, so "Breath of Fire 2" also finds "Breath of Fire II". */
internal object TitleNumbers {
    private val ROMAN =
        listOf("ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x", "xi", "xii", "xiii", "xiv", "xv", "xvi")
            .withIndex()
            .associate { (index, roman) -> (index + 2).toString() to roman }

    /** X is only read as a number when the file has 10, because it is a name in "Pokemon X". */
    private val DIGITS = ROMAN.entries.associate { (digits, roman) -> roman to digits } - "x"

    /** "Mega Man 10" and "Mega Man X" are two games. */
    private val X_IS_A_NAME = Regex("""\b(?:mega ?man|rock ?man)\b""")

    fun otherNotations(titles: List<String>): List<String> =
        titles.flatMap(::otherNotations).distinct() - titles.toSet()

    private fun otherNotations(title: String): List<String> {
        // Numbers in tags, like "(rev 2)", stay as they are.
        val name = title.substringBefore(" (")
        val tags = title.removePrefix(name)
        val words = name.split(' ')
        val changed =
            words.mapIndexed { index, word ->
                val other = ROMAN[word] ?: DIGITS[word]
                // A number in front is no sequel, as in "10 Yard Fight".
                if (index == 0 || (other == "x" && X_IS_A_NAME.containsMatchIn(name))) null else other
            }
        val single =
            changed.mapIndexedNotNull { index, other ->
                other?.let { words.toMutableList().apply { set(index, it) } }
            }
        val all = words.mapIndexed { index, word -> changed[index] ?: word }
        return (single + listOf(all)).map { it.joinToString(" ") + tags }.filter { it != title }.distinct()
    }
}
