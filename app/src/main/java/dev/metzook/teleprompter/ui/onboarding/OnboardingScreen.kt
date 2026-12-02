package dev.metzook.teleprompter.ui.onboarding

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.metzook.teleprompter.R
import dev.metzook.teleprompter.asr.AsrModel
import dev.metzook.teleprompter.asr.AsrModels
import dev.metzook.teleprompter.asr.ModelDownloads
import dev.metzook.teleprompter.asr.ModelStatus
import dev.metzook.teleprompter.settings.PrompterSettings
import dev.metzook.teleprompter.settings.SettingsRepository
import dev.metzook.teleprompter.ui.components.Block
import dev.metzook.teleprompter.ui.components.ChoiceRow
import dev.metzook.teleprompter.ui.components.Headline
import dev.metzook.teleprompter.ui.components.InlineAction
import dev.metzook.teleprompter.ui.components.Line
import dev.metzook.teleprompter.ui.components.PrimaryAction
import dev.metzook.teleprompter.ui.components.Progress
import dev.metzook.teleprompter.ui.components.SecondaryAction
import dev.metzook.teleprompter.ui.components.Spacing
import dev.metzook.teleprompter.ui.components.StepBars
import dev.metzook.teleprompter.ui.components.Tone
import dev.metzook.teleprompter.ui.voice.MIC_REASON
import dev.metzook.teleprompter.ui.voice.describe
import dev.metzook.teleprompter.ui.voice.describeInline
import dev.metzook.teleprompter.ui.voice.rememberMicAccess
import dev.metzook.teleprompter.ui.voice.rememberModelDownloadStarter
import dev.metzook.teleprompter.vault.ScriptStore
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * How setup ended. [Close]: Skip, Close or Done, back to where it was opened
 * (the library on first run). [Library]: a folder was connected, show its
 * scripts. [NewScript]: open the editor.
 */
enum class SetupExit { Close, Library, NewScript }

private enum class Step { Welcome, Languages, Demo, Scripts }

/**
 * First-run setup (docs/onboarding-research.md R1, R2), also reopened from
 * Settings. Welcome → speech-model languages (the download starts in the
 * background right away) → the demo script, with follow voice offered once its
 * model is ready → where scripts come from. Skip is always there; nothing is
 * required, and a refused microphone still leaves a working prompter.
 *
 * Wizard shape after Bromide's setup screen (step list, progress bars, Skip,
 * one bottom action whose label follows the live state); written fresh, as
 * Bromide is GPLv3.
 */
