package com.hyperjoker.beam.server

import com.hyperjoker.beam.core.FileKind
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

class MultipartParserTest {
    private class MemoryUpload(
        private val part: UploadPart,
        private val saved: MutableList<ServerFileInfo>,
    ) : UploadTarget {
        val bytes = ByteArrayOutputStream()
        var aborted = false
        private var committed = false

        override val output: OutputStream = bytes

        override fun commit(): ServerFileInfo {
            val info = ServerFileInfo(
                id = "id-${part.fileName}",
                name = part.fileName,
                mimeType = part.mimeType,
                kind = FileKind.FILE,
                sizeBytes = bytes.size().toLong(),
                receivedAt = 1234L,
                savedPath = "Saved/${part.fileName}",
            )
            saved += info
            committed = true
            return info
        }

        override fun abort() {
            aborted = true
        }
    }

    private class Harness {
        val parts = ArrayList<UploadPart>()
        val saved = ArrayList<ServerFileInfo>()
        val targets = ArrayList<MemoryUpload>()
    }

    private fun parse(
        body: ByteArray,
        boundary: String,
        maxChunk: Int = Int.MAX_VALUE,
        harness: Harness = Harness(),
    ): List<ServerFileInfo> {
        val input: InputStream = object : InputStream() {
            private val delegate = ByteArrayInputStream(body)
            override fun read(): Int = delegate.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int =
                delegate.read(b, off, minOf(len, maxChunk))
        }
        val result = MultipartParser(input, boundary).parse { part ->
            harness.parts += part
            MemoryUpload(part, harness.saved).also { harness.targets += it }
        }
        return result
    }

    private fun multipart(boundary: String, parts: List<Pair<String, ByteArray>>, end: Boolean = true): ByteArray {
        val out = ByteArrayOutputStream()
        for ((headers, content) in parts) {
            out.write("--$boundary\r\n".toByteArray(StandardCharsets.UTF_8))
            out.write((headers.trimEnd('\r', '\n') + "\r\n\r\n").toByteArray(StandardCharsets.UTF_8))
            out.write(content)
            out.write("\r\n".toByteArray(StandardCharsets.UTF_8))
        }
        if (end) {
            out.write("--$boundary--\r\n".toByteArray(StandardCharsets.UTF_8))
        }
        return out.toByteArray()
    }

    private fun fileHeaders(
        name: String,
        fileName: String,
        contentType: String? = "application/octet-stream",
    ): String = buildString {
        append("Content-Disposition: form-data; name=\"").append(name)
            .append("\"; filename=\"").append(fileName).append("\"\r\n")
        if (contentType != null) append("Content-Type: ").append(contentType).append("\r\n")
    }

    private fun binaryBytes(size: Int): ByteArray {
        val bytes = ByteArray(size)
        for (i in 0 until size) {
            bytes[i] = ((i * 37 + 11) % 256).toByte()
        }
        return bytes
    }

    @Test
    fun parsesOneLargeBinaryFileWithSmallReads() {
        val boundary = "----BeamBoundary7MA4YWxkTrZu0gW"
        val content = binaryBytes(300_000)
        val body = multipart(boundary, listOf(fileHeaders("files", "video.bin", "video/mp4") to content))

        val harness = Harness()
        val saved = parse(body, boundary, maxChunk = 7, harness = harness)

        assertEquals(1, saved.size)
        assertEquals("video.bin", saved[0].name)
        assertEquals("video/mp4", saved[0].mimeType)
        assertEquals(content.size.toLong(), saved[0].sizeBytes)
        assertArrayEquals(content, harness.targets[0].bytes.toByteArray())
        assertEquals("video.bin", harness.parts[0].fileName)
    }

    @Test
    fun boundarySplitAcrossReadsIsHandled() {
        val boundary = "split-boundary"
        val content = "hello world".repeat(400).toByteArray(StandardCharsets.UTF_8)
        val body = multipart(boundary, listOf(fileHeaders("files", "note.txt", "text/plain") to content))

        val harness = Harness()
        val saved = parse(body, boundary, maxChunk = 3, harness = harness)

        assertEquals(1, saved.size)
        assertEquals(content.size.toLong(), saved[0].sizeBytes)
        assertArrayEquals(content, harness.targets[0].bytes.toByteArray())
    }

