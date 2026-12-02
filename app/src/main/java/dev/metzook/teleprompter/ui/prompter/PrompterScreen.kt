@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, FlowPreview::class)

package dev.metzook.teleprompter.ui.prompter

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import dev.metzook.teleprompter.BuildConfig
import dev.metzook.teleprompter.KeyCommandBus
import dev.metzook.teleprompter.asr.AsrEngine
import dev.metzook.teleprompter.asr.AsrEvent
import dev.metzook.teleprompter.asr.AsrModel
import dev.metzook.teleprompter.asr.AsrModels
import dev.metzook.teleprompter.asr.AsrState
import dev.metzook.teleprompter.asr.ModelDownloads
import dev.metzook.teleprompter.asr.ModelStatus
import dev.metzook.teleprompter.follow.FollowMode
import dev.metzook.teleprompter.follow.FollowTarget
import dev.metzook.teleprompter.follow.FollowTrace
import dev.metzook.teleprompter.follow.LineMetrics
import dev.metzook.teleprompter.follow.FollowVoiceCommands
import dev.metzook.teleprompter.follow.LangDetect
import dev.metzook.teleprompter.follow.MatchLang
import dev.metzook.teleprompter.follow.FollowState
import dev.metzook.teleprompter.follow.Matcher
import dev.metzook.teleprompter.follow.ScriptIndex
import dev.metzook.teleprompter.follow.ScrollDynamics
import dev.metzook.teleprompter.follow.SessionStats
import dev.metzook.teleprompter.follow.SessionStatsBuilder
import dev.metzook.teleprompter.follow.SpokenSegment
import dev.metzook.teleprompter.follow.VoiceCommand
import dev.metzook.teleprompter.follow.VoiceCommandDetector
import dev.metzook.teleprompter.session.FollowTraceWriter
import dev.metzook.teleprompter.settings.FrameMargins
import dev.metzook.teleprompter.settings.GestureSlot
import dev.metzook.teleprompter.settings.PrompterAction
import dev.metzook.teleprompter.settings.ScreenOrientation
import dev.metzook.teleprompter.settings.SettingsRepository
import dev.metzook.teleprompter.ui.voice.describeInline
import dev.metzook.teleprompter.ui.voice.rememberMicAccess
import dev.metzook.teleprompter.ui.voice.rememberModelDownloadStarter
import dev.metzook.teleprompter.vault.MarkdownParser
import dev.metzook.teleprompter.vault.ParsedScript
import dev.metzook.teleprompter.vault.Script
import dev.metzook.teleprompter.vault.ScriptRepository
import dev.metzook.teleprompter.vault.sections
import dev.metzook.teleprompter.vault.toDisplaySegments
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import dev.metzook.teleprompter.ui.components.MarkerIcons
import dev.metzook.teleprompter.ui.theme.Atkinson
import dev.metzook.teleprompter.ui.theme.Prompter
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reading band position: the eyeline sits in the upper third (SPEC §5.1). */
private const val EYELINE_FRACTION = 0.30f

/**
 * Follow-mode motion feel (SPEC §1: glide, never jump): a velocity servo —
 * feed-forward at the measured reading rate, a dead zone that swallows
 * word-level anchor noise, and a hard cap on backward speed. The controller
 * itself is pure Kotlin ([dev.metzook.teleprompter.follow.ScrollDynamics]);
 * these constants scale it to the layout.
 */
private const val DEADBAND_LINES = 0.35f
private const val MAX_CATCHUP_VIEWPORTS_PER_SEC = 1.5f
private const val MAX_EASE_BACK_LINES_PER_SEC = 0.6f

/** Feed-forward keeps the text coasting this long after the last anchor
 *  advance; longer silence means the reader paused, so the glide stops. */
private const val COAST_AFTER_MATCH_SEC = 0.9f

/** Decode-lag change worth a trace line; the EMA jitters by 1-2 ms at rest. */
private const val DECODE_MS_TRACE_STEP = 5

/** Slow heartbeat so a silent-but-healthy engine still stamps the trace. */
private const val ASR_TRACE_HEARTBEAT_NANOS = 2_000_000_000L

/** How long the on-screen confirmation of a spoken page-back stays up. */
private const val VOICE_JUMP_FLASH_MS = 1200L

private enum class VoiceMode { FOLLOW, COMMANDS }

/** countdownSec sentinel: session starts when the reading voice is heard. */
const val START_ON_VOICE = -1

private val COUNTDOWN_CYCLE = listOf(0, 1, 2, 3, 5, START_ON_VOICE)

