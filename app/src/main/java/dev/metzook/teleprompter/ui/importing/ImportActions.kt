@file:OptIn(ExperimentalMaterial3Api::class)

package dev.metzook.teleprompter.ui.importing

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.metzook.teleprompter.ui.components.AddOption
import dev.metzook.teleprompter.ui.components.OptionPanel
import dev.metzook.teleprompter.ui.components.Spacing
import dev.metzook.teleprompter.ui.theme.Marker

/*
 * Import entry points for the UI (docs/import-research.md). The rows
 * themselves are entries in ui/components/scriptSources(); this file holds
 * what they call: the picker and paste ([rememberImportActions]), the sheet
 * the library's New script pill opens, and the effect that opens a finished
 * import.
 */

/** Paste and file import, with the file picker registered where these are remembered. */
class ImportActions internal constructor(
    val paste: () -> Unit,
    val pickFile: () -> Unit,
    /** A file is being read and converted. */
    val busy: Boolean,
)

/**
 * Remember this where it outlives any sheet that shows the rows: the
 * picker's result comes back to the composable that registered it.
 */
@Composable
fun rememberImportActions(): ImportActions {
    val context = LocalContext.current
    val imports = remember { ScriptImports.get(context) }
    val busy by imports.busy.collectAsState()
    val picker = rememberLauncherForActivityResult(OpenScriptDocument) { uri ->
        if (uri != null) imports.importDocument(uri)
    }
    return ImportActions(
        paste = imports::paste,
        pickFile = {
            runCatching { picker.launch(ScriptImports.PICKER_TYPES) }
                .onFailure { Toast.makeText(context, "No file picker on this device.", Toast.LENGTH_SHORT).show() }
        },
        busy = busy,
    )
}

/** The ways to add a script in a bottom sheet; any choice closes it first. */
@Composable
fun AddScriptSheet(options: List<AddOption>, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Marker.colors.bg,
    ) {
        Column(Modifier.padding(start = Spacing.screen, end = Spacing.screen, bottom = Spacing.block)) {
            OptionPanel(
                options.map { o ->
                    o.copy(onClick = {
                        onDismiss()
                        o.onClick()
                    })
                },
            )
        }
    }
}

/**
 * Hands each new import's file name to [onImported] (open it), only while
 * this activity is in front: a share can open a second activity, and the one
 * behind must not take its script.
 */
@Composable
fun ImportedScriptsEffect(onImported: suspend (localFileName: String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latest by rememberUpdatedState(onImported)
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            ScriptImports.get(context).toOpen.collect { latest(it) }
        }
    }
}

/**
 * ACTION_OPEN_DOCUMENT for several MIME types, without CATEGORY_OPENABLE:
 * that category hides virtual files, and a Google Doc in Drive is one.
 */
private object OpenScriptDocument : ActivityResultContract<Array<String>, Uri?>() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, input)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        intent?.data?.takeIf { resultCode == Activity.RESULT_OK }
}