@Composable
fun OnboardingScreen(
    settingsRepo: SettingsRepository,
    downloads: ModelDownloads,
    store: ScriptStore,
    firstRun: Boolean,
    onOpenScript: (localFileName: String) -> Unit,
    onExit: (SetupExit) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by settingsRepo.settings.collectAsState(initial = PrompterSettings(setupDone = true))

    val steps = remember(firstRun) {
        if (firstRun) Step.entries.toList() else Step.entries.filter { it != Step.Welcome }
    }
    var stepName by rememberSaveable { mutableStateOf(steps.first().name) }
    val step = Step.valueOf(stepName)
    val index = steps.indexOf(step)
    fun go(s: Step) {
        stepName = s.name
    }

    val statuses by downloads.statuses(AsrModels.ALL).collectAsState(
        initial = AsrModels.ALL.associate {
            it.id to if (downloads.manager.isInstalled(it)) ModelStatus.Installed else ModelStatus.Absent
        },
    )
    fun statusOf(m: AsrModel) = statuses[m.id] ?: ModelStatus.Absent

    // Chosen languages: those already installed or downloading, else the
    // device language (English for any language without a model).
    var chosenCsv by rememberSaveable {
        val active = AsrModels.ALL.filter { statusOf(it) != ModelStatus.Absent }.map { it.lang }
        val initial = active.ifEmpty {
            listOf(AsrModels.forLanguage(Locale.getDefault().language)?.lang ?: "en")
        }
        mutableStateOf(initial.joinToString(","))
    }
    val chosen = chosenCsv.split(',').filter { it.isNotEmpty() }.toSet()

    // The demo reads in the one chosen language, or the device language when
    // there are several or none.
    val demoLang = chosen.singleOrNull() ?: Locale.getDefault().language
    val demoModel = AsrModels.forLanguage(demoLang)
    var demoOpened by rememberSaveable { mutableStateOf(false) }

    fun finish(exit: SetupExit) {
        scope.launch {
            settingsRepo.setSetupDone(true)
            onExit(exit)
        }
    }

    val startDownloads = rememberModelDownloadStarter(downloads, onStarted = { go(Step.Demo) })

    // Follow voice: offered once the demo's model is on the phone.
    var micAnswered by rememberSaveable { mutableStateOf(false) }
    var micTick by remember { mutableIntStateOf(0) } // re-read the grant after a request
    val mic = rememberMicAccess { granted ->
        micAnswered = true
        micTick++
        if (granted) {
            scope.launch {
                settingsRepo.setVoiceCommands(false)
                settingsRepo.setFollowVoice(true)
            }
        }
    }
    val micGranted = remember(micTick, step) { mic.granted }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            scope.launch {
                settingsRepo.setVaultUri(uri.toString())
                settingsRepo.setSetupDone(true)
                onExit(SetupExit.Library)
            }
        }
    }

    BackHandler(enabled = index > 0) { go(steps[index - 1]) }

    // Surface: sets the background and the content colour icons and text inherit.
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (index > 0) {
                IconButton(onClick = { go(steps[index - 1]) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            } else {
                Spacer(Modifier.width(48.dp))
            }
            StepBars(steps.size, index, Modifier.weight(1f).padding(start = 8.dp))
            SecondaryAction(if (firstRun) "Skip" else "Close", onClick = { finish(SetupExit.Close) })
        }

        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "step",
            modifier = Modifier.weight(1f),
        ) { s ->
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screen, vertical = 16.dp),
            ) {
                when (s) {
                    Step.Welcome -> WelcomeStep()
                    Step.Languages -> LanguagesStep(
                        chosen = chosen,
                        statusOf = ::statusOf,
                        offline = downloads.network() == dev.metzook.teleprompter.asr.NetworkKind.NONE,
                        onToggle = { lang ->
                            chosenCsv = (if (lang in chosen) chosen - lang else chosen + lang).joinToString(",")
                        },
                    )
                    Step.Demo -> DemoStep(
                        model = demoModel?.takeIf { statusOf(it) != ModelStatus.Absent },
                        status = demoModel?.let(::statusOf) ?: ModelStatus.Absent,
                        followOn = settings.followVoice && micGranted,
                        micAnswered = micAnswered,
                        micGranted = micGranted,
                        micBlocked = mic.blocked,
                        onRetry = { demoModel?.let { startDownloads(listOf(it)) } },
                        onAllowMic = { mic.request(withReason = false) },
                        onTurnOn = {
                            scope.launch {
                                settingsRepo.setVoiceCommands(false)
                                settingsRepo.setFollowVoice(true)
                            }
                        },
                        onOpenSettings = mic::openAppSettings,
                    )
                    Step.Scripts -> ScriptsStep(
                        onWrite = { finish(SetupExit.NewScript) },
                        onFolder = { pickFolder.launch(null) },
                    )
                }
            }
        }

        // One main action; its label follows the step's live state.
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (step) {
                Step.Welcome -> PrimaryAction("Start", onClick = { go(Step.Languages) })
                Step.Languages -> {
                    val toFetch = AsrModels.ALL.filter {
                        it.lang in chosen && statusOf(it).let { st -> st is ModelStatus.Absent || st is ModelStatus.Failed }
                    }
                    if (toFetch.isNotEmpty()) {
                        PrimaryAction("Download", onClick = { startDownloads(toFetch) })
                        SecondaryAction("Later", onClick = { go(Step.Demo) })
                    } else {
                        PrimaryAction("Next", onClick = { go(Step.Demo) })
                    }
                }
                Step.Demo -> {
                    val openDemo = {
                        demoOpened = true
                        onOpenScript(store.ensureDemo(demoLang))
                    }
                    if (!demoOpened) {
                        PrimaryAction("Open the demo", onClick = openDemo)
                        SecondaryAction("Next", onClick = { go(Step.Scripts) })
                    } else {
                        PrimaryAction("Next", onClick = { go(Step.Scripts) })
                        SecondaryAction("Open the demo again", onClick = openDemo)
                    }
                }
                Step.Scripts -> PrimaryAction("Done", onClick = { finish(SetupExit.Close) })
            }
        }
    }
    }
}