@Composable
fun PrompterScreen(
    repo: ScriptRepository,
    settingsRepo: SettingsRepository,
    downloads: ModelDownloads,
    scriptId: String,
    onExit: () -> Unit,
) {
    val modelManager = downloads.manager
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    val view = LocalView.current
    val context = LocalContext.current

    var script by remember { mutableStateOf<Script?>(null) }
    var parsed by remember { mutableStateOf<ParsedScript?>(null) }
    var ready by remember { mutableStateOf(false) }
    var wpm by remember { mutableIntStateOf(140) }
    var fontSp by remember { mutableFloatStateOf(40f) }
    var mirrorH by remember { mutableStateOf(false) }
    var mirrorV by remember { mutableStateOf(false) }
    var countdownSec by remember { mutableIntStateOf(3) }
    var pinchEnabled by remember { mutableStateOf(true) }
    var gestureMap by remember {
        mutableStateOf(GestureSlot.entries.associateWith { it.default })
    }
    // Frontmatter overrides make a value session-only: don't write it back to defaults.
    var persistWpm by remember { mutableStateOf(true) }
    var persistFont by remember { mutableStateOf(true) }
    var asrModel by remember { mutableStateOf<AsrModel?>(null) }
    var preferredModel by remember { mutableStateOf<AsrModel?>(null) }
    // The model follow voice wants for this script, installed or not: the
    // Follow voice chip downloads it when it's missing.
    var followTarget by remember { mutableStateOf<AsrModel?>(null) }
    var asrOverlayOn by remember { mutableStateOf(true) }
    var followVoice by remember { mutableStateOf(false) }
    var voiceCommands by remember { mutableStateOf(false) }
    var scriptLang by remember { mutableStateOf<String?>(null) }
    // Reading frame: kept per orientation, because the same rig crops a portrait
    // screen and a landscape one by very different fractions.
    var portraitMargins by remember { mutableStateOf(FrameMargins()) }
    var landscapeMargins by remember { mutableStateOf(FrameMargins()) }
    var frameEditing by remember { mutableStateOf(false) }
    var orientationPref by remember { mutableStateOf(ScreenOrientation.AUTO) }
    var maxBrightness by remember { mutableStateOf(false) }

    val isLandscape =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val margins = if (isLandscape) landscapeMargins else portraitMargins

    LaunchedEffect(scriptId) {
        val s = settingsRepo.settings.first()
        gestureMap = s.gestures
        pinchEnabled = s.pinchResize
        countdownSec = s.countdownSec
        asrOverlayOn = s.asrOverlay
        portraitMargins = s.marginsPortrait
        landscapeMargins = s.marginsLandscape
        orientationPref = s.orientation
        maxBrightness = s.maxBrightness
        val loadedScript = withContext(Dispatchers.IO) { repo.load(scriptId) }
        if (loadedScript != null) {
            val p = withContext(Dispatchers.Default) { MarkdownParser.parse(loadedScript.body) }
            wpm = p.overrides.wpm ?: s.wpm
            persistWpm = p.overrides.wpm == null
            fontSp = (s.fontSizeSp * (p.overrides.fontScale ?: 1f)).coerceIn(24f, 72f)
            persistFont = p.overrides.fontScale == null
            mirrorH = p.overrides.mirror ?: s.mirrorH
            mirrorV = s.mirrorV
            // Model choice: frontmatter `lang:` > stopword auto-detection of the
            // script text > configured default — installed models only. The
            // wrong model turns speech into unmatchable garbage, so the script
            // itself decides, not a leftover settings pick.
            val detected = LangDetect.detect(
                p.toDisplaySegments().filter { it.spoken }.joinToString(" ") { it.text },
            )
            val langTag = p.overrides.lang?.trim() ?: detected?.name?.lowercase()
            scriptLang = langTag
            val byLang = langTag?.let { tag ->
                // First *installed* model of the language; a still-installed
                // legacy model keeps working until its upgrade is downloaded.
                (AsrModels.ALL + AsrModels.LEGACY).firstOrNull {
                    it.lang.equals(tag, ignoreCase = true) && modelManager.isInstalled(it)
                }
            }
            // A script in a language we offer a model for uses only that
            // language: another language's model can't match it, and the
            // Follow voice chip then offers the right download instead.
            preferredModel = if (AsrModels.forLanguage(langTag) != null) {
                byLang
            } else {
                (
                    listOfNotNull(byLang, AsrModels.byId(s.asrModelId)) +
                        AsrModels.ALL + AsrModels.LEGACY
                    ).firstOrNull { modelManager.isInstalled(it) }
            }
            followTarget = AsrModels.forLanguage(langTag)
                ?: AsrModels.byIdOrNull(s.asrModelId)?.takeIf { it in AsrModels.ALL }
                ?: AsrModels.EN_KROKO
            // A stored voice mode comes back on only if it can run now: no
            // model or no microphone means the session opens without it, and
            // turning it on again asks for what's missing. No prompt on open.
            val voiceReady = preferredModel != null &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            followVoice = s.followVoice && voiceReady
            // Mutually exclusive modes; follow wins if both were somehow stored on.
            voiceCommands = s.voiceCommands && !s.followVoice && voiceReady
            // The mic runs only while a voice mode is on. The transcript overlay
            // is display-only — it must never keep the engine (and the mic) hot.
            asrModel = if (followVoice || voiceCommands) preferredModel else null
            parsed = p
            script = loadedScript
            settingsRepo.setLastScriptId(scriptId)
        }
        ready = true
    }

    // Keep the screen awake and immersive for the whole session.
    DisposableEffect(activity) {
        val window = activity?.window
        var insets: WindowInsetsControllerCompat? = null
        if (window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insets = WindowInsetsControllerCompat(window, view).apply {
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insets?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Full brightness for the session: a beam-splitter glass reflects only part
    // of the screen's light. A window-level override, so the system setting is
    // untouched and comes back by itself the moment the prompter closes.
    DisposableEffect(activity, maxBrightness) {
        val window = activity?.window
        if (window == null || !maxBrightness) return@DisposableEffect onDispose { }
        val previous = window.attributes.screenBrightness
        window.attributes = window.attributes.apply {
            screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
        }
        onDispose {
            window.attributes = window.attributes.apply { screenBrightness = previous }
        }
    }

    // An app-requested orientation beats the system rotation lock, so the
    // prompter can go landscape on a phone pinned to portrait (and back).
    // Prompter-only: the library and settings keep the device's own behaviour.
    DisposableEffect(activity, orientationPref) {
        activity?.requestedOrientation = when (orientationPref) {
            ScreenOrientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ScreenOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            ScreenOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    if (!ready) {
        Box(Modifier.fillMaxSize().background(Color.Black))
        return
    }
    val loaded = script
    val parsedScript = parsed
    if (loaded == null || parsedScript == null) {
        LaunchedEffect(Unit) { onExit() }
        return
    }

    val annotated = remember(parsedScript) { parsedScript.toAnnotatedString() }
    val wordCount = remember(parsedScript) { parsedScript.spokenWordCount.coerceAtLeast(1) }

    // Spoken-token index over the exact rendered text; the matcher's anchor
    // maps to a char offset, then to a line via the text layout.
    val scriptIndex = remember(parsedScript, asrModel) {
        ScriptIndex.build(
            parsedScript.toDisplaySegments().map { SpokenSegment(it.text, it.spoken) },
            MatchLang.from(asrModel?.lang ?: scriptLang),
        )
    }
    val matcher = remember(scriptIndex) { Matcher(scriptIndex) }
    var voiceRetakeAnchor by remember(matcher) { mutableStateOf<Int?>(null) }
    var voiceJumpVersion by remember { mutableIntStateOf(0) }
    var voiceJumpFlash by remember { mutableStateOf(false) }
    // Confirm a spoken page-back at once: recognition already costs about a
    // second, and an unconfirmed command gets said again, paging back twice.
    LaunchedEffect(voiceJumpVersion) {
        if (voiceJumpVersion == 0) return@LaunchedEffect
        voiceJumpFlash = true
        delay(VOICE_JUMP_FLASH_MS)
        voiceJumpFlash = false
    }
    // Voice commands ride the same ASR stream; language follows the script index.
    val commandDetector = remember(scriptIndex) { VoiceCommandDetector(scriptIndex.lang) }
    var followState by remember(matcher) { mutableStateOf(matcher.state) }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    // Follow diagnostics (SPEC §3.2 testability): while follow-voice runs,
    // every matcher input and output is traced to a file so "it stopped
    // following" replays deterministically in the JVM harness (FollowTrace).
    var tracer by remember { mutableStateOf<FollowTraceWriter?>(null) }
    val density = LocalDensity.current

    // Session stats (SPEC §5.2.4): fed from matcher state changes + play/pause.
    val statsBuilder = remember(matcher) {
        SessionStatsBuilder(
            totalTokens = scriptIndex.tokens.size,
            sectionStarts = parsedScript.sections().map {
                it.title to scriptIndex.firstTokenAtOrAfter(it.charStart)
            },
        )
    }
    var summaryStats by remember(matcher) { mutableStateOf<SessionStats?>(null) }

    fun publishState(state: FollowState) {
        followState = state
        statsBuilder.onState(state, System.currentTimeMillis())
    }

    val scrollState = rememberScrollState()
    // The hand always wins (SPEC §5.4): while a finger holds the text — or the
    // fling it launched is still running — the auto-scroll drive stays off.
    val userScroll = rememberUserScrollControl(scrollState)
    var playing by remember { mutableStateOf(false) }
    // Start-on-voice: session armed, waiting for the first matched words.
    var armed by remember { mutableStateOf(false) }
    var armedAnchor by remember { mutableIntStateOf(-1) }
    var countdown by remember { mutableIntStateOf(0) }
    var countdownJob by remember { mutableStateOf<Job?>(null) }
    var contentHeightPx by remember { mutableIntStateOf(0) }
    var viewportPx by remember { mutableIntStateOf(0) }

    // WPM → px/s once the text is laid out: px-per-word is total text height / word count.
    val pxPerSec by remember(wordCount) {
        derivedStateOf {
            if (contentHeightPx == 0) 0f else (wpm / 60f) * (contentHeightPx.toFloat() / wordCount)
        }
    }

    // A reader can only speak words they can see: the matcher is told what the
    // screen currently shows so it never matches — or jumps to — off-screen text.
    fun visibleTokenRange(): IntRange? {
        val layout = textLayout ?: return null
        if (viewportPx <= 0) return null
        val topSpacerPx = viewportPx * EYELINE_FRACTION
        // Half a line of slack per edge: partially clipped lines still count.
        val slack = with(density) { (fontSp * 1.4f).sp.toPx() } / 2f
        val top = (scrollState.value - topSpacerPx - slack).coerceAtLeast(0f)
        val bottom = scrollState.value - topSpacerPx + viewportPx + slack
        if (bottom <= 0f) return null
        val charLo = layout.getLineStart(layout.getLineForVerticalPosition(top))
        val charHi = layout.getLineEnd(layout.getLineForVerticalPosition(bottom))
        return scriptIndex.tokenRangeForChars(charLo, charHi)
    }

    // --- Voice: mic → streaming ASR → matcher + debug overlay ---
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    // Each voice chip asks for the microphone itself; the mode it was turning
    // on waits here for the answer. A refusal leaves the mode off and the
    // classic prompter running.
    var pendingVoiceMode by remember { mutableStateOf<VoiceMode?>(null) }
    var micNote by remember { mutableStateOf<String?>(null) }

    fun setFollowVoice(on: Boolean) {
        followVoice = on
        if (on) {
            // Standalone command mode stays separate; follow has its own phrases.
            if (voiceCommands) {
                voiceCommands = false
                scope.launch { settingsRepo.setVoiceCommands(false) }
            }
            asrModel = preferredModel
        } else if (!voiceCommands) {
            // Untap = the mic stops. No mode, no engine, no exceptions.
            asrModel = null
        }
        scope.launch { settingsRepo.setFollowVoice(on) }
    }

    fun setVoiceCommands(on: Boolean) {
        voiceCommands = on
        if (on) {
            if (followVoice) {
                followVoice = false
                scope.launch { settingsRepo.setFollowVoice(false) }
            }
            asrModel = preferredModel
        } else if (!followVoice) {
            asrModel = null
        }
        scope.launch { settingsRepo.setVoiceCommands(on) }
    }

    val mic = rememberMicAccess { granted ->
        micGranted = granted
        val mode = pendingVoiceMode
        pendingVoiceMode = null
        if (granted) {
            micNote = null
            when (mode) {
                VoiceMode.FOLLOW -> setFollowVoice(true)
                VoiceMode.COMMANDS -> setVoiceCommands(true)
                null -> {}
            }
        } else if (mode != null) {
            micNote = "Voice modes need the microphone."
        }
    }

    // Same download state as Settings and setup: a model finishing while the
    // prompter is open makes follow voice available right away.
    val targetStatus by remember(followTarget) {
        followTarget?.let { downloads.status(it) } ?: kotlinx.coroutines.flow.flowOf(ModelStatus.Absent)
    }.collectAsState(initial = ModelStatus.Absent)
    LaunchedEffect(targetStatus, followTarget) {
        val target = followTarget
        if (target != null && targetStatus == ModelStatus.Installed &&
            preferredModel != target && asrModel == null
        ) {
            preferredModel = target
        }
    }
    val startDownload = rememberModelDownloadStarter(downloads)
    val engine = remember(asrModel, micGranted) {
        val m = asrModel
        if (m != null && micGranted) AsrEngine(modelManager.dirFor(m), m) else null
    }
    val followCommands = remember(scriptIndex, engine, followVoice) {
        FollowVoiceCommands(scriptIndex)
    }
    DisposableEffect(engine) {
        engine?.start()
        onDispose { engine?.stop() }
    }
    val asrState by (engine?.state ?: remember { MutableStateFlow(AsrState()) }).collectAsState()
    val followActive = followVoice && engine != null

    // One trace file per follow session; last few kept, shareable from Settings.
    DisposableEffect(followActive, matcher) {
        if (followActive) {
            val writer = FollowTraceWriter.start(
                dir = File(context.getExternalFilesDir(null), "traces"),
                header = FollowTrace.Event.Header(
                    version = 1,
                    app = BuildConfig.VERSION_NAME,
                    lang = scriptIndex.lang.name,
                    tokenCount = scriptIndex.tokens.size,
                    scriptId = scriptId,
                ),
            )
            tracer = writer
            onDispose {
                tracer = null
                writer.close()
            }
        } else {
            onDispose { }
        }
    }

    // ASR health into the trace. Without it a trace can only show *that* the
    // words stopped, never whether the mic dropped out or the decoder fell
    // behind its 100 ms budget — two different bugs with two different fixes.
    // Logged on every listening/error edge, on a meaningful decode-lag move,
    // and otherwise as a slow heartbeat so silence is distinguishable from a
    // dead engine.
    LaunchedEffect(tracer) {
        val tr = tracer ?: return@LaunchedEffect
        var lastListening: Boolean? = null
        var lastError: String? = null
        var lastDecodeMs = Int.MIN_VALUE
        var lastLogNanos = 0L
        snapshotFlow { asrState }.collect { s ->
            val now = System.nanoTime()
            val edge = s.listening != lastListening || s.error != lastError
            val lagMoved = abs(s.decodeMs - lastDecodeMs) >= DECODE_MS_TRACE_STEP
            if (edge || lagMoved || now - lastLogNanos > ASR_TRACE_HEARTBEAT_NANOS) {
                lastListening = s.listening
                lastError = s.error
                lastDecodeMs = s.decodeMs
                lastLogNanos = now
                tr.log(FollowTrace.Event.Asr(tr.elapsed(), s.listening, s.decodeMs, s.error))
            }
        }
    }

    LaunchedEffect(playing) {
        val now = System.currentTimeMillis()
        if (playing) statsBuilder.onPlay(now) else statsBuilder.onPause(now)
        tracer?.let { it.log(FollowTrace.Event.Play(it.elapsed(), playing)) }
    }

    fun adjustWpm(delta: Int) {
        wpm = (wpm + delta).coerceIn(40, 400)
        if (persistWpm) scope.launch { settingsRepo.setWpm(wpm) }
    }

    fun adjustFont(delta: Float) {
        fontSp = (fontSp + delta).coerceIn(24f, 72f)
    }

    fun setMargins(value: FrameMargins) {
        val clamped = FrameMargins(
            h = value.h.coerceIn(0f, FrameMargins.MAX),
            v = value.v.coerceIn(0f, FrameMargins.MAX),
        )
        if (isLandscape) landscapeMargins = clamped else portraitMargins = clamped
    }

    // Drag deltas are applied to the live value, not the one captured at the
    // last composition: several drag events can land within a single frame.
    fun nudgeMargins(dh: Float, dv: Float) {
        val current = if (isLandscape) landscapeMargins else portraitMargins
        setMargins(FrameMargins(current.h + dh, current.v + dv))
    }

    /** One press flips to the other orientation — whatever the rotation lock says. */
    fun flipOrientation() {
        val next =
            if (isLandscape) ScreenOrientation.PORTRAIT else ScreenOrientation.LANDSCAPE
        orientationPref = next
        scope.launch { settingsRepo.setOrientation(next) }
    }

    // Dragging a frame edge fires continuously; persist the result, not the drag.
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        snapshotFlow { portraitMargins }.drop(1).debounce(400).collect {
            settingsRepo.setMargins(landscape = false, value = it)
        }
    }
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        snapshotFlow { landscapeMargins }.drop(1).debounce(400).collect {
            settingsRepo.setMargins(landscape = true, value = it)
        }
    }

    // Rotating relayouts the script: hold the reader's place in the text instead
    // of wherever the old pixel offset happens to land in the new layout.
    var scrollFraction by remember { mutableFloatStateOf(0f) }
    var restoringScroll by remember { mutableStateOf(false) }
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.value to scrollState.maxValue }.collect { (value, max) ->
            if (!restoringScroll && max > 0) scrollFraction = value.toFloat() / max
        }
    }
    LaunchedEffect(isLandscape) {
        val target = scrollFraction
        if (target <= 0f) return@LaunchedEffect
        restoringScroll = true
        // Let the new layout settle before mapping the fraction back to pixels.
        repeat(4) { withFrameNanos { } }
        scrollState.scrollTo((target * scrollState.maxValue).roundToInt())
        restoringScroll = false
    }

    fun startCountdown() {
        if (countdownSec > 0) {
            countdownJob = scope.launch {
                try {
                    for (i in countdownSec downTo 1) {
                        countdown = i
                        delay(1000L)
                    }
                    playing = true
                } finally {
                    countdown = 0
                }
            }
        } else {
            playing = true
        }
    }

    fun restart() {
        voiceRetakeAnchor = null
        if (followVoice) {
            matcher.reanchor(-1)
            tracer?.let { it.log(FollowTrace.Event.Reanchor(it.elapsed(), -1)) }
            publishState(matcher.state)
        }
        scope.launch { scrollState.scrollTo(0) }
    }

    fun togglePlay() {
        when {
            // The on-screen "Start now" buttons are out of reach on a rig, so a
            // press during the countdown (or while armed for start-on-voice)
            // starts immediately; cancelling is just start-then-pause.
            countdown > 0 -> {
                countdownJob?.cancel()
                countdown = 0
                playing = true
            }
            armed -> {
                armed = false
                playing = true
            }
            playing -> playing = false
            scrollState.maxValue > 0 && scrollState.value >= scrollState.maxValue -> restart()
            countdownSec == START_ON_VOICE ->
                if (followActive) {
                    armedAnchor = followState.anchor
                    armed = true
                } else {
                    playing = true // no voice engine: start immediately
                }
            else -> startCountdown()
        }
    }

    fun jumpPx(): Float =
        if (pxPerSec > 0f) pxPerSec * 5f else viewportPx * 0.3f

    // In follow mode the jump keys re-anchor the matcher by paragraph — the
    // phone is on the rig, out of reach, so retakes are remote-driven (SPEC
    // principle 2: never touch mid-take). The scroll then glides to the anchor.
    fun reanchorTo(anchor: Int) {
        voiceRetakeAnchor = null
        matcher.reanchor(anchor)
        tracer?.let { it.log(FollowTrace.Event.Reanchor(it.elapsed(), anchor)) }
        publishState(matcher.state)
    }

    // Wherever the reader puts the text is the new truth: anchor the matcher to
    // the line under the eyeline, so follow resumes from the screen — never from
    // the top, never from a stale position it would pull the text back to.
    fun reanchorToEyeline() {
        val layout = textLayout ?: return
        // In text coordinates the eyeline sits exactly at the scroll offset
        // (the top spacer height equals the eyeline offset — see the layout).
        val line = layout.getLineForVerticalPosition(scrollState.value.toFloat())
        reanchorTo(scriptIndex.firstTokenAtOrAfter(layout.getLineStart(line)))
    }

    // Timebar (paused panel): the reading position is the word under the
    // eyeline, as a fraction of the script's spoken tokens, so a scrub lands
    // on words rather than on pixels (headings and spacing take no time).
    val eyelineToken by remember(scriptIndex) {
        derivedStateOf {
            val layout = textLayout ?: return@derivedStateOf 0
            val line = layout.getLineForVerticalPosition(scrollState.value.toFloat())
            scriptIndex.firstTokenAtOrAfter(layout.getLineStart(line))
        }
    }
    val sectionTicks = remember(scriptIndex, parsedScript) {
        val last = (scriptIndex.tokens.size - 1).coerceAtLeast(1)
        parsedScript.sections().map { section ->
            section.title to scriptIndex.firstTokenAtOrAfter(section.charStart) / last.toFloat()
        }
    }

    fun seekTo(fraction: Float) {
        val layout = textLayout ?: return
        if (scriptIndex.tokens.isEmpty()) return
        val token = (fraction.coerceIn(0f, 1f) * (scriptIndex.tokens.size - 1)).roundToInt()
        val line = layout.getLineForOffset(scriptIndex.tokens[token].charStart)
        val target = layout.getLineTop(line).roundToInt().coerceIn(0, scrollState.maxValue)
        scope.launch { scrollState.scrollTo(target) }
    }

    fun seekFinished() {
        // Same contract as a hand scroll (SPEC §5.4): where the reader puts
        // the text becomes the truth follow resumes from.
        if (followVoice) reanchorToEyeline()
    }

    suspend fun voicePageBack(pages: Int) {
        val layout = textLayout ?: return
        if (viewportPx <= 0 || userScroll.busy) return
        val target = (scrollState.value.toLong() - viewportPx.toLong() * pages)
            .coerceAtLeast(0).toInt()
        val line = layout.getLineForVerticalPosition(target.toFloat())
        // Anchor just before the first word to read. Stop coasting until speech
        // advances this anchor; the old utterance is removed by followCommands.
        reanchorTo(scriptIndex.firstTokenAtOrAfter(layout.getLineStart(line)) - 1)
        voiceRetakeAnchor = matcher.state.anchor
        if (armed) armedAnchor = matcher.state.anchor
        voiceJumpVersion++
        scrollState.scrollTo(target)
    }

    fun perform(action: PrompterAction) {
        when (action) {
            PrompterAction.NONE -> Unit
            PrompterAction.PLAY_PAUSE -> togglePlay()
            PrompterAction.RESTART -> restart()
            PrompterAction.JUMP_BACK ->
                if (followActive) reanchorTo(scriptIndex.paragraphBackAnchor(followState.anchor))
                else scope.launch { scrollState.scrollBy(-jumpPx()) }
            PrompterAction.JUMP_FORWARD ->
                if (followActive) reanchorTo(scriptIndex.paragraphForwardAnchor(followState.anchor))
                else scope.launch { scrollState.scrollBy(jumpPx()) }
            PrompterAction.SPEED_UP -> adjustWpm(10)
            PrompterAction.SPEED_DOWN -> adjustWpm(-10)
            PrompterAction.FONT_UP -> adjustFont(2f)
            PrompterAction.FONT_DOWN -> adjustFont(-2f)
            PrompterAction.FRAME -> frameEditing = !frameEditing
            PrompterAction.ROTATE -> flipOrientation()
        }
    }

    // Feed the matcher only while delivering (or armed, waiting for the first
    // words); speech during pause is skipped, so resuming never replays a backlog.
    // The command detector listens whenever its mode is on — "go back" must work
    // paused or playing (the user is always in control).
    LaunchedEffect(engine, matcher, followCommands) {
        var tracedVis: IntRange? = null
        var tracedAnchor = Int.MIN_VALUE
        var tracedMode: FollowMode? = null
        engine?.events?.collect { event ->
            // The visible range lets the detector ignore command-like wording
            // printed in the script itself while it is on screen.
            val routed = if (followVoice) {
                followCommands.onWords(
                    event.utterance,
                    event.words,
                    event is AsrEvent.Final,
                    visibleTokenRange(),
                )
            } else null
            if (routed != null && routed.pagesBack > 0 && summaryStats == null) {
                voicePageBack(routed.pagesBack)
            }
            val trackingWords = routed?.words ?: event.words
            if (followVoice && (playing || armed)) {
                val vis = visibleTokenRange()
                matcher.visibleTokens = vis
                tracer?.let { tr ->
                    val t = tr.elapsed()
                    if (vis != tracedVis) {
                        tracedVis = vis
                        tr.log(FollowTrace.Event.Vis(t, vis?.first ?: -1, vis?.last ?: -1))
                    }
                    tr.log(
                        FollowTrace.Event.Words(
                            t, event.utterance, event is AsrEvent.Final, trackingWords,
                        ),
                    )
                }
                val st = matcher.onWords(
                    event.utterance,
                    trackingWords,
                    final = event is AsrEvent.Final,
                )
                publishState(st)
                if (voiceRetakeAnchor != null && st.anchor != voiceRetakeAnchor) {
                    voiceRetakeAnchor = null
                }
                if (st.anchor != tracedAnchor || st.mode != tracedMode) {
                    tracedAnchor = st.anchor
                    tracedMode = st.mode
                    tracer?.let {
                        it.log(
                            FollowTrace.Event.State(
                                it.elapsed(), st.anchor, st.mode, st.tokensPerSec,
                            ),
                        )
                    }
                }
                if (armed && followState.anchor != armedAnchor) {
                    armed = false
                    playing = true
                }
            } else {
                matcher.skip(event.utterance, trackingWords)
                tracer?.let {
                    it.log(
                        FollowTrace.Event.Skip(it.elapsed(), event.utterance, trackingWords.size),
                    )
                }
            }
            // The end screen swallows keys and touch; voice commands too.
            if (voiceCommands && !followVoice && summaryStats == null) {
                for (cmd in commandDetector.onWords(event.utterance, event.words)) {
                    when (cmd) {
                        VoiceCommand.GO_BACK -> perform(PrompterAction.JUMP_BACK)
                    }
                }
            }
        }
    }

    // Follow-voice picks up from wherever the reader already is — never from
    // the top. Runs when the chip turns on, and again if the matcher is rebuilt
    // under it (e.g. a model change swaps the script index).
    LaunchedEffect(matcher, followVoice) {
        if (followVoice) reanchorToEyeline()
    }

    // Manual scroll is authoritative (SPEC §5.4): when the hand and its fling
    // settle, follow re-anchors to the eyeline instead of pulling the text back
    // to the stale anchor. While playing, the drive loop consumes the move
    // itself — it must re-anchor before its first tick; this watcher only
    // covers the paused case. Deliberately NOT watching isScrollInProgress:
    // the drive's own per-frame scrolls keep that flag flapping, which starves
    // this collector while playing — the bug that kept the elastic pull alive.
    LaunchedEffect(matcher) {
        snapshotFlow { userScroll.busy }.collect { busy ->
            if (busy || !userScroll.moved) return@collect
            userScroll.moved = false
            if (followVoice) reanchorToEyeline()
        }
    }

    // Leaving after a real take shows the end screen first (SPEC §5.2.4).
    fun requestExit() {
        val now = System.currentTimeMillis()
        if (summaryStats == null && followActive && statsBuilder.meaningful(now)) {
            playing = false
            armed = false
            summaryStats = statsBuilder.build(now)
        } else {
            onExit()
        }
    }
    BackHandler { requestExit() }

    DisposableEffect(Unit) {
        KeyCommandBus.active = true
        onDispose { KeyCommandBus.active = false }
    }
    LaunchedEffect(Unit) {
        KeyCommandBus.events.collect { slot ->
            // The end screen swallows touch; keys mirror that: any press is
            // "Back to script" instead of leaking into the prompter beneath.
            if (summaryStats != null) {
                summaryStats = null
            } else {
                perform(gestureMap[slot] ?: slot.default)
            }
        }
    }
    // Pinch-resize persists debounced, and only when not overridden by frontmatter.
    LaunchedEffect(persistFont) {
        if (!persistFont) return@LaunchedEffect
        snapshotFlow { fontSp }.drop(1).debounce(600).collect { settingsRepo.setFontSizeSp(it) }
    }

    // Scroll drive. Voice-follow is a velocity servo (ScrollDynamics): the
    // text coasts at the measured reading rate and anchor matches only *trim*
    // that rate — motion with corrections, never motion made of corrections.
    // A dead zone swallows word-level anchor noise (incl. provisional
    // fallbacks), and backward speed is hard-capped: freezing must never tug
    // the text back. Classic mode keeps the fixed WPM drive.
    LaunchedEffect(playing, followActive, voiceJumpVersion) {
        if (!playing) return@LaunchedEffect
        val dynamics = ScrollDynamics()
        var last = withFrameNanos { it }
        var lastAnchor = Int.MIN_VALUE
        var lastAdvance = last
        var lastSnap = 0L
        while (playing) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
            last = now
            // The hand always wins: while the reader holds the text or its
            // fling is still running, the drive waits — it must never cancel a
            // fling or drag the text back.
            if (userScroll.busy || scrollState.isScrollInProgress) {
                dynamics.reset()
                continue
            }
            // The drive consumes the manual move itself, before its first tick
            // after release: re-anchoring must win the race against the drive,
            // or even one frame of stale-anchor pull yanks the text back.
            if (userScroll.moved) {
                userScroll.moved = false
                if (followActive) reanchorToEyeline()
                dynamics.reset()
                continue
            }
            if (followActive) {
                if (voiceRetakeAnchor != null) {
                    dynamics.reset()
                    continue
                }
                val layout = textLayout
                val st = followState
                if (layout == null || st.anchor < 0 || viewportPx <= 0) {
                    dynamics.reset()
                    continue
                }
                if (st.anchor != lastAnchor) {
                    lastAnchor = st.anchor
                    lastAdvance = now
                }
                // Glides toward the next *spoken* line, so headings and other
                // unspoken blocks scroll past instead of parking on the eyeline.
                val next = scriptIndex.tokens.getOrNull(st.anchor + 1)?.charStart
                val target = FollowTarget.targetPx(st.anchorCharEnd, next, layoutMetrics(layout))
                    .coerceIn(0f, scrollState.maxValue.toFloat())
                val lineHeightPx = with(density) { (fontSp * 1.4f).sp.toPx() }
                val pxPerToken =
                    if (scriptIndex.tokens.isNotEmpty() && contentHeightPx > 0) {
                        contentHeightPx.toFloat() / scriptIndex.tokens.size
                    } else 0f
                // Coast while the reader is actively advancing; stop the glide
                // on silence, improv or lost — unmatched speech never scrolls.
                val speaking = (now - lastAdvance) < COAST_AFTER_MATCH_SEC * 1_000_000_000L
                val feed =
                    if (st.mode == FollowMode.FOLLOWING && speaking) {
                        st.tokensPerSec * pxPerToken
                    } else 0f
                val delta = dynamics.step(
                    dt = dt,
                    current = scrollState.value.toFloat(),
                    target = target,
                    feedForwardPxPerSec = feed,
                    deadbandPx = lineHeightPx * DEADBAND_LINES,
                    maxForwardPxPerSec = viewportPx * MAX_CATCHUP_VIEWPORTS_PER_SEC,
                    maxBackPxPerSec = lineHeightPx * MAX_EASE_BACK_LINES_PER_SEC,
                )
                if (delta != 0f) scrollState.scrollBy(delta)
                if (now - lastSnap > 1_000_000_000L) {
                    lastSnap = now
                    tracer?.let {
                        it.log(
                            FollowTrace.Event.Snap(
                                it.elapsed(),
                                scrollState.value,
                                scrollState.maxValue,
                                target,
                                dynamics.velocity,
                            ),
                        )
                    }
                }
            } else {
                if (pxPerSec > 0f) scrollState.scrollBy(dt * pxPerSec)
                if (scrollState.value >= scrollState.maxValue) playing = false
            }
        }
    }

    val doubleTapAction = gestureMap[GestureSlot.DOUBLE_TAP] ?: PrompterAction.NONE
    val longPressAction = gestureMap[GestureSlot.LONG_PRESS] ?: PrompterAction.NONE

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .userScrollControl(userScroll)
            .pointerInput(doubleTapAction, longPressAction, frameEditing) {
                // While framing, taps belong to the frame editor: a stray tap
                // must not start the take.
                if (frameEditing) return@pointerInput
                detectTapGestures(
                    onTap = { togglePlay() },
                    onDoubleTap =
                        if (doubleTapAction != PrompterAction.NONE) {
                            { perform(doubleTapAction) }
                        } else null,
                    onLongPress =
                        if (longPressAction != PrompterAction.NONE) {
                            { perform(longPressAction) }
                        } else null,
                )
            }
            .pointerInput(pinchEnabled) {
                if (!pinchEnabled) return@pointerInput
                // Pinch-only: never consumes single-finger events, so manual
                // scrolling keeps working (detectTransformGestures would eat it).
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.none { it.pressed }) break
                        if (event.changes.size >= 2) {
                            val zoom = event.calculateZoom()
                            if (zoom != 1f) {
                                fontSp = (fontSp * zoom).coerceIn(24f, 72f)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
            },
    ) {
        // The reading frame (SPEC §5.1): a phone is often bigger than the
        // prompter glass it sits behind, so everything the reader must see —
        // text, eyeline, countdown, status — is inset into the visible area.
        val insetX = maxWidth * margins.h
        val insetY = maxHeight * margins.v
        val frameHeight = maxHeight - insetY * 2
        val topSpacer = frameHeight * EYELINE_FRACTION
        val bottomSpacer = frameHeight * (1f - EYELINE_FRACTION)

        // Remaining time from measured live rate when following, else from WPM.
        val remainingSec = when {
            followActive && followState.anchor >= 0 ->
                ((scriptIndex.tokens.size - 1 - followState.anchor) /
                    followState.tokensPerSec.coerceAtLeast(0.3f)).roundToInt()
            pxPerSec > 0f -> ((scrollState.maxValue - scrollState.value) / pxPerSec).roundToInt()
            else -> 0
        }

        Box(
            Modifier
                .fillMaxSize()
                .padding(horizontal = insetX, vertical = insetY)
                .onSizeChanged { viewportPx = it.height }
                // Scroll gestures live HERE, outside the mirror layer, in plain
                // screen space. A graphicsLayer transforms its children's
                // pointer input too, and a negative scaleY made flicks fight
                // the reader (device-confirmed: vertical mirror broke manual
                // scrolling; horizontal never touches y). The mirror below now
                // only draws. Normal feel is reverseDirection = true (what
                // verticalScroll uses); a vertical flip inverts what "down"
                // means on screen, so the boolean flips with it.
                .scrollable(
                    state = scrollState,
                    orientation = Orientation.Vertical,
                    reverseDirection = !mirrorV,
                ),
        ) {
            // Everything a physical rig would mirror lives inside this layer.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = if (mirrorH) -1f else 1f
                        scaleY = if (mirrorV) -1f else 1f
                    },
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        // Layout, clipping and scroll offset only — gestures are
                        // disabled here and handled outside the mirror (above).
                        .verticalScroll(scrollState, enabled = false),
                ) {
                    Spacer(Modifier.height(topSpacer))
                    Text(
                        text = annotated,
                        color = Prompter.Text,
                        fontSize = fontSp.sp,
                        lineHeight = (fontSp * 1.4f).sp,
                        fontFamily = Atkinson,
                        fontWeight = FontWeight.Medium,
                        onTextLayout = { textLayout = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp)
                            .onSizeChanged { contentHeightPx = it.height },
                    )
                    Spacer(Modifier.height(bottomSpacer))
                }

                // Follow-state feedback (SPEC §5.1): the eyeline marker dims while
                // frozen on improv, pulses when lost, and comes back on rejoin.
                val frozen = followActive && followState.mode == FollowMode.FROZEN
                val lost = followActive && followState.mode == FollowMode.LOST
                val markerAlpha = if (lost) {
                    rememberInfiniteTransition(label = "lost").animateFloat(
                        initialValue = 0.25f,
                        targetValue = 0.95f,
                        animationSpec = infiniteRepeatable(tween(500), RepeatMode.Reverse),
                        label = "lostPulse",
                    ).value
                } else if (frozen) 0.5f else 1f
                Canvas(Modifier.fillMaxSize()) {
                    val y = size.height * EYELINE_FRACTION
                    val lineH = (fontSp * 1.4f).sp.toPx()
                    // Focus gradient (§5.1): read text above the eyeline drops to
                    // Prompter.Dim. Black over black glass dims only the glyphs;
                    // a short ramp ends at the eyeline, so the line just read is
                    // already dim while the line to read stays bright.
                    val dim = 1f - Prompter.Dim.red
                    val ramp = (lineH * 0.25f).coerceAtMost(y)
                    if (y - ramp > 0f) {
                        drawRect(Color.Black.copy(alpha = dim), size = Size(size.width, y - ramp))
                    }
                    drawRect(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = dim), Color.Transparent),
                            startY = y - ramp,
                            endY = y,
                        ),
                        topLeft = Offset(0f, y - ramp),
                        size = Size(size.width, ramp),
                    )
                    // The eyeline: a small yellow triangle pointing at the middle
                    // of the line to read.
                    val cy = y + lineH / 2
                    val h = 16.dp.toPx()
                    val w = 12.dp.toPx()
                    val x0 = 6.dp.toPx()
                    val marker = Path().apply {
                        moveTo(x0, cy - h / 2)
                        lineTo(x0 + w, cy)
                        lineTo(x0, cy + h / 2)
                        close()
                    }
                    drawPath(
                        marker,
                        color = if (frozen) Prompter.Mute else Prompter.Hi,
                        alpha = markerAlpha,
                    )
                }
            }

            val progress = if (scrollState.maxValue > 0) {
                scrollState.value.toFloat() / scrollState.maxValue
            } else 0f
            // A hairline along the top edge: how far into the script.
            if (progress > 0f) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth(progress)
                        .height(2.dp)
                        .background(Color.White.copy(alpha = 0.3f)),
                )
            }

            if (playing) {
                Text(
                    formatTime(remainingSec),
                    color = Prompter.Mute.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp),
                )
            }

            // ぺらぺら, the listening light: the kana fill yellow with the mic level.
            if (engine != null && asrState.listening) {
                ListeningKana(
                    level = engine.level,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 18.dp, end = 20.dp),
                )
            }

            if (engine != null) {
                // Always name the active language — a wrong-model session must be
                // visible at a glance, not a silent failure to follow.
                val lang = asrModel?.lang ?: "?"
                // Diagnostic: an anchor outside the visible window means every
                // search is clamped to a range the reader isn't in — the exact
                // "playhead stopped following" trap. Make it visible live.
                val offScreen = followActive && followState.anchor >= 0 &&
                    matcher.visibleTokens?.let { followState.anchor !in it } == true
                val offMark = if (offScreen) " · ⚠ anchor off-screen" else ""
                val statusText = when {
                    asrState.error != null -> asrState.error
                    followActive && voiceRetakeAnchor != null ->
                        if (playing || armed) "read to continue · $lang" else "paused · $lang"
                    !asrState.listening -> "starting…"
                    followActive && followState.mode == FollowMode.LOST ->
                        "lost · read any line, or use the remote$offMark"
                    followActive && followState.mode == FollowMode.FROZEN ->
                        "improv · holding · $lang$offMark"
                    followActive && followState.anchor >= 0 ->
                        "following · $lang · ${followState.anchor + 1}/" +
                            "${scriptIndex.tokens.size} · ${asrState.decodeMs} ms$offMark"
                    followActive -> "waiting for your voice · $lang"
                    voiceCommands ->
                        "say “${commandDetector.hint}” to jump back · $lang"
                    else -> "listening · $lang · ${asrState.decodeMs} ms"
                }
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 12.dp, bottom = 12.dp, end = 80.dp),
                ) {
                    // Listening itself shows in the kana light; this line says
                    // what follow is doing with what it hears.
                    Text(
                        statusText.orEmpty(),
                        color = if (asrState.listening) Prompter.Mute else Prompter.Mute.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    val line = asrState.partial.ifBlank { asrState.lastFinal }
                    if (followActive) {
                        Text(
                            followCommands.hints.joinToString(" or ") { "“$it”" } + " · back one screen",
                            color = Prompter.Mute.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    if (asrOverlayOn && line.isNotBlank()) {
                        Text(
                            line.takeLast(120),
                            color = Color.White.copy(
                                alpha = if (asrState.partial.isNotBlank()) 0.6f else 0.35f,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = voiceJumpFlash,
                enter = fadeIn(tween(80)),
                exit = fadeOut(tween(400)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp),
            ) {
                Text(
                    "↑ back one screen",
                    color = Prompter.Text,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .background(Prompter.Tile, RoundedCornerShape(50))
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                )
            }

            if (countdown > 0) {
                Column(
                    // A scrim, so the number never sits on top of the script.
                    Modifier.fillMaxSize().background(Prompter.Black.copy(alpha = 0.8f)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        "$countdown",
                        color = Prompter.Text,
                        style = MaterialTheme.typography.displayLarge.copy(fontSize = 112.sp, lineHeight = 112.sp),
                    )
                    TextButton(onClick = {
                        countdownJob?.cancel()
                        countdown = 0
                        playing = true
                    }) {
                        Text("Start now", style = MaterialTheme.typography.labelLarge, color = Prompter.Label)
                    }
                }
            }

            if (armed) {
                Column(
                    Modifier.fillMaxSize().background(Prompter.Black.copy(alpha = 0.8f)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        "Speak to start",
                        color = Prompter.Text,
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    TextButton(onClick = {
                        armed = false
                        playing = true
                    }) {
                        Text("Start now", style = MaterialTheme.typography.labelLarge, color = Prompter.Label)
                    }
                }
            }
        }

        if (frameEditing) {
            FrameEditor(
                margins = margins,
                insetX = insetX,
                insetY = insetY,
                widthPx = with(density) { maxWidth.toPx() },
                heightPx = with(density) { maxHeight.toPx() },
                onNudge = ::nudgeMargins,
                onReset = { setMargins(FrameMargins()) },
                onDone = { frameEditing = false },
            )
        }

        // Landscape docks the controls as a side sheet: a bottom sheet plus two
        // sliders would swallow the whole short edge, leaving almost nowhere to
        // tap to resume (and mis-taps landed on the speed slider).
        AnimatedVisibility(
            visible = !playing && countdown == 0 && !armed && !frameEditing,
            modifier = Modifier.align(
                if (isLandscape) Alignment.CenterEnd else Alignment.BottomCenter,
            ),
            enter = fadeIn() +
                if (isLandscape) slideInHorizontally { it / 2 } else slideInVertically { it / 2 },
            exit = fadeOut() +
                if (isLandscape) slideOutHorizontally { it / 2 } else slideOutVertically { it / 2 },
        ) {
            ControlsPanel(
                title = loaded.title,
                positionFraction = if (scriptIndex.tokens.size > 1) {
                    eyelineToken / (scriptIndex.tokens.size - 1).toFloat()
                } else 0f,
                // Live rate once follow has measured one, else the speed setting.
                totalSec = if (followActive && followState.anchor >= 0) {
                    (scriptIndex.tokens.size / followState.tokensPerSec.coerceAtLeast(0.3f))
                        .roundToInt()
                } else {
                    (wordCount * 60f / wpm.coerceAtLeast(1)).roundToInt()
                },
                sections = sectionTicks,
                onSeek = ::seekTo,
                onSeekFinished = ::seekFinished,
                wpm = wpm,
                onWpmChange = { wpm = it },
                onWpmChangeFinished = {
                    if (persistWpm) scope.launch { settingsRepo.setWpm(wpm) }
                },
                fontSp = fontSp,
                onFontChange = { fontSp = it },
                mirrorH = mirrorH,
                onMirrorH = {
                    mirrorH = it
                    scope.launch { settingsRepo.setMirrorH(it) }
                },
                mirrorV = mirrorV,
                onMirrorV = {
                    mirrorV = it
                    scope.launch { settingsRepo.setMirrorV(it) }
                },
                landscape = isLandscape,
                onFlipOrientation = ::flipOrientation,
                margins = margins,
                onEditFrame = { frameEditing = true },
                countdownSec = countdownSec,
                onCountdownCycle = {
                    val idx = COUNTDOWN_CYCLE.indexOf(countdownSec)
                    countdownSec = COUNTDOWN_CYCLE[(idx + 1).mod(COUNTDOWN_CYCLE.size)]
                    scope.launch { settingsRepo.setCountdownSec(countdownSec) }
                },
                // The model this script needs, while it downloads.
                followProgress = targetStatus.let { st ->
                    when {
                        preferredModel != null -> null
                        st is ModelStatus.Downloading -> st.progress.fraction
                        st is ModelStatus.Waiting -> 0f
                        else -> null
                    }
                },
                followNote = micNote ?: followTarget?.let { target ->
                    if (preferredModel != null) return@let null
                    when (targetStatus) {
                        is ModelStatus.Downloading, is ModelStatus.Waiting ->
                            "${target.languageName} speech model: ${targetStatus.describeInline()}"
                        is ModelStatus.Failed ->
                            "The ${target.languageName} speech model didn't download. Tap Follow voice to retry."
                        // The switch downloads it; say what that costs.
                        ModelStatus.Absent -> "Needs the ${target.languageName} speech model (${target.sizeLabel})"
                        else -> null
                    }
                },
                followVoice = followVoice,
                onFollowVoice = { on ->
                    val target = followTarget
                    when {
                        // No model yet: the chip fetches it (one line below says so).
                        preferredModel == null -> if (target != null) startDownload(listOf(target))
                        on && !micGranted -> {
                            pendingVoiceMode = VoiceMode.FOLLOW
                            mic.request()
                        }
                        else -> setFollowVoice(on)
                    }
                },
                commandsAvailable = preferredModel != null,
                voiceCommands = voiceCommands,
                voiceCommandPhrase = commandDetector.hint,
                followCommandPhrase = followCommands.hints.joinToString("” or “"),
                onVoiceCommands = { on ->
                    if (on && !micGranted) {
                        pendingVoiceMode = VoiceMode.COMMANDS
                        mic.request()
                    } else {
                        setVoiceCommands(on)
                    }
                },
                onPlay = ::togglePlay,
                onRestart = ::restart,
                onExit = ::requestExit,
            )
        }

        summaryStats?.let { stats ->
            SessionSummary(
                stats = stats,
                onDismiss = { summaryStats = null },
                onExit = onExit,
            )
        }
    }
}

/**
 * The paused panel (docs/design/round2, "Marker"): title and close; the
 * timebar; restart, play and countdown in one row, since the countdown
 * belongs to play; speed and size; the voice modes; then the rig tiles.
 * Dark in both themes: it opens while the phone sits behind the glass.
 * Play is its one yellow thing.
 */
@Composable
private fun ControlsPanel(
    title: String,
    positionFraction: Float,
    totalSec: Int,
    sections: List<Pair<String, Float>>,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    wpm: Int,
    onWpmChange: (Int) -> Unit,
    onWpmChangeFinished: () -> Unit,
    fontSp: Float,
    onFontChange: (Float) -> Unit,
    mirrorH: Boolean,
    onMirrorH: (Boolean) -> Unit,
    mirrorV: Boolean,
    onMirrorV: (Boolean) -> Unit,
    landscape: Boolean,
    onFlipOrientation: () -> Unit,
    margins: FrameMargins,
    onEditFrame: () -> Unit,
    countdownSec: Int,
    onCountdownCycle: () -> Unit,
    followProgress: Float?,
    followNote: String?,
    followVoice: Boolean,
    onFollowVoice: (Boolean) -> Unit,
    commandsAvailable: Boolean,
    voiceCommands: Boolean,
    voiceCommandPhrase: String,
    followCommandPhrase: String,
    onVoiceCommands: (Boolean) -> Unit,
    onPlay: () -> Unit,
    onRestart: () -> Unit,
    onExit: () -> Unit,
) {
    Surface(
        color = Prompter.Panel,
        contentColor = Prompter.Text,
        shape = if (landscape) {
            RoundedCornerShape(topStart = 28.dp, bottomStart = 28.dp)
        } else {
            RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        },
        modifier = (if (landscape) {
            Modifier.width(360.dp).fillMaxHeight()
        } else {
            Modifier.fillMaxWidth()
        })
            // Swallow taps so touching the panel doesn't start playback.
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        // The box centres the sheet's content in the landscape column; the
        // scroll keeps every control reachable on screens too short for it.
        Box(
            if (landscape) Modifier.fillMaxHeight() else Modifier,
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(start = 22.dp, end = 14.dp, top = 14.dp, bottom = 22.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onExit) {
                        Icon(MarkerIcons.Close, contentDescription = "Close", tint = Prompter.Text)
                    }
                }
                Column(Modifier.padding(end = 8.dp)) {
                    Timebar(
                        fraction = positionFraction,
                        totalSec = totalSec,
                        sections = sections,
                        onSeek = onSeek,
                        onSeekFinished = onSeekFinished,
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SideButton(MarkerIcons.Restart, "Restart", onRestart, Modifier.weight(1f))
                        Box(
                            Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(Prompter.Hi)
                                .clickable(role = Role.Button, onClickLabel = "Play", onClick = onPlay),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                MarkerIcons.Play,
                                contentDescription = "Play",
                                tint = Prompter.OnHi,
                                modifier = Modifier.padding(start = 3.dp).size(28.dp),
                            )
                        }
                        val countdown = when (countdownSec) {
                            0 -> "Off"
                            START_ON_VOICE -> "On voice"
                            else -> "$countdownSec s"
                        }
                        SideButton(
                            MarkerIcons.Timer,
                            countdown,
                            onCountdownCycle,
                            Modifier.weight(1f),
                            description = "Countdown: $countdown",
                        )
                    }
                    PanelSlider(
                        label = "Speed",
                        value = "$wpm wpm",
                        fraction = (wpm - 40) / 360f,
                        onChange = { onWpmChange((40 + it * 360).roundToInt()) },
                        onChangeFinished = onWpmChangeFinished,
                    )
                    PanelSlider(
                        label = "Size",
                        value = "${fontSp.roundToInt()}",
                        fraction = (fontSp - 24f) / 48f,
                        onChange = { onFontChange(24f + it * 48f) },
                    )
                }
                Column(
                    Modifier
                        .padding(top = 16.dp, end = 8.dp)
                        .fillMaxWidth()
                        .drawBehind {
                            drawLine(Prompter.Rule, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
                        }
                        .padding(top = 6.dp),
                ) {
                    // Always shown, so follow voice is found without Settings:
                    // with no model, turning it on starts the download.
                    VoiceRow(
                        icon = MarkerIcons.Mic,
                        label = "Follow voice",
                        detail = followNote ?: if (followVoice) "Say “$followCommandPhrase” to go back one screen" else null,
                        checked = followVoice,
                        onChange = onFollowVoice,
                    )
                    if (followProgress != null) {
                        Box(
                            Modifier
                                .padding(start = 38.dp, bottom = 6.dp)
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Prompter.Track)
                                .drawBehind {
                                    drawRect(Prompter.Label, size = Size(size.width * followProgress.coerceIn(0f, 1f), size.height))
                                },
                        )
                    }
                    if (commandsAvailable) {
                        // Standalone single-phrase commands for classic scrolling.
                        VoiceRow(
                            icon = null,
                            label = "Voice commands",
                            detail = "Say “$voiceCommandPhrase” to jump back",
                            checked = voiceCommands,
                            onChange = onVoiceCommands,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, end = 8.dp)) {
                    Tile(MarkerIcons.Mirror, "Mirror", mirrorH, { onMirrorH(!mirrorH) }, Modifier.weight(1f))
                    Tile(MarkerIcons.Flip, "Flip", mirrorV, { onMirrorV(!mirrorV) }, Modifier.weight(1f))
                    Tile(MarkerIcons.Frame, "Frame", margins.isSet, onEditFrame, Modifier.weight(1f))
                    // One press flips the screen, whatever the rotation lock says.
                    Tile(
                        MarkerIcons.Rotate,
                        "Rotate",
                        on = false,
                        onClick = onFlipOrientation,
                        modifier = Modifier.weight(1f),
                        description = if (landscape) "Rotate to portrait" else "Rotate to landscape",
                    )
                }
            }
        }
    }
}

@Composable
private fun SideButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String = label,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, tint = Prompter.Label, modifier = Modifier.size(24.dp))
            Text(label, style = MaterialTheme.typography.bodySmall, color = Prompter.Label, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun PanelSlider(
    label: String,
    value: String,
    fraction: Float,
    onChange: (Float) -> Unit,
    onChangeFinished: () -> Unit = {},
) {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(62.dp))
        TrackBar(
            fraction = fraction,
            onChange = onChange,
            onChangeFinished = onChangeFinished,
            description = label,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.labelMedium,
            color = Prompter.Mute,
            textAlign = TextAlign.End,
            modifier = Modifier.width(74.dp),
        )
    }
}

