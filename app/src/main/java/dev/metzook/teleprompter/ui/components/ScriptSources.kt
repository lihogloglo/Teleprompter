package dev.metzook.teleprompter.ui.components

/**
 * Every way to add a script, in display order, shared by the empty library,
 * the last setup step and the library's New script sheet. A new source is one
 * more entry here, with its callback added to the parameters; every screen
 * picks it up. Paste and Import a file come from `ui/importing`
 * (rememberImportActions); a null [onLinkFolder] leaves that row out.
 */
fun scriptSources(
    onLinkFolder: (() -> Unit)?,
    onWrite: () -> Unit,
    onPaste: () -> Unit,
    onImportFile: () -> Unit,
): List<AddOption> = listOfNotNull(
    onLinkFolder?.let { AddOption(MarkerIcons.Folder, "Link a notes folder", "Obsidian or any Markdown folder", it) },
    AddOption(MarkerIcons.Pen, "Write one", onClick = onWrite),
    AddOption(MarkerIcons.Paste, "Paste", onClick = onPaste),
    AddOption(MarkerIcons.File, "Import a file", ".txt, .md, .docx or Google Docs", onImportFile),
)
