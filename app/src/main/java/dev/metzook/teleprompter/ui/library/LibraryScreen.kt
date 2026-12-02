@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package dev.metzook.teleprompter.ui.library

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.metzook.teleprompter.settings.PrompterSettings
import dev.metzook.teleprompter.settings.SettingsRepository
import dev.metzook.teleprompter.ui.components.GroupLabel
import dev.metzook.teleprompter.ui.components.HighlightedText
import dev.metzook.teleprompter.ui.components.MarkerIcons
import dev.metzook.teleprompter.ui.components.OptionPanel
import dev.metzook.teleprompter.ui.components.PrimaryAction
import dev.metzook.teleprompter.ui.components.SecondaryAction
import dev.metzook.teleprompter.ui.components.Spacing
import dev.metzook.teleprompter.ui.components.Wordmark
import dev.metzook.teleprompter.ui.components.scriptSources
import dev.metzook.teleprompter.ui.importing.AddScriptSheet
import dev.metzook.teleprompter.ui.importing.rememberImportActions
import dev.metzook.teleprompter.ui.theme.Marker
import dev.metzook.teleprompter.vault.ScriptMeta
import dev.metzook.teleprompter.vault.ScriptRepository
import dev.metzook.teleprompter.vault.VaultStore
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LibraryScreen(
    repo: ScriptRepository,
    settingsRepo: SettingsRepository,
    onOpen: (String) -> Unit,
    onEditLocal: (String?) -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by settingsRepo.settings.collectAsState(initial = PrompterSettings())
    val c = Marker.colors

    var locals by remember { mutableStateOf<List<ScriptMeta>?>(null) }
    var vaultScripts by remember { mutableStateOf<List<VaultStore.VaultScript>>(emptyList()) }
    var vaultError by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<ScriptMeta?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var refreshing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val imports = rememberImportActions()

    val pickVault = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
            scope.launch { settingsRepo.setVaultUri(uri.toString()) }
        }
    }

    LaunchedEffect(settings.vaultUri, refreshTick) {
        locals = withContext(Dispatchers.IO) { repo.local.list() }
        val uriString = settings.vaultUri
        if (uriString == null) {
            vaultScripts = emptyList()
            vaultError = false
        } else {
            val uri = Uri.parse(uriString)
            // Show the last known listing instantly; the slow SAF walk runs
            // behind it and only replaces the list once it lands. The walk is
            // skipped entirely when a recent one already ran (pull to refresh
            // forces it via refreshTick).
            val cached = withContext(Dispatchers.IO) { repo.vault.cached(uri) }
            if (cached != null) {
                vaultScripts = cached
                vaultError = false
            }
            if (refreshTick > 0 || !repo.vault.isFresh(uri, maxAgeMs = 60_000)) {
                val result = withContext(Dispatchers.IO) {
                    runCatching { repo.vault.list(uri) }
                }
                val fresh = result.getOrNull()
                if (!fresh.isNullOrEmpty()) {
                    vaultScripts = fresh
                    vaultError = false
                } else if (vaultScripts.isEmpty()) {
                    vaultError = true
                }
            }
        }
        refreshing = false
    }

    Surface(color = c.bg, contentColor = c.fg, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(start = Spacing.screen, end = 14.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Wordmark(Modifier.weight(1f))
                IconButton(onClick = onSettings) {
                    Icon(MarkerIcons.Gear, contentDescription = "Settings", tint = c.fg)
                }
            }

            val localList = locals
            when {
                localList == null -> Spacer(Modifier.weight(1f))
                localList.isEmpty() && settings.vaultUri == null -> EmptyLibrary(
                    onLinkFolder = { pickVault.launch(null) },
                    onWrite = { onEditLocal(null) },
                    onOpenDemo = {
                        scope.launch {
                            val name = withContext(Dispatchers.IO) {
                                repo.local.ensureDemo(Locale.getDefault().language)
                            }
                            onOpen(repo.localId(name))
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                else -> {
                    val pull = rememberPullToRefreshState()
                    PullToRefreshBox(
                        isRefreshing = refreshing,
                        onRefresh = {
                            refreshing = true
                            refreshTick++
                        },
                        state = pull,
                        indicator = {
                            PullToRefreshDefaults.Indicator(
                                state = pull,
                                isRefreshing = refreshing,
                                containerColor = c.soft,
                                color = c.fg,
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                        },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
                        ) {
                            val last = settings.lastScriptId
                            if (settings.vaultUri != null) {
                                item(key = "header-vault") { ListLabel("Notes folder") }
                                if (vaultScripts.isEmpty()) {
                                    item(key = "vault-empty") {
                                        Text(
                                            if (vaultError) "Couldn't read the notes folder. Link it again in Settings."
                                            else "No Markdown files in this folder.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = c.mute,
                                            modifier = Modifier.padding(start = TimeColumn, end = Spacing.screen, top = 4.dp, bottom = 8.dp),
                                        )
                                    }
                                }
                                items(vaultScripts, key = { it.documentUri.toString() }) { v ->
                                    val id = repo.vaultId(v.documentUri)
                                    ScriptRow(
                                        title = v.title,
                                        minutes = null,
                                        meta = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(v.modifiedAt)),
                                        current = id == last,
                                        onClick = { onOpen(id) },
                                    )
                                }
                                if (localList.isNotEmpty()) item(key = "header-local") { ListLabel("On this phone") }
                            }
                            items(localList, key = { it.id }) { meta ->
                                val id = repo.localId(meta.id)
                                var menu by remember { mutableStateOf(false) }
                                Box {
                                    ScriptRow(
                                        title = meta.title,
                                        minutes = estimatedMinutes(meta.wordCount, settings.wpm),
                                        meta = null,
                                        current = id == last,
                                        onClick = { onOpen(id) },
                                        onLongClick = { menu = true },
                                    )
                                    DropdownMenu(
                                        expanded = menu,
                                        onDismissRequest = { menu = false },
                                        offset = androidx.compose.ui.unit.DpOffset(TimeColumn, 0.dp),
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Edit") },
                                            leadingIcon = { Icon(MarkerIcons.Pen, null, Modifier.size(20.dp)) },
                                            onClick = {
                                                menu = false
                                                onEditLocal(meta.id)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete") },
                                            leadingIcon = { Icon(MarkerIcons.Close, null, Modifier.size(20.dp)) },
                                            onClick = {
                                                menu = false
                                                pendingDelete = meta
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Box(Modifier.padding(start = Spacing.screen, end = Spacing.screen, bottom = 18.dp, top = 6.dp)) {
                        PrimaryAction(
                            if (imports.busy) "Importing…" else "New script",
                            onClick = { adding = true },
                            enabled = !imports.busy,
                            icon = MarkerIcons.Plus,
                        )
                    }
                }
            }
        }
    }

    if (adding) {
        AddScriptSheet(
            scriptSources(
                onLinkFolder = { pickVault.launch(null) }.takeIf { settings.vaultUri == null },
                onWrite = { onEditLocal(null) },
                onPaste = imports.paste,
                onImportFile = imports.pickFile,
            ),
            onDismiss = { adding = false },
        )
    }

    pendingDelete?.let { meta ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete “${meta.title}”?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    scope.launch {
                        // Reload locals only — no reason to re-walk the vault.
                        locals = withContext(Dispatchers.IO) {
                            repo.local.delete(meta.id)
                            repo.local.list()
                        }
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}

/** Width of the hanging reading-time column. */
private val TimeColumn = 84.dp

private fun estimatedMinutes(words: Int, wpm: Int): Int =
    ceil(words / wpm.coerceAtLeast(1).toDouble()).toInt().coerceAtLeast(1)

@Composable
private fun ListLabel(text: String) {
    GroupLabel(text, Modifier.padding(start = TimeColumn - 4.dp))
}

/**
 * Reading time hangs in the left column ("9 min"), since that is what you
 * check before a take. The script the prompter last opened is highlighted.
 */
@Composable
private fun ScriptRow(
    title: String,
    minutes: Int?,
    meta: String?,
    current: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val c = Marker.colors
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(top = 12.dp, bottom = 12.dp, end = Spacing.screen),
    ) {
        Column(
            Modifier.width(TimeColumn).padding(end = 16.dp).alignByBaseline(),
            horizontalAlignment = Alignment.End,
        ) {
            if (minutes != null) {
                Text(
                    "$minutes",
                    style = MaterialTheme.typography.displaySmall.copy(fontSize = 34.sp, lineHeight = 34.sp),
                    color = c.fg,
                    textAlign = TextAlign.End,
                    modifier = Modifier.endAtBaseline(),
                )
                Text(
                    "min",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.mute,
                    modifier = Modifier.paddingFromBaseline(top = 17.dp),
                )
            }
        }
        Column(Modifier.weight(1f).alignByBaseline()) {
            HighlightedText(title, MaterialTheme.typography.titleLarge, on = current, maxLines = 2)
            if (meta != null) {
                Text(
                    meta,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.mute,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/**
 * Ends the layout at the text's baseline. Zen Maru carries Japanese-size
 * ascent and descent, so a big Latin numeral would otherwise sit in a tall,
 * mostly empty box; the label under it hangs from the baseline instead.
 */
private fun Modifier.endAtBaseline() = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    val baseline = p[FirstBaseline].takeIf { it != AlignmentLine.Unspecified } ?: p.height
    layout(p.width, baseline, mapOf(FirstBaseline to baseline)) { p.place(0, 0) }
}

/** No scripts and no folder: the ways in, nothing else. */
@Composable
private fun EmptyLibrary(
    onLinkFolder: () -> Unit,
    onWrite: () -> Unit,
    onOpenDemo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Spacer(Modifier.weight(0.6f))
        Column(Modifier.padding(horizontal = Spacing.screen)) {
            Text(
                "Add a script",
                style = MaterialTheme.typography.headlineLarge,
                color = Marker.colors.fg,
                modifier = Modifier.padding(bottom = 18.dp),
            )
            val imports = rememberImportActions()
            OptionPanel(scriptSources(onLinkFolder, onWrite, onPaste = imports.paste, onImportFile = imports.pickFile))
        }
        Spacer(Modifier.weight(1f))
        SecondaryAction(
            "Open the demo script",
            onClick = onOpenDemo,
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = 12.dp),
        )
    }
}
