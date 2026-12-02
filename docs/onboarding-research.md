# Launch research: onboarding, script import, freemium (2026-12-02)

> Prior-art research for the Play launch (SPEC §6 "Onboarding / feature discovery"), per the
> CLAUDE.md research-before-building rule. Covers competitors' first-run flows, script import
> sources, Google Docs import without OAuth, and freemium gating, plus the reusable patterns in
> Bromide. No code was changed in this pass.
>
> Evidence labels: **[V]** verified on the cited page/source · **[R]** stated only in user
> reviews · **[I]** inference · **NF** not found. Play listings were read from their raw HTML
> (`https://play.google.com/store/apps/details?id=<pkg>`); review quotes come from those
> listings (3,251 Play reviews sampled, newest first) with star rating and date. Prices were
> seen on 2026-12-02 and change often.

## Part 1 — Where the app stands today

1. **No first run.** A new user lands on the library. With no scripts it shows "No scripts
   yet. Tap + to add one, or connect your Obsidian vault from the ⋮ menu."
   (`ui/library/LibraryScreen.kt`). Follow-voice is reachable only via Settings (model
   download) plus a chip in the paused prompter panel.
2. **The seeded sample script is stale.** `SAMPLE_SCRIPT` in `vault/ScriptStore.kt` still
   says "Soon, this prompter will listen while you speak… For now, enjoy the classic glide".
   It is the natural slot for an interactive demo (see Part 3).
3. **The model download dies with the screen.** `ModelManager.download()` runs in
   `rememberCoroutineScope()` of `SettingsScreen` (line ~231): leaving Settings cancels it.
   Files already complete are skipped on retry, but a `.part` restarts from zero. An
   onboarding that downloads while the user reads a tour needs this to run in the background.
4. **Mic permission** is requested only in `PrompterScreen` (line ~444) when a voice mode
   is toggled — already "in context", which is right; it just has no rationale screen.
5. **Import = in-app editor + SAF vault folder.** There is no share-sheet receiver (the
   manifest only has `MAIN/LAUNCHER`), no file import, no paste-from-clipboard shortcut.

## Part 2 — Research

### (a) First-run flows of competitors

Nobody publishes their exact first-launch screens or mic-permission timing (NF for all);
what follows is reconstructed from listings, help centers, reviews, teardowns and source.

**VoicePrompter, Android** (`app.voiceprompter`, Kanstantsin Suvorau, 10K+) — the closest
analogue. [V] https://play.google.com/store/apps/details?id=app.voiceprompter,
https://voiceprompter.app/android/
- "Guided setup helps you try Voice scrolling in teleprompter and video modes. If needed,
  configure Voice scrolling in Settings, download an offline Vosk model for your language,
  or switch to Constant scrolling." [V]
- "No account is required. Start with the included interactive demo and create up to three
  custom scripts." [V] → free tier = unlimited demo + 3 scripts.
- Default recognizer is the system one ("may process audio online"); downloaded Vosk models
  are the on-device option. [V]
- Its website also claims "no setup screens in between" (clipboard start) — contradicts the
  Play text; real flow unclear. Repo kosuvorov/VoicePrompter is GPL-3.0 and holds only the
  web app (ideas only).

**VoicePrompter AI, iPad** (Laan Labs; same author as laanlabs/VoicePrompter) [V]
https://apps.apple.com/us/app/-/id6756851576
- "VoiceTrack requires a one-time download (~150 MB) of the speech recognition model on
  first use"; "No accounts, no cloud sync, no tracking." Free. [V]
- A review: "I couldn't get that mode to start" — the first-use model step is a drop-off
  point. [R/I]

**Soyla** (`com.getsoyla.app`, released 2026-11, 1+ installs) [V] Play listing,
https://getsoyla.com/voice-teleprompter
- Voice following is "Optional"; "Where on-device recognition isn't available, the script
  keeps the pace you set" — silent fallback to fixed speed. Uses Android 12+ on-device speech.
