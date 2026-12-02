package dev.metzook.teleprompter.asr

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Bytes on disk against the model's expected size, for one download. */
data class DownloadProgress(val done: Long, val total: Long) {
    val fraction: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
}

/**
 * A failed download. [retryable] is false when trying again can't help
 * (the file is gone from the server, the request is refused).
 */
class DownloadFailure(message: String, val retryable: Boolean, cause: Throwable? = null) :
    IOException(message, cause)

/** One HTTP GET response, reduced to what a resumable download needs. */
class HttpReply(
    val code: Int,
    /** Content-Length of this response, -1 if unknown. */
    val contentLength: Long,
    /** Raw Content-Range header ("bytes 100-199/200"), null if absent. */
    val contentRange: String?,
    val body: InputStream,
    /**
     * SHA-256 of the whole file (lowercase hex) when the server publishes one,
     * else null. HuggingFace sends it as `X-Linked-ETag` on LFS files.
     */
    val sha256: String? = null,
    private val onClose: () -> Unit = {},
) : Closeable {
    override fun close() {
        runCatching { body.close() }
        onClose()
    }
}

/** HTTP seam: the real one is [UrlConnectionHttp]; tests pass a fake. */
fun interface HttpSource {
    /** GET [url]. When [from] > 0, asks for the bytes from [from] on (`Range: bytes=from-`). */
    fun get(url: String, from: Long): HttpReply
}

object UrlConnectionHttp : HttpSource {
    override fun get(url: String, from: Long): HttpReply {
        // Redirects are followed by hand: HuggingFace puts the file's SHA-256
        // (X-Linked-ETag) on its own 302/307 and the CDN answer that follows
        // doesn't carry it, so it must be read on the way.
        var target = URL(url)
        var sha256: String? = null
        repeat(MAX_REDIRECTS + 1) {
            val connection = target.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            // Byte offsets must mean file offsets: no transparent gzip.
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (from > 0) connection.setRequestProperty("Range", "bytes=$from-")
            val code = connection.responseCode
            sha256 = sha256 ?: ModelManager.parseSha256(connection.getHeaderField("X-Linked-ETag"))
            val location = connection.getHeaderField("Location")
            if (code in 300..399 && location != null) {
                connection.disconnect()
                target = URL(target, location)
                return@repeat
            }
            val body = if (code in 200..299) connection.inputStream else InputStream.nullInputStream()
            return HttpReply(
                code = code,
                contentLength = connection.contentLengthLong,
                contentRange = connection.getHeaderField("Content-Range"),
                body = body,
                sha256 = sha256,
                onClose = { connection.disconnect() },
            )
        }
        throw IOException("Too many redirects for $url")
    }

    private const val MAX_REDIRECTS = 5
}

/**
 * Downloads and manages ASR model files in the app's private storage.
 * A ".complete" marker guards against partially-downloaded models.
 *
 * Downloads resume: each file streams into "<name>.part", and a later attempt
 * asks the server for the rest with an HTTP Range request instead of starting
 * over. Pure JVM (no Android imports) so the resume logic is unit-tested with a
 * fake [HttpSource]; the background worker around it is `ModelDownloadWorker`.
 *
 * Each file is checked against the SHA-256 the server publishes, hashed while
 * it streams in (a resumed part is hashed from disk first). A mismatch
 * deletes the part and fails the attempt, so the worker's retry starts that
 * file clean. Without a published hash the length check is all there is.
 */
