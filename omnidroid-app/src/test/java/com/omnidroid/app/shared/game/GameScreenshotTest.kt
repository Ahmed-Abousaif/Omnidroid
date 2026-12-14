package com.omnidroid.app.shared.game

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class GameScreenshotTest {
    private val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse("2026-12-12 09:05:07")!!

    @Test
    fun fileNamesKeepTheTitleButNotWhatFoldersRefuse() {
        assertEquals("Zelda Ocarina (USA) 2026-12-12 09-05-07.png", GameScreenshot.fileName("Zelda: Ocarina/ (USA)", time))
        assertEquals("ポケモン 2026-12-12 09-05-07.png", GameScreenshot.fileName("ポケモン", time))
        assertEquals("2026-12-12 09-05-07.png", GameScreenshot.fileName("???", time))
    }
}
