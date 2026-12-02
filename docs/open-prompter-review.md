# Review: lelanddutcher/open-prompter (2026-12-02)

> Prior-art review of the iOS app **Open Prompter** (https://github.com/lelanddutcher/open-prompter,
> HEAD `45778ea`, last commit 2026-11-25, 54 commits since 2026-05-03) for ideas and code our
> Android app could reuse, per the CLAUDE.md research-before-building rule. Read only; nothing
> in the clone was built or run, and no app code was changed in this pass. Paths below are
> relative to their repo root; `L…` are line numbers at `45778ea`.

## License (checked first)

- **Code: MIT**, `LICENSE`, "Copyright (c) 2026 Leland Dutcher". MIT is compatible with our MIT
  app: **code may be ported**, on condition that the copyright and permission notice travel with
  any "substantial portion". At a port site: a header comment citing the repo, the file and the
  commit, plus the MIT notice in a `THIRD_PARTY_NOTICES` file (or the about screen).
- **Fonts: SIL OFL 1.1**, separate from MIT: `OpenPrompter/Resources/Fonts/AtkinsonHyperlegible-OFL.txt`
  (Braille Institute) and `Lexend-OFL.txt` ("RevReading Lexend" is a Reserved Font Name). Both
  may be bundled with their OFL text. Take the TTFs from upstream (Google Fonts) rather than
  from this repo.
- **Brand: do not copy.** The name, the `[op]` wordmark (`logos/`, `UI/OpenPrompterLogo.swift`),
  Open Green `#3FEE7A` used as an identity, and the "terminal" marketing voice are their
  identity. MIT covers code, not trademarks. Our UI pass can learn from *how* it looks without
  looking like it.
- In practice the platform gap (Swift/SwiftUI/Apple frameworks vs Kotlin/Compose/sherpa-onnx)
  means almost everything is an **idea port**. Only the pure-logic pieces (regex lists, scoring
  tables, a phonetic encoder, a controller formula) translate close to line for line.

## What it is, in one paragraph

A free, MIT-licensed, iOS 17+ SwiftUI teleprompter that reads `.md` files from a picked folder
(iCloud/Obsidian/any Files provider), with on-device voice tracking (Apple `SFSpeechRecognizer`,
or `SpeechAnalyzer` on iOS 26), a front-camera recorder with PiP, Premiere-ready markers, a
Bluetooth "learn your remote" wizard, an in-app editor and on-device LLM "Format". It positions
itself as "the whole feature set, free… no subscription, no account, no cloud upload"
(`README.md` L24-28, L79-81). On the App Store; funded by Buy Me a Coffee (`README.md` L150-152).

## 1. Voice tracking

### 1.1 How theirs works

- **ASR:** Apple `SFSpeechRecognizer`, `requiresOnDeviceRecognition = true`, **hard-coded
  `en-US`** (`Features/VoiceTracking/VoiceTracker.swift` L397, L424, L555, L563). Optional iOS 26
  `SpeechAnalyzer` backend with automatic fall back to SF on failure (L368-374, L449-468).
  **English only**: no language selection, no French.
- **Matcher** (`Features/VoiceTracking/ScriptAligner.swift`, pure Swift, 33 unit tests):
  1. Keep the last `windowSize = 6` recognized words, fillers removed (`FillerWords.swift`: um,
     uh, ah, er, erm, hmm, mhm, huh, uhm, uhh, umm; deliberately excludes "like", "so" L9-15).
  2. For **every** candidate start `cand` in the search window, score the 6-word script slice
     against the buffer: `normSim = 1 - wordLevenshtein/N` + `0.1 × phoneticMatchRatio`
     (L257-270).
  3. Multiply by a locality factor `1/(1 + 0.02·|cand - cursor|)`, subtract `forwardBias = 0.35`
     for backward candidates, accept the best if `≥ matchThreshold 0.55` (L272-288). The cursor
     becomes `cand + N`.
  4. Window = cursor −10/+50, **intersected with the on-screen token range**. If no match for
     5 s it widens to −50/+150 with locality off (L46-78, L204-237).
  - No explicit improv/freeze/lost state machine: a failed match just leaves the cursor where it
    is (L301-311). Apostrophes are dropped ("they're" → "theyre", L138-146). No number expansion.
