package com.omnidroid.app.mobile.feature.gamemenu.cheats

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Search
import com.omnidroid.app.mobile.shared.compose.ui.chromeColors
import com.omnidroid.app.mobile.shared.compose.ui.libraryAccentColor
import com.omnidroid.app.mobile.shared.compose.ui.localizedNumber
import com.omnidroid.app.mobile.shared.compose.ui.onLibraryAccentColor
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omnidroid.R
import com.omnidroid.app.shared.launchFilePicker
import com.omnidroid.app.mobile.feature.gamemenu.GameMenuRequest
import com.omnidroid.app.mobile.shared.compose.dialog.*
import com.omnidroid.app.mobile.shared.compose.sidemenu.*
import com.omnidroid.app.shared.cheats.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.io.IOException

class GameMenuCheatsViewModel(
    context: Context,
    private val request: GameMenuRequest,
) : ViewModel() {
    private val store = CheatsStore(File(context.filesDir, "cheats"))
    private val downloader = CheatsDownloader()
    private val folder = CheatSupport.folder(request.coreConfig.coreID, request.game.systemId)
    val supported = folder != null

    data class State(
        val cheats: List<Cheat> = emptyList(),
        val busy: Boolean = true,
        val error: String? = null,
        val matches: List<String>? = null,
    )

    private val mutable = MutableStateFlow(State())
    val state = mutable.asStateFlow()
    private val appContext = context.applicationContext
    private var loadedSuccessfully = false

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            runOperation {
                loadedSuccessfully = false
                val loaded = withContext(Dispatchers.IO) { store.load(request.game) }
                loadedSuccessfully = true
                mutable.update { it.copy(cheats = loaded) }
            }
        }
    }

    private suspend fun runOperation(block: suspend () -> Unit) {
        mutable.update { it.copy(busy = true, error = null) }
        try {
            block()
        } catch (
            cancelled: CancellationException,
        ) {
            throw cancelled
        } catch (
            error: Exception,
        ) {
            mutable.update { it.copy(error = appContext.getString(R.string.cheats_operation_failed)) }
            timber.log.Timber.w(error)
        } finally {
            mutable.update { it.copy(busy = false) }
        }
    }

    fun change(transform: (List<Cheat>) -> List<Cheat>) {
        if (state.value.busy || !loadedSuccessfully) return
        mutable.update { it.copy(busy = true) }
        com.omnidroid.app.OmnidroidApplication.scope(appContext).launch {
            runOperation {
                val next = transform(state.value.cheats)
                withContext(Dispatchers.IO) { store.save(request.game, next) }
                mutable.update { it.copy(cheats = next) }
            }
        }
    }

    fun find() {
        if (state.value.busy || folder == null || !loadedSuccessfully) return
        mutable.update { it.copy(busy = true) }
        viewModelScope.launch {
            runOperation {
                val matches = downloader.find(folder, request.game.displayName)
                if (matches.size == 1) {
                    downloadAndMerge(folder, matches.single())
                } else {
                    mutable.update { it.copy(matches = matches) }
                }
            }
        }
    }

    fun importFile(name: String) {
        if (state.value.busy || folder == null || !loadedSuccessfully) return
        mutable.update { it.copy(busy = true) }
        viewModelScope.launch {
            runOperation {
                downloadAndMerge(folder, name)
            }
        }
    }

    private suspend fun downloadAndMerge(folder: String, name: String) {
        merge(downloader.download(folder, name))
    }

    /** Adds the codes of a libretro .cht file on the device. They start switched off. */
    fun importFile(uri: Uri) {
        if (folder == null) return
        viewModelScope.launch {
            // The list may still be loading when Android recreated this screen behind the file picker.
            state.first { !it.busy }
            if (!loadedSuccessfully) return@launch
            runOperation {
                val file =
                    withContext(Dispatchers.IO) {
                        try {
                            val input = appContext.contentResolver.openInputStream(uri) ?: throw IOException("No content")
                            val name = DocumentFile.fromSingleUri(appContext, uri)?.name
                            input.use { name.orEmpty() to ChtParser.read(it) }
                        } catch (
                            cancelled: CancellationException,
                        ) {
                            throw cancelled
                        } catch (
                            error: Exception,
                        ) {
                            timber.log.Timber.w(error, "Cannot import the cheat file")
                            null
                        }
                    }
                if (file == null) {
                    mutable.update { it.copy(error = appContext.getString(R.string.cheats_import_failed)) }
                    return@runOperation
                }
                val (name, imported) = file
                val added = merge(imported)
                val message = appContext.getString(R.string.cheats_imported, added, name)
                Toast.makeText(appContext, message, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Returns how many codes were new. Codes already in the list stay as they are. */
    private suspend fun merge(imported: List<Cheat>): Int {
        val before = state.value.cheats
        val next = (before + imported).distinctBy { it.code }
        withContext(Dispatchers.IO + NonCancellable) { store.save(request.game, next) }
        mutable.update { it.copy(cheats = next, matches = null) }
        return next.size - before.size
    }

    fun dismissMatches() {
        mutable.update { it.copy(matches = null) }
    }

    fun valid(cheat: Cheat) = supported && CheatSupport.valid(cheat, request.game.systemId)

    class Factory(
        private val context: Context,
        private val request: GameMenuRequest,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = GameMenuCheatsViewModel(context, request) as T
    }
}

@Composable
private fun CheatCount(count: Int, label: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        Text(localizedNumber(count), style = MaterialTheme.typography.titleLarge, color = libraryAccentColor)
        Text(label, style = MaterialTheme.typography.bodyMedium, color = chromeColors.muted)
    }
}

@Composable
private fun CheatActionButton(
    label: String,
    enabled: Boolean,
    modifier: Modifier,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, chromeColors.panelBorder),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = chromeColors.content),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun CheatSearchField(value: String, onValueChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = chromeColors.content),
        cursorBrush = SolidColor(libraryAccentColor),
        modifier = Modifier.fillMaxWidth().testTag("cheats-search"),
        decorationBox = { input ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    .border(1.dp, chromeColors.panelBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null, tint = chromeColors.muted, modifier = Modifier.size(18.dp))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(stringResource(R.string.cheats_filter), style = MaterialTheme.typography.bodyMedium, color = chromeColors.muted)
                    input()
                }
                if (value.isNotEmpty()) {
                    IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Clear, contentDescription = stringResource(R.string.cheats_clear_search), modifier = Modifier.size(16.dp))
                    }
                }
            }
        },
    )
}

