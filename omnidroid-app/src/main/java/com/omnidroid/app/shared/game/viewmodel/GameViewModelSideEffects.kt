package com.omnidroid.app.shared.game.viewmodel

import android.content.Intent
import com.omnidroid.lib.game.GameLoaderError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GameViewModelSideEffects(private val scope: CoroutineScope) {
    sealed interface UiEffect {
        data object ShowMenu : UiEffect

        data class ShowToast(val message: String) : UiEffect

        data class Share(val intent: Intent) : UiEffect

        data object SuccessfulFinish : UiEffect

        data object SaveFailedOnQuit : UiEffect

        data class FailureFinish(
            val message: String,
            val error: GameLoaderError?,
        ) : UiEffect

        data class ConsoleSetupRequired(val message: String) : UiEffect

        /** Starts the game again in a new process, after a setting it can only read there has changed. */
        data class Relaunch(val message: String) : UiEffect

        data object LoadQuickSave : UiEffect

        data object SaveQuickSave : UiEffect

        data object ToggleFastForward : UiEffect

        data object CycleScreenLayout : UiEffect
    }

    private val uiEffects = MutableSharedFlow<UiEffect>()

    fun getUiEffects(): Flow<UiEffect> {
        return uiEffects
    }

    fun showToast(message: String) {
        scope.launch {
            withContext(Dispatchers.Main) {
                uiEffects.emit(UiEffect.ShowToast(message))
            }
        }
    }

    fun share(intent: Intent) {
        scope.launch { uiEffects.emit(UiEffect.Share(intent)) }
    }

    fun requestSaveFailureOnQuit() {
        scope.launch { uiEffects.emit(UiEffect.SaveFailedOnQuit) }
    }

    fun showMenu() {
        scope.launch {
            withContext(Dispatchers.Main) {
                uiEffects.emit(UiEffect.ShowMenu)
            }
        }
    }

    fun loadQuickSave() {
        scope.launch {
            withContext(Dispatchers.Main) {
                uiEffects.emit(UiEffect.LoadQuickSave)
            }
        }
    }

    fun requestSuccessfulFinish() {
        scope.launch {
            withContext(Dispatchers.Main) {
                uiEffects.emit(UiEffect.SuccessfulFinish)
            }
        }
    }

    fun requestFailureFinish(
        message: String,
        error: GameLoaderError? = null,
    ) {
        scope.launch {
            withContext(Dispatchers.Main) {
                uiEffects.emit(UiEffect.FailureFinish(message, error))
            }
        }
    }

    fun requestRelaunch(message: String) {
        scope.launch { uiEffects.emit(UiEffect.Relaunch(message)) }
    }

    fun requestConsoleSetup(message: String) {
        scope.launch { uiEffects.emit(UiEffect.ConsoleSetupRequired(message)) }
    }

    fun saveQuickSave() {
        scope.launch {
            withContext(Dispatchers.Main) {
                uiEffects.emit(UiEffect.SaveQuickSave)
            }
        }
    }

    fun toggleFastForward() {
        scope.launch {
            withContext(Dispatchers.Main) {
                uiEffects.emit(UiEffect.ToggleFastForward)
            }
        }
    }

    fun cycleScreenLayout() {
        scope.launch {
            withContext(Dispatchers.Main) {
                uiEffects.emit(UiEffect.CycleScreenLayout)
            }
        }
    }
}