- **Phonetic folding** (`PhoneticEncoder.swift`, 183 lines): a Metaphone-flavoured key (silent
  GN/KN/PN/WR/PS, PH→F, TH→0, CH/SH→X, Z→S, V→F, B→P, D→T…, L1-60). It is ASCII-only and
  English-specific: diacritics are stripped before the rules run (L32-33).
- **Script-biased vocabulary** (`ScriptBiasVocabulary.swift`, 449 lines, 205-line test file):
  pulls up to 100 *distinctive* surface forms out of the script (proper nouns that do not start a
  sentence, acronyms, digit-bearing terms, CamelCase, long rare words, and 2-3-word proper-noun
  phrases such as "New York Times"), with stopwords/fillers excluded and no frequency boost
  (L38-140). It is passed to the recognizer as `contextualStrings` (`VoiceTracker.swift`
  L374, L404, L567).
- **Visible range** comes from a *linear chars→pixels estimate* (`pxPerChar = bodyHeight /
  totalChars`, `VoiceTracker.swift` L797-871), with a minimum of 12 tokens at large fonts.
- **Scroll motion** (`Features/Prompter/AutoScroller.swift` L139-331, called from
  `TeleprompterView.swift` L1856-1946):
  - The target places the matched word on a user-set **READ line**, 5 % from the top by default
    (`TeleprompterView.swift` L55-63).
  - Momentum: the target's own velocity is estimated with an EMA of 0.4 (`AutoScroller.swift`
    L196-219) and applied directly each frame, weighted by "feather".
  - A low-passed P term is added on top (L221-287).
  - The momentum decays to 20 % per second when no new match arrives (L250-252).
  - **Catch-up floor:** once the matched word is more than half a screen below READ, a minimum
    chase speed ramps from 0 to 60 % of max by the three-quarter mark (`catchUpFloor`, L139-150;
    used at L1919-1931).
  - Max speed = `max(150, fontSize × speedFactor)`, with the factor user-tunable, default 6
    (`TeleprompterView.swift` L79-84, L1910-1918).
  - After **1.0 s without a match the scroll is released**, but only once it has reached the last
    matched word, so a pause never strands text mid-screen (L1870-1898; PR #9).
- **FEATHER handle:** a second draggable line. The READ-FEATHER gap sets responsiveness:
  P-gain 0.9→0.4, velocity alpha 0.15→0.02, momentum weight 0→1 (`AutoScroller.swift` L221-247).
  Below a gap of 0.06 it snaps straight to the target (L163-184). It is drawn as a fading
  teardrop on the right edge (`VoiceTrackingOverlayLayer.swift` L1-40).
- **Failure surfacing** (GitHub #10): `lastFailureReason` and `userFacingMessage(forBackendError:)`
  turn engine errors into plain instructions ("turn on Dictation, make sure English is
  downloaded…") instead of the voice mode silently switching itself off
  (`VoiceTracker.swift` L495-527).
- **Self-test:** a DEBUG Labs button replays a bundled `voice-tracking-test-sample.m4a` through
  the recognizer (`LabsSettingsView.swift` L275-330, `VoiceTracker.swift` L547-610).

### 1.2 Comparison with ours

| Aspect | Open Prompter | Us | Verdict |
|---|---|---|---|
| Languages | en-US only | EN + FR, per-script auto-detect (SPEC §3.4) | **ours** |
| Normalization | lowercase, apostrophes dropped, no numbers | elision/contractions, number expansion en/fr, diacritics (`follow/TextNorm.kt`, `Numbers.kt`) | **ours** |
| Matching core | 6-word sliding window, word-Levenshtein + phonetic bonus, locality-penalized global best | greedy fuzzy forward scan + consecutive-run rejoin + evidence gating (`follow/Matcher.kt`) | different. Theirs is simpler and scores whole phrases; ours models improv explicitly |
| Improv / lost | none: the cursor just holds; widens after 5 s | FROZEN / LOST modes with hysteresis, whole-script rejoin | **ours** |
| Screen bound | linear chars→px estimate | exact layout lines → char offsets (`ScriptIndex.tokenRangeForChars`) | **ours** |
| Homophones | phonetic key (EN) | char-level Levenshtein only (`follow/Fuzzy.kt`) | **theirs** for EN; nothing for FR on either side |
| Recognizer biasing | distinctive-term extractor → contextualStrings | measured and rejected (needs beam search; WER 5.3 % → 6.3-9.5 %, SPEC §5.3) | the extractor is reusable; the delivery channel is ours to solve |
| Motion | P + measured-target momentum + catch-up floor + silence release | feed-forward rate + dead zone + bounded accel + back-speed cap (`follow/ScrollDynamics.kt`) | comparable. Ours is cleaner; their user-facing tuning is better |
| Testing | 33 aligner + 23 tracker + 6 feather unit tests on synthetic words | replay of real decoder traces (`follow/FollowTrace.kt`), bench | **ours** |
| Failure UX | plain-language reason when voice stops | reconnect with backoff + status overlay (SPEC M5 s5) | both. Their wording is a good model for onboarding errors |

**Bottom line:** their matcher is *not* smarter than ours and is English-only. Don't swap ours
out. Three pieces are still worth taking: the distinctiveness extractor, the phrase-window score
as a second opinion, and phonetic folding, but only once a French equivalent exists.

## 2. Markdown / script handling

- **Parser:** Apple `swift-markdown` AST plus a custom visitor (`Parsing/ScriptVisitor.swift`,
  `Parsing/MarkdownCleaner.swift`) that emits typed blocks: headings, paragraphs, bullets,
  numbered items (`TeleprompterView.swift` L993-1021). Code blocks, HTML, thematic breaks and
  tables are dropped (`MarkdownCleaner.swift` L137). Bold/italic runs are kept (`InlineStyler.swift`).
- **Stripping rules** (`Parsing/StrippingRules.swift`, 382 lines, 23 tests), *aggressive* by
  default with a *gentle* mode and a separate stage-direction toggle (L79-100):
  - frontmatter, `> [!ai-generated]` callouts, footnote markers and definitions, table rows (L102-124);
  - `[B-roll: …]`-style bracket cues: a curated list plus *shape* rules such as "… shot",
    "… angle" (L125, L243-264);
  - **parenthetical performance directions** `(beat)`, `(pause)`, `(laughs)`, `(to camera)`,
    `(V.O.)`. The first word must be a known direction word, so `(see figure 2)` survives (L232-278);
  - **ALL-CAPS transitions/shots** `CUT TO:`, `FADE IN:`, `WIDE SHOT`, `PAN LEFT`, matched
    case-sensitively so "I said NO" is left alone (L216-230, L280-301);
  - a **whole-line stage-direction classifier**, so a line that is only `WIDE SHOT` vanishes
    instead of leaving a fragment (L349-370);
  - **scaffolding**: whole HR-delimited sections are dropped when they start with
    `## Sources/Related/Footnotes/Reference images/Topic waterfall`, and lines like `Hook type:`,
    `Pillar:`, `Template:`, `Version A:` go too (L130-141; `MarkdownCleaner.swift` L39-48);
  - **marker cues** `[MARK]` / `[MARK: title]` / `[[mark]]` are always hidden and routed to
    recording markers (L303-345).
- Stage directions are **stripped**, not shown. We **dim** them and exclude them from matching
  (SPEC §4.2), which is better for a reader who wants the cue on glass. Keep ours.
- **Test corpus:** `Resources/demo-everything.md` (182 lines) exercises every construct with
  headings that explain themselves ("What the Parser Strips", "Scaffolding Sections", "Callouts
  That Aren't AI"…). The same file doubles as an in-app demo script and as a test fixture
  (`OpenPrompterTests/DemoMarkdownTests.swift`).
- **Gap this exposes in ours:** `vault/MarkdownParser.kt` L56-98 is line-based and handles fences,
  rules, headings and frontmatter. In it I found no handling of lists, blockquotes/callouts,
  footnotes (`[^1]` would hit the generic `[...]` stage rule, L136) or tables (pipes stay as
  text). `(pause)` and `CUT TO:` are read as spoken text and will fail to match.

## 3. Onboarding, permissions, models

- **Onboarding** (`Features/Onboarding/OnboardingView.swift`, 140 lines): three swipe slides, each
  with a ghost monospace "## hello.md"-style path label above a heavy mono title, an Open Green
  pager dot with a glow, one green CTA, and a final "$ pick my folder" button (L17-84).
  The content covers what markdown is and how sync works. It has no voice demo and no model step.
- **Welcome script** (`Resources/welcome.md`): a 15-line script that teaches the gestures in the
  prompter itself ("tap the middle… slide speed… tap mirror"). Same idea as our planned demo
  script (`docs/onboarding-research.md` R2), but less ambitious.
- **Permissions** (`App/PermissionPrimer.swift` L1-108): camera, mic and speech are requested **at
  launch**. A hotfix comment explains why: voice tracking failed silently because the mic grant
  only came through the recording flow ("cross-feature ordering trap", L11-20). **Lesson for us,
  not a pattern to copy:** keep the in-context mic request (R2), but every voice entry point
  must request the mic itself and report denial. Never assume another flow already did.
- **Models:** none to manage (Apple's OS dictation assets). Their only model UX is the error
  telling users to enable Dictation (`VoiceTracker.swift` L500-509). Nothing to borrow for our
  download step.

## 4. UI / visual language (what makes it non-generic)

Sources: `UI/Theme.swift` (tokens), `UI/PrompterFont.swift`, `UI/LiveChip.swift`,
`UI/Pill.swift`, `UI/GlassSurface.swift`, the screenshots `docs/hero.png`, `docs/controls.png`,
`docs/mirror.png`, and the animated mockup `docs/readme-hero.svg`. The design-language doc that
Theme cites is gitignored (commit `0c57ace`): **not found**.

- **One opinionated idea, carried everywhere: "the file you already wrote."** The chrome is
  monospace (SF Mono standing in for JetBrains Mono, `Theme.swift` L144-175) with *tight
  negative tracking* on display sizes (−0.035 em at 68 pt) and *+0.1 em tracked small caps*
  on labels (L177-188). Labels are written as terminal/file paths: `$ intro/hello.md`,
  `$ cfg/speed · size · dim`, `## hello.md`, `$ pick my folder`.
- **Palette:** near-black `#0A0A0B` bg, `#131316` surface, `#1D1D22` surface2, `#26262C` hairline
  border, warm paper `#F4F4F2` text, a 3-step grey ramp for muted/ghost text (`Theme.swift` L51-86).
  There is **one** loud accent, Open Green `#3FEE7A`, for live/CTA/success. **Red `#FF3B4A`
  appears only while mirrored**, so the state can't be missed. Amber means syncing (L88-100).
- **State pills ("live chip"):** a capsule with a glowing status dot and a mono label: `● ▸ LIVE ·
  launch.md`, `synced · 3s`, `● ◐ MIRROR` in red (`UI/LiveChip.swift` L1-25; all three screenshots).
- **Controls:** a three-button bottom cluster, contrast ◐ · big green play/pause · `Aa`. Every
  knob sits on one sheet: speed and font sliders with green fill and the value in mono at the
  right ("42 px/s"), plus mirror·H / mirror·V / dim-mode toggles as bordered tiles
  (`docs/controls.png`).
- **Shape and motion tokens:** 52 pt CTAs, radius 8/12/pill, 4-pt spacing scale, and short
  durations: mirror 0.14 s, focus 0.25 s, press 0.08 s (`Theme.swift` L115-207).
- **Prompter surface:** centered text and a 1.5 pt green progress hairline on the left edge,
  mounted outside the mirror layer (`Features/Prompter/ReadingProgressBar.swift`). Focus mode hides
  the chrome behind one eye button (`README.md` L38). Headings stay in mono heavy at
  1.45/1.25/1.1× whatever body font is chosen (`TeleprompterView.swift` L995-1005, L1071-1079).
  Bullets use a green `▸` (L1015-1031). The marketing mockups show the current line in green
  with lines fading above and below. **I did not find that highlight in the rendering code**
  (paragraphs use `Theme.fg`, L1007-1013), so treat it as a mockup only.
- **Body fonts:** Atkinson Hyperlegible (default), Lexend, system sans, Verdana, New York serif,
  brand mono (`PrompterFont.swift` L5-30). We have no bundled fonts (`app/src/main/res/font`
  does not exist), and SPEC §5.1 already wants an optional dyslexia-friendly font.
- Ours today: Material3 dark scheme with an amber primary `#FFC24B`
  (`ui/theme/Theme.kt` L9-19), which is the generic look the upcoming UI pass is meant to fix.

## 5. Features we lack, and how they built them

- **"Learn your remote" wizard** (`Features/Remote/RemoteWizardView.swift` L1-45, model tested in
  `RemoteWizardModelTests.swift`): walks the core actions one by one ("press the button for
  play/pause") and binds the *next* input from any source (keyboard, media keys, mouse-class
  remotes, opt-in volume) on a capture-only bus, so learning never drives the scroll. Skip/redo
  per step; it writes the same store the advanced table edits. Media keys go through
  `MediaCommandSource.swift`, which is our backlogged AVRCP/MediaSession item (SPEC §5.3).
- **Camera + recording + markers** (`Features/Camera/*`, `Features/Recording/*`, about 6k
  lines): PiP selfie tile, open-gate capture, "save the take next to the .md". `[MARK]` cues and
  headings become QuickTime chapters plus an Adobe XMP marker track that Premiere reads natively
  (`XMPMarkerWriter.swift`, 374 lines + 376-line test). Out of our scope (SPEC §2: pure
  prompter first; recording is M6). The **marker-cue syntax** is still relevant to our "marker
  log for editing" backlog item (SPEC §6).
- **On-device Format** (`Features/Format/*`): Apple Foundation Models rewrites a pasted transcript
  into prompter markdown, with confirm-before-apply, an undo stash and a token budget. The
  Android analogue would be Gemini Nano through ML Kit GenAI, available only on some devices
  [inference, unverified for our vivo]. Low priority.
- **In-app editor** saving back through the file coordinator (`Features/Editor/ScriptEditorSheet.swift`).
  We have `ui/edit/EditScreen.kt` already.
- **Review prompt after demonstrated engagement** (`Features/ReviewPrompt/ReviewPromptCounter.swift`
  L93-131): ask only if ≥ 24 h since install, not already asked this version, and (≥ 1 recording
  or ≥ 3 play sessions). This maps directly onto Play's In-App Review API.
- **Labs toggles** for in-progress features, each with an honest one-line description
  (`Features/Settings/LabsSettingsView.swift` L103-119, L309-310). This is a cheap way to ship
  experiments such as §6.1 distance sizing without cluttering Settings.
- **Live sync chip:** a folder watcher plus polling fallback (`Sync/ICloudWatcher.swift`) feeds a
  `synced · 3s` pill. We revalidate the vault cache (SPEC M5 s2) but don't show freshness.

## 6. Monetization, privacy, positioning

- **Everything is free.** MIT, App Store, donations only (`README.md` L150-152). The headline
  copy attacks paywalls on basics: "every teleprompter app… wants a subscription to unlock mirror
  mode" (L26) and "mirror is free. auto-scroll is free. all of it is free." (`welcome.md`).
- **Privacy as a feature list of absences:** "no account. no subscription. no analytics. no
  tracking. no third-party SDKs. no network calls of any kind" (`README.md` L79-81). Backed by
  `PrivacyInfo.xcprivacy` (`NSPrivacyTracking` false, no collected data types) and a CONTRIBUTING
  rule against analytics/network calls without a design discussion (`CONTRIBUTING.md`).
- **Implication for our R5 (paywall on voice-follow only):** on iOS a free, open, voice-tracking
  prompter now exists, so "voice follow costs money" will be compared against it. Our honest
  differentiators are Android, **French + English** (they are en-US only), freeze/rejoin on
  improv, and replay-tested tracking. The store copy should lead with those and copy their
  "what you won't find here" list format. Keep the free tier generous on basics, as R5
  already says.

## 7. Borrowable items, ranked by value

| # | Item | Their files | Why | Effort | Port? |
|---|---|---|---|---|---|
| 1 | **Stage-direction classifier**: `(pause)`/`(beat)` parentheticals, ALL-CAPS transitions, bracket-shape rules, whole-line cues; extend with French (`(rire)`, `(silence)`, `PLAN LARGE`, `FONDU`, `COUPE`) and keep our *dim, don't strip* rendering | `Parsing/StrippingRules.swift` L216-301, L349-370; `StrippingRulesTests.swift` | Unmatchable cues in spoken text stall follow; today ours only knows `[..]` and `%%..%%` | S (1 day + tests) | **Code** (regex word lists, MIT notice) |
| 2 | **Real markdown structure**: lists, blockquotes/callouts, footnotes, tables dropped; drop scaffold sections (`## Sources`, `## Related`) and labels | `MarkdownCleaner.swift` L39-48, L115-146; `StrippingRules.swift` L130-141 | Obsidian scripts are full of these; ours renders pipes, `>` and footnote marks as text | M (consider commonmark-java, BSD-2, + GFM tables/footnotes extensions) | Idea + rule lists (code) |
| 3 | **"Explain-everything" demo/fixture script**, one file as onboarding demo *and* parser test | `Resources/demo-everything.md`, `DemoMarkdownTests.swift` | Fits R2's demo script; gives the parser a living regression fixture | S | Idea (write our own EN/FR text) |
| 4 | **Distinctive-term extractor** (proper nouns, acronyms, CamelCase, digit terms, phrases; no frequency boost) | `VoiceTracking/ScriptBiasVocabulary.swift` L38-140 + tests | Two uses: (a) better "content word" evidence for our run gating than `contentLen ≥ 4`; (b) ready input if per-script hotwords are revisited | S-M | **Code** (pure logic; needs a FR stopword list) |
| 5 | **Visual language moves** (not the brand): a single accent, a state-specific colour for mirror, glowing status pills, tracked mono small-caps labels, every knob on one sheet, hairline progress edge, focus mode | `UI/Theme.swift`, `UI/LiveChip.swift`, `docs/*.png`, `ReadingProgressBar.swift` | Concrete recipe for the planned UI pass, away from default Material | M | Idea only (avoid their green/mono/terminal identity) |
| 6 | **Legibility fonts**: Atkinson Hyperlegible default + Lexend | `PrompterFont.swift`; OFL files | Cheap, visible quality win; SPEC §5.1 wants a dyslexia option | S | Fonts under OFL (from upstream) |
| 7 | **Draggable eyeline + "feather" (responsiveness) handles** on the prompter, plus a chase-speed setting | `VoiceTrackingOverlayLayer.swift`; `AutoScroller.swift` L221-247; `TeleprompterView.swift` L55-84 | Lets the reader place the eyeline on the rig glass and tune glide vs snap without Settings; maps onto our dead-zone/τ constants | M | Idea (our servo stays) |
| 8 | **Learn-your-remote wizard** | `Features/Remote/RemoteWizardView.swift`, `RemoteBindingStore.swift` | Clickers vary wildly; press-to-bind beats a slot table; pairs with MediaSession backlog | M | Idea |
| 9 | **Plain-language "why voice stopped"** messages + mic level meter in the voice HUD | `VoiceTracker.swift` L495-527; `VoiceTrackingOverlayLayer.swift` L10-13 | Onboarding needs "is it hearing me?" feedback and actionable errors | S | Idea |
| 10 | **Engagement-gated review prompt** (≥24 h, once per version, ≥3 sessions) | `ReviewPrompt/ReviewPromptCounter.swift` L93-131 | Launch hygiene for Play | S | Idea (Play In-App Review API) |
| 11 | **Phonetic folding** as a match bonus | `PhoneticEncoder.swift` | Fixes EN homophone misses; FR needs its own encoder (e.g. a French Soundex/Phonex variant) | M | Code for EN only; FR is new work |
| 12 | **Phrase-window score** (word-Levenshtein over the last 6 words, locality penalty, backward bias) as a *confidence* signal for rejoin/retake | `ScriptAligner.swift` L257-288 | A graded score could replace some hard-coded run lengths; must be validated on our traces first | M | Code (small), behind replay tests |
| 13 | **Catch-up floor / silence release** | `AutoScroller.swift` L139-150; `TeleprompterView.swift` L1870-1898 | Mostly already covered: our servo's correction is proportional (τ 0.35 s), so no floor is needed, and the hand-wins rule covers scroll-back | — | Note only |
| 14 | `[MARK]` cue syntax for the marker log; Labs toggles for experiments | `StrippingRules.swift` L303-345; `LabsSettingsView.swift` | Small conventions worth aligning with | S | Idea |

**Not worth taking:** their tracker architecture as a whole (English-only, no freeze/lost, coarse
visible range), startup-time permission priming, the camera/recording stack (out of scope), and
Format (device-limited on Android).

## 8. Suggested next steps

1. Port items 1-2 into `vault/MarkdownParser.kt` together, with tests (a FR+EN
   `demo-everything`-style fixture, item 3), and add the MIT notice + port-site comments.
2. Fold items 5-6 into the UI-pass brief, including the mirror-state colour, status pills and
   one-sheet controls.
3. Prototype item 4 as a matcher evidence weight. Keep it only if `FollowTrace` replays improve.
4. Add SPEC §10 rows for this repo: MIT, iOS, the closest open-source voice-tracking prompter,
   strongest on markdown stripping and visual polish.