@Composable
private fun CompactCheatRow(
    cheat: Cheat,
    valid: Boolean,
    canToggle: Boolean,
    canEdit: Boolean,
    canDelete: Boolean,
    toggleModifier: Modifier,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            toggleModifier.weight(1f).toggleable(value = cheat.enabled, enabled = canToggle, role = Role.Switch, onValueChange = onToggle).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Switch(
                checked = cheat.enabled,
                onCheckedChange = null,
                enabled = canToggle,
                modifier = Modifier.scale(0.78f),
                colors = SwitchDefaults.colors(checkedTrackColor = libraryAccentColor, checkedThumbColor = onLibraryAccentColor),
            )
            Column(Modifier.weight(1f)) {
                Text(cheat.description, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (cheat.enabled) libraryAccentColor else chromeColors.content)
                if (!valid) Text(stringResource(R.string.cheats_invalid), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall, maxLines = 2)
            }
        }
        IconButton(onClick = onEdit, enabled = canEdit, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Outlined.Edit, stringResource(R.string.cheats_edit), modifier = Modifier.size(18.dp), tint = chromeColors.muted)
        }
        IconButton(
            onClick = onDelete,
            enabled = canDelete,
            modifier = Modifier.size(40.dp),
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                contentColor = MaterialTheme.colorScheme.error,
            ),
        ) {
            Icon(Icons.Outlined.Delete, stringResource(R.string.cheats_delete), modifier = Modifier.size(18.dp))
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = chromeColors.divider, thickness = 0.5.dp)
}

