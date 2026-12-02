package dev.metzook.teleprompter.asr

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Resumable model download against a fake HTTP server: Range resume, servers
 * that ignore or reject the Range, streams that end early, permanent errors,
 * SHA-256 verification, and the legacy-model cleanup that runs after a
 * successful download.
 */
class ModelManagerTest {

    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("models").toFile()
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private val model = AsrModel(
        id = "test-model",
        label = "Test",
        lang = "en",
        repoBaseUrl = "https://example.test/m",
        encoder = "encoder.onnx",
        decoder = "decoder.onnx",
        joiner = "joiner.onnx",
    )

    private fun bytes(n: Int, seed: Int) = ByteArray(n) { ((it * 31 + seed) % 251).toByte() }

    private val content = mapOf(
        "encoder.onnx" to bytes(300_000, 1),
        "decoder.onnx" to bytes(20_000, 2),
        "joiner.onnx" to bytes(10_000, 3),
        "tokens.txt" to bytes(500, 4),
    )

    private val modelWithSize = model.copy(sizeBytes = content.values.sumOf { it.size.toLong() })

    private fun sha256(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    /** A configurable fake server; records every request as (file, from). */
    private inner class FakeServer : HttpSource {
        val requests = mutableListOf<Pair<String, Long>>()
        var honorRange = true
        /** Per file: bytes to send before the stream "drops", applied once. */
        val dropAfter = mutableMapOf<String, Int>()
        /** Per file: a status code to answer with instead of the content. */
        val status = mutableMapOf<String, Int>()
        /** Per file: throw this many connect errors first. */
        val connectErrors = mutableMapOf<String, Int>()
        /** Per file: the SHA-256 the server publishes; absent = no hash header. */
        val hashes = mutableMapOf<String, String>()

        override fun get(url: String, from: Long): HttpReply {
            val name = url.substringAfterLast('/')
            requests += name to from
            connectErrors[name]?.let { left ->
                if (left > 0) {
                    connectErrors[name] = left - 1
                    throw IOException("connect failed")
                }
            }
            status[name]?.let { return HttpReply(it, -1, null, ByteArrayInputStream(ByteArray(0))) }
            val data = content.getValue(name)
            if (from > 0 && honorRange) {
                if (from >= data.size) {
                    return HttpReply(416, -1, "bytes */${data.size}", ByteArrayInputStream(ByteArray(0)))
                }
                val rest = data.copyOfRange(from.toInt(), data.size)
                return HttpReply(
                    206,
                    rest.size.toLong(),
                    "bytes $from-${data.size - 1}/${data.size}",
                    body(name, rest),
                    sha256 = hashes[name],
                )
            }
            return HttpReply(200, data.size.toLong(), null, body(name, data), sha256 = hashes[name])
        }

        private fun body(name: String, data: ByteArray): InputStream {
            val cut = dropAfter.remove(name) ?: return ByteArrayInputStream(data)
            // The connection ends cleanly after [cut] bytes, as a dropped
            // mobile connection often looks to the client.
            return ByteArrayInputStream(data.copyOf(minOf(cut, data.size)))
        }
    }

    private fun assertInstalled(manager: ModelManager, m: AsrModel = model) {
        assertTrue(manager.isInstalled(m))
        for ((name, data) in content) {
            assertArrayEquals(name, data, File(manager.dirFor(m), name).readBytes())
            assertFalse(File(manager.dirFor(m), "$name.part").exists())
        }
    }

    @Test
    fun `fresh download fetches every file from zero and reports full progress`() = runBlocking {
        val server = FakeServer()
        val manager = ModelManager(dir, server)
        val progress = mutableListOf<DownloadProgress>()
        manager.download(modelWithSize) { progress += it }
        assertInstalled(manager, modelWithSize)
        assertEquals(content.keys.map { it to 0L }, server.requests)
        val last = progress.last()
        assertEquals(modelWithSize.sizeBytes, last.done)
        assertEquals(1f, last.fraction)
        // Monotonic: a resumed or fresh download never reports going backwards.
        assertEquals(progress.map { it.done }, progress.map { it.done }.sorted())
    }

    @Test
    fun `a partial file resumes with a Range request`() = runBlocking {
        val server = FakeServer()
        val manager = ModelManager(dir, server)
        val partDir = manager.dirFor(model).apply { mkdirs() }
        val encoder = content.getValue("encoder.onnx")
        File(partDir, "encoder.onnx.part").writeBytes(encoder.copyOf(123_456))

        manager.download(model) {}

        assertInstalled(manager)
        assertEquals("encoder.onnx" to 123_456L, server.requests.first())
    }

    @Test
    fun `a dropped stream fails, keeps its bytes, and the next attempt resumes`() = runBlocking {
        val server = FakeServer()
        server.dropAfter["encoder.onnx"] = 100_000
        val manager = ModelManager(dir, server)

        try {
            manager.download(model) {}
            fail("a short stream must not install")
        } catch (e: DownloadFailure) {
            assertTrue(e.retryable)
        }
        assertFalse(manager.isInstalled(model))
        assertFalse(File(manager.dirFor(model), "encoder.onnx").exists())
        assertEquals(100_000L, File(manager.dirFor(model), "encoder.onnx.part").length())
        assertEquals(100_000L, manager.bytesOnDisk(model))

        manager.download(model) {}

        assertInstalled(manager)
        assertEquals("encoder.onnx" to 100_000L, server.requests[1])
    }

    @Test
    fun `a server that ignores the Range restarts the file instead of appending`() = runBlocking {
        val server = FakeServer().apply { honorRange = false }
        val manager = ModelManager(dir, server)
        val partDir = manager.dirFor(model).apply { mkdirs() }
        File(partDir, "encoder.onnx.part").writeBytes(content.getValue("encoder.onnx").copyOf(5_000))

        manager.download(model) {}

        assertInstalled(manager)
    }

    @Test
    fun `a part longer than the file gets a 416 and starts over`() = runBlocking {
        val server = FakeServer()
        val manager = ModelManager(dir, server)
        val partDir = manager.dirFor(model).apply { mkdirs() }
        File(partDir, "decoder.onnx.part").writeBytes(ByteArray(50_000) { 7 })

        manager.download(model) {}

        assertInstalled(manager)
        assertTrue(("decoder.onnx" to 50_000L) in server.requests)
        assertTrue(("decoder.onnx" to 0L) in server.requests)
    }

    @Test
    fun `finished files are skipped`() = runBlocking {
        val server = FakeServer()
        val manager = ModelManager(dir, server)
        val partDir = manager.dirFor(model).apply { mkdirs() }
        File(partDir, "encoder.onnx").writeBytes(content.getValue("encoder.onnx"))

        manager.download(model) {}

        assertInstalled(manager)
        assertFalse(server.requests.any { it.first == "encoder.onnx" })
    }

    @Test
    fun `a 404 is a permanent failure and installs nothing`() = runBlocking {
        val server = FakeServer()
        server.status["joiner.onnx"] = 404
        val manager = ModelManager(dir, server)
        try {
            manager.download(model) {}
            fail("404 must fail")
        } catch (e: DownloadFailure) {
            assertFalse(e.retryable)
        }
        assertFalse(manager.isInstalled(model))
    }

    @Test
    fun `server errors and connect errors are retryable`() = runBlocking {
        val server = FakeServer()
        server.status["tokens.txt"] = 503
        val manager = ModelManager(dir, server)
        val e1 = runCatching { manager.download(model) {} }.exceptionOrNull()
        assertTrue(e1 is DownloadFailure && e1.retryable)

        server.status.clear()
        server.connectErrors["tokens.txt"] = 1
        val e2 = runCatching { manager.download(model) {} }.exceptionOrNull()
        assertTrue(e2 is DownloadFailure && e2.retryable)

        manager.download(model) {}
        assertInstalled(manager)
    }

    @Test
    fun `a new download deletes the superseded model of its language`() = runBlocking {
        val server = FakeServer()
        val manager = ModelManager(dir, server)
        val legacy = AsrModels.EN_SMALL
        File(manager.dirFor(legacy), ".complete").apply { parentFile.mkdirs(); writeText("ok") }
        val french = AsrModels.FR
        File(manager.dirFor(french), ".complete").apply { parentFile.mkdirs(); writeText("ok") }
        // Same files as the fake server holds, under the real English model's id.
        val kroko = AsrModels.EN_KROKO.copy(
            repoBaseUrl = model.repoBaseUrl,
            encoder = model.encoder,
            decoder = model.decoder,
            joiner = model.joiner,
        )

        manager.download(kroko) {}

        assertTrue(manager.isInstalled(kroko))
        assertFalse(manager.isInstalled(legacy))
        assertTrue("other languages stay", manager.isInstalled(french))
    }

    @Test
    fun `files matching the published hash install`() = runBlocking {
        val server = FakeServer()
        content.forEach { (name, data) -> server.hashes[name] = sha256(data) }
        val manager = ModelManager(dir, server)

        manager.download(model) {}

        assertInstalled(manager)
    }

    @Test
    fun `a hash mismatch deletes the part and fails retryably, the retry starts clean`() = runBlocking {
        val server = FakeServer()
        content.forEach { (name, data) -> server.hashes[name] = sha256(data) }
        server.hashes["decoder.onnx"] = "0".repeat(64)
        val manager = ModelManager(dir, server)

        try {
            manager.download(model) {}
            fail("a file that fails its checksum must not install")
        } catch (e: DownloadFailure) {
            assertTrue(e.retryable)
        }
        assertFalse(manager.isInstalled(model))
        assertFalse(File(manager.dirFor(model), "decoder.onnx").exists())
        assertFalse(File(manager.dirFor(model), "decoder.onnx.part").exists())
        assertTrue("files before it stay", File(manager.dirFor(model), "encoder.onnx").exists())

        server.hashes["decoder.onnx"] = sha256(content.getValue("decoder.onnx"))
        server.requests.clear()
        manager.download(model) {}

        assertInstalled(manager)
        assertEquals("decoder.onnx" to 0L, server.requests.first())
    }

    @Test
    fun `a resumed file is hashed from its part on disk`() = runBlocking {
        val server = FakeServer()
        content.forEach { (name, data) -> server.hashes[name] = sha256(data) }
        val manager = ModelManager(dir, server)
        val partDir = manager.dirFor(model).apply { mkdirs() }
        File(partDir, "encoder.onnx.part").writeBytes(content.getValue("encoder.onnx").copyOf(123_456))

        manager.download(model) {}

        assertInstalled(manager)
        assertEquals("encoder.onnx" to 123_456L, server.requests.first())
    }

    @Test
    fun `a corrupt part caught by the hash on resume is thrown away`() = runBlocking {
        val server = FakeServer()
        content.forEach { (name, data) -> server.hashes[name] = sha256(data) }
        val manager = ModelManager(dir, server)
        val partDir = manager.dirFor(model).apply { mkdirs() }
        // Right length, wrong bytes: only the hash can tell.
        File(partDir, "encoder.onnx.part").writeBytes(ByteArray(123_456) { 9 })

        val e = runCatching { manager.download(model) {} }.exceptionOrNull()
        assertTrue(e is DownloadFailure && e.retryable)
        assertFalse(File(partDir, "encoder.onnx.part").exists())

        manager.download(model) {}
        assertInstalled(manager)
    }

    @Test
    fun `without a hash header the length check still guards the file`() = runBlocking {
        val server = FakeServer()
        server.dropAfter["joiner.onnx"] = 4_000
        val manager = ModelManager(dir, server)

        val e = runCatching { manager.download(model) {} }.exceptionOrNull()
        assertTrue(e is DownloadFailure && e.retryable)
        assertEquals(4_000L, File(manager.dirFor(model), "joiner.onnx.part").length())

        manager.download(model) {}
        assertInstalled(manager)
    }

    @Test
    fun `hash header parsing`() {
        val hex = "d4881c57449d581e0770fd53fa66c2fdc6cd167d92ece7c715e603defc96d9d4"
        assertEquals(hex, ModelManager.parseSha256("\"$hex\""))
        assertEquals(hex, ModelManager.parseSha256("W/\"${hex.uppercase()}\""))
        // Non-LFS files get a git blob SHA-1 there: not a SHA-256.
        assertEquals(null, ModelManager.parseSha256("\"14a984cd7fdc0cabd277d6d0979f1b6561cbf1f1\""))
        assertEquals(null, ModelManager.parseSha256(null))
    }

    @Test
    fun `content range parsing`() {
        assertEquals(100L to 200L, ModelManager.parseContentRange("bytes 100-199/200"))
        assertEquals(100L to null, ModelManager.parseContentRange("bytes 100-199/*"))
        assertEquals(null, ModelManager.parseContentRange(null))
        assertEquals(null, ModelManager.parseContentRange("bytes */200"))
    }
}