class ModelManager(
    private val baseDir: File,
    private val http: HttpSource = UrlConnectionHttp,
) {

    fun dirFor(model: AsrModel): File = File(baseDir, model.id)

    fun isInstalled(model: AsrModel): Boolean = File(dirFor(model), COMPLETE_MARKER).exists()

    fun installedIds(): Set<String> =
        (AsrModels.ALL + AsrModels.LEGACY).filter { isInstalled(it) }.map { it.id }.toSet()

    fun delete(model: AsrModel) {
        dirFor(model).deleteRecursively()
    }

    /** Bytes already on disk for [model], finished files and partial ones. */
    fun bytesOnDisk(model: AsrModel): Long {
        val dir = dirFor(model)
        return model.files.sumOf { name ->
            val done = File(dir, name)
            if (done.length() > 0) done.length() else File(dir, "$name$PART").length()
        }
    }

    /**
     * Downloads every missing model file, resuming partial ones. Throws
     * [DownloadFailure] (or another IOException) on failure; whatever arrived
     * stays on disk for the next attempt. Cancellation also keeps it.
     */
    suspend fun download(
        model: AsrModel,
        onProgress: (DownloadProgress) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val dir = dirFor(model)
        dir.mkdirs()
        File(dir, COMPLETE_MARKER).delete()
        val total = model.sizeBytes
        var finished = 0L // bytes of the files already complete
        onProgress(DownloadProgress(bytesOnDisk(model), maxOf(total, bytesOnDisk(model))))
        for (name in model.files) {
            val target = File(dir, name)
            if (target.length() > 0) {
                finished += target.length()
                continue
            }
            val part = File(dir, "$name$PART")
            fetch("${model.repoBaseUrl}/$name", part) { partBytes ->
                val done = finished + partBytes
                onProgress(DownloadProgress(done, maxOf(total, done)))
            }
            if (!part.renameTo(target)) throw DownloadFailure("Couldn't finalize $name", retryable = true)
            finished += target.length()
        }
        File(dir, COMPLETE_MARKER).writeText("ok")
        // One model per language: the fresh download supersedes any older
        // model of the same language still on disk.
        AsrModels.supersededBy(model).forEach { delete(it) }
        onProgress(DownloadProgress(finished, maxOf(total, finished)))
    }

    /**
     * Streams [url] into [part], resuming from its current length. Returns when
     * the part holds the whole file, checked against the length the server
     * announced and, when it publishes one, the SHA-256. A server that ignores
     * the Range gets a clean restart.
     */
    private suspend fun fetch(url: String, part: File, onBytes: (Long) -> Unit) {
        var restarted = false
        while (true) {
            val from = part.length()
            val reply = try {
                http.get(url, from)
            } catch (e: IOException) {
                throw DownloadFailure("Network error: ${e.message}", retryable = true, cause = e)
            }
            reply.use {
                when (reply.code) {
                    416 -> {
                        // The part is longer than the file (it changed on the
                        // server, or the part is corrupt). Start over, once.
                        part.delete()
                        if (restarted) throw DownloadFailure("HTTP 416 for ${part.name}", retryable = false)
                        restarted = true
                        return@use
                    }
                    !in 200..299 -> throw DownloadFailure(
                        "HTTP ${reply.code}",
                        retryable = reply.code >= 500 || reply.code == 408 || reply.code == 429,
                    )
                }
                val range = parseContentRange(reply.contentRange)
                val append = reply.code == 206 && range != null && range.first == from
                if (from > 0 && !append) {
                    // 200 (Range ignored) or a range that doesn't start where we
                    // stopped: the body is the whole file, so the part restarts.
                    part.delete()
                }
                val start = if (append) from else 0L
                // Hash only when there's something to check it against; a
                // resumed part's bytes go through the digest before the new ones.
                val digest = reply.sha256?.let { MessageDigest.getInstance("SHA-256") }
                if (digest != null && append) digestFile(part, digest)
                val expected = when {
                    range?.second != null && range.second!! > 0 -> range.second!!
                    reply.contentLength >= 0 -> start + reply.contentLength
                    else -> -1L
                }
                java.io.FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = start
                    onBytes(done)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = try {
                            reply.body.read(buffer)
                        } catch (e: IOException) {
                            throw DownloadFailure("Connection lost: ${e.message}", retryable = true, cause = e)
                        }
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest?.update(buffer, 0, n)
                        done += n
                        onBytes(done)
                    }
                }
                // Verify: a stream that ends early must not become a model file.
                if (expected >= 0 && part.length() != expected) {
                    throw DownloadFailure(
                        "Incomplete: ${part.length()} of $expected bytes",
                        retryable = true,
                    )
                }
                if (digest != null) {
                    val actual = digest.digest().toHex()
                    if (actual != reply.sha256) {
                        // Corrupt in transit or a bad resume: the bytes can't be
                        // trusted, so none are kept for the next attempt.
                        part.delete()
                        throw DownloadFailure(
                            "Checksum mismatch for ${part.name.removeSuffix(PART)}",
                            retryable = true,
                        )
                    }
                }
                return
            }
        }
    }

    private suspend fun digestFile(file: File, digest: MessageDigest) {
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
    }

    companion object {
        private const val COMPLETE_MARKER = ".complete"
        private const val PART = ".part"

        private val SHA256_HEX = Regex("^[0-9a-f]{64}$")

        /**
         * The SHA-256 in an `X-Linked-ETag` header (`"d488…"`, maybe `W/`-prefixed),
         * or null. HuggingFace sends a 40-hex git blob id there for small non-LFS
         * files; that isn't a SHA-256 and counts as no hash.
         */
        fun parseSha256(header: String?): String? {
            val value = header?.trim()?.removePrefix("W/")?.trim('"')?.lowercase() ?: return null
            return value.takeIf { SHA256_HEX.matches(it) }
        }

        private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

        /**
         * "bytes 100-199/200" → (100, 200); "bytes 100-199/&#42;" → (100, null).
         * Null when absent or unparseable.
         */
        fun parseContentRange(header: String?): Pair<Long, Long?>? {
            val m = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""").find(header ?: return null) ?: return null
            return m.groupValues[1].toLong() to m.groupValues[3].toLongOrNull()
        }
    }
}
