package dev.metzook.teleprompter.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.metzook.teleprompter.asr.AsrModel
import dev.metzook.teleprompter.asr.AsrModels
import dev.metzook.teleprompter.asr.ModelDownloads
import dev.metzook.teleprompter.asr.ModelStatus
import dev.metzook.teleprompter.session.FollowTraceWriter
import dev.metzook.teleprompter.settings.FrameMargins
import dev.metzook.teleprompter.settings.GestureSlot
import dev.metzook.teleprompter.settings.PrompterAction
import dev.metzook.teleprompter.settings.PrompterSettings
import dev.metzook.teleprompter.settings.ScreenOrientation
import dev.metzook.teleprompter.settings.SettingsRepository
import dev.metzook.teleprompter.ui.components.GroupLabel
import dev.metzook.teleprompter.ui.components.MarkerIcons
import dev.metzook.teleprompter.ui.components.MarkerSwitch
import dev.metzook.teleprompter.ui.components.Panel
import dev.metzook.teleprompter.ui.components.PanelRow
import dev.metzook.teleprompter.ui.components.Progress
import dev.metzook.teleprompter.ui.components.Spacing
import dev.metzook.teleprompter.ui.prompter.START_ON_VOICE
import dev.metzook.teleprompter.ui.theme.Marker
import dev.metzook.teleprompter.ui.voice.describe
import dev.metzook.teleprompter.ui.voice.rememberModelDownloadStarter
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val COUNTDOWN_CHOICES = listOf(0, 1, 2, 3, 5, START_ON_VOICE)

private fun countdownLabel(sec: Int) = when (sec) {
    0 -> "Off"
    START_ON_VOICE -> "Start on voice"
    else -> "$sec s"
}

private fun FrameMargins.describe(): String =
    if (!isSet) "Full screen"
    else "${(h * 100).roundToInt()} % / ${(v * 100).roundToInt()} %"

/** The folder's own name from a SAF tree URI ("primary:Notes/Vidéos" → "Vidéos"). */
private fun folderName(uri: String): String =
    runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(uri)) }.getOrNull()
        ?.substringAfterLast(':')?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "Linked"