- Good in-session hints worth copying: "Can't make out your words · move closer",
  "Hearing words that aren't in this script · check the language"; one-line status
  "listening, following, waiting, or off script". [V]
- Hard paywall: "Writing, editing, reading, and recording need Soyla Pro" (yearly with free
  week / monthly / lifetime); without Pro you can only open, export, delete. [V]

**PromptSmart+** (`com.promptsmart.promptsmart`, 100K+) [V]
https://www.promptsmart.com/help.html, https://apps.apple.com/app/promptsmart/id1526733375
- VoiceTrack is the default scroll mode, on-device, works in airplane mode. [V]
- "Create a PromptSmart Account… then activate a subscription (7-day free trial!)" — account
  is a prerequisite for subscribing [V]; effectively an up-front paywall [I]. A first-open
  pop-up asks for an email for news (help art. 15) [V].
- VoiceTrack tips live in a separate blog post, not in the app flow [V]:
  https://promptsmart.tumblr.com/post/173007383876/voicetrack-101-optimization

**BIGVU** (`bigvu.com.reporter`, 5M+) — no voice-follow (see voice-follow-research.md).
- Hard paywall at first launch: "before even giving you a chance to look at the app you have
  to agree [to a] 3-day trial at absolutely exorbitant pricing" (Play, 2026-11-03) [R];
  "Went through setup only to make it to a paywall" (2★, 2026-01-28) [R].

**Teleprompter.com** (`com.mkapp.teleprompter`, 500K+)
- iOS onboarding: 17 steps; the user learns by customizing a script (font, margins, speed),
  then a "Without vs. With" screen and a soft paywall with trial timeline (~1:25 in) [V,
  third-party teardown] https://screensdesign.com/showcase/teleprompter. iOS review:
  "immediately pushed payment options in my face" [R].
- Android appears lighter: "No sign up needed. No payment needed at first." (Play) [R].

**Teleprompter Premium → Teleprompter Pro** (iOS, Teleprompter Apps Ltd / JoeAllenPro; the
"Joel Zan" in the brief is most likely Joe Allen [I]) https://apps.apple.com/app/id941070561
— free + Pro (one-time or subscription); release notes mention "Adjusted onboarding UI";
voice scrolling NF. No Android version found. **"Video Teleprompter Inc": NF** (JoeAllenPro
publishes an iOS "Video Teleprompter", id1444106389).

**Elegant Teleprompter** (`com.ayman.elegantteleprompter`, Ayman Elakwah, ~5M) — ads + separate
paid Pro app, no voice tracking; onboarding NF.
https://play.google.com/store/apps/details?id=com.ayman.elegantteleprompter

**QPrompt** (GPL-3.0, ideas only) — no tour: on first run it loads a localized **welcome
document as the actual script**, re-openable from a "Load Welcome" menu [V, source:
`src/prompter/Prompter.qml` → `loadGuide()`, `src/documents/welcome_*.html`]
https://github.com/Cuperino/QPrompt-Teleprompter

**TiefPrompt** (MIT, F-Droid) — "Load a script from a file or paste it…"; no onboarding
screens [I]. Notable for distribution: **one codebase, two flavors** `main_foss.dart` /
`main_freemium.dart`, single Pro IAP (`kProId`), `buy_pro_screen`,
`disabled_feature_screen_state` [V file names]. https://github.com/tiefseetauchner/TiefPrompt

**Android guidance** [V]
- Onboarding pattern: "show the value of the app before asking for device permissions or to
  create an account"; prefer in-context tips over walkthroughs; permission priming "at the
  specific moment of need rather than as a bulk request"; persistent skip + resume; stepper.
  https://developer.android.com/design/ui/mobile/guides/patterns/onboarding
