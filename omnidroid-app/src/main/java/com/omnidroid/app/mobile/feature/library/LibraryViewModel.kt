package com.omnidroid.app.mobile.feature.library

import com.omnidroid.lib.storage.GamesFolders
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import com.omnidroid.R
import com.omnidroid.app.shared.library.LibraryIndexScheduler
import com.omnidroid.app.shared.library.PendingOperationsMonitor
import com.omnidroid.app.shared.library.WaitingDownloads
import com.omnidroid.app.shared.library.WaitingFor
import com.omnidroid.app.shared.settings.StorageFrameworkPickerLauncher
import com.omnidroid.lib.core.SyncProgress
import com.omnidroid.lib.core.SyncProgressTracker
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.MetaSystemID
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.dao.GameOrder
import com.omnidroid.lib.library.db.dao.SystemCount
import com.omnidroid.lib.library.db.dao.selectPaged
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.metaSystemID
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

class LibraryViewModel(
    private val appContext: Context,
    private val retrogradeDb: RetrogradeDatabase,
    private val registeredSystemsStore: RegisteredSystemsStore,
    private val startupStore: LibraryStartupStore,
) : ViewModel() {
    class Factory(
        private val appContext: Context,
        private val retrogradeDb: RetrogradeDatabase,
        private val registeredSystemsStore: RegisteredSystemsStore,
        private val startupStore: LibraryStartupStore,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LibraryViewModel(appContext, retrogradeDb, registeredSystemsStore, startupStore) as T
        }
    }

    data class UiState(
        val filter: LibraryFilter = LibraryFilter.All,
        val searchQuery: String = "",
        val sidebarSystems: List<MetaSystemID> = emptyList(),
        val continueGame: Game? = null,
        val operationInProgress: Boolean = false,
        val syncProgress: SyncProgress? = null,
        val zoomDensity: Int = 0,
        val listZoom: Int = 0,
        val layout: LibraryLayout = LibraryLayout.CONSOLE,
        val sort: LibrarySort = LibrarySort.TITLE,
        val selectedSystemGameCount: Int? = null,
        val startupFilter: LibraryFilter = LibraryFilter.All,
        val consoleBarBottomInLandscape: Boolean = false,
        val carouselStyle: ConsoleCarouselStyle = ConsoleCarouselStyle.default,
    )

    private data class LibraryChrome(
        val operationInProgress: Boolean,
        val syncProgress: SyncProgress?,
        val presentation: LibraryPresentation,
        val systemCounts: List<SystemCount>,
        val startupFilter: LibraryFilter,
    )

    private data class LibraryPresentation(
        val zoomDensity: Int,
        val listZoom: Int,
        val layout: LibraryLayout,
        val sort: LibrarySort,
        val displayOptions: LibraryDisplayOptions,
    )

    private data class LibraryDisplayOptions(
        val consoleBarBottomInLandscape: Boolean,
        val carouselStyle: ConsoleCarouselStyle,
    )

    private val preferences = SharedPreferencesHelper.getSharedPreferences(appContext)
    private val consoleBarBottomKey = appContext.getString(R.string.pref_key_console_bar_bottom_landscape)
    private val carouselStyleKey = appContext.getString(R.string.pref_key_console_carousel_style)
    private val startupFilterFlow = startupStore.observe()
    private val filterFlow = MutableStateFlow(startupStore.get())
    private val searchQueryFlow = MutableStateFlow("")
    private val scanRequested = MutableStateFlow(false)
    private val zoomDensityFlow = MutableStateFlow(readZoomDensity())
    private val listZoomFlow = MutableStateFlow(readListZoom())
    private val layoutFlow = MutableStateFlow(readLayout())
    private val sortFlow = MutableStateFlow(readSort())
    private val displayOptionsFlow = MutableStateFlow(readDisplayOptions())
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == consoleBarBottomKey || key == carouselStyleKey || key == null) {
            displayOptionsFlow.value = readDisplayOptions()
        }
    }
    private val syncProgressFlow = SyncProgressTracker.progress
    private val presentationFlow =
        combine(
            zoomDensityFlow,
            listZoomFlow,
            layoutFlow,
            sortFlow,
            displayOptionsFlow,
        ) { zoom, listZoom, layout, sort, displayOptions ->
            LibraryPresentation(zoom, listZoom, layout, sort, displayOptions)
        }
    private val libraryOperationInProgress =
        PendingOperationsMonitor(appContext).anyLibraryOperationInProgress()

    init {
        preferences.registerOnSharedPreferenceChangeListener(prefListener)
    }

    override fun onCleared() {
        super.onCleared()
        preferences.unregisterOnSharedPreferenceChangeListener(prefListener)
    }

    val state: StateFlow<UiState> =
        combine(
            filterFlow,
            searchQueryFlow,
            sidebarSystems(),
            continueGame(),
            combine(
                combine(
                    scanRequested,
                    libraryOperationInProgress,
                    syncProgressFlow,
                ) { requested, inProgress, progress ->
                    Pair(requested || inProgress, progress)
                },
                presentationFlow,
                retrogradeDb.gameDao().selectSystemsWithCount(),
                startupFilterFlow,
            ) { opStatus, presentation, counts, startup ->
                LibraryChrome(
                    opStatus.first,
                    opStatus.second,
                    presentation,
                    counts,
                    startup,
                )
            },
        ) { filter, searchQuery, sidebarSystems, continueGames, chrome ->
            val selectedCount =
                (filter as? LibraryFilter.System)?.let { system ->
                    val ids = system.metaSystemID.systemIDs.map { it.dbname }.toSet()
                    chrome.systemCounts.filter { it.systemId in ids }.sumOf { it.count }
                }
            UiState(
                filter = filter,
                searchQuery = searchQuery,
                sidebarSystems = sidebarSystems,
                continueGame = continueGames.firstOrNull(),
                operationInProgress = chrome.operationInProgress,
                syncProgress = if (chrome.operationInProgress) chrome.syncProgress else null,
                zoomDensity = chrome.presentation.zoomDensity,
                listZoom = chrome.presentation.listZoom,
                layout = chrome.presentation.layout,
                sort = chrome.presentation.sort,
                selectedSystemGameCount = selectedCount,
                startupFilter = chrome.startupFilter,
                consoleBarBottomInLandscape = chrome.presentation.displayOptions.consoleBarBottomInLandscape,
                carouselStyle = chrome.presentation.displayOptions.carouselStyle,
            )
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            UiState(
                zoomDensity = zoomDensityFlow.value,
                listZoom = listZoomFlow.value,
                layout = layoutFlow.value,
                sort = sortFlow.value,
                filter = filterFlow.value,
                startupFilter = startupStore.get(),
                consoleBarBottomInLandscape = displayOptionsFlow.value.consoleBarBottomInLandscape,
                carouselStyle = displayOptionsFlow.value.carouselStyle,
            ),
        )

    @OptIn(ExperimentalCoroutinesApi::class)
    val games: Flow<PagingData<Game>> =
        combine(filterFlow, searchQueryFlow, sortFlow) { filter, query, sort -> Triple(filter, query.trim(), sort) }
            .flatMapLatest { (filter, query, sort) ->
                Pager(LibraryPaging.config()) {
                    gamesPagingSource(filter, query, sort)
                }.flow
            }.cachedIn(viewModelScope)
            // The pinned Continue tile already shows the last played game, so its ordinary copy is left out.
            .combine(pinnedContinueId()) { games, pinnedId ->
                if (pinnedId == null) games else games.filter { it.id != pinnedId }
            }

    init {
        // Leave the startup view if the user changes it while already looking at it.
        viewModelScope.launch {
            var previous = startupStore.get()
            startupFilterFlow.collect { startup ->
                filterFlow.value = filterAfterStartupChange(filterFlow.value, previous, startup)
                previous = startup
            }
        }
    }

    fun selectFilter(filter: LibraryFilter) {
        filterFlow.value = filter
    }

    fun setStartupFilter(filter: LibraryFilter) {
        startupStore.set(filter)
    }

    fun cycleFilter(delta: Int) {
        selectFilter(cycledFilter(state.value.filter, state.value.sidebarSystems, delta))
    }

    fun changeQueryString(query: String) {
        searchQueryFlow.value = query
    }

    fun clearSearchQuery() {
        searchQueryFlow.value = ""
    }

    fun setZoomDensity(density: Int) {
        val value = density.coerceIn(0, MAX_ZOOM_DENSITY)
        zoomDensityFlow.value = value
        preferences.edit().putInt(ZOOM_DENSITY_KEY, value).apply()
    }

    /** Columns of the landscape list, kept apart from the grid zoom: 0 is one column, 1 is two. */
    fun setListZoom(zoom: Int) {
        val value = zoom.coerceIn(0, MAX_LIST_ZOOM)
        listZoomFlow.value = value
        preferences.edit().putInt(LIST_ZOOM_KEY, value).apply()
    }

    fun setLayout(layout: LibraryLayout) {
        layoutFlow.value = layout
        preferences.edit().putString(LAYOUT_KEY, layout.name).apply()
    }

    private fun readZoomDensity(): Int = preferences.getInt(ZOOM_DENSITY_KEY, 0).coerceIn(0, MAX_ZOOM_DENSITY)

    private fun readListZoom(): Int = preferences.getInt(LIST_ZOOM_KEY, 0).coerceIn(0, MAX_LIST_ZOOM)

    private fun readLayout(): LibraryLayout {
        return when (preferences.getString(LAYOUT_KEY, LibraryLayout.CONSOLE.name)) {
            LibraryLayout.LIST.name -> LibraryLayout.LIST
            LibraryLayout.GRID.name -> LibraryLayout.GRID
            else -> LibraryLayout.CONSOLE
        }
    }

    fun setSort(sort: LibrarySort) {
        sortFlow.value = sort
        preferences.edit().putString(SORT_KEY, sort.name).apply()
    }

    private fun readSort(): LibrarySort {
        val saved = preferences.getString(SORT_KEY, null)
        return LibrarySort.entries.firstOrNull { it.name == saved } ?: LibrarySort.TITLE
    }

    /** A random game from the current console or favorites filter, ignoring the search. */
    suspend fun randomGame(): Game? {
        val dao = retrogradeDb.gameDao()
        return when (val filter = filterFlow.value) {
            is LibraryFilter.Favorites -> dao.selectRandomFavorite()
            is LibraryFilter.System -> dao.selectRandomBySystems(filter.systemIds())
            else -> dao.selectRandom()
        }
    }

    /** Reconcile folder changes on resume / watcher without prompting for a folder. */
    fun autoSyncLibrary(context: Context) {
        if (!preferences.getBoolean(context.getString(R.string.pref_key_auto_library_scan), true)) return
        if (!hasGamesFolder(context)) return
        syncLibrary(context, forceDeep = false)
    }

    suspend fun clearMissingGames(): Int =
        withContext(Dispatchers.IO) {
            val missing = retrogradeDb.gameDao().selectUnavailable()
            missing.forEach { game ->
                game.customCoverPath?.let { path ->
                    runCatching { File(path.substringBefore('?')).delete() }
                }
            }
            if (missing.isNotEmpty()) {
                retrogradeDb.gameDao().delete(missing)
            }
            missing.size
        }

    /** Controller zoom (L2/R2): the grid's zoom, or the landscape list's columns. */
    fun zoomIn(portrait: Boolean) = zoomBy(-1, portrait)

    fun zoomOut(portrait: Boolean) = zoomBy(1, portrait)

    private fun zoomBy(
        step: Int,
        portrait: Boolean,
    ) {
        val layout = layoutFlow.value
        when {
            layout == LibraryLayout.GRID -> setZoomDensity(zoomDensityFlow.value + step)
            usesListZoom(layout, portrait) -> setListZoom(listZoomFlow.value + step)
        }
    }

    fun syncLibrary(
        context: Context,
        forceDeep: Boolean = true,
    ) {
        if (scanRequested.value || state.value.operationInProgress) return

        if (!hasGamesFolder(context)) {
            StorageFrameworkPickerLauncher.pickFolder(context)
            return
        }

        viewModelScope.launch {
            scanRequested.value = true
            try {
                LibraryIndexScheduler.scheduleLibrarySync(
                    context.applicationContext,
                    forceDeep = forceDeep,
                )
                val started = withTimeoutOrNull(3_000) { libraryOperationInProgress.first { it } }
                if (started == true) {
                    libraryOperationInProgress.first { !it }
                }
            } finally {
                scanRequested.value = false
            }
        }
    }

    /** Why covers or emulators are not being downloaded yet. */
    val waitingFor: StateFlow<WaitingFor?> =
        WaitingDownloads(appContext, retrogradeDb)
            .observe()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun sidebarSystems(): Flow<List<MetaSystemID>> =
        combine(
            registeredSystemsStore.observe(),
            retrogradeDb.gameDao().selectSystemsWithCount(),
            startupFilterFlow,
        ) { registered, counts, startup ->
            dockSystems(registered, counts, startup) { appContext.getString(it.titleResId) }
        }

    private fun continueGame(): Flow<List<Game>> = retrogradeDb.gameDao().selectLastPlayed()

    private fun pinnedContinueId(): Flow<Int?> =
        combine(filterFlow, searchQueryFlow, continueGame()) { filter, query, lastPlayed ->
            pinnedContinueGameId(filter, query, lastPlayed.firstOrNull())
        }.distinctUntilChanged()

    private fun gamesPagingSource(
        filter: LibraryFilter,
        query: String,
        sort: LibrarySort,
    ) = retrogradeDb.gameDao().selectPaged(
        systemIds = (filter as? LibraryFilter.System)?.systemIds(),
        favoritesOnly = filter is LibraryFilter.Favorites,
        query = query,
        order = sort.order,
        systemOrder = consoleOrder,
    )

    /** System ids in the dock's console order. */
    private val consoleOrder by lazy {
        MetaSystemID.entries
            .sortedBy { appContext.getString(it.titleResId) }
            .flatMap { meta -> meta.systemIDs.map { it.dbname } }
    }

    private fun LibraryFilter.System.systemIds() = metaSystemID.systemIDs.map { it.dbname }

    private fun readDisplayOptions() =
        LibraryDisplayOptions(
            consoleBarBottomInLandscape = preferences.getBoolean(consoleBarBottomKey, false),
            carouselStyle = ConsoleCarouselStyle.fromPreference(preferences.getString(carouselStyleKey, null)),
        )

    companion object {
        private const val ZOOM_DENSITY_KEY = "pref_library_zoom_density"
        private const val LIST_ZOOM_KEY = "pref_library_list_zoom"
        private const val LAYOUT_KEY = "pref_library_layout"
        private const val SORT_KEY = "pref_library_sort"
        const val MAX_ZOOM_DENSITY = 2
        const val MAX_LIST_ZOOM = 1
    }
}