@Composable
fun SettingsScreen(
    settingsRepo: SettingsRepository,
    downloads: ModelDownloads,
    onSetupGuide: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val settings by settingsRepo.settings.collectAsState(initial = PrompterSettings())
    val modelStatuses by downloads.statuses(AsrModels.ALL).collectAsState(initial = emptyMap())
    val startDownload = rememberModelDownloadStarter(downloads)
    val c = Marker.colors

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            scope.launch { settingsRepo.setVaultUri(uri.toString()) }
        }
    }

    // Every follow session writes a trace (matcher inputs and outputs) that
    // replays in the JVM test harness; sharing the last one is how "it
    // stopped following" gets debugged from data.
    val traceDir = File(context.getExternalFilesDir(null), "traces")
    val latestTrace = remember { FollowTraceWriter.latest(traceDir) }

    Surface(color = c.bg, contentColor = c.fg, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 8.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(MarkerIcons.Back, contentDescription = "Back", tint = c.fg)
                }
                Text("Settings", style = MaterialTheme.typography.titleLarge, color = c.fg)
            }
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screen),
            ) {
                GroupLabel("Prompter")
                Panel {
                    PanelRow("Full brightness") {
                        MarkerSwitch(settings.maxBrightness, { scope.launch { settingsRepo.setMaxBrightness(it) } })
                    }
                    MenuRow(
                        label = "Countdown",
                        options = COUNTDOWN_CHOICES,
                        selected = settings.countdownSec,
                        labelOf = ::countdownLabel,
                        onSelect = { scope.launch { settingsRepo.setCountdownSec(it) } },
                    )
                    MenuRow(
                        label = "Orientation",
                        options = ScreenOrientation.entries,
                        selected = settings.orientation,
                        labelOf = { it.label },
                        onSelect = { scope.launch { settingsRepo.setOrientation(it) } },
                    )
                    val framed = settings.marginsPortrait.isSet || settings.marginsLandscape.isSet
                    PanelRow(
                        "Reading frame",
                        value = if (framed) null else "Full screen",
                        detail = if (framed) {
                            "Portrait ${settings.marginsPortrait.describe()}, " +
                                "landscape ${settings.marginsLandscape.describe()}"
                        } else null,
                    ) {
                        if (framed) {
                            RowAction("Reset") {
                                scope.launch {
                                    settingsRepo.setMargins(landscape = false, value = FrameMargins())
                                    settingsRepo.setMargins(landscape = true, value = FrameMargins())
                                }
                            }
                        }
                    }
                    PanelRow("Pinch to resize text") {
                        MarkerSwitch(settings.pinchResize, { scope.launch { settingsRepo.setPinchResize(it) } })
                    }
                }

                GroupLabel("Voice")
                Panel {
                    AsrModels.ALL.forEach { model ->
                        ModelRow(
                            model = model,
                            status = modelStatuses[model.id] ?: ModelStatus.Absent,
                            isDefault = settings.asrModelId == model.id,
                            onSelect = { scope.launch { settingsRepo.setAsrModelId(model.id) } },
                            onDownload = { startDownload(listOf(model)) },
                            onCancel = { downloads.cancel(model) },
                            onDelete = { downloads.delete(model) },
                        )
                    }
                    PanelRow("Live transcript") {
                        MarkerSwitch(settings.asrOverlay, { scope.launch { settingsRepo.setAsrOverlay(it) } })
                    }
                }

                GroupLabel("Remotes and gestures")
                Panel {
                    GestureSlot.entries.forEach { slot ->
                        MenuRow(
                            label = slot.label,
                            options = PrompterAction.entries,
                            selected = settings.gestures[slot] ?: slot.default,
                            labelOf = { it.label },
                            onSelect = { scope.launch { settingsRepo.setGesture(slot, it) } },
                        )
                    }
                }

                GroupLabel("App")
                Panel {
                    val vault = settings.vaultUri
                    PanelRow(
                        "Notes folder",
                        value = vault?.let(::folderName) ?: "None",
                        onClick = { pickFolder.launch(null) },
                    )
                    if (vault != null) {
                        PanelRow("Unlink notes folder", onClick = { scope.launch { settingsRepo.setVaultUri(null) } })
                    }
                    PanelRow("Setup guide", onClick = onSetupGuide)
                    if (latestTrace != null) {
                        PanelRow("Share last follow trace", onClick = {
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", latestTrace)
                            context.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "text/tab-separated-values"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    },
                                    "Share follow trace",
                                ),
                            )
                        })
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun RowAction(text: String, onClick: () -> Unit) {
    // Flush right, so the action lines up with the values in other rows.
    TextButton(onClick = onClick, contentPadding = PaddingValues(start = 14.dp, end = 0.dp)) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = Marker.colors.fg)
    }
}

/** A setting with a few fixed values: the value shows, tapping opens the list. */
@Composable
private fun <T> MenuRow(
    label: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        PanelRow(label, value = labelOf(selected), onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(Marker.colors.soft)) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(labelOf(option)) },
                    trailingIcon = if (option == selected) {
                        { Icon(MarkerIcons.Check, contentDescription = null) }
                    } else null,
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

/**
 * One speech model: its language, its state, and the one action that state
 * allows. Each script uses the model for its language; the default one (tap
 * an installed row) covers scripts in any other language.
 */
@Composable
private fun ModelRow(
    model: AsrModel,
    status: ModelStatus,
    isDefault: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val c = Marker.colors
    val installed = status == ModelStatus.Installed
    Column(Modifier.fillMaxWidth().background(c.soft)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = installed && !isDefault, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(model.languageName, style = MaterialTheme.typography.bodyLarge, color = c.fg, modifier = Modifier.weight(1f))
            val value = when (status) {
                ModelStatus.Installed -> if (isDefault) "Default" else null
                ModelStatus.Absent -> model.sizeLabel
                is ModelStatus.Downloading -> "${(status.progress.fraction * 100).toInt()} %"
                else -> status.describe()
            }
            if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = c.mute)
            when (status) {
                ModelStatus.Installed -> RowAction("Delete", onDelete)
                is ModelStatus.Downloading, is ModelStatus.Waiting -> RowAction("Cancel", onCancel)
                is ModelStatus.Failed -> RowAction("Retry", onDownload)
                ModelStatus.Absent -> RowAction("Download", onDownload)
            }
        }
        if (status is ModelStatus.Downloading || status is ModelStatus.Waiting) {
            Progress((status as? ModelStatus.Downloading)?.progress?.fraction, Modifier.padding(bottom = 8.dp))
        }
        if (status is ModelStatus.Failed) {
            Text(
                status.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
    }
}
