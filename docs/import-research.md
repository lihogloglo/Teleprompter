# Script import: paste, share, files, Google Docs (2026-12-02)

> Prior art for the import feature, per the CLAUDE.md research-before-building rule. It
> builds on `docs/onboarding-research.md` Part 2(b) and (c) (what competitors import, and
> Google Docs without OAuth), which already holds most of the Google Docs evidence; this
> note adds the Android mechanics, the .docx prior art with licences, and what was built.
>
> Labels as in that note: **[V]** verified on the cited page or source, **[C]** third-party
> code or docs agree, **[I]** inference, **NF** not found.

## 1. Receiving shared text and files

Android's share sheet delivers `ACTION_SEND` to any activity with a matching intent filter
(`<action SEND>`, `<category DEFAULT>`, `<data mimeType>`). Text arrives in `EXTRA_TEXT`
(read it with `getCharSequenceExtra`, as some senders put styled text there), an optional
title in `EXTRA_SUBJECT`, and a file as a `content://` URI in `EXTRA_STREAM` (read with
`IntentCompat.getParcelableExtra`, which replaces the deprecated untyped getter on API 33+).
The guide says to treat incoming data as untrusted ("the wrong MIME type might be set, or an
image being sent might be extremely large"), do I/O off the main thread, and avoid
registering `*/*` unless the app handles anything. [V]
https://developer.android.com/training/sharing/receive

- The URI grant on `EXTRA_STREAM` lasts while the receiving activity lives [I, standard
  `FLAG_GRANT_READ_URI_PERMISSION` behaviour], so the file is read at once and copied.
- A share starts the activity in the sender's task when the activity is `standard` launch
  mode [I]. Markor (Apache-2.0, `OpenShareIntoActivity`, `DocumentActivity` with
  `launchMode="standard"`) does the same: a share opens an editor over the sending app, and
  Back returns to it. [V] https://github.com/gsantner/markor
- Text/plain shares also carry files (.txt), so one `text/plain` filter has to handle both
  `EXTRA_TEXT` and `EXTRA_STREAM`.

## 2. Picking a file: SAF `ACTION_OPEN_DOCUMENT`

The system picker needs no permission; the app gets a read grant on the chosen URI. Filter
with `EXTRA_MIME_TYPES` (several types) and `setType("*/*")`. Display name comes from
`OpenableColumns.DISPLAY_NAME` ("provider-specific, and might not necessarily be the
filename"). [V] https://developer.android.com/training/data-storage/shared/documents-files

`CATEGORY_OPENABLE` restricts the picker to documents `openInputStream` can open. That hides
virtual files, so it must be left out to reach Google Docs: "don't use the
CATEGORY_OPENABLE category when creating the intent that contains the ACTION_OPEN_DOCUMENT
... action". [V] same page, section "Open a virtual file".

On the API 35 emulator, MediaStore reports `.md` as `text/markdown` and `.docx` as the
Word MIME type [V, `content query` on pushed files]. Cloud providers can still label `.md`
as `application/octet-stream` [C] (https://github.com/JeongW-C/Meetup/pull/3), which our
filter would hide; not added, to keep binaries out of the picker.

## 3. Google Docs through SAF: virtual files

Android 7+ lets a `DocumentsProvider` expose documents with no byte form, flagged
`Document.FLAG_VIRTUAL_DOCUMENT`. A client checks the flag (`COLUMN_FLAGS` query), lists
the formats the provider can convert to with `ContentResolver.getStreamTypes(uri, filter)`,
then opens one with `openTypedAssetFileDescriptor(uri, mimeType, null)`. The guide's code
does exactly this with `getStreamTypes(uri, "image/png")`. [V] same page. The framework's
default `getDocumentStreamTypes` returns nothing for a virtual document, so the provider
decides which exports exist. [V]
https://developer.android.com/reference/android/provider/DocumentsProvider

Which formats Drive's provider offers for a Google Doc is **NF** in any Google document.
The best evidence (onboarding-research §(c)2) points to `application/pdf` only [C]:
react-native-documents documents `[{ mimeType: 'application/pdf' }]` for a Doc, and
android-songbook (GPL, ideas only) converts "Google Docs file → PDF → TXT". A Korean
open-source reader claims a plain-text conversion through the same calls but did not test
on a device [C] (JeongW-C/Meetup PR #3, no licence stated: ideas only).

Consequence for the design: ask for the richest format we can read, in order .docx,
text/plain, text/markdown, then PDF. Android 15 (API 35) added text extraction to the
platform `PdfRenderer` (`Page.getTextContents()`), so the PDF fallback needs no library on
15+; below 15 it fails with a message pointing to Docs' "Send a copy" as .docx. PdfBox-Android
(Apache-2.0) would cover older versions at a few MB of APK; not added.

Google Docs can also reach us by share: Docs ⋮ → Share & export → Send a copy offers .docx
and PDF [C] (onboarding-research §(c)4), which lands as `ACTION_SEND` + `EXTRA_STREAM` with
the Word MIME type. That path is testable without Drive and works on every Android version.

## 4. .docx conversion: prior art and licences

A .docx is a zip; the text is in `word/document.xml` (paragraphs `w:p`, runs `w:r`, text
`w:t`), paragraph styles in `word/styles.xml`, list definitions in `word/numbering.xml`.

| Project | Licence | What it does | Use |
|---|---|---|---|
| mammoth.js, java-mammoth (mwilliamson) | BSD-2-Clause [V, LICENSE] | docx → HTML/Markdown by style mapping; the reference for "semantic" docx reading | Element rules ported as design, with attribution (below) |
| Apache POI (XWPF) | Apache-2.0 | Full OOXML object model | Too large for this app (several MB, slow on Android) |
| docx4j | Apache-2.0 | JAXB OOXML model | Same, heavier |
| pandoc docx reader | GPL-2.0 [V] | docx → Markdown | Ideas only |
| QPrompt (teleprompter) | GPL-3.0 [V] | Shells out to LibreOffice `soffice` for .docx/.odt | Ideas only; not possible on Android |
| Imaginary Teleprompter | GPL-3.0 [V] | Web editor, paste | Ideas only |
| Markor | Apache-2.0 [V, LICENSE.txt] | Share-into receiver, no .docx | Share flow idea |
| obsidian-importer | MIT [V] | Many formats into Markdown; no .docx reader | Nothing to port |
| Joplin | AGPL-3.0 parts ("Other") | No native .docx import | Not read |

mammoth's rules we follow (read in `lib/docx/body-reader.js` and `numbering-xml.js` @
5171a90):

- Text comes from `w:t`; `w:tab` is a tab; `w:br` is a line break (page and column breaks
  are separate types); `w:noBreakHyphen` is a hyphen; `w:sym` is skipped.
- `w:del` and `w:moveFrom` subtrees are ignored (tracked deletions); `w:ins`, `w:smartTag`,
  `w:hyperlink`, `w:sdt` content are read through.
- `mc:AlternateContent` is read through its `mc:Fallback`, never `mc:Choice`, which avoids
  reading a text box twice.
- Field instructions (`w:instrText`) are dropped; the field result runs are kept.
- A run property like `<w:b/>` is on unless `w:val` is "false" or "0".
- A paragraph's list level comes from its own `w:numPr`, or from its paragraph style; a
  level whose `w:numFmt` is "bullet" is unordered, anything else ordered.
- Headings are found by style *name* ("heading 1"), not id: localized Word writes ids
  such as `Titre1` while the name stays the English built-in.

Added on top: `w:outlineLvl` also marks a heading; Word's "List Bullet 2"/"List Number 3"
styles point at their own level-0 list, so the digit in the name gives the nesting;
`w:vanish` (hidden) runs are dropped.

## 5. What was built

- `vault/importing/` (pure Kotlin, JVM-tested): `TextImport` (byte decoding with BOM,
  strict UTF-8, Windows-1252 fallback; normalisation; title derivation), `DocxImport`
  (SAX over `javax.xml.parsers`, which both the JVM and Android ship; DTDs refused and
  external entities resolved to nothing; 40 MB cap per part), `ScriptNames` (safe,
  stable, unique file names), `ScriptImport` (entry points and language).
- `ui/importing/ScriptImports` (Android): clipboard, `ACTION_SEND`, SAF and virtual files,
  20 MB read cap, copy into `ScriptStore`, then open in the prompter.
- `ui/components/ScriptSources`: Paste and Import a file are two more entries, so the
  empty library, the last setup step and the library's New script sheet all list them.
- `ui/importing/ImportActions`: `rememberImportActions()` (paste, the picker),
  `AddScriptSheet` (the New script pill's sheet, an `OptionPanel`), and
  `ImportedScriptsEffect { }`, which opens a finished import in the prompter.

Script language: the prompter picks the model from frontmatter `lang:`, else from the
spoken words (`LangDetect`), else the default model. Imports keep words as words, so
detection sees the same text a typed script gives it. When the words are ambiguous and Word
tagged most runs with one `w:lang`, the import writes `lang:` frontmatter. Document-level
defaults are ignored: Google Docs exports carry a default that does not follow the text [I].

Markdown output is limited by the script parser, which has no backslash escapes and no
bold-italic: a bold or italic span whose text holds the marker character is written plain,
and bold wins over italic.

## 6. Open on device

- Drive's `getStreamTypes` for a Google Doc (log it on the vivo). If only PDF, headings
  and lists are lost and phones below Android 15 get the "send a copy as .docx" message.
- Whether Drive's picker shows Docs under our MIME filter
  (`application/vnd.google-apps.document`).

## Sources

- https://developer.android.com/training/sharing/receive
- https://developer.android.com/training/data-storage/shared/documents-files
- https://developer.android.com/reference/android/provider/DocumentsProvider
- https://commonsware.com/blog/2016/09/06/virtual-files-faq.html
- https://github.com/mwilliamson/mammoth.js (BSD-2-Clause)
- https://github.com/gsantner/markor (Apache-2.0)
- https://github.com/Cuperino/QPrompt (GPL-3.0), `src/documenthandler.cpp`
- https://github.com/JeongW-C/Meetup/pull/3
- docs/onboarding-research.md Part 2(b), 2(c)
