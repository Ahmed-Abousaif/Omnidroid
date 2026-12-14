package com.omnidroid.app.testing

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.test.pressKey
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.game.GameScreenEditor
import com.omnidroid.app.mobile.shared.compose.ui.AppTheme
import com.omnidroid.app.shared.game.GameScreenPreset
import com.omnidroid.app.shared.game.GameScreenSettings
import com.omnidroid.app.shared.game.placeIn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    private fun label(id: Int) = compose.activity.getString(id)
}
