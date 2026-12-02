# Perapera UI, round 2 (2026-12-02)

Mockups only. No app code was changed. Open `index.html` in a browser; the `round2-*.png` files
are headless-Chrome renders of each row. A row can be opened alone with its hash, for example
`index.html#b-main`.

## Brief

Perapera is a voice-following teleprompter for solo video creators: the phone sits on a tripod
or behind beam-splitter glass 1 to 2 m away, on-device speech recognition scrolls the script at
the reader's pace, waits during improvisation and catches up afterwards. French and English,
offline, no account, open source, free download with a one-time unlock for voice follow after
a few free takes.

Fixed by the brief: a pure black reading surface with white text, a reading font chosen for
legibility at distance, the eyeline triangle, a small ぺらぺら somewhere, terse copy, fonts
bundled from Google Fonts (OFL), and shapes Compose draws cheaply. The sibling app Bromide
sets the bar for restraint: one Helvetica-like family, a quiet ground, ink as the main button
color, and red only where something matters.

Screens, in both directions: library (filled and empty), prompter reading, prompter paused,
first run (welcome, language, microphone, first script), settings, plus library, language and
settings in the other theme.

## Shared decisions

- Reading surface: `#000000`, white Atkinson Hyperlegible Next 500 at 40 sp, line height 1.24.
  Atkinson was designed for low-vision readers and keeps 1/l/I and 0/O apart, which matters at
  2 m. Text above the eyeline is dimmed to `#5C5C5C`, section headings are grey and smaller.
- The paused panel is dark in both themes, because it opens while the phone is on the rig and a
  white sheet would flash the glass.
- Panel order: title and close; timebar (elapsed, section, total, section ticks); restart, play
  and countdown in one row, since the countdown belongs to play; speed and size; Follow voice
  with "8 free takes left" under it; then Mirror, Frame and Rotate.
- Copy: every control names its action and stands alone. Text appears only for a number, a
  status or a consequence the control can't show ("Français, stopped at 4:12", "71 MB",
  "38 %", "Speech becomes text here and is then discarded").

## A. Ruri

| Token | Light | Dark |
|---|---|---|
| Ground | `#FFFFFF` | `#000000` (the prompter's own black) |
| Ink | `#15161A` | `#F1F1EE` |
| Muted text | `#6C6E78` | `#8E9099` |
| Rules, tracks | `#E9E9EE` | `#232429` |
| Lapis accent | `#2450E0` | `#8EA4FF` (also the eyeline on black) |

- Type: Atkinson Hyperlegible Next for everything (400/600, sizes 34, 22, 17, 14). The menus
  use the same voice as the script. The kana are Zen Kaku Gothic New.
- Layout: left-aligned, no cards and no dividers in lists; space separates rows. The main
  action is a full-width lapis pill at the bottom.
- The memorable detail: the eyeline triangle is the only mark. It points at the reading line,
  at the script you left off in, and it is the play button. ぺらぺら sits over the wordmark as
  ruby, the small reading aid printed above Japanese words.
- First-run picture: the welcome screen runs a small prompter (the real composable in a box),
  the only animation in the app's chrome.
- Watch: blue on black is weaker at distance than yellow, so the dark accent is the light
  `#8EA4FF`. Without its triangle, Ruri could look like a well-made stock app.

## B. Marker

| Token | Light | Dark |
|---|---|---|
| Ground | `#FFFFFF` | `#1A1915` (warm charcoal) |
| Ink | `#1C1B17` | `#F3F1EA` |
| Mist panels | `#F4F3EE` | `#25241F` |
| Muted text | `#76726A` | `#A29D92` |
| Highlighter | `#FFE14A` | `#FFE14A` |

- Type: Zen Maru Gothic (500/700/900) for the interface, a rounded Japanese family with Latin
  letters, so the kana match. Atkinson Hyperlegible Next stays the reading font.
- Layout: the library hangs reading times in a left column ("9 min") because that is what you
  check before a take. Settings and the add-script options sit in soft grouped panels with no
  outlines or shadows. The main button is ink, as in Bromide's light theme.
- The memorable detail: a highlighter stroke marks what is on or selected (the script you left
  off in, the chosen language, the unlock card). Yellow is never used for text. On the
  prompter, ぺらぺら is the listening light: the kana fill in yellow with the mic level.
- Dark mode is charcoal on purpose, so entering the pure-black prompter still feels like going
  on air.
- Watch: yellow is easy to overuse. It must stay limited to one selected thing per screen plus
  the eyeline. The kana indicator needs a level-to-kana mapping that doesn't flicker.

## What changed from round 1, and why

The owner's verdict on round 1: "very very bad", B the least offending, the B first-run screen
liked, overall "not very tasteful". Rendering round 1 again confirmed the diagnosis given with
the brief, with one addition: in B, yellow was the selection, the play button, the section
heading on the reading surface and the slider fill at once, so nothing stood out.

- Themes are no longer literal. Lists are lists, not index cards or speech bubbles. The subject
  shows up in one mark per direction (the eyeline, the highlighter stroke).
- No outlines, offset shadows or stacked borders. Grouping is done with space, or (in B) with
  one flat tinted panel.
- No novelty fonts. Courier Prime, Mochiy Pop One and the condensed face are gone; each
  direction uses one interface family and Atkinson for reading.
- The reading surface carries no color except the eyeline. Round 1 put colored headings and
  bubbles on it.
- Kept from round 1 B: the big confident first-run titles, white space, and two large language
  choices with their size. The language step now allows both languages.
- ぺらぺら went from a 96 px background watermark to 11 to 17 px: ruby over the name in A, the
  listening light and the welcome field in B.
- The paused panel lost its chip row. The countdown moved next to play, the free-take counter
  sits under Follow voice, and the remaining toggles became three plain tiles.
- Each pass removed one accessory: the countdown tile, then the about line in Settings.

## Not decided here

The price on the unlock button, the app icon (both directions would reuse the triangle), and
whether Settings keeps a manual light/dark choice like Bromide.
