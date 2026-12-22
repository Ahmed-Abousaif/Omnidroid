package com.omnidroid.metadata.libretrodb

import com.omnidroid.metadata.libretrodb.db.dao.GameDao
import com.omnidroid.metadata.libretrodb.db.entity.CandidateRom
import com.omnidroid.metadata.libretrodb.db.entity.LibretroRom
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LooseTitleFinderTest {
    private fun match(
        file: String,
        vararg titles: String,
    ): String? = runBlocking { LooseTitleFinder(TitleList(titles.toList())).find("snes", file)?.name }

    /** Every title finds itself, with and without its tags, and never one of the others. */
    private fun assertAllDiffer(vararg titles: String) {
        titles.forEach { title ->
            assertEquals(title, match("$title.zip", *titles))
            assertEquals(title, match(title.substringBefore(" ("), *titles))
            val others = titles.filter { it != title }.toTypedArray()
            assertEquals("$title is not in the list", null, match("$title.zip", *others))
        }
    }

    @Test
    fun `Mega Man games are not mixed up`() =
        assertAllDiffer(
            "Mega Man (USA)",
            "Mega Man 2 (USA)",
            "Mega Man 3 (USA)",
            "Mega Man 4 (USA)",
            "Mega Man 5 (USA)",
            "Mega Man 6 (USA)",
            "Mega Man 7 (USA)",
            "Mega Man X (USA)",
            "Mega Man X2 (USA)",
            "Mega Man X3 (USA)",
            "Mega Man Zero (USA)",
        )

    @Test
    fun `Castlevania games are not mixed up`() =
        assertAllDiffer(
            "Castlevania (USA)",
            "Castlevania II - Simon's Quest (USA)",
            "Castlevania III - Dracula's Curse (USA)",
            "Super Castlevania IV (USA)",
            "Castlevania - Dracula X (USA)",
            "Castlevania - Symphony of the Night (USA)",
        )

    @Test
    fun `Mario games are not mixed up`() =
        assertAllDiffer(
            "Super Mario Bros. (World)",
            "Super Mario Bros. 2 (USA)",
            "Super Mario Bros. 3 (USA)",
            "Super Mario World (USA)",
            "Super Mario World 2 - Yoshi's Island (USA)",
            "Super Mario Bros. Deluxe (USA)",
            "Super Mario Kart (USA)",
            "Mario Party 2 (USA)",
            "Mario Party 3 (USA)",
        )

    @Test
    fun `Final Fantasy games are not mixed up`() =
        assertAllDiffer(
            "Final Fantasy (USA)",
            "Final Fantasy II (USA)",
            "Final Fantasy III (USA)",
            "Final Fantasy VII (USA)",
            "Final Fantasy VIII (USA)",
            "Final Fantasy IX (USA)",
            "Final Fantasy X (USA)",
            "Final Fantasy X-2 (USA)",
            "Final Fantasy XII (USA)",
        )

    @Test
    fun `Pokemon versions are not mixed up`() =
        assertAllDiffer(
            "Pokemon - Red Version (USA, Europe)",
            "Pokemon - Blue Version (USA, Europe)",
            "Pokemon - Ruby Version (USA)",
            "Pokemon - Sapphire Version (USA)",
            "Pokemon - Emerald Version (USA, Europe)",
            "Pokemon - FireRed Version (USA)",
            "Pokemon X (USA)",
            "Pokemon Y (USA)",
        )

    @Test
    fun `other ways to write the same title still match`() {
        assertEquals(
            "Final Fantasy VII (USA)",
            match("Final Fantasy 7", "Final Fantasy VII (USA)", "Final Fantasy VIII (USA)"),
        )
        assertEquals(
            "Street Fighter II (USA)",
            match("Street Fighter 2.zip", "Street Fighter (USA)", "Street Fighter II (USA)"),
        )
        assertEquals("Pokemon - Emerald Version (USA)", match("Pokémon Emerald", "Pokemon - Emerald Version (USA)"))
        assertEquals("Mega Man 2 (USA)", match("megaman2.nes", "Mega Man (USA)", "Mega Man 2 (USA)"))
        assertEquals("The Lion King (USA)", match("Lion King, The (Europe)", "The Lion King (USA)"))
        assertEquals("Bomberman (USA)", match("Bomber Man", "Bomberman (USA)", "Bomberman II (USA)"))
        assertEquals("Chrono Trigger (USA)", match("Chrono Triger", "Chrono Trigger (USA)", "Chrono Cross (USA)"))
    }

    @Test
    fun `the copy from the same region is preferred`() {
        val titles = arrayOf("Contra III (Europe)", "Contra III (Japan)", "Contra III (USA)")
        assertEquals("Contra III (Japan)", match("Contra III (Japan) (Rev 1).sfc", *titles))
        assertEquals("Contra III (Europe)", match("Contra 3 (Europe).sfc", *titles))
    }

    @Test
    fun `a hack keeps its own name`() {
        assertEquals(null, match("Super Mario World - Return to Dinosaur Land", "Super Mario World (USA)"))
        assertEquals(null, match("Pokemon Emerald Kaizo", "Pokemon - Emerald Version (USA)"))
    }

    @Test
    fun `volumes are not mixed up`() {
        assertEquals(null, match("Golf Vol.4", "Golf Vol. 1 (Japan)"))
        assertEquals("Golf Vol. 1 (Japan)", match("Golf Vol 1", "Golf Vol. 1 (Japan)", "Golf Vol. 2 (Japan)"))
    }

    @Test
    fun `a name between two titles is not guessed`() {
        assertEquals(null, match("Dragon Warriox", "Dragon Warrior (USA)", "Dragon Warriors (USA)"))
    }

    @Test
    fun `a title past the first fifty of its series is found`() {
        val series = (1..80).map { "Sonic Game ${'a' + it / 26}${'a' + it % 26} (USA)" } + "Sonic Winter Olympics (USA)"
        assertEquals("Sonic Winter Olympics (USA)", match("Winter Sonic Olympics", *series.toTypedArray()))
    }

    @Test
    fun `hundreds of hacks don't hide the game itself`() {
        val hacks = (1..300).flatMap { listOf("Mario Adventure Hack $it (USA)", "A Super Mario Bros. Hack $it (USA)") }
        val titles = (hacks + "Super Mario Bros. (World)" + "Super Mario Bros. 3 (USA)").toTypedArray()
        assertEquals("Super Mario Bros. (World)", match("Super Mario Bros", *titles))
        assertEquals("Super Mario Bros. 3 (USA)", match("Super Mario Bros 3", *titles))
    }

    @Test
    fun `an apostrophe may be left out`() {
        assertEquals("Conker's Bad Fur Day (USA)", match("Conkers Bad Fur Day", "Conker's Bad Fur Day (USA)"))
        assertEquals("Nobunagas Ambition (USA)", match("Nobunaga's Ambition", "Nobunagas Ambition (USA)"))
    }

    @Test
    fun `an alias inside another word is left alone`() {
        assertEquals(false, LibretroTitleMatching.titleVariants("tomkins").any { "mortal kombat" in it })
        assertEquals(true, "mortal kombat 3" in LibretroTitleMatching.titleVariants("mk3"))
        assertEquals(true, "resident evil 2 (usa)" in LibretroTitleMatching.titleVariants("re2 (usa)"))
    }

    /** Answers like the title database, from a list. */
    private class TitleList(
        titles: List<String>,
    ) : GameDao {
        private val rows =
            titles.map { title ->
                LibretroRom(
                    name = title,
                    system = "snes",
                    crc32 = null,
                    serial = null,
                    code = null,
                    size = null,
                    romHash = null,
                    normalizedName = LibretroTitleMatching.normalizeTitle(title),
                    rawName = title,
                )
            }

        private fun named(matches: (String) -> Boolean) =
            rows
                .filter {
                    matches(it.normalizedName.orEmpty())
                }.sortedBy { it.normalizedName }

        private fun candidates(
            limit: Int,
            matches: (String) -> Boolean,
        ) = named(matches)
            .map {
                CandidateRom(
                    name = it.name,
                    system = it.system,
                    romHash = null,
                    normalizedName = it.normalizedName,
                    rawName = it.rawName,
                )
            }.distinct()
            .sortedWith(compareBy({ it.normalizedName?.length }, { it.normalizedName }, { it.name }))
            .take(limit)

        override suspend fun findBySystemAndCrc(
            system: String,
            crc: String,
        ): LibretroRom? = null

        override suspend fun findBySystemAndSerial(
            system: String,
            serial: String,
            size: Long,
        ): LibretroRom? = null

        override suspend fun findBySystemAndCode(
            system: String,
            code: String,
            size: Long,
        ): LibretroRom? = null

        override suspend fun findBySystemAndRomHash(
            system: String,
            romHash: Long,
        ): LibretroRom? = null

        override suspend fun findByNormalizedName(
            system: String,
            normalized: String,
        ) = named { it == normalized }.minByOrNull { it.name.orEmpty().length }

        override suspend fun findAllByNormalizedNamePrefix(
            system: String,
            prefix: String,
            limit: Int,
        ) = named { it.startsWith(prefix) }.take(limit)

        override suspend fun findCandidatesByTokenPrefix(
            system: String,
            token: String,
            limit: Int,
        ) = candidates(limit) { it.startsWith(token) }

        override suspend fun findCandidatesByTokenWord(
            system: String,
            token: String,
            limit: Int,
        ) = candidates(limit) { " $token" in it }
    }
}