@Composable
private fun VoiceRow(
    icon: ImageVector?,
    label: String,
    detail: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(38.dp)) {
            if (icon != null) Icon(icon, contentDescription = null, tint = Prompter.Label, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = Prompter.Mute)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Prompter.Text,
                checkedThumbColor = Prompter.Panel,
                checkedBorderColor = Color.Transparent,
                uncheckedTrackColor = Prompter.Track,
                uncheckedThumbColor = Prompter.Mute,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

/** A rig setting as a tile; a lit tile is on. */
@Composable
private fun Tile(
    icon: ImageVector,
    label: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String = label,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .toggleable(value = on, role = Role.Button, onValueChange = { onClick() })
            .semantics { contentDescription = description }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (on) Prompter.Text else Prompter.Tile),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = if (on) Prompter.Panel else Prompter.Text, modifier = Modifier.size(24.dp))
        }
        Text(label, style = MaterialTheme.typography.bodySmall, color = Prompter.Label, modifier = Modifier.padding(top = 8.dp))
    }
}

/**
 * A track with a round thumb, tappable and draggable; reports 0..1. Shared by
 * the timebar and the panel's sliders.
 */
@Composable
private fun TrackBar(
    fraction: Float,
    onChange: (Float) -> Unit,
    onChangeFinished: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    ticks: List<Float> = emptyList(),
    active: Boolean = false,
) {
    val change by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onChangeFinished)
    val shown = fraction.coerceIn(0f, 1f)
    val thumbRadius = 9.dp
    Canvas(
        modifier
            .fillMaxWidth()
            .height(32.dp)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(shown, 0f..1f)
                setProgress { target ->
                    change(target.coerceIn(0f, 1f))
                    finish()
                    true
                }
            }
            .pointerInput(Unit) {
                val inset = thumbRadius.toPx()
                fun at(x: Float) =
                    ((x - inset) / (size.width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
                detectTapGestures { offset ->
                    change(at(offset.x))
                    finish()
                }
            }
            .pointerInput(Unit) {
                val inset = thumbRadius.toPx()
                fun at(x: Float) =
                    ((x - inset) / (size.width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
                detectHorizontalDragGestures(
                    onDragStart = { offset -> change(at(offset.x)) },
                    onDragEnd = { finish() },
                    onDragCancel = { finish() },
                ) { c, _ ->
                    c.consume()
                    change(at(c.position.x))
                }
            },
    ) {
        val inset = thumbRadius.toPx()
        val y = size.height / 2
        val width = size.width - 2 * inset
        val x = inset + width * shown
        val stroke = 4.dp.toPx()
        drawLine(Prompter.Track, Offset(inset, y), Offset(size.width - inset, y), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(Prompter.Label, Offset(inset, y), Offset(x, y), strokeWidth = stroke, cap = StrokeCap.Round)
        // Section starts; a tick at 0 would only repeat the track's end.
        ticks.forEach { f ->
            if (f <= 0.001f) return@forEach
            val tx = inset + width * f
            drawLine(
                if (f <= shown) Prompter.Panel else Prompter.Tick,
                Offset(tx, y - 5.dp.toPx()),
                Offset(tx, y + 5.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
        drawCircle(Prompter.Text, radius = if (active) inset * 1.2f else inset, center = Offset(x, y))
    }
}

/**
 * Frame adjuster: drag any edge until the text sits inside the prompter glass.
 * Margins are symmetric — the phone is centred in the hood — so one edge moves
 * both sides, and the area that will be cropped away is dimmed while dragging.
 */
@Composable
private fun BoxScope.FrameEditor(
    margins: FrameMargins,
    insetX: Dp,
    insetY: Dp,
    widthPx: Float,
    heightPx: Float,
    onNudge: (dh: Float, dv: Float) -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit,
) {
    val accent = Prompter.Hi
    val grab = 48.dp

    Canvas(Modifier.fillMaxSize()) {
        val l = size.width * margins.h
        val t = size.height * margins.v
        val scrim = Color.Black.copy(alpha = 0.55f)
        drawRect(scrim, size = Size(size.width, t))
        drawRect(scrim, topLeft = Offset(0f, size.height - t), size = Size(size.width, t))
        drawRect(scrim, topLeft = Offset(0f, t), size = Size(l, size.height - 2 * t))
        drawRect(
            scrim,
            topLeft = Offset(size.width - l, t),
            size = Size(l, size.height - 2 * t),
        )
        drawRect(
            color = accent.copy(alpha = 0.9f),
            topLeft = Offset(l, t),
            size = Size(size.width - 2 * l, size.height - 2 * t),
            style = Stroke(
                width = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(14.dp.toPx(), 10.dp.toPx()),
                ),
            ),
        )
    }

    // Handles hug the inside of their edge, so they stay on-screen and on the
    // line at any margin — including zero.
    Box(
        Modifier
            .align(Alignment.CenterStart)
            .offset(x = insetX)
            .size(width = grab, height = 160.dp)
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { onNudge(it / widthPx, 0f) },
            ),
        contentAlignment = Alignment.CenterStart,
    ) { Grip(accent, tall = true) }
    Box(
        Modifier
            .align(Alignment.CenterEnd)
            .offset(x = -insetX)
            .size(width = grab, height = 160.dp)
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { onNudge(-it / widthPx, 0f) },
            ),
        contentAlignment = Alignment.CenterEnd,
    ) { Grip(accent, tall = true) }
    Box(
        Modifier
            .align(Alignment.TopCenter)
            .offset(y = insetY)
            .size(width = 160.dp, height = grab)
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { onNudge(0f, it / heightPx) },
            ),
        contentAlignment = Alignment.TopCenter,
    ) { Grip(accent, tall = false) }
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .offset(y = -insetY)
            .size(width = 160.dp, height = grab)
            .draggable(
                orientation = Orientation.Vertical,
                state = rememberDraggableState { onNudge(0f, -it / heightPx) },
            ),
        contentAlignment = Alignment.BottomCenter,
    ) { Grip(accent, tall = false) }

    Surface(
        color = Prompter.Panel,
        contentColor = Prompter.Text,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .align(Alignment.TopStart)
            .statusBarsPadding()
            .padding(12.dp),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp)) {
            Text("Drag an edge to fit the glass", style = MaterialTheme.typography.titleMedium)
            Text(
                "Margins ${(margins.h * 100).roundToInt()} % side, " +
                    "${(margins.v * 100).roundToInt()} % top",
                style = MaterialTheme.typography.bodySmall,
                color = Prompter.Mute,
            )
            Row {
                TextButton(onClick = onReset) { Text("Reset", style = MaterialTheme.typography.titleSmall, color = Prompter.Label) }
                TextButton(onClick = onDone) { Text("Done", style = MaterialTheme.typography.titleSmall, color = Prompter.Text) }
            }
        }
    }
}