enum class LibraryLayout {
    CONSOLE,
    GRID,
    LIST,
}

enum class ConsoleCarouselStyle(val preferenceValue: String, val titleRes: Int) {
    FLIP("flip", R.string.settings_carousel_style_flip),
    SCROLL("scroll", R.string.settings_carousel_style_scroll),
    ;

    companion object {
        val default = SCROLL

        fun fromPreference(value: String?): ConsoleCarouselStyle =
            entries.firstOrNull { it.preferenceValue == value } ?: default
    }
}

enum class LibrarySort(val order: GameOrder) {
    TITLE(GameOrder.TITLE),
    CONSOLE(GameOrder.CONSOLE),
    RECENTLY_PLAYED(GameOrder.RECENTLY_PLAYED),
    MOST_PLAYED(GameOrder.MOST_PLAYED),
    RECENTLY_ADDED(GameOrder.RECENTLY_ADDED),
    FAVORITES_FIRST(GameOrder.FAVORITES_FIRST),
}

/**
 * The game shown as the pinned Continue tile, which the library shows for every game with no search,
 * or null when there is none. Must match the screen's condition for showing the tile.
 */
internal fun pinnedContinueGameId(
    filter: LibraryFilter,
    query: String,
    lastPlayed: Game?,
): Int? = lastPlayed?.id?.takeIf { filter is LibraryFilter.All && query.isBlank() }