@Composable
private fun WelcomeStep() {
    Spacer(Modifier.height(48.dp))
    Text(
        stringResource(R.string.app_name),
        style = MaterialTheme.typography.displaySmall,
        color = MaterialTheme.colorScheme.primary,
    )
    Spacer(Modifier.height(Spacing.block))
    Line("Scrolls at the pace you speak.", tone = Tone.Normal)
    Line("Holds still while you improvise.", tone = Tone.Normal)
    Line("Speech recognition runs on the phone.", tone = Tone.Normal)
}

@Composable
private fun LanguagesStep(
    chosen: Set<String>,
    statusOf: (AsrModel) -> ModelStatus,
    offline: Boolean,
    onToggle: (String) -> Unit,
) {
    Headline("Which languages are your scripts in?")
    // Français first, as listed in AsrModels; each row shows what it costs.
    for (m in AsrModels.ALL.sortedByDescending { it.lang == "fr" }) {
        val status = statusOf(m)
        val installed = status == ModelStatus.Installed
        ChoiceRow(
            title = m.languageName,
            checked = installed || m.lang in chosen,
            enabled = !installed,
            trailing = when (status) {
                ModelStatus.Absent -> m.sizeLabel
                is ModelStatus.Downloading -> "${(status.progress.fraction * 100).toInt()} %"
                ModelStatus.Installed -> "Installed"
                else -> status.describe()
            },
            onClick = { onToggle(m.lang) },
        )
    }
    Spacer(Modifier.height(Spacing.line))
    Line("Each speech model downloads once. Follow voice then works offline.")
    if (offline) Line("No connection. The download starts when you're back online.", tone = Tone.Normal)
}

@Composable
private fun DemoStep(
    model: AsrModel?,
    status: ModelStatus,
    followOn: Boolean,
    micAnswered: Boolean,
    micGranted: Boolean,
    micBlocked: Boolean,
    onRetry: () -> Unit,
    onAllowMic: () -> Unit,
    onTurnOn: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Headline("The demo script teaches the app while you read it aloud.")
    if (model == null) return
    Block {
        when (status) {
            is ModelStatus.Downloading -> {
                Line("${model.languageName} speech model · ${status.describeInline()}", tone = Tone.Normal)
                Progress(status.progress.fraction)
                Line("Open the demo now. It scrolls at a set speed until the model is ready.")
            }
            is ModelStatus.Waiting -> {
                Line("${model.languageName} speech model · ${status.describeInline()}", tone = Tone.Normal)
                Progress(null)
            }
            is ModelStatus.Failed -> {
                Line("${model.languageName} speech model · download failed", tone = Tone.Error)
                InlineAction("Retry", onClick = onRetry)
            }
            ModelStatus.Installed -> when {
                followOn -> Line("Follow voice is on.", tone = Tone.Normal)
                micGranted -> InlineAction("Turn on follow voice", onClick = onTurnOn)
                micBlocked -> {
                    Line("Microphone access is off, so the demo scrolls at a set speed.")
                    InlineAction("Open settings", onClick = onOpenSettings)
                }
                micAnswered -> {
                    Line("Without the microphone, the demo scrolls at a set speed.")
                    InlineAction("Turn on follow voice", onClick = onAllowMic)
                }
                else -> {
                    Line(MIC_REASON, tone = Tone.Normal)
                    InlineAction("Turn on follow voice", onClick = onAllowMic)
                }
            }
            ModelStatus.Absent -> {}
        }
    }
}

@Composable
private fun ScriptsStep(onWrite: () -> Unit, onFolder: () -> Unit) {
    Headline("Where are your scripts?")
    // Each route ends setup and lands where the script will be. Paste, share
    // and file import (docs/onboarding-research.md R4) join this list as
    // more rows; nothing else in the step changes.
    ChoiceRow("Write one here", onClick = onWrite)
    ChoiceRow("In an Obsidian or notes folder", onClick = onFolder)
}