- Material 2 onboarding models: Self-select, Quickstart ("don't leave users with nothing to
  do"), Top user benefits (≤3). https://m2.material.io/design/communication/onboarding.html
  (from search snippets; page did not render).
- Runtime permissions: ask in context, don't block, `shouldShowRequestPermissionRationale()`
  → educational UI with "no thanks"; "if microphone access is denied, you must still promote
  full usability of text functionality"; two denials = permanent.
  https://developer.android.com/training/permissions/requesting,
  https://developer.android.com/training/permissions/explaining-access
- Large downloads: Play Asset Delivery requires disclosing size before fetching
  (`totalBytesToDownload`); >200 MB off Wi-Fi needs a confirmation dialog — our ~71 MB is
  under it [V]; PAD works only for Play installs [I].
  https://developer.android.com/guide/playcore/asset-delivery/integrate-java.
  For self-hosted downloads: WorkManager `CoroutineWorker.setForeground()` with progress +
  cancel notification, https://developer.android.com/develop/background-work/background-tasks/persistent/how-to/long-running;
  on Android 14+ user-initiated data transfer jobs (can require unmetered, estimated bytes),
  https://developer.android.com/develop/background-work/background-tasks/uidt

### (b) Script import sources

| Product | Import sources | Source |
|---|---|---|
| PromptSmart+ | TXT, DOCX, PDF (OCR'd), RTF, GDOC; Drive, OneDrive, Box, Dropbox, iCloud; web editor + sync; import gated by subscription | [V] apps.apple.com/ca/app/promptsmart/id1526733375, promptsmart.com/pricing.html |
| Teleprompter.com | paste/type; TXT, DOCX, PDF; Drive, Dropbox, iCloud; photo OCR; web app sync. **On Android "Drive" = the system file picker** ("Import → ☰ → Drive"); advises drafting in Google Docs/Notion | [V] teleprompter.com/features/script-import, teleprompter.com/faq/how-can-i-import-a-script-into-the-app |
| BIGVU | type/paste + AI writer; no file/cloud import: "why can't I import a pre-written script?" (1★, 2026-04-20) | [V] bigvu.tv/teleprompter/online-teleprompter; [R] Play |
| Elegant Teleprompter | free: .txt from storage/Drive, default .txt handler; Pro: .docx, .md, **share intent** | [V] Play; appgoblin.info/apps/com.ayman.elegantteleprompter.paid |
| VoicePrompter (Android) | type/paste + demo; file import NF; reviews ask for "txt, doc, md text import" (5★, 2026-08-01) | [V] Play; [R] |
| VoiceCue (`com.voicecue.app`) | DOCX, RTF, Markdown, PDF, TXT; cloud sync on Pro | [V] Play |
| Soyla | paste; .docx, RTF, Markdown, TXT parsed on-device; no account | [V] Play |
| Teleprompt+ 3 (iOS) | TXT, DOCX, RTF; Dropbox, Drive, Box, iCloud; reviewers ask to "resync edited google docs" | [V] apps.apple.com/us/app/teleprompt-3/id859980419 |
| Teleprompter Pro (iOS) | Pro only: PDF, Word, PowerPoint, TXT, RTF via share/AirDrop | [V] apps.apple.com/app/id941070561 |
| Speakflow | paste, file, type; formats NF | [V] speakflow.com/guide |

**What matters to creators** (keyword counts over the 3,251 reviews, approximate [I]): Google
Docs/Drive 31 mentions, copy/paste 19, Word/docx 16, txt 15, PDF 11, OneDrive 3, Notion 1,
Dropbox 0. Typical complaints [R]: "The free version doesn't allow me to import from Google
Docs… I immediately uninstalled" (Elegant 1★, 2024-12-14); "I can see my google docs file,
but it's not clickable" (Elegant 1★, 2024-09-25 — the `CATEGORY_OPENABLE` trap, see (c));
"can't upload .pdf files which is the form all my scripts come in" (Elegant 1★, 2021-12-07).
PromptSmart's own OAuth Drive integration breaks repeatedly: "app is blocked because it's
trying access sensitive info" (2★, 2022-01-16), "could not load my script from Google drive"
(1★, 2026-10-21) [R]. → Going through the system picker (Teleprompter.com's Android route)
avoids OAuth/sensitive-scope failures entirely [I].

### (c) Google Docs without OAuth on Android

1. **Virtual files.** [V] "Even though virtual files don't have a binary representation,
   your app can open their contents by coercing them into a different file type…" and
   "don't use the CATEGORY_OPENABLE category when creating the intent that contains the
   ACTION_OPEN_DOCUMENT or ACTION_OPEN_DOCUMENT_TREE action" (Android 7.0+; sample checks
   `FLAG_VIRTUAL_DOCUMENT`, calls `getStreamTypes(uri, filter)` then
   `openTypedAssetFileDescriptor(uri, type, null)`).
   https://developer.android.com/training/data-storage/shared/documents-files#open-virtual-file,
   https://commonsware.com/blog/2016/09/06/virtual-files-faq.html.
   No Google statement names the Drive provider, but third-party code/docs agree native Docs,
   Sheets, Slides are virtual and greyed out with `CATEGORY_OPENABLE` [C]:
   https://react-native-documents.github.io/docs/sponsor-only/picker/virtual-files (MIT),
   https://github.com/react-native-documents/document-picker/issues/467.
2. **Export MIME types the Drive provider offers: no official list, no logged Stack Overflow
   result (NF).** Best evidence points to **`application/pdf` only** [C]: react-native-documents
   documents `[{ mimeType: 'application/pdf' }]` for a Google Doc; android-songbook (GPL, ideas
   only) converts "Google Docs file → PDF → TXT"
   (https://github.com/igrek51/android-songbook/blob/master/app/src/main/java/igrek/songbook/custom/SongImportFileChooser.kt);
   a 2026-11 device log saw a Sheet offered "only as application/pdf"
   (https://github.com/nagylzs/tessera-studio/blob/HEAD/CLAUDE.md). The Drive *REST* API
   exports txt/md/docx/rtf/html, but that is a different path [V]
   https://developers.google.com/workspace/drive/api/guides/ref-export-formats.
   **Must be verified on the vivo by logging `getStreamTypes(uri, "*/*")`.**
3. **Folder (tree) access on Drive:** older evidence says Drive does not support
   `ACTION_OPEN_DOCUMENT_TREE` (https://stackoverflow.com/a/59390835, 2019;
   https://stackoverflow.com/questions/65963597, 2021); one 2026-10 report says it works on
   Android 16 but listings come from a stale local cache first (`EXTRA_LOADING` then
   `notifyChange`) (https://github.com/tophatch/swift-pwa/issues/316) [C]. Unsettled → not a
   foundation for sync. Whether a persisted single-Doc URI re-exports the live document or a
   cached snapshot: **NF**; old evidence of stale content
   (https://github.com/bpellin/keepassdroid/issues/75) [C]. Persisted grants are lost if the
   document is moved or deleted [V, documents-files guide].
4. **Share sheet.** Google Docs app ⋮ → Share & export → "Send a copy" offers the "Save as"
   formats incl. .docx and PDF, not plain text [C]
   https://www.computerworld.com/article/3561598/google-docs-android.html. Exact intent NF;
   most likely `ACTION_SEND` + `EXTRA_STREAM` [I]. Receiving text: `ACTION_SEND` `text/plain`
   + `EXTRA_TEXT`, and validate the MIME type [V]
   https://developer.android.com/training/sharing/receive. Select-all → copy → paste always
   works [I].
5. **Link import (unofficial).** `docs.google.com/document/d/<ID>/export?format=txt` returned
   the plain text (UTF-8 BOM) to an unauthenticated curl on 2026-12-02 for a public doc
   [V, tested]; private docs redirect to a login page [C]. Not a documented API. "Publish to
   web" is official and refreshes within minutes [V]
   https://support.google.com/docs/answer/183965.

### (d) Freemium gating and prices (seen 2026-12-02)

| Product | Free | Paid | Model / price | Source |
|---|---|---|---|---|
| PromptSmart+ | nothing useful; account + 7-day trial | VoiceTrack, import, cloud | sub $9.99/mo, $99.99/yr; iOS lang packs $29.99–39.99; was a ~$20 one-time app until it converted | [V] promptsmart.com/pricing.html; [R] "Bought this app full price ($20) in 2018 and am now forced to pay… ANNUALLY" |
| Teleprompter.com | VoiceGlide, unlimited scripts, remote, 1080p **watermarked** | no watermark, 4K, mirror, subtitles | Pro $19.99/mo or $7.50/mo yearly; 7-day trial | [V] teleprompter.com/pricing; reviews contradict ("requires a pro plan to import scripts", 1★, 2026-01-12) |
| BIGVU | 9-min recording, 720p watermarked | no watermark, 1080p/4K | $12–49/mo, $149–589/yr; 3-day trial pushed at onboarding | [V] bigvu.tv/pricing; [R] |
| Speakflow | **10 min/month voice scrolling** | more minutes, recording | $15–89/mo billed yearly | [V] speakflow.com/pricing |
| VoicePrompter (Android) | demo + **3 scripts** | unlimited | $9.99/mo, $49.99/yr, **lifetime $99.99** | [V] voiceprompter.app/android/ |
| VoiceScroll | all features, scripts ≤300 chars | longer scripts | sub or lifetime, $5.99–39.99 | [V] Play `com.voicescroll.android` |
| VoiceCue | voice tracking, recording, editor, no watermark; **5 scripts** | AI writer, sync, 4K | $5.99–99.99 | [V] Play `com.voicecue.app` |
| Soyla | open/export/delete only | everything | yearly + free week / monthly / lifetime, $16.99–109.99 | [V] Play |
| Solid Labs Teleprompter | **2,000-char cap**, no import | import, length | $1.99–59.99, lifetime exists | [R] Play `com.solid.teleprompter` |
| Teleprompter Pro (iOS) | scrolling, unlimited scripts, web remote | import, mirror, recording | one-time or sub; lifetime $159.99 | [V] id941070561; colormango.com/company/teleprompter-pro.html |
| Teleprompt+ 3 (iOS) | — | everything | **$29.99 upfront** | [V] App Store |

**What generates bad reviews** (Play 1–2★, counts approximate [I]):
1. **Trial billing / cancel traps** — by far the biggest theme (BIGVU 53/400, PromptSmart
   45/266 low-star reviews): "I couldn't do anything without agreeing to a 3 day trial" (BIGVU
   1★, 2026-11-26); "automatically billed me $324.00" (Teleprompter.com 1★, 2026-04-04).
2. **"Free" listing, paywall after setup**: "Went through setup only to make it to a paywall"
   (BIGVU 2★); "it's not free as discribed" (Solid 1★, 2026-06-07).
3. **Subscription for an occasional-use tool**: "There is no reason in the universe for this
   to be a subscription" (PromptSmart 1★, 2026-08-24). Mirror image [R]: "lifetime license
   much better than subscription" (VoicePrompter 5★, 2026-08-01).
4. **Import behind the paywall**: "Requires you to pay for .docx files? Isn't that what most
   people use?" (Elegant 1★, 2020-03-23); "having to pay to import text is ridiculous" (Solid).
5. **Length caps** forcing script splitting (Solid 2,000 chars).
6. **Watermarks**, worst when undisclosed (Teleprompter.com 1★, 2025-11-07).
7. **Lost scripts** (PromptSmart 1★, 2026-08-06: "when I open the app my scripts were gone").
8. **Voice-tracking time limits**: little review evidence either way (one PromptSmart "3
   minutes limit", 2021) — low evidence, not proof that they're fine.

Script-count gates (VoicePrompter 3, VoiceCue 5) draw few complaints [I].

### (e) Bromide patterns to reuse (`D:\Gamedev\Film emulation`, Kotlin/Compose)

License note: Bromide is **GPLv3**, this app is **MIT**. The dev owns Bromide's copyright,
so porting his own code is his call [I] (check the files have no outside contributions);
the patterns below are small enough to rewrite anyway.

- **First-run routing** — `MainActivity.kt`: a `mutableStateListOf<Route>` back stack starts
  `[Home]` and pushes `Route.Onboarding()` if `!settings.setupDone`. The same route reopens
  later as a setup guide (Settings "Add camera", Home button), with "Skip" → "Close".
- **Wizard** — `ui/OnboardingScreen.kt`: `enum Step`, a `buildList` of steps that depends on
  earlier choices, `rememberSaveable` current step, progress pill row, back arrow, top-right
  Skip (marks done), one full-width bottom action whose label/enabled reflect a live
  condition ("Waiting for camera…"), `LaunchedEffect`s that **auto-advance when a step's
  condition is met**, and a secondary text button per step ("Skip this check"). `markDone()`
  sets `settings.setupDone = true` (`Settings.kt`).
- **Free tier + one-time unlock** — `Roll.kt`: `State(used, bought, founder, price, pending)`
  in SharedPreferences ("roll"); `take()` / `giveBack()` meter the free allowance (36 frames;
  a failed develop returns its frame); `unlocked = bought || founder`. `EARLY_ACCESS`
  `buildConfigField` makes early installers permanent "founders" (prefs are backed up, so it
  survives reinstall).
- **Billing** — `Billing.kt` (92 lines, Play Billing 8.0.0): singleton `PurchasesUpdatedListener`,
  `enablePendingPurchases(...enableOneTimeProducts())`, `enableAutoServiceReconnection()`;
  `refresh()` on start restores the purchase (`queryPurchasesAsync`) and fetches the
  localized price; acknowledges within Play's 3-day window; a missing unlock in a complete
  list means refunded (except DEBUG); tracks pending (cash) payments. `Billing.init` in
  `BromideApp.kt`.
- **Paywall UI** — `ui/RollCounter.kt`: `rememberUnlock()` opens Play's sheet or explains why
  it can't; the counter sits on Home and turns warning-red near the end. Terms copy:
  "One payment, every film, for good. Photos taken with this phone stay free."
- **Open source + paid** — `TRADEMARKS.md`: code is free, the name and icon aren't (GPLv3
  §7(e)); forks need their own name/app ID. Under MIT there is no §7(e), but a trademark
  notice on name/icon works the same way [I].

## Part 3 — Synthesis and recommendations

**R1. Show value first, permissions in context, never a paywall at launch.** Every 1★ theme
above (trial at onboarding, "free" then paywall, account walls) comes from apps that gate
*before* the user has read a line. Android guidance says the same. No account, no trial.

**R2. Onboarding = a short wizard + an interactive demo script** (VoicePrompter's
"interactive demo" + QPrompt's welcome-document-as-script, built with Bromide's wizard):
1. *Welcome* (one screen, ≤3 benefits): "It listens and follows your pace · waits when you
   improvise · speech never leaves the phone."
2. *Language* (EN/FR, preselected from locale): shows "≈71 MB, one-time download",
   warns on a metered network, and **starts the download immediately in the background**.
   Choices: download / later (classic mode only).
3. *Try it*: open the rewritten sample script in the prompter. It starts in classic glide
   while the model downloads; when ready, a banner "Read this aloud" → mic **rationale card**
   ("processed on-device, discarded, mic runs only while voice mode is on") → system
   prompt. The demo text itself teaches: improvise → it waits; "Go back, go back" /
   "Retour retour"; touch the text and it re-anchors; Soyla-style hints for bad audio/wrong
   language. Auto-advance when follow has matched ~2 lines (Bromide's condition-driven step).
4. *Your first script*: Paste · Import a file (incl. Google Docs) · Connect an Obsidian folder
   · Write one. Then done.
Skip always visible; "Setup guide" re-openable from Settings; denying the mic leaves a
fully working classic prompter (permission guidance). Follow-voice also gets a visible
entry outside Settings (library/prompter chip that says "Download voice model" when absent).

**R3. Fix the download plumbing first.** Move `ModelManager.download` out of the composable
scope into a WorkManager `CoroutineWorker` with a foreground progress notification (UIDT on
API 34+ optional), resume `.part` files via HTTP `Range`, and expose progress as a flow the
wizard and Settings both observe. Keep HuggingFace hosting (works for Play, GitHub and
F-Droid builds); Play Asset Delivery would only cover Play installs.

**R4. Import, in priority order (all free):**
1. *Paste* — a "New from clipboard" action, and an `ACTION_SEND text/plain` receiver
   (`EXTRA_TEXT`) so text shared from any app (Docs select-all → share) becomes a script.
2. *Files* — `ACTION_OPEN_DOCUMENT` **without `CATEGORY_OPENABLE`** for .txt/.md/.docx
   (docx = zip + `word/document.xml`, no library), plus `ACTION_SEND` with `EXTRA_STREAM`
   for Docs' "Send a copy" (.docx). Imported files are **copied** into the local store
   (`ScriptStore`), not linked — Drive URIs may go stale or lose their grant.
3. *Google Docs native files* — virtual-file path (`FLAG_VIRTUAL_DOCUMENT` →
   `getStreamTypes` → prefer text/plain|markdown|docx, else PDF). **Spike first: log
   `getStreamTypes` for a Doc on the vivo.** If it's PDF-only, PDF text extraction needs
   PdfBox-Android (Apache-2.0, adds size) — only worth it if PDF import is wanted anyway
   (11 review mentions say it might be).
4. *Docs link* — optional, unofficial `export?format=txt` for link-shared docs, with a clean
   fallback on login redirect/404.
5. *Obsidian folder* stays the live-sync path. Don't build Drive-folder sync (tree support
   unsettled, cached listings).

**R5. Monetization: one-time unlock, free tier metered on the headline feature, never on
basics.** Free forever: classic prompter, all import routes, unlimited scripts, mirror,
remotes, the demo script. Script-count caps fit badly here (an Obsidian vault holds many
notes) and import/mirror/length gates are the documented 1★ triggers. Recommended gate,
Bromide-"roll"-style: **voice-follow free for the first N real takes** (e.g. 10, counted
only when follow tracked ≥ ~60 s; the demo never counts; a crashed/failed take gives its
credit back like `Roll.giveBack()`), then one payment unlocks it for good. Time-limit gates
have little review evidence either way, so make the counter honest and visible (Bromide's
`RollCounter`) and say exactly what is free on the store page ("not free as described" is a
top complaint). Price is a judgment call: competitors' lifetime tiers run $49.99–159.99
and upfront apps $29.99, against subscriptions of $50–100/yr; a low one-time price is itself
the differentiator reviewers reward [I].

**R6. Distribution.** Port `Billing.kt`/`Roll.kt` as `Billing`/`Unlock` (rename the free
counter to takes). Add a `foss` flavor without Play Billing that is simply unlocked
(TiefPrompt's two-flavor pattern), since F-Droid does not accept the proprietary billing
library [I — check https://f-droid.org/docs/Inclusion_Policy/]. Consider Bromide's
`EARLY_ACCESS` founder flag for current sideload users, and a TRADEMARKS note so forks
rename.

**Open questions to settle on device:** Drive's `getStreamTypes` for a Doc; whether
re-reading a persisted Drive Doc URI returns edits; Docs "Send a copy" intent shape
(`ACTION_SEND` vs `VIEW`, MIME).
