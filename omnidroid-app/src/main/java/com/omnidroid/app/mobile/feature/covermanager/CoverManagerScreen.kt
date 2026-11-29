package com.omnidroid.app.mobile.feature.covermanager

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.SuccessResult
import coil.size.Size
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.ui.chromeColors
import com.omnidroid.app.mobile.shared.compose.ui.homeChromeColor
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor
import com.omnidroid.app.mobile.shared.compose.ui.LocalAdaptiveLayout
import com.omnidroid.app.mobile.shared.controller.LocalControllerNavigation
import com.omnidroid.app.mobile.shared.controller.controllerFocusGlow
import com.omnidroid.app.mobile.feature.library.LibrarySearchField
import com.omnidroid.app.mobile.feature.main.CoverSearchDialog
import com.omnidroid.app.shared.covers.CoverUtils
import com.omnidroid.app.shared.covers.CustomCoverManager
import com.omnidroid.app.shared.metadata.MetadataRepository
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.metadata.libretrodb.CoverSearchResult
import com.omnidroid.metadata.libretrodb.CoverSearcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

class CoverManagerViewModel(
    private val context: Context,
    private val database: RetrogradeDatabase,
) : ViewModel() {
    data class Issue(
        val game: Game,
        val reason: Int,
    )

    data class State(
        val issues: List<Issue> = emptyList(),
        val checked: Int = 0,
        val total: Int = 0,
        val running: Boolean = false,
        val finished: Boolean = false,
        val error: String? = null,
    )

    private val mutable = MutableStateFlow(State())
    val state = mutable.asStateFlow()
    private var job: Job? = null
    private var generation = 0
    private val repaired =
        java.util.concurrent.ConcurrentHashMap
            .newKeySet<Int>()

    fun scan() {
        job?.cancel()
        val scanGeneration = ++generation
        repaired.clear()
        job =
            viewModelScope.launch {
                mutable.value = State(running = true)
                try {
                    val games =
                        database
                            .gameDao()
                            .selectAll()
                            .filter { it.isAvailable }
                            .sortedBy { it.displayName.lowercase() }
                    mutable.update { it.copy(total = games.size) }
                    for (chunk in games.chunked(4)) {
                        val checked =
                            coroutineScope {
                                chunk
                                    .map { game ->
                                        async(Dispatchers.IO) { check(game) }
                                    }.awaitAll()
                            }
                        mutable.update {
                            it.copy(
                                issues =
                                    (
                                        it.issues +
                                            checked.filterNotNull().filterNot { issue ->
                                                issue.game.id in repaired
                                            }
                                    ).distinctBy { issue -> issue.game.id },
                                checked =
                                    it.checked + chunk.size,
                            )
                        }
                    }
                    mutable.update { it.copy(finished = true) }
                } catch (
                    cancelled: CancellationException,
                ) {
                    throw cancelled
                } catch (
                    failure: Exception,
                ) {
                    mutable.update { it.copy(error = context.getString(R.string.cover_manager_failed)) }
                    timber.log.Timber.w(failure)
                } finally {
                    if (scanGeneration == generation) mutable.update { it.copy(running = false) }
                }
            }
    }

    fun stop() {
        job?.cancel()
    }

    private suspend fun check(game: Game): Issue? {
        val data = CoverUtils.coverData(game)
        if (data == null) return Issue(game, R.string.cover_manager_missing)
        val result =
            withTimeoutOrNull(20_000) {
                context.imageLoader.execute(CoverUtils.coverRequest(context, game, size = Size(96, 96)))
            }
        if (result is SuccessResult) return null
        if (data is File) return Issue(game, R.string.cover_manager_broken)
        val sources = game.coverFrontUrl?.let(CoverSearcher::libretroSources).orEmpty()
        val missing =
            sources.isNotEmpty() && sources.all { CoverUtils.coverCache(context).failure(it)?.state == "missing" }
        return Issue(game, if (missing) R.string.cover_manager_missing else R.string.cover_manager_unverified)
    }

    fun apply(
        game: Game,
        result: CoverSearchResult,
        fullMatch: Boolean,
    ) {
        repaired.add(game.id)
        viewModelScope.launch {
            operation {
                MetadataRepository
                    .get(
                        context,
                    ).applyManualMatch(
                        game,
                        if (fullMatch) result.title else null,
                        result.coverUrl,
                        result.catalogMatch,
                    )
                recheck(game.id)
            }
        }
    }

    fun local(
        gameId: Int,
        uri: Uri,
    ) {
        repaired.add(gameId)
        viewModelScope.launch {
            operation {
                val game = database.gameDao().selectById(gameId) ?: return@operation
                val path = CustomCoverManager(context).saveCustomCover(gameId, uri)
                database.gameDao().update(game.copy(customCoverPath = path, customCoverOrigin = "user"))
                recheck(gameId)
            }
        }
    }

    fun recheckAsync(gameId: Int) {
        repaired.add(gameId)
        viewModelScope.launch { operation { recheck(gameId) } }
    }

    private suspend fun recheck(gameId: Int) {
        val game = database.gameDao().selectById(gameId)
        val issue = game?.let { withContext(Dispatchers.IO) { check(it) } }
        mutable.update {
            it.copy(
                issues =
                    it.issues.filterNot { entry -> entry.game.id == gameId } + listOfNotNull(issue),
            )
        }
    }

    private suspend fun operation(block: suspend () -> Unit) {
        try {
            block()
        } catch (
            cancelled: CancellationException,
        ) {
            throw cancelled
        } catch (
            failure: Exception,
        ) {
            mutable.update { it.copy(error = context.getString(R.string.cover_manager_failed)) }
            timber.log.Timber.w(failure)
        }
    }

    class Factory(
        private val context: Context,
        private val database: RetrogradeDatabase,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            CoverManagerViewModel(context.applicationContext, database) as T
    }
}

