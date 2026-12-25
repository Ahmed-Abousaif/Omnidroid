package com.omnidroid.lib.saves

import com.omnidroid.lib.library.db.entity.Game
import org.junit.Assert.assertEquals
import org.junit.Test

class GameSaveFilesTest {
    private fun game(
        id: Int,
        fileName: String,
        system: String,
    ) = Game(
        id = id,
        fileName = fileName,
        fileUri = "file:///$id",
        title = fileName,
        systemId = system,
        developer = null,
        coverFrontUrl = null,
        lastIndexedAt = 0L,
    )

    private val mario = game(1, "Mario (USA).gba", "gba")

    @Test
    fun `finds every kind of save of the game and nothing else`() {
        val own =
            listOf(
                "Mario (USA).srm",
                "saves/Mario (USA).srm",
                "saves/GBA/Mario (USA).sav",
                "states/mgba/Mario (USA).gba.state",
                "states/GBA/mgba/Mario (USA).gba.slot0",
                "states/GBA/mgba/Mario (USA).gba.slot12.metadata",
                "state-previews/GBA/mgba/Mario (USA).gba.slot1.jpg",
            )
        val others =
            listOf(
                "saves/GBA/Mario (USA) 2.srm",
                "saves/GBA/Mario (USA).txt",
                "saves/SNES/Mario (USA).srm",
                "saves/GBA/nested/Mario (USA).srm",
                "states/GBA/mgba/Mario (USA).gbc.state",
                "states/GBA/mgba/Mario (USA).gba.slot1.old",
                "states/GBA/mgba/xMario (USA).gba.state",
                "photos/Mario (USA).srm",
                "Mario (USA).gba",
            )

        assertEquals(own, GameSaveFiles.matching(own + others, mario, listOf(mario)))
    }

    @Test
    fun `a save that another game could own stays`() {
        val snes = game(2, "Mario (USA).sfc", "snes")
        val zipped = game(3, "mario (usa).zip", "gba")

        assertEquals(
            listOf("saves/GBA/Mario (USA).srm", "states/mgba/Mario (USA).gba.state"),
            GameSaveFiles.matching(
                listOf("saves/Mario (USA).srm", "saves/GBA/Mario (USA).srm", "states/mgba/Mario (USA).gba.state"),
                mario,
                listOf(mario, snes),
            ),
        )
        assertEquals(
            emptyList<String>(),
            GameSaveFiles.matching(listOf("saves/GBA/Mario (USA).srm"), mario, listOf(mario, zipped)),
        )
    }
}
