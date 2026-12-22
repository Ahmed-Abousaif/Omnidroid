package com.omnidroid.app.testing

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import com.omnidroid.app.shared.game.GameScreenSettings
import com.omnidroid.app.shared.game.GameViewport
import com.omnidroid.app.shared.game.placeIn
import com.omnidroid.app.shared.game.relativeTo
import com.omnidroid.app.shared.game.view.captureGameScreen
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.saves.StatesPreviewManager
import com.omnidroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Save state previews hold the whole picture and nothing around it, wherever the picture is. */
@RunWith(Parameterized::class)
internal class StatePreviewPictureTest(
    private val renderer: TestRenderer,
) {
    @get:Rule
    val compose = createAndroidComposeRule<LibraryStressActivity>()

    @Test
    fun previewIsTheWholePictureAtEveryPosition() =
        runBlocking {
            val view = compose.startTestCore(renderer, TestPicture.STACKED_SCREENS)
            for (size in listOf(1000, 600)) {
                for (position in listOf(0, 500, 1000)) {
                    val settings = GameScreenSettings(size = size, horizontal = position, vertical = position)
                    val image = settings.placeIn(view.host, ASPECT).image
                    view.placePicture(GameViewport(image.relativeTo(view.host), false, IntSize(256, 384)))
                    val name = "Size $size, position $position"
                    eventually {
                        val capture = checkNotNull(view.captureGameScreen(maxResolution = CAPTURE_SIZE))
                        assertWholePicture(name, capture)
                        assertWholePicture("$name, saved", saveAndLoad(capture))
                    }
                }
            }
        }

    private suspend fun saveAndLoad(capture: Bitmap): Bitmap {
        val previews = StatesPreviewManager(DirectoriesManager(compose.activity))
        previews.setPreviewForSlot(game, capture, CoreID.MELONDS_DS, 0)
        return try {
            checkNotNull(previews.getPreviewForSlot(game, CoreID.MELONDS_DS, 0, PREVIEW_SIZE))
        } finally {
            previews.deletePreviewForSlot(game, CoreID.MELONDS_DS, 0)
        }
    }

    private fun assertWholePicture(
        name: String,
        picture: Bitmap,
    ) {
        assertEquals("$name: shape", ASPECT, picture.width / picture.height.toFloat(), 0.02f)
        assertTrue("$name: size", maxOf(picture.width, picture.height) in PREVIEW_SIZE..CAPTURE_SIZE + 2)
        for (x in listOf(0.04f, 0.35f)) {
            for (y in listOf(0.04f, 0.4f)) picture.assertColor(name, Color.RED, x, y)
            for (y in listOf(0.6f, 0.96f)) picture.assertColor(name, Color.BLUE, x, y)
        }
        for (x in listOf(0.65f, 0.96f)) {
            for (y in listOf(0.04f, 0.4f)) picture.assertColor(name, Color.GREEN, x, y)
            for (y in listOf(0.6f, 0.96f)) picture.assertColor(name, Color.WHITE, x, y)
        }
    }

    private val game =
        Game(
            fileName = "omnidroid-state-preview-test.nds",
            fileUri = "",
            title = "State preview test",
            systemId = "nds",
            developer = null,
            coverFrontUrl = null,
            lastIndexedAt = 0,
        )

    companion object {
        private const val ASPECT = 2f / 3f
        private const val CAPTURE_SIZE = 480
        private const val PREVIEW_SIZE = 240

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun renderers() = TestRenderer.entries
    }
}
