package com.omnidroid.app.mobile.feature.gamemenu

import org.junit.Assert.assertEquals
import org.junit.Test
import com.omnidroid.app.shared.GameMenuContract as Contract

class InGameMenuCommandTest {
    @Test fun speedIncludesLegacyCompatibilityAndOneTimesDisablesFastForward() {
        assertEquals(mapOf(Contract.RESULT_SET_FRAME_SPEED to 0.5f, Contract.RESULT_ENABLE_FAST_FORWARD to false), InGameMenuCommand.Speed(0.5f).extras())
        assertEquals(mapOf(Contract.RESULT_SET_FRAME_SPEED to 8f, Contract.RESULT_ENABLE_FAST_FORWARD to true), InGameMenuCommand.Speed(8f).extras())
    }
    @Test fun slotAndDiscIndicesRemainZeroBased() {
        assertEquals(mapOf(Contract.RESULT_SAVE to 0), InGameMenuCommand.Save(0).extras())
        assertEquals(mapOf(Contract.RESULT_LOAD to 2), InGameMenuCommand.Load(2).extras())
        assertEquals(mapOf(Contract.RESULT_CHANGE_DISK to 0), InGameMenuCommand.Disc(0).extras())
    }
    @Test fun sessionCommandsHaveOnlyTheirIntendedResult() {
        assertEquals(mapOf(Contract.RESULT_RESET to true), InGameMenuCommand.Restart.extras())
        assertEquals(mapOf(Contract.RESULT_QUIT to true), InGameMenuCommand.Quit.extras())
        assertEquals(mapOf(Contract.RESULT_ENABLE_AUDIO to false), InGameMenuCommand.Audio(false).extras())
        assertEquals(mapOf(Contract.RESULT_EDIT_TOUCH_CONTROLS to true), InGameMenuCommand.EditTouchControls.extras())
        assertEquals(mapOf(Contract.RESULT_EDIT_GAME_SCREEN to true), InGameMenuCommand.EditGameScreen.extras())
    }

    @Test fun autosaveAndNewSlotCommandsDoNotAliasManualSlotIndices() {
        assertEquals(mapOf(Contract.RESULT_LOAD_AUTOSAVE to true), InGameMenuCommand.LoadAutoSave.extras())
        assertEquals(mapOf(Contract.RESULT_SAVE_NEW to true), InGameMenuCommand.SaveNew.extras())
        assertEquals(mapOf(Contract.RESULT_SAVE to 12), InGameMenuCommand.Save(12).extras())
        assertEquals(mapOf(Contract.RESULT_LOAD to 12), InGameMenuCommand.Load(12).extras())
    }

    @Test fun hardcoreToggleCommandSetsExpectedExtraOnly() {
        assertEquals(mapOf(Contract.RESULT_SET_HARDCORE to true), InGameMenuCommand.SetHardcore(true).extras())
        assertEquals(mapOf(Contract.RESULT_SET_HARDCORE to false), InGameMenuCommand.SetHardcore(false).extras())
    }
}