@Composable
fun GameMenuCheatsScreen(
    vm: GameMenuCheatsViewModel,
    request: GameMenuRequest,
    hardcoreActive: Boolean,
) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) vm.importFile(uri)
        }
    var filter by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Int?>(null) }
    var deleting by remember { mutableStateOf<Int?>(null) }
    var description by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    fun edit(index: Int) {
        editing = index
        description =
            state.cheats
                .getOrNull(index)
                ?.description
                .orEmpty()
        code =
            state.cheats
                .getOrNull(index)
                ?.code
                .orEmpty()
    }
    Surface(color = chromeColors.menu, contentColor = chromeColors.content) {
    SideMenuPage("cheats") {
        MenuSection("cheats-content") {
            val canManage = vm.supported && !state.busy && !hardcoreActive
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    CheatCount(state.cheats.count { it.enabled }, stringResource(R.string.cheats_enabled), Modifier.weight(1f))
                    VerticalDivider(Modifier.height(24.dp), color = chromeColors.divider)
                    CheatCount(state.cheats.size, stringResource(R.string.cheats_available), Modifier.weight(1f))
                }
                Button(
                    onClick = vm::find,
                    enabled = canManage,
                    modifier = itemModifier("find-cheats", canManage, Modifier.fillMaxWidth()),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = libraryAccentColor, contentColor = onLibraryAccentColor),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Outlined.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.cheats_find))
                }
                if (hardcoreActive) Text(stringResource(R.string.ra_hardcore_blocked_cheats), style = MaterialTheme.typography.bodySmall)
                if (!vm.supported) Text(stringResource(R.string.cheats_unsupported), style = MaterialTheme.typography.bodySmall)
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                state.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = vm::reload, enabled = !state.busy) { Text(stringResource(R.string.cheats_retry)) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CheatActionButton(
                        stringResource(R.string.cheats_import_file),
                        enabled = canManage,
                        modifier = itemModifier("import-cheats", canManage, Modifier.weight(1f)),
                        icon = Icons.Outlined.FileOpen,
                    ) { launchFilePicker(context, filePicker) }
                    CheatActionButton(
                        stringResource(R.string.cheats_add),
                        enabled = canManage,
                        modifier = itemModifier("add-cheat", canManage, Modifier.weight(1f)),
                        icon = Icons.Outlined.Add,
                    ) { edit(-1) }
                }
                val canDisable = !state.busy && state.cheats.any { it.enabled }
                CheatActionButton(
                    stringResource(R.string.cheats_disable_all),
                    enabled = canDisable,
                    modifier = itemModifier("disable-cheats", canDisable, Modifier.fillMaxWidth()),
                ) { vm.change { list -> list.map { it.copy(enabled = false) } } }
                CheatSearchField(filter, { filter = it })
            }
            Spacer(Modifier.height(8.dp))
            val visible =
                state.cheats.withIndex().filter {
                    it.value.description.contains(filter, true) ||
                        it.value.code.contains(filter, true)
                }
            if (!state.busy && visible.isEmpty()) {
                Text(stringResource(if (state.cheats.isEmpty()) R.string.cheats_empty else R.string.cheats_no_filtered), Modifier.padding(16.dp), color = chromeColors.muted)
            }
            visible.forEach { (index, cheat) ->
                key(index, cheat.code) {
                    val canToggle = !state.busy && !hardcoreActive && vm.valid(cheat)
                    CompactCheatRow(
                        cheat = cheat,
                        valid = vm.valid(cheat),
                        canToggle = canToggle,
                        canEdit = !state.busy && !hardcoreActive,
                        canDelete = !state.busy,
                        toggleModifier = itemModifier("cheat-$index", canToggle, Modifier),
                        onToggle = { enabled -> vm.change { it.mapIndexed { i, c -> if (i == index) c.copy(enabled = enabled) else c } } },
                        onEdit = { edit(index) },
                        onDelete = { deleting = index },
                    )
                }
            }
            Text(
                stringResource(R.string.cheats_attribution),
                Modifier.padding(12.dp).clickable {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/libretro/libretro-database/tree/master/cht")))
                },
                style = MaterialTheme.typography.labelSmall,
                color = chromeColors.muted,
            )
        }
    }
    }
    state.matches?.let { matches ->
        OmnidroidDialog(
            onDismissRequest = vm::dismissMatches,
            width = DialogWidth.Expanded,
            title = { Text(stringResource(if (matches.isEmpty()) R.string.cheats_find else R.string.cheats_choose_file)) },
            text = {
                Column {
                    if (matches.isEmpty()) Text(stringResource(R.string.cheats_no_matches))
                    matches.forEach { name ->
                        OmnidroidDialogButton(
                            onClick = { vm.importFile(name) },
                            enabled = !state.busy,
                            modifier = Modifier.fillMaxWidth(),
                            role = DialogActionRole.Alternative,
                        ) { Text(name.removeSuffix(".cht")) }
                    }
                }
            },
            dismissButton = {
                OmnidroidDialogButton(
                    onClick = vm::dismissMatches,
                ) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    editing?.let { index ->
        val next =
            Cheat(
                description.trim(),
                code
                    .lineSequence()
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                    .joinToString("+"),
                state.cheats.getOrNull(index)?.enabled ?: false,
            )
        val valid = next.description.isNotBlank() && vm.valid(next) && next.code.length <= 8192 && !hardcoreActive
        OmnidroidDialog(
            onDismissRequest = { editing = null },
            width = DialogWidth.Expanded,
            title = { Text(stringResource(if (index < 0) R.string.cheats_add else R.string.cheats_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OmnidroidDialogTextField(description, {
                        description = it.take(200)
                    }, label = {
                        Text(
                            stringResource(R.string.cheats_name),
                        )
                    }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OmnidroidDialogTextField(code, {
                        code = it.take(8192)
                    }, label = {
                        Text(
                            stringResource(R.string.cheats_code),
                        )
                    }, singleLine = false, modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.cheats_editor_hint), style = MaterialTheme.typography.bodySmall)
                    if (code.isNotBlank() &&
                        !valid
                    ) {
                        Text(stringResource(R.string.cheats_invalid), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                OmnidroidDialogButton(onClick = {
                    vm.change { list ->
                        if (index <
                            0
                        ) {
                            (list + next).distinctBy { it.code }
                        } else {
                            list.mapIndexed { i, c ->
                                if (i ==
                                    index
                                ) {
                                    next
                                } else {
                                    c
                                }
                            }
                        }
                    }
                    editing = null
                }, enabled = valid && !state.busy) { Text(stringResource(R.string.cheats_save)) }
            },
            dismissButton = {
                OmnidroidDialogButton(
                    onClick = { editing = null },
                ) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    deleting?.let { index ->
        OmnidroidDialog(
            onDismissRequest = { deleting = null },
            destructive = true,
            title = {
                Text(stringResource(R.string.cheats_delete))
            },
            text = {
                Text(
                    state.cheats
                        .getOrNull(index)
                        ?.description
                        .orEmpty(),
                )
            },
            confirmButton = {
                OmnidroidDialogButton(onClick = {
                    vm.change { it.filterIndexed { i, _ -> i != index } }
                    deleting =
                        null
                }) { Text(stringResource(R.string.cheats_delete)) }
            },
            dismissButton = {
                OmnidroidDialogButton(
                    onClick = { deleting = null },
                ) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
