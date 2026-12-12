package com.omnidroid.app.mobile.feature.settings.unrecognized

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omnidroid.app.shared.library.LibraryIndexScheduler
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.OmnidroidLibrary
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.UnrecognizedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber

class UnrecognizedFilesViewModel(
    private val appContext: Context,
    database: RetrogradeDatabase,
    private val library: OmnidroidLibrary,
) : ViewModel() {
    private val _results = Channel<GameSystem?>(Channel.BUFFERED)

    /** The console each file was added to, or null when that failed. */
    val results: Flow<GameSystem?> = _results.receiveAsFlow()

    val files: StateFlow<List<UnrecognizedFile>> =
        database.unrecognizedFileDao().observeAll().stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList(),
        )

    fun assign(
        file: UnrecognizedFile,
        system: GameSystem,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val added =
                runCatching { library.assignSystem(file, system.id) }
                    .onFailure { Timber.e(it, "Unable to add ${file.fileName} to ${system.id.dbname}") }
                    .getOrDefault(false)
            _results.send(system.takeIf { added })
            // Connects the other files of a disc image and installs the console's emulator.
            if (added) LibraryIndexScheduler.scheduleLibrarySync(appContext, forceDeep = true)
        }
    }

    class Factory(
        private val context: Context,
        private val database: RetrogradeDatabase,
        private val library: OmnidroidLibrary,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return UnrecognizedFilesViewModel(context.applicationContext, database, library) as T
        }
    }
}
