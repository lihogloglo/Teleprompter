package dev.metzook.teleprompter.ui.onboarding

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.metzook.teleprompter.asr.AsrModel
import dev.metzook.teleprompter.asr.AsrModels
import dev.metzook.teleprompter.asr.ModelDownloads
import dev.metzook.teleprompter.asr.ModelStatus
import dev.metzook.teleprompter.settings.PrompterSettings
import dev.metzook.teleprompter.settings.SettingsRepository
import dev.metzook.teleprompter.ui.components.Block
import dev.metzook.teleprompter.ui.components.DownloadLine
import dev.metzook.teleprompter.ui.components.Headline
import dev.metzook.teleprompter.ui.components.InlineAction
import dev.metzook.teleprompter.ui.components.Line
import dev.metzook.teleprompter.ui.components.OptionPanel
import dev.metzook.teleprompter.ui.components.PrimaryAction
import dev.metzook.teleprompter.ui.components.SecondaryAction
import dev.metzook.teleprompter.ui.components.Spacing
import dev.metzook.teleprompter.ui.components.StepBars
import dev.metzook.teleprompter.ui.components.Tone
import dev.metzook.teleprompter.ui.components.scriptSources
import dev.metzook.teleprompter.ui.importing.rememberImportActions
import dev.metzook.teleprompter.ui.theme.Marker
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

    val c = Marker.colors
    val welcome = step == Step.Welcome

    // The welcome field is yellow up to the top edge: dark status-bar icons
    // over it in both themes, the theme's own choice back afterwards.
    val activity = LocalActivity.current
    val view = LocalView.current
    // Keyed on the theme too: the theme re-applies its own bar colours when the
    // system switches light/dark, and this has to run after it.
    DisposableEffect(welcome, c.dark, activity) {
        val bars = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        if (welcome) bars?.isAppearanceLightStatusBars = true
        onDispose { bars?.isAppearanceLightStatusBars = !c.dark }
    }

    Surface(color = c.bg, contentColor = c.fg, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = step,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "step",
                modifier = Modifier.weight(1f),
            ) { s ->
                if (s == Step.Welcome) {
                    WelcomeStep(onSkip = { finish(SetupExit.Close) })
                    return@AnimatedContent
                }
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .heightIn(min = 64.dp)
                            .padding(start = Spacing.screen, end = 10.dp, top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StepBars(steps.size, steps.indexOf(s), Modifier.weight(1f))
                        SecondaryAction(if (firstRun) "Skip" else "Close", onClick = { finish(SetupExit.Close) })
                    }
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = Spacing.screen)
                            .padding(top = 22.dp, bottom = 16.dp),
                    ) {
                        when (s) {
                            Step.Welcome -> {}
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
            }

            // One main action; its label follows the step's live state.
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = Spacing.screen, end = Spacing.screen, bottom = 18.dp, top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                when (step) {
                    Step.Welcome -> PrimaryAction("Start", onClick = { go(Step.Languages) })
                    Step.Languages -> {
                        val toFetch = AsrModels.ALL.filter {
                            it.lang in chosen && statusOf(it).let { st -> st is ModelStatus.Absent || st is ModelStatus.Failed }
                        }
                        if (toFetch.isNotEmpty()) {
                            PrimaryAction("Download", onClick = { startDownloads(toFetch) })
                            SecondaryAction("Not now", onClick = { go(Step.Demo) })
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
                    // The rows above are the actions here; leaving is the quiet one.
                    Step.Scripts -> SecondaryAction("Done", onClick = { finish(SetupExit.Close) })
                }
            }
        }
    }
}

/** One yellow field with the name and its kana, then what the app does. */
@Composable
private fun WelcomeStep(onSkip: () -> Unit) {
    val c = Marker.colors
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fieldHeight = maxHeight * 0.5f
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(fieldHeight)
                    .background(c.hi),
            ) {
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 10.dp, end = 10.dp),
                ) { Text("Skip", style = MaterialTheme.typography.labelLarge, color = c.onHi) }
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = Spacing.screen, bottom = 34.dp),
                ) {
                    Text("perapera", style = MaterialTheme.typography.displayLarge, color = c.onHi)
                    Text(
                        "ぺらぺら",
                        style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 0.2.em),
                        color = c.onHi,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                }
            }
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screen)
                    .padding(top = 30.dp),
            ) {
                Headline("Read out loud.\nThe text keeps up.", Modifier.padding(bottom = 0.dp))
                Line(
                    "It waits while you improvise and catches up when you return. " +
                        "Speech recognition runs on the phone, with no account.",
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun LanguagesStep(
    chosen: Set<String>,
    statusOf: (AsrModel) -> ModelStatus,
    offline: Boolean,
    onToggle: (String) -> Unit,
) {
    Headline("Which language do you record in?")
    // Français first, as listed in AsrModels; each bubble shows what it costs.
    // Staggered left, right, left… like two people talking.
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AsrModels.ALL.sortedByDescending { it.lang == "fr" }.forEachIndexed { i, m ->
                val status = statusOf(m)
                val installed = status == ModelStatus.Installed
                Box(Modifier.fillMaxWidth(), contentAlignment = if (i % 2 == 0) Alignment.CenterStart else Alignment.CenterEnd) {
                    LanguageBubble(
                        greeting = greetingFor(m.lang, m.languageName),
                        name = m.languageName,
                        detail = when (status) {
                            ModelStatus.Absent -> m.sizeLabel
                            is ModelStatus.Downloading -> "${(status.progress.fraction * 100).toInt()} %"
                            ModelStatus.Installed -> "Installed"
                            else -> status.describe()
                        },
                        selected = installed || m.lang in chosen,
                        reply = i % 2 == 1,
                        enabled = !installed,
                        onToggle = { onToggle(m.lang) },
                        modifier = Modifier.fillMaxWidth(0.87f),
                    )
                }
            }
        }
    }
    Line(
        "Pick both if you record in both. The download runs in the background.",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(top = 14.dp),
    )
    if (offline) {
        Line(
            "No connection. The download starts when you're back online.",
            tone = Tone.Normal,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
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
    Headline("Read the demo aloud to learn the app.")
    if (model == null) return
    Spacer(Modifier.height(8.dp))
    Block {
        when (status) {
            is ModelStatus.Downloading -> {
                DownloadLine(
                    "${model.languageName} speech model",
                    "${(status.progress.fraction * 100).toInt()} %",
                    status.progress.fraction,
                )
                Line("Open the demo now. It scrolls at a set speed until the model is ready.")
            }
            is ModelStatus.Waiting -> DownloadLine(
                "${model.languageName} speech model",
                status.describeInline(),
                null,
            )
            is ModelStatus.Failed -> {
                Line("${model.languageName} speech model: download failed", tone = Tone.Error)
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
                    Line(MIC_REASON)
                    InlineAction("Turn on follow voice", onClick = onAllowMic)
                }
            }
            ModelStatus.Absent -> {}
        }
    }
}

@Composable
private fun ScriptsStep(onWrite: () -> Unit, onFolder: () -> Unit) {
    Headline("Add a script")
    // Each route ends setup and lands where the script will be; an import
    // opens in the prompter (ImportedScriptsEffect in App.kt).
    val imports = rememberImportActions()
    OptionPanel(scriptSources(onFolder, onWrite, onPaste = imports.paste, onImportFile = imports.pickFile))
}
