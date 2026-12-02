package dev.metzook.teleprompter.ui.components

/**
 * Every way to add a script, in display order, shared by the empty library
 * and the last setup step. A new source (Paste, Import a file) is one more
 * entry here, with its callback added to the parameters; both screens pick
 * it up. MarkerIcons.Paste and MarkerIcons.File are drawn for those rows.
 */
fun scriptSources(
    onLinkFolder: () -> Unit,
    onWrite: () -> Unit,
): List<AddOption> = listOf(
    AddOption(MarkerIcons.Folder, "Link a notes folder", "Obsidian or any Markdown folder", onLinkFolder),
    AddOption(MarkerIcons.Pen, "Write one", onClick = onWrite),
)
