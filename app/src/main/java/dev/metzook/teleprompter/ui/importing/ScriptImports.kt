package dev.metzook.teleprompter.ui.importing

import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.content.IntentCompat
import dev.metzook.teleprompter.vault.ScriptStore
import dev.metzook.teleprompter.vault.importing.DocxException
import dev.metzook.teleprompter.vault.importing.EmptyImportException
import dev.metzook.teleprompter.vault.importing.ImportedScript
import dev.metzook.teleprompter.vault.importing.ScriptImport
import dev.metzook.teleprompter.vault.importing.TextImport
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Every way a script comes in from outside: paste, share (ACTION_SEND text or
 * file) and file import (SAF, Google Docs included). Each one is converted by
 * the pure `vault/importing` package, copied into the local ScriptStore as a
 * new Markdown script, then announced on [toOpen]; the app opens it in the
 * prompter. Research and sources: docs/import-research.md.
 *
 * App-scoped (like ModelDownloads) so an import outlives the screen or sheet
 * that started it, and so MainActivity can hand it shares before any
 * composable exists.
 */
class ScriptImports private constructor(private val app: Context) {

    // The same folder TeleprompterApp's ScriptRepository uses for local scripts.
    private val store by lazy { ScriptStore(File(app.filesDir, "scripts")) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val opened = Channel<String>(Channel.BUFFERED)
    private val _busy = MutableStateFlow(false)

    /** File names (local script ids) of fresh imports, each delivered once. */
    val toOpen: Flow<String> = opened.receiveAsFlow()

    /** True while a file is being read and converted. */
    val busy: StateFlow<Boolean> = _busy

    /** The clipboard's text as a new script. Call from a user action (Android 10+ reads only in focus). */
    fun paste() {
        val clip = app.getSystemService(ClipboardManager::class.java)?.primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString()
        if (text.isNullOrBlank()) {
            toast(NOTHING_TO_PASTE)
            return
        }
        run { ScriptImport.fromText(text) }
    }

    /** A document the user picked (SAF). */
    fun importDocument(uri: Uri) {
        run { readUri(uri, mimeHint = null) }
    }

    /**
     * Handles a share (ACTION_SEND): a stream wins over text, as apps that
     * send a file often add a caption in EXTRA_TEXT. Returns false for any
     * other intent (the launcher's MAIN).
     */
    fun receive(intent: Intent?): Boolean {
        if (intent?.action != Intent.ACTION_SEND) return false
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return false // reopened from Recents
        val stream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: intent.getStringExtra(Intent.EXTRA_TITLE)
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        when {
            stream != null -> run { readUri(stream, intent.type) }
            !text.isNullOrBlank() -> run { ScriptImport.fromText(text, title = subject) }
            else -> toast(NOTHING_TO_IMPORT)
        }
        return true
    }

    private fun run(convert: suspend () -> ImportedScript) {
        scope.launch {
            _busy.value = true
            try {
                val id = withContext(Dispatchers.IO) {
                    val script = convert()
                    store.add(script.title, script.body)
                }
                opened.send(id)
            } catch (e: Exception) {
                toast(messageFor(e))
            } finally {
                _busy.value = false
            }
        }
    }

    private fun messageFor(e: Exception): String = when (e) {
        is EmptyImportException -> NO_TEXT
        is UnsupportedImport -> e.message ?: CANT_READ_TYPE
        is TooLarge -> TOO_LARGE
        else -> CANT_READ
    }

    private fun toast(message: String) {
        Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
    }

    // --- Reading a content URI ---------------------------------------------

    private class UnsupportedImport(message: String) : IOException(message)
    private class TooLarge : IOException("Too large")

    private enum class Kind { TEXT, MARKDOWN, DOCX, PDF, UNKNOWN }

    private fun readUri(uri: Uri, mimeHint: String?): ImportedScript {
        val cr = app.contentResolver
        val meta = describe(cr, uri)
        val mime = meta.mime ?: mimeHint
        val title = meta.name?.let(::stripExtension)

        if (meta.virtual || mime == GOOGLE_DOC) return readVirtual(cr, uri, title)

        val bytes = try {
            cr.openInputStream(uri)?.use { readCapped(it) } ?: throw IOException("No stream")
        } catch (e: FileNotFoundException) {
            // Some providers serve only typed streams even for files that aren't flagged virtual.
            return try {
                readVirtual(cr, uri, title)
            } catch (_: UnsupportedImport) {
                throw UnsupportedImport(CANT_READ)
            }
        }
        return convert(bytes, kindOf(meta.name, mime, bytes), title)
    }

    private fun convert(bytes: ByteArray, kind: Kind, title: String?, unescape: Boolean = false): ImportedScript =
        when (kind) {
            Kind.DOCX -> try {
                ScriptImport.fromDocx(ByteArrayInputStream(bytes), title)
            } catch (e: DocxException) {
                throw UnsupportedImport(CANT_READ)
            }
            Kind.TEXT -> ScriptImport.fromTextFile(bytes, title)
            Kind.MARKDOWN -> ScriptImport.fromTextFile(bytes, title, unescape = unescape)
            Kind.PDF -> if (Build.VERSION.SDK_INT >= 35) {
                ScriptImport.fromText(pdfText(bytes), title)
            } else {
                throw UnsupportedImport(CANT_READ_TYPE)
            }
            Kind.UNKNOWN -> throw UnsupportedImport(CANT_READ_TYPE)
        }

    /**
     * A virtual document (a Google Doc in Drive) has no bytes of its own; its
     * provider converts it on request (Android 7+ virtual files). Asks for the
     * richest format we read: .docx keeps headings and lists, then plain text,
     * then Markdown, then PDF (text only, Android 15+).
     */
    private fun readVirtual(cr: ContentResolver, uri: Uri, title: String?): ImportedScript {
        val offered = runCatching { cr.getStreamTypes(uri, "*/*") }.getOrNull().orEmpty().map { it.lowercase() }
        // Ask in preference order among what's offered; if the provider lists
        // nothing, try them anyway (some providers answer without listing).
        val order = EXPORT_PREFERENCE.filter { offered.isEmpty() || it in offered }
        for (type in order) {
            val bytes = runCatching {
                cr.openTypedAssetFileDescriptor(uri, type, null)?.use { afd ->
                    afd.createInputStream().use { readCapped(it) }
                }
            }.getOrElse { if (it is TooLarge) throw it else null } ?: continue
            val kind = when (type) {
                DOCX -> Kind.DOCX
                "text/plain" -> Kind.TEXT
                "application/pdf" -> Kind.PDF
                else -> Kind.MARKDOWN
            }
            if (kind == Kind.PDF && Build.VERSION.SDK_INT < 35) continue
            return convert(bytes, kind, title, unescape = true)
        }
        throw UnsupportedImport(CANT_CONVERT_DOC)
    }

    private class Meta(val name: String?, val mime: String?, val virtual: Boolean)

    private fun describe(cr: ContentResolver, uri: Uri): Meta {
        var name: String? = null
        var virtual = false
        runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst() && !c.isNull(0)) name = c.getString(0)
            }
        }
        if (runCatching { DocumentsContract.isDocumentUri(app, uri) }.getOrDefault(false)) {
            runCatching {
                cr.query(uri, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        virtual = c.getInt(0) and DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT != 0
                    }
                }
            }
        }
        if (name == null) name = uri.lastPathSegment?.substringAfterLast('/')
        val mime = runCatching { cr.getType(uri) }.getOrNull()
        return Meta(name, mime, virtual)
    }

    /** By MIME type, then extension, then the bytes themselves (a zip is a .docx, valid text is text). */
    private fun kindOf(name: String?, mime: String?, bytes: ByteArray): Kind {
        val ext = name?.substringAfterLast('.', "")?.lowercase()
        return when {
            mime == DOCX || ext == "docx" -> Kind.DOCX
            mime in MARKDOWN_TYPES || ext in setOf("md", "markdown") -> Kind.MARKDOWN
            mime == "text/plain" || ext == "txt" -> Kind.TEXT
            mime == "application/pdf" || ext == "pdf" -> Kind.PDF
            bytes.startsWith("PK\u0003\u0004") -> Kind.DOCX
            bytes.startsWith("%PDF") -> Kind.PDF
            mime?.startsWith("text/") == true || looksLikeText(bytes) -> Kind.TEXT
            else -> Kind.UNKNOWN
        }
    }

    private fun ByteArray.startsWith(prefix: String) =
        size >= prefix.length && prefix.indices.all { this[it] == prefix[it].code.toByte() }

    /** No NUL bytes in the first 8 KB (UTF-16 has a BOM and is caught by decode). */
    private fun looksLikeText(bytes: ByteArray): Boolean {
        if (bytes.size >= 2 && ((bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()))
        ) return true
        return bytes.asSequence().take(8192).none { it == 0.toByte() }
    }

    private fun stripExtension(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return if (ext in setOf("txt", "md", "markdown", "docx", "pdf", "text")) name.substringBeforeLast('.') else name
    }

    private fun readCapped(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > MAX_BYTES) throw TooLarge()
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    /** PDF text via the platform renderer (Android 15+); one blank line between pages. */
    @RequiresApi(35)
    private fun pdfText(bytes: ByteArray): String {
        val tmp = File.createTempFile("import", ".pdf", app.cacheDir)
        try {
            tmp.writeBytes(bytes)
            ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { pdf ->
                    return (0 until pdf.pageCount).joinToString("\n\n") { i ->
                        pdf.openPage(i).use { page -> page.textContents.joinToString("\n") { it.text } }
                    }.let { TextImport.normalize(it) }
                }
            }
        } finally {
            tmp.delete()
        }
    }

    companion object {
        @Volatile
        private var instance: ScriptImports? = null

        fun get(context: Context): ScriptImports =
            instance ?: synchronized(this) {
                instance ?: ScriptImports(context.applicationContext).also { instance = it }
            }

        const val DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        const val GOOGLE_DOC = "application/vnd.google-apps.document"
        private val MARKDOWN_TYPES = setOf("text/markdown", "text/x-markdown")
        private val EXPORT_PREFERENCE = listOf(DOCX, "text/plain", "text/markdown", "text/x-markdown", "application/pdf")

        /** What the file picker offers: text, Markdown, Word, Google Docs. */
        val PICKER_TYPES = arrayOf("text/plain", "text/markdown", "text/x-markdown", DOCX, GOOGLE_DOC)

        /** A script is kilobytes; this keeps a wrong pick from filling memory. */
        private const val MAX_BYTES = 20L * 1024 * 1024

        private const val NOTHING_TO_PASTE = "Nothing to paste."
        private const val NOTHING_TO_IMPORT = "Nothing to import."
        private const val NO_TEXT = "No text found."
        private const val CANT_READ = "Couldn't read this file."
        private const val CANT_READ_TYPE = "Can't import this type of file."
        private const val CANT_CONVERT_DOC = "Couldn't convert this Google Doc. In Docs, send a copy as .docx."
        private const val TOO_LARGE = "File too large."
    }
}
