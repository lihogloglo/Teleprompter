package dev.metzook.teleprompter.ui.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import dev.metzook.teleprompter.asr.AsrModel
import dev.metzook.teleprompter.asr.ModelDownloadWorker
import dev.metzook.teleprompter.asr.ModelDownloads
import dev.metzook.teleprompter.asr.ModelStatus
import dev.metzook.teleprompter.asr.NetworkKind

/** Why a voice mode wants the microphone, shown before the system prompt. */
const val MIC_REASON =
    "The prompter listens through the microphone. Speech becomes text on the phone, and no audio is kept."

/**
 * Microphone access for one screen. Every place that turns a voice mode on
 * goes through [request] and handles a refusal itself (docs/open-prompter-review.md §3:
 * never assume another flow already asked).
 */
class MicAccess internal constructor(
    private val context: Context,
    private val onRequest: (withReason: Boolean) -> Unit,
    private val blockedState: () -> Boolean,
) {
    val granted: Boolean
        get() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /** Refused for good: the system won't ask again, only app settings can change it. */
    val blocked: Boolean get() = !granted && blockedState()

    /** Reports through the screen's callback. [withReason] shows [MIC_REASON] first. */
    fun request(withReason: Boolean = true) = onRequest(withReason)

    fun openAppSettings() {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private enum class MicDialog { REASON, BLOCKED }

@Composable
fun rememberMicAccess(onResult: (granted: Boolean) -> Unit): MicAccess {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val latest by rememberUpdatedState(onResult)
    var dialog by remember { mutableStateOf<MicDialog?>(null) }
    var blocked by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        // After a refusal, no rationale flag means the system won't show its
        // prompt again ("don't ask again", or a second refusal).
        if (!ok) {
            blocked = activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false
        }
        latest(ok)
    }
    val access = remember(context) {
        lateinit var self: MicAccess
        self = MicAccess(
            context = context,
            onRequest = { withReason ->
                when {
                    self.granted -> latest(true)
                    blocked -> dialog = MicDialog.BLOCKED
                    withReason -> dialog = MicDialog.REASON
                    else -> launcher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            blockedState = { blocked },
        )
        self
    }

    when (dialog) {
        MicDialog.REASON -> AlertDialog(
            onDismissRequest = {
                dialog = null
                latest(false)
            },
            text = { Text(MIC_REASON) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    launcher.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text("Allow microphone") }
            },
            dismissButton = {
                TextButton(onClick = {
                    dialog = null
                    latest(false)
                }) { Text("Not now") }
            },
        )
        MicDialog.BLOCKED -> AlertDialog(
            onDismissRequest = {
                dialog = null
                latest(false)
            },
            text = { Text("Microphone access is off for this app.") },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    latest(false)
                    access.openAppSettings()
                }) { Text("Open settings") }
            },
            dismissButton = {
                TextButton(onClick = {
                    dialog = null
                    latest(false)
                }) { Text("Not now") }
            },
        )
        null -> {}
    }
    return access
}

/**
 * Starts speech-model downloads the same way everywhere: asks once for the
 * notification permission (the progress notification), and on a metered
 * network asks whether to use mobile data or wait for Wi-Fi. No network at all
 * just queues the work; it starts when a connection comes back.
 */
@Composable
fun rememberModelDownloadStarter(
    downloads: ModelDownloads,
    onStarted: () -> Unit = {},
): (List<AsrModel>) -> Unit {
    val latestStarted by rememberUpdatedState(onStarted)
    var meteredAsk by remember { mutableStateOf<List<AsrModel>?>(null) }
    val context = LocalContext.current
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    meteredAsk?.let { models ->
        val size = models.sumOf { it.sizeBytes }
        AlertDialog(
            onDismissRequest = { meteredAsk = null },
            text = { Text("You're on mobile data. The download is ${ModelDownloadWorker.mb(size)}.") },
            confirmButton = {
                TextButton(onClick = {
                    meteredAsk = null
                    models.forEach { downloads.start(it, wifiOnly = false, replace = true) }
                    latestStarted()
                }) { Text("Download now") }
            },
            dismissButton = {
                TextButton(onClick = {
                    meteredAsk = null
                    models.forEach { downloads.start(it, wifiOnly = true) }
                    latestStarted()
                }) { Text("Wait for Wi-Fi") }
            },
        )
    }

    return { models ->
        val todo = models.filterNot { downloads.manager.isInstalled(it) }
        if (todo.isEmpty()) {
            latestStarted()
        } else {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (downloads.network() == NetworkKind.METERED) {
                meteredAsk = todo
            } else {
                // KEEP: a queued or running download stays; a failed one is finished
                // work, so it is replaced and retried (resuming its partial files).
                todo.forEach { downloads.start(it) }
                latestStarted()
            }
        }
    }
}

/** [describe] for use after a colon or a dot, mid-sentence. */
fun ModelStatus.describeInline(): String? = describe()?.replaceFirstChar { it.lowercase() }

/** One short status for a model, or null when there's nothing to say. */
fun ModelStatus.describe(): String? = when (this) {
    ModelStatus.Absent -> null
    is ModelStatus.Waiting -> when {
        forWifi -> "Waiting for Wi-Fi"
        retrying -> "Connection lost, retrying"
        else -> "Waiting for network"
    }
    is ModelStatus.Downloading ->
        "${ModelDownloadWorker.mb(progress.done)} of ${ModelDownloadWorker.mb(progress.total)}"
    ModelStatus.Installed -> "Ready"
    is ModelStatus.Failed -> "Download failed"
}
