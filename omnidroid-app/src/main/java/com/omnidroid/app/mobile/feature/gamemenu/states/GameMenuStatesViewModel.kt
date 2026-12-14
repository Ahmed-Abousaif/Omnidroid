package com.omnidroid.app.mobile.feature.gamemenu.states

import com.omnidroid.lib.library.CoreID
import kotlinx.coroutines.launch
import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omnidroid.R
import com.omnidroid.app.mobile.feature.gamemenu.GameMenuRequest
import com.omnidroid.app.shared.gamemenu.GameMenuHelper
import com.omnidroid.lib.saves.StatesManager
import com.omnidroid.lib.saves.StatesPreviewManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import timber.log.Timber

class GameMenuStatesViewModel(
    private val application: Application,
    private val gameMenuRequest: GameMenuRequest,
    private val statesManager: StatesManager,
    private val disableMissingEntries: Boolean,
    private val statesPreviewManager: StatesPreviewManager,
) : ViewModel() {
    class Factory(
        private val application: Application,
        private val gameMenuRequest: GameMenuRequest,
        private val statesManager: StatesManager,
        private val disableMissingEntries: Boolean,
        private val statesPreviewManager: StatesPreviewManager,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            GameMenuStatesViewModel(
                application,
                gameMenuRequest,
                statesManager,
                disableMissingEntries,
                statesPreviewManager,
            ) as T
    }

    data class StateEntry(
        val slot: Int,
        val title: String,
        val description: String,
        val enabled: Boolean,
        val preview: Bitmap?,
        val exists: Boolean = false,
    )

    data class AutoSaveEntry(
        val description: String,
        val enabled: Boolean,
    )

    data class State(
        val entries: List<StateEntry> = emptyList(),
        val autoSave: AutoSaveEntry? = null,
        val canAddSlot: Boolean = false,
        val loadFailed: Boolean = false,
        val loading: Boolean = true,
    )

    private val refresh = MutableStateFlow(0)

    fun retry() {
        refresh.update { it + 1 }
    }

    /** PlayStation 3 states belong to its engine, which has no way to delete them. */
    val canDelete = disableMissingEntries && gameMenuRequest.coreConfig.coreID != CoreID.ARMSX3

    /** @param slot null for the autosave. */
    fun delete(slot: Int?) {
        viewModelScope.launch {
            val game = gameMenuRequest.game
            val coreID = gameMenuRequest.coreConfig.coreID
            val deleted =
                runCatching {
                    if (slot == null) statesManager.deleteAutoSave(game, coreID) else statesManager.deleteSlotSave(game, coreID, slot)
                }.onFailure { Timber.e(it, "Cannot delete the save state") }.getOrDefault(false)
            when {
                !deleted -> Timber.w("A copy of the save state is still there")
                slot != null -> statesPreviewManager.deletePreviewForSlot(game, coreID, slot)
            }
            retry()
        }
    }

    val uiStates =
        refresh
            .transform {
                emit(State())
                try {
                    val slotsInfo =
                        statesManager.getSavedSlotsInfo(
                            gameMenuRequest.game,
                            gameMenuRequest.coreConfig.coreID,
                        )

                    val entries =
                        slotsInfo.map { (index, slotInfo) ->
                            val title =
                                application.applicationContext.getString(
                                    R.string.game_menu_state,
                                    (index + 1).toString(),
                                )
                            val description =
                                if (slotInfo.exists) {
                                    GameMenuHelper.getSaveStateDescription(slotInfo)
                                } else {
                                    application.applicationContext.getString(R.string.game_menu_state_empty)
                                }
                            val isEnabled = !disableMissingEntries || slotInfo.exists
                            StateEntry(index, title, description, isEnabled, null, slotInfo.exists)
                        }

                    val autoSave =
                        if (disableMissingEntries && gameMenuRequest.coreConfig.autoSaveSupported) {
                            val info =
                                statesManager.getAutoSaveInfo(
                                    gameMenuRequest.game,
                                    gameMenuRequest.coreConfig.coreID,
                                )
                            AutoSaveEntry(GameMenuHelper.getSaveStateDescription(info), info.exists)
                        } else {
                            null
                        }
                    val state = State(entries, autoSave, canAddSlot = !disableMissingEntries, loading = false)
                    emit(state)
                    val updatedEntries =
                        entries.zip(slotsInfo) { entry, (index, slotInfo) ->
                            val preview =
                                runCatching {
                                    GameMenuHelper.getSaveStateBitmap(
                                        application.applicationContext,
                                        statesPreviewManager,
                                        slotInfo,
                                        gameMenuRequest.game,
                                        gameMenuRequest.coreConfig.coreID,
                                        index,
                                    )
                                }.getOrElse {
                                    if (it is CancellationException) throw it
                                    Timber.w(it, "Cannot load save preview")
                                    null
                                }
                            entry.copy(preview = preview)
                        }
                    emit(state.copy(entries = updatedEntries))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.e(e, "Cannot list save states")
                    emit(State(loadFailed = true, loading = false))
                }
            }.flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), State())
}