    @Test
    fun parsesManyFilesAndIgnoresTextFields() {
        val boundary = "many-parts"
        val first = "first file".toByteArray()
        val second = binaryBytes(2048)
        val empty = ByteArray(0)
        val body = multipart(
            boundary,
            listOf(
                "Content-Disposition: form-data; name=\"note\"\r\n" to "hello from the form".toByteArray(),
                fileHeaders("files", "photo.jpg", "image/jpeg") to first,
                "Content-Disposition: form-data; name=\"other\"\r\n\r\n" to "ignored".toByteArray(),
                fileHeaders("files", "clip.mkv") to second,
                fileHeaders("files", "empty.txt", "text/plain") to empty,
            ),
        )

        val harness = Harness()
        val saved = parse(body, boundary, harness = harness)

        assertEquals(listOf("photo.jpg", "clip.mkv", "empty.txt"), saved.map { it.name })
        assertEquals(listOf("image/jpeg", "application/octet-stream", "text/plain"), saved.map { it.mimeType })
        assertEquals(3, harness.parts.size)
        assertArrayEquals(first, harness.targets[0].bytes.toByteArray())
        assertArrayEquals(second, harness.targets[1].bytes.toByteArray())
        assertEquals(0, harness.targets[2].bytes.size())
    }

    @Test
    fun supportsUtf8AndExtendedFileNames() {
        val boundary = "unicode-boundary"
        val body = multipart(
            boundary,
            listOf(
                fileHeaders("files", "caf\u00e9 \u732b.jpg", "image/jpeg") to "a".toByteArray(),
                "Content-Disposition: form-data; name=\"files\"; filename*=UTF-8''my%20photo%20%26%20film.jpg\r\n" +
                    "Content-Type: image/jpeg\r\n" to "b".toByteArray(),
            ),
        )

        val harness = Harness()
        val saved = parse(body, boundary, maxChunk = 5, harness = harness)

        assertEquals("caf\u00e9 \u732b.jpg", saved[0].name)
        assertEquals("my photo & film.jpg", saved[1].name)
    }

    @Test
    fun contentThatLooksLikeTheBoundaryButIsNotTerminatedIsKept() {
        val boundary = "abc123"
        val tricky = "line one\r\n--abc1234\r\nline two\r\n--abc12\r\nend".toByteArray(StandardCharsets.UTF_8)
        val body = multipart(boundary, listOf(fileHeaders("files", "tricky.txt") to tricky))

        val harness = Harness()
        val saved = parse(body, boundary, maxChunk = 4, harness = harness)

        assertEquals(1, saved.size)
        assertArrayEquals(tricky, harness.targets[0].bytes.toByteArray())
    }

    @Test
    fun truncatedUploadAbortsTheTarget() {
        val boundary = "truncated-boundary"
        val complete = multipart(boundary, listOf(fileHeaders("files", "cat.jpg") to "abcdef".toByteArray()))
        val cut = complete.copyOf(complete.size - 12)
        val harness = Harness()

        try {
            parse(cut, boundary, harness = harness)
            fail("A truncated upload must fail.")
        } catch (expected: MultipartParseException) {
            assertTrue(expected.message!!.isNotBlank())
        }

        assertEquals(0, harness.saved.size)
        assertEquals(1, harness.targets.size)
        assertTrue(harness.targets[0].aborted)
    }

    @Test
    fun invalidFirstBoundaryIsRejected() {
        val body = "not multipart at all\r\n".toByteArray()
        try {
            parse(body, "some-boundary")
            fail("Invalid data must fail.")
        } catch (expected: MultipartParseException) {
            assertFalse(expected.message.isNullOrBlank())
        }
    }

    @Test
    fun emptyBoundaryIsRejected() {
        try {
            parse("anything".toByteArray(), "")
            fail("An empty boundary must fail.")
        } catch (expected: MultipartParseException) {
            assertFalse(expected.message.isNullOrBlank())
        }
    }
}
