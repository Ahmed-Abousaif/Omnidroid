package com.omnidroid.app.testing

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipe
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.game.GameScreenEditor
import com.omnidroid.app.mobile.shared.compose.ui.AppTheme
import com.omnidroid.app.shared.game.GameScreenPreset
import com.omnidroid.app.shared.game.GameScreenSettings
import com.omnidroid.app.shared.game.placeIn
import com.omnidroid.app.shared.game.viewmodel.ConsoleScreenLayout
import com.omnidroid.lib.library.CoreID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class GameScreenEditorTest {
    @get:Rule
    val compose = createAndroidComposeRule<LibraryStressActivity>()

    @Test
    fun changesPreviewWithDpadAndOnlySaveCommitsTheDraft() {
        var draft by mutableStateOf(GameScreenSettings())
        var saved: GameScreenSettings? = null
        compose.setContent {
            AppTheme {
                GameScreenEditor(
                    consoleName = "Nintendo DS",
                    landscape = false,
                    settings = draft,
                    placement = draft.placeIn(Rect(0f, 0f, 500f, 800f), 2f / 3f),
                    preview = null,
                    onChange = { draft = it },
                    onSave = { saved = draft },
                    onCancel = { draft = GameScreenSettings() },
                )
            }
        }

        compose.onNodeWithText(label(R.string.game_screen_full)).performClick()
        compose.onNodeWithText(label(R.string.game_screen_margins)).performScrollTo().performClick()
        compose
            .onNodeWithContentDescription(label(R.string.game_screen_bottom))
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.RequestFocus)
            .performKeyInput { pressKey(Key.DirectionRight) }
        compose.runOnIdle {
            assertEquals(GameScreenPreset.FULL_SCREEN, draft.preset)
            assertEquals(1, draft.bottom)
            assertNull(saved)
        }
        compose.onNodeWithText(label(R.string.game_screen_preview)).performClick()
        compose.onNodeWithText(label(R.string.game_screen_show_controls)).assertIsDisplayed().performClick()
        compose.onNodeWithText(label(R.string.save)).performClick()
        compose.runOnIdle { assertEquals(draft, saved) }

        compose.onNodeWithText(label(R.string.game_screen_reset)).performClick()
        compose.onNodeWithText(label(android.R.string.cancel)).performClick()
        compose.runOnIdle {
            assertEquals(GameScreenSettings(), draft)
            assertEquals(1, saved?.bottom)
        }
    }

    @Test
    fun gapIsOfferedOnlyWithTwoScreensAndResetClearsItOnlyThen() {
        val split = checkNotNull(ConsoleScreenLayout.forDesktop(CoreID.MELONDS_DS, isLandscape = false)).split
        var draft by mutableStateOf(GameScreenSettings(gap = 40))
        var twoScreens by mutableStateOf(true)
        compose.setContent {
            AppTheme {
                GameScreenEditor(
                    consoleName = "Nintendo DS",
                    landscape = false,
                    settings = draft,
                    placement = draft.placeIn(Rect(0f, 0f, 500f, 800f), 2f / 3f, split.takeIf { twoScreens }),
                    preview = null,
                    onChange = { draft = it },
                    onSave = {},
                    onCancel = {},
                )
            }
        }

        compose
            .onNodeWithContentDescription(label(R.string.game_screen_gap))
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.RequestFocus)
            .performKeyInput { pressKey(Key.DirectionRight) }
        compose.runOnIdle { assertEquals(41, draft.gap) }

        compose.runOnIdle { twoScreens = false }
        compose.onNodeWithContentDescription(label(R.string.game_screen_gap)).assertDoesNotExist()
        compose.onNodeWithText(label(R.string.game_screen_reset)).performClick()
        compose.runOnIdle { assertEquals(GameScreenSettings(gap = 41), draft) }

        compose.runOnIdle { twoScreens = true }
        compose.onNodeWithText(label(R.string.game_screen_reset)).performClick()
        compose.runOnIdle { assertEquals(GameScreenSettings(), draft) }
    }

    @Test
    fun draggingThePreviewMovesThePicture() {
        var draft by mutableStateOf(GameScreenSettings(size = 500))
        compose.setContent {
            AppTheme {
                GameScreenEditor(
                    consoleName = "Nintendo DS",
                    landscape = false,
                    settings = draft,
                    placement = draft.placeIn(Rect(0f, 0f, 500f, 800f), 2f / 3f),
                    preview = null,
                    onChange = { draft = it },
                    onSave = {},
                    onCancel = {},
                )
            }
        }

        compose.onNodeWithText(label(R.string.game_screen_preview)).performClick()
        compose.onNodeWithText(label(R.string.game_screen_drag_hint)).assertIsDisplayed()
        compose
            .onNodeWithContentDescription(label(R.string.game_screen_preview_outline))
            .performTouchInput { swipe(center, center + Offset(0f, 100f)) }
        // The picture has 425 pixels of room, so 100 pixels are 235 steps, less the start of the drag.
        compose.runOnIdle {
            assertTrue("Moved to ${draft.vertical}", draft.vertical in 600..740)
            assertEquals(500, draft.horizontal)
        }
    }

    private fun label(id: Int) = compose.activity.getString(id)
}