/**
 * L1/R1 order: Favorites, All, then each console in the dock, wrapping at both ends. From a view
 * that isn't in the list, stepping starts at All.
 */
internal fun cycledFilter(
    current: LibraryFilter,
    systems: List<MetaSystemID>,
    delta: Int,
): LibraryFilter {
    val items =
        buildList {
            add(LibraryFilter.Favorites)
            add(LibraryFilter.All)
            systems.forEach { add(LibraryFilter.System(it)) }
        }
    val index = items.indexOf(current).let { if (it < 0) 1 else it }
    return items[(index + delta).mod(items.size)]
}

/**
 * The consoles in the dock, each once and ordered by [title]: those added by hand, those with
 * games, and the startup view's console so it can always be shown.
 */
internal fun dockSystems(
    registered: Set<MetaSystemID>,
    counts: List<SystemCount>,
    startup: LibraryFilter,
    title: (MetaSystemID) -> String,
): List<MetaSystemID> {
    val withGames =
        counts
            .mapNotNull { count ->
                if (count.count <= 0) return@mapNotNull null
                runCatching { GameSystem.findById(count.systemId).metaSystemID() }.getOrNull()
            }.toSet()
    return (registered + withGames + listOfNotNull((startup as? LibraryFilter.System)?.metaSystemID))
        .distinct()
        .sortedBy(title)
}

/** When the startup view changes while it is showing, the library moves to All. */
internal fun filterAfterStartupChange(
    current: LibraryFilter,
    previousStartup: LibraryFilter,
    startup: LibraryFilter,
): LibraryFilter = if (startup != previousStartup && current == previousStartup) LibraryFilter.All else current

/** Whether the user has picked a games folder yet. */
internal fun hasGamesFolder(context: Context): Boolean = !GamesFolders(context).isEmpty()