@Composable
private fun Grip(color: Color, tall: Boolean) {
    Box(
        Modifier
            .then(
                if (tall) Modifier.width(6.dp).height(110.dp)
                else Modifier.height(6.dp).width(110.dp),
            )
            .background(color, RoundedCornerShape(3.dp)),
    )
}

/**
 * Where you are in the script, in reading time, scrubbable like a video
 * player's seek bar. Section ticks come from the headings; the current
 * section's title sits between the two times.
 */
@Composable
private fun Timebar(
    fraction: Float,
    totalSec: Int,
    sections: List<Pair<String, Float>>,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = (dragging ?: fraction).coerceIn(0f, 1f)
    val section = sections.lastOrNull { it.second <= shown + 1e-4f }?.first

    Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(formatTime((shown * totalSec).roundToInt()), style = MaterialTheme.typography.labelMedium)
            Text(
                section.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = Prompter.Mute,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            )
            Text(formatTime(totalSec), style = MaterialTheme.typography.labelMedium)
        }
        TrackBar(
            fraction = shown,
            onChange = {
                dragging = it
                onSeek(it)
            },
            onChangeFinished = {
                dragging = null
                onSeekFinished()
            },
            description = "Position",
            ticks = sections.map { it.second },
            active = dragging != null,
        )
    }
}

private fun layoutMetrics(layout: TextLayoutResult): LineMetrics = object : LineMetrics {
    private val length = layout.layoutInput.text.length
    override val lineCount get() = layout.lineCount
    override fun lineForOffset(offset: Int) = layout.getLineForOffset(offset.coerceIn(0, length))
    override fun lineTop(line: Int) = layout.getLineTop(line)
    override fun lineBottom(line: Int) = layout.getLineBottom(line)
    override fun lineStart(line: Int) = layout.getLineStart(line)
    override fun lineEnd(line: Int) = layout.getLineEnd(line)
}

private fun formatTime(totalSec: Int): String {
    val s = totalSec.coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