@Composable
fun CoverManagerScreen(
    vm: CoverManagerViewModel,
    coverSearcher: CoverSearcher,
    modifier: Modifier = Modifier,
) {
    val state by vm.state.collectAsState()
    var selected by remember { mutableStateOf<Game?>(null) }
    var pendingLocalId by rememberSaveable { mutableStateOf<Int?>(null) }
    var filter by rememberSaveable { mutableStateOf("") }
    val navigation = LocalControllerNavigation.current
    DisposableEffect(vm, navigation) {
        vm.scan()
        onDispose {
            vm.stop()
            navigation?.textInputActive = false
        }
    }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val id = pendingLocalId
            pendingLocalId = null
            if (id != null && uri != null) vm.local(id, uri)
        }
    Column(modifier.fillMaxSize().background(homeChromeColor).padding(horizontal = 16.dp).padding(top = 8.dp)) {
        LibrarySearchField(
            query = filter,
            onQueryChange = { filter = it },
            onClear = { filter = "" },
            onFocusChange = { navigation?.textInputActive = it },
            modifier = Modifier.fillMaxWidth().testTag("cover-manager-search"),
            trailing = {
                Text(
                    stringResource(R.string.cover_manager_missing_count, state.issues.count { it.reason != R.string.cover_manager_unverified }),
                    color = chromeColors.muted,
                    fontSize = (11 * LocalAdaptiveLayout.current.uiScale).sp,
                    maxLines = 1,
                    modifier = Modifier.padding(end = 8.dp),
                )
            },
        )
        if (state.running) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp).height(2.dp), color = libraryAccentColor)
        }
        state.error?.let {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(it, Modifier.weight(1f), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = vm::scan) { Text(stringResource(R.string.cover_manager_retry)) }
            }
        }
        val visible = state.issues.filter { it.game.displayName.contains(filter, true) }
        if (state.finished && visible.isEmpty()) {
            Text(
                stringResource(if (state.issues.isEmpty()) R.string.cover_manager_all_good else R.string.cover_manager_no_results),
                Modifier.padding(vertical = 24.dp), color = chromeColors.muted, style = MaterialTheme.typography.bodyMedium,
            )
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                R.string.cover_manager_missing to R.string.cover_manager_group_missing,
                R.string.cover_manager_broken to R.string.cover_manager_group_broken,
                R.string.cover_manager_unverified to R.string.cover_manager_group_unverified,
            ).forEach { (reason, title) ->
                val group = visible.filter { it.reason == reason }.sortedBy { it.game.displayName.lowercase() }
                if (group.isNotEmpty()) {
                    item(key = "group-$reason") {
                        Text(stringResource(title), Modifier.padding(top = 12.dp, bottom = 2.dp),
                            style = MaterialTheme.typography.labelLarge, color = libraryAccentColor)
                    }
                    items(group, key = { it.game.id }) { issue ->
                        CoverIssueRow(
                            game = issue.game,
                            onMatch = { selected = issue.game },
                            onLocal = {
                                pendingLocalId = issue.game.id
                                picker.launch("image/*")
                            },
                        )
                    }
                }
            }
        }
    }
    selected?.let { game ->
        CoverSearchDialog(
            game,
            coverSearcher,
            onDismiss = {
                selected = null
                vm.recheckAsync(game.id)
            },
            onUpdateCoverOnly = { vm.apply(game, it, false) },
            onFixFullMatch = { vm.apply(game, it, true) },
        )
    }
}

@Composable
private fun CoverIssueRow(game: Game, onMatch: () -> Unit, onLocal: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = onMatch,
        modifier = Modifier.fillMaxWidth().controllerFocusGlow(shape),
        shape = shape,
        color = chromeColors.panel,
        contentColor = chromeColors.content,
        border = BorderStroke(1.dp, chromeColors.panelBorder),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(36.dp, 48.dp).background(chromeColors.panelSelected, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Image, contentDescription = null, tint = chromeColors.faint, modifier = Modifier.size(20.dp))
                AsyncImage(CoverUtils.coverData(game), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(game.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(stringResource(GameSystem.findById(game.systemId).shortTitleResId), style = MaterialTheme.typography.labelSmall, color = chromeColors.muted)
            }
            IconButton(onClick = onMatch, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Outlined.Search, stringResource(R.string.cover_manager_fix), tint = libraryAccentColor, modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onLocal, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Outlined.FolderOpen, stringResource(R.string.cover_manager_local), tint = chromeColors.muted, modifier = Modifier.size(20.dp))
            }
        }
    }
}
