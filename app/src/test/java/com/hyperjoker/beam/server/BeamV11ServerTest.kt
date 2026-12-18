package com.hyperjoker.beam.server

import com.hyperjoker.beam.core.ChunkStorageFullException
import com.hyperjoker.beam.core.ChunkedUpload
import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.core.MimeTypes
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipInputStream

class BeamV11ServerTest {
    private val html = "<!doctype html><html><body><h1>Beam test page</h1>" +
        "<link rel=\"stylesheet\" href=\"/styles.css\"><script src=\"/app.js\"></script></body></html>"
    private val css = "body { color: white; }"
    private val js = "console.log('beam');"
    private val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>"

    private val assets = object : WebAssets {
        private val files = mapOf(
            "index.html" to html.toByteArray(StandardCharsets.UTF_8),
            "styles.css" to css.toByteArray(StandardCharsets.UTF_8),
            "app.js" to js.toByteArray(StandardCharsets.UTF_8),
            "favicon.svg" to svg.toByteArray(StandardCharsets.UTF_8),
        )

        override fun read(name: String): ByteArray? = files[name]
    }

    private class TestApi : BeamApi {
        val files = Collections.synchronizedList(ArrayList<ServerFileInfo>())
        val contents = ConcurrentHashMap<String, ByteArray>()
        val notes = Collections.synchronizedList(ArrayList<String>())
        val sessions = ConcurrentHashMap<String, TestSession>()
        val completed = ConcurrentHashMap<String, ServerFileInfo>()
        val counter = AtomicInteger(0)
        val tempDir: File = Files.createTempDirectory("beam-v11-test").toFile()

        @Volatile
        var failChunkWithDiskFull = false

        @Volatile
        var failFinishWithDiskFull = false

        var deviceStatus = BeamStatus(freeBytes = 10L * 1024 * 1024 * 1024, totalBytes = 20L * 1024 * 1024 * 1024, saveLocation = "app")

        fun cleanup() {
            tempDir.deleteRecursively()
        }

        fun addFile(id: String, name: String, mimeType: String, bytes: ByteArray): ServerFileInfo {
            val info = ServerFileInfo(
                id = id,
                name = name,
                mimeType = mimeType,
                kind = MimeTypes.kindOf(mimeType, name),
                sizeBytes = bytes.size.toLong(),
                receivedAt = 1_700_000_000_000L,
                savedPath = "Saved/$name",
            )
            synchronized(files) { files.add(0, info) }
            contents[id] = bytes
            return info
        }

        override fun listFiles(): List<ServerFileInfo> = synchronized(files) { files.toList() }

        override fun openFileContent(id: String): SharedFileData? {
            val info = findFile(id) ?: return null
            val bytes = contents[id] ?: return null
            return SharedFileData(info.name, info.mimeType, bytes.size.toLong()) { offset ->
                if (offset < 0L || offset > bytes.size) {
                    null
                } else {
                    ByteArrayInputStream(bytes, offset.toInt(), bytes.size - offset.toInt())
                }
            }
        }

        override fun startResumable(request: ResumableStartRequest): ResumableInfo {
            if (request.name.isBlank()) throw IllegalArgumentException("The file needs a name.")
            if (request.sizeBytes < 0L) throw IllegalArgumentException("The file size is not valid.")
            val id = request.uploadId?.takeIf { it.isNotBlank() && it.length <= 64 }
                ?: "upload-${counter.incrementAndGet()}"
            sessions[id]?.let { return it.toInfo() }
            completed[id]?.let { done ->
                return ResumableInfo(
                    uploadId = id,
                    name = done.name,
                    offset = done.sizeBytes,
                    sizeBytes = done.sizeBytes,
                    chunkSize = BeamApi.DEFAULT_CHUNK_SIZE,
                    speedBytesPerSecond = 0.0,
                    etaSeconds = 0L,
                    completed = done,
                )
            }
            val safeName = id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".part"
            val session = TestSession(id, request.name, request.mimeType, request.sizeBytes, File(tempDir, safeName))
            sessions[id] = session
            return session.toInfo()
        }

        override fun getResumable(uploadId: String): ResumableUpload? = sessions[uploadId]

        override fun getResumableStatus(uploadId: String): ResumableInfo? {
            sessions[uploadId]?.let { return it.toInfo() }
            completed[uploadId]?.let { done ->
                return ResumableInfo(
                    uploadId = uploadId,
                    name = done.name,
                    offset = done.sizeBytes,
                    sizeBytes = done.sizeBytes,
                    chunkSize = BeamApi.DEFAULT_CHUNK_SIZE,
                    speedBytesPerSecond = 0.0,
                    etaSeconds = 0L,
                    completed = done,
                )
            }
            return null
        }

        override fun abortResumable(uploadId: String) {
            sessions.remove(uploadId)?.tempFile?.delete()
        }

        override fun getStatus(): BeamStatus = deviceStatus

        override fun onNote(text: String) {
            notes.add(text)
        }

        inner class TestSession(
            uploadId: String,
            name: String,
            mimeType: String,
            sizeBytes: Long,
            val tempFile: File,
        ) : ResumableUpload {
            private val chunked = ChunkedUpload(uploadId, name, mimeType, sizeBytes, tempFile)

            override val uploadId: String get() = chunked.uploadId
            override val name: String get() = chunked.fileName
            override val mimeType: String get() = chunked.mimeType
            override val sizeBytes: Long get() = chunked.expectedSize
            override val offset: Long get() = chunked.offset
            override val speedBytesPerSecond: Double get() = 0.0
            override val etaSeconds: Long? get() = null

            override fun writeChunk(offset: Long, input: InputStream, length: Long): Long {
                if (failChunkWithDiskFull) {
                    throw ChunkStorageFullException(chunked.offset)
                }
                return chunked.writeChunk(offset, input, length)
            }

            override fun finish(): ServerFileInfo {
                if (failFinishWithDiskFull) {
                    throw StorageFullException(chunked.offset, "The TV is out of space. Free some space and try again.")
                }
                if (chunked.offset != sizeBytes) {
                    throw IllegalStateException("The file is not complete yet. Tap Resume to send the rest.")
                }
                val bytes = tempFile.readBytes()
                val info = ServerFileInfo(
                    id = "file-${counter.incrementAndGet()}",
                    name = name,
                    mimeType = mimeType,
                    kind = MimeTypes.kindOf(mimeType, name),
                    sizeBytes = sizeBytes,
                    receivedAt = 1_700_000_000_000L,
                    savedPath = "Saved/$name",
                )
                synchronized(files) { files.add(0, info) }
                contents[info.id] = bytes
                sessions.remove(uploadId)
                completed[uploadId] = info
                tempFile.delete()
                return info
            }

            fun toInfo(): ResumableInfo = ResumableInfo(
                uploadId = uploadId,
                name = name,
                offset = chunked.offset,
                sizeBytes = sizeBytes,
                chunkSize = BeamApi.DEFAULT_CHUNK_SIZE,
                speedBytesPerSecond = 0.0,
                etaSeconds = null,
            )
        }
    }

    private data class Response(
        val status: Int,
        val body: ByteArray,
        val headers: Map<String, String>,
    ) {
        val text: String get() = String(body, StandardCharsets.UTF_8)
    }

    private fun request(
        port: Int,
        method: String,
        path: String,
        body: ByteArray? = null,
        contentType: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): Response {
        val connection = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 5_000
        connection.readTimeout = 20_000
        connection.instanceFollowRedirects = false
        if (contentType != null) connection.setRequestProperty("Content-Type", contentType)
        for ((key, value) in headers) connection.setRequestProperty(key, value)
        if (body != null) {
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(body.size)
            connection.outputStream.use { it.write(body) }
        }
        val status = connection.responseCode
        val stream = if (status in 200..399) connection.inputStream else connection.errorStream
        val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
        val responseHeaders = HashMap<String, String>()
        for ((key, values) in connection.headerFields) {
            if (key != null) responseHeaders[key.lowercase()] = values.joinToString(", ")
        }
        connection.disconnect()
        return Response(status, bytes, responseHeaders)
    }

    private fun rawRequest(
        port: Int,
        method: String,
        path: String,
        body: ByteArray? = null,
        contentType: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): Response {
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 10_000
            val out = socket.getOutputStream()
            val head = buildString {
                append("$method $path HTTP/1.1\r\n")
                append("Host: 127.0.0.1:$port\r\n")
                append("Connection: close\r\n")
                if (contentType != null) append("Content-Type: $contentType\r\n")
                for ((key, value) in headers) append("$key: $value\r\n")
                if (body != null) append("Content-Length: ${body.size}\r\n")
                append("\r\n")
            }
            out.write(head.toByteArray(StandardCharsets.ISO_8859_1))
            if (body != null) out.write(body)
            out.flush()
            val raw = socket.getInputStream().readBytes()
            val marker = "\r\n\r\n".toByteArray(StandardCharsets.ISO_8859_1)
            var split = -1
            for (i in 0..raw.size - marker.size) {
                var same = true
                for (j in marker.indices) {
                    if (raw[i + j] != marker[j]) {
                        same = false
                        break
                    }
                }
                if (same) {
                    split = i
                    break
                }
            }
            val headText = String(raw, 0, if (split >= 0) split else raw.size, StandardCharsets.ISO_8859_1)
            val bodyBytes = if (split >= 0) raw.copyOfRange(split + marker.size, raw.size) else ByteArray(0)
            val lines = headText.split("\r\n")
            val status = lines.first().split(" ").getOrNull(1)?.toIntOrNull() ?: 0
            val responseHeaders = HashMap<String, String>()
            for (line in lines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon > 0) responseHeaders[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
            return Response(status, bodyBytes, responseHeaders)
        }
    }

    private fun form(vararg pairs: Pair<String, String>): ByteArray =
        pairs.joinToString("&") { (key, value) ->
            URLEncoder.encode(key, StandardCharsets.UTF_8.name()) + "=" +
                URLEncoder.encode(value, StandardCharsets.UTF_8.name())
        }.toByteArray(StandardCharsets.UTF_8)

    private fun binaryBytes(size: Int, seed: Int = 17): ByteArray {
        val data = ByteArray(size)
        for (i in 0 until size) data[i] = ((i * 31 + seed) % 256).toByte()
        return data
    }

    private fun withServer(
        api: TestApi = TestApi(),
        pin: String? = null,
        block: (Int, BeamHttpServer, TestApi) -> Unit,
    ) {
        val server = BeamHttpServer(0, assets, api, pinProvider = { pin })
        val port = server.start()
        try {
            block(port, server, api)
        } finally {
            server.stop()
            api.cleanup()
        }
    }

    @Test
    fun resumableUploadResumesFromLastByteAndAssemblesTheFile() {
        withServer { port, _, api ->
            val data = binaryBytes(300_000, seed = 7)
            val split = 120_000
            val uploadId = "resume-test-0001"
            val startBody = form(
                "name" to "big video.mp4",
                "mime" to "video/mp4",
                "size" to data.size.toString(),
                "uploadId" to uploadId,
            )

            val start = request(port, "POST", "/api/upload/start", startBody, "application/x-www-form-urlencoded")
            assertEquals(200, start.status)
            assertTrue(start.text, start.text.contains("\"ok\":true"))
            assertTrue(start.text, start.text.contains("\"uploadId\":\"$uploadId\""))
            assertTrue(start.text, start.text.contains("\"offset\":0"))
            assertTrue(start.text, start.text.contains("\"chunkSize\":${BeamApi.DEFAULT_CHUNK_SIZE}"))
            assertTrue(start.text, start.text.contains("\"completed\":false"))

            val first = request(
                port, "POST", "/api/upload/chunk?uploadId=$uploadId&offset=0",
                data.copyOfRange(0, split), "application/octet-stream",
            )
            assertEquals(200, first.status)
            assertTrue(first.text, first.text.contains("\"offset\":$split"))

            val status = request(port, "GET", "/api/upload/status?uploadId=$uploadId")
            assertEquals(200, status.status)
            assertTrue(status.text, status.text.contains("\"offset\":$split"))
            assertTrue(status.text, status.text.contains("\"sizeBytes\":${data.size}"))

            // Page reload: the phone asks to start again with the same upload id.
            val again = request(port, "POST", "/api/upload/start", startBody, "application/x-www-form-urlencoded")
            assertEquals(200, again.status)
            assertTrue(again.text, again.text.contains("\"offset\":$split"))

            val second = request(
                port, "POST", "/api/upload/chunk?uploadId=$uploadId&offset=$split",
                data.copyOfRange(split, data.size), "application/octet-stream",
            )
            assertEquals(200, second.status)
            assertTrue(second.text, second.text.contains("\"offset\":${data.size}"))

            val finish = request(
                port, "POST", "/api/upload/finish",
                form("uploadId" to uploadId), "application/x-www-form-urlencoded",
            )
            assertEquals(200, finish.status)
            assertTrue(finish.text, finish.text.contains("\"ok\":true"))
            assertTrue(finish.text, finish.text.contains("\"message\":\"Saved 1 file.\""))
            assertTrue(finish.text, finish.text.contains("\"name\":\"big video.mp4\""))
            assertTrue(finish.text, finish.text.contains("\"size\":${data.size}"))
            assertArrayEquals(data, api.contents.getValue("file-1"))
            assertFalse(File(api.tempDir, "$uploadId.part").exists())

            // Finishing again is safe and reports the same saved file.
            val finishAgain = request(
                port, "POST", "/api/upload/finish",
                form("uploadId" to uploadId), "application/x-www-form-urlencoded",
            )
            assertEquals(200, finishAgain.status)
            assertTrue(finishAgain.text, finishAgain.text.contains("\"completed\":true"))
            assertTrue(finishAgain.text, finishAgain.text.contains("\"name\":\"big video.mp4\""))

            val listed = request(port, "GET", "/api/files")
            assertEquals(200, listed.status)
            assertTrue(listed.text, listed.text.contains("\"count\":1"))
            assertTrue(listed.text, listed.text.contains("\"name\":\"big video.mp4\""))
        }
    }

    @Test
    fun badChunksReturnClearErrorsAndKeepTheServerAlive() {
        withServer { port, _, api ->
            val uploadId = "chunk-test-0001"
            val start = request(
                port, "POST", "/api/upload/start",
                form("name" to "clip.bin", "mime" to "application/octet-stream", "size" to "1000", "uploadId" to uploadId),
                "application/x-www-form-urlencoded",
            )
            assertEquals(200, start.status)

            val first = request(port, "POST", "/api/upload/chunk?uploadId=$uploadId&offset=0", binaryBytes(400), "application/octet-stream")
            assertEquals(200, first.status)
            assertTrue(first.text, first.text.contains("\"offset\":400"))

            val wrongOffset = request(port, "POST", "/api/upload/chunk?uploadId=$uploadId&offset=0", binaryBytes(100), "application/octet-stream")
            assertEquals(409, wrongOffset.status)
            assertTrue(wrongOffset.text, wrongOffset.text.contains("\"code\":\"offset_mismatch\""))
            assertTrue(wrongOffset.text, wrongOffset.text.contains("\"offset\":400"))

            val tooLarge = request(port, "POST", "/api/upload/chunk?uploadId=$uploadId&offset=400", binaryBytes(700), "application/octet-stream")
            assertEquals(400, tooLarge.status)
            assertTrue(tooLarge.text, tooLarge.text.contains("\"code\":\"chunk_too_large\""))
            assertTrue(tooLarge.text, tooLarge.text.contains("\"offset\":400"))

            val missingUpload = request(port, "POST", "/api/upload/chunk?uploadId=missing-upload-id&offset=0", binaryBytes(10), "application/octet-stream")
            assertEquals(404, missingUpload.status)
            assertTrue(missingUpload.text, missingUpload.text.contains("\"code\":\"upload_not_found\""))

            val missingStatus = request(port, "GET", "/api/upload/status?uploadId=missing-upload-id")
            assertEquals(404, missingStatus.status)
            assertTrue(missingStatus.text, missingStatus.text.contains("\"code\":\"upload_not_found\""))

            val missingName = request(port, "POST", "/api/upload/start", form("size" to "10"), "application/x-www-form-urlencoded")
            assertEquals(400, missingName.status)
            assertTrue(missingName.text, missingName.text.contains("\"ok\":false"))

            val missingSize = request(port, "POST", "/api/upload/start", form("name" to "a.txt"), "application/x-www-form-urlencoded")
            assertEquals(400, missingSize.status)

            val notComplete = request(port, "POST", "/api/upload/finish", form("uploadId" to uploadId), "application/x-www-form-urlencoded")
            assertEquals(409, notComplete.status)
            assertTrue(notComplete.text, notComplete.text.contains("\"code\":\"not_complete\""))
            assertTrue(notComplete.text, notComplete.text.contains("\"offset\":400"))

            val rest = request(port, "POST", "/api/upload/chunk?uploadId=$uploadId&offset=400", binaryBytes(600, seed = 5), "application/octet-stream")
            assertEquals(200, rest.status)
            assertTrue(rest.text, rest.text.contains("\"offset\":1000"))

            val finish = request(port, "POST", "/api/upload/finish", form("uploadId" to uploadId), "application/x-www-form-urlencoded")
            assertEquals(200, finish.status)
            assertEquals(1000, api.contents.getValue("file-1").size)

            // The server is still alive after all the bad requests.
            assertEquals(200, request(port, "GET", "/api/files").status)
        }
    }

    @Test
    fun diskFullKeepsTheTempFileForResume() {
        withServer { port, _, api ->
            val uploadId = "full-test-0001"
            val start = request(
                port, "POST", "/api/upload/start",
                form("name" to "movie.mp4", "mime" to "video/mp4", "size" to "1000", "uploadId" to uploadId),
                "application/x-www-form-urlencoded",
            )
            assertEquals(200, start.status)

            api.failChunkWithDiskFull = true
            val full = request(port, "POST", "/api/upload/chunk?uploadId=$uploadId&offset=0", binaryBytes(100), "application/octet-stream")
            assertEquals(507, full.status)
            assertTrue(full.text, full.text.contains("\"code\":\"no_space\""))
            assertTrue(full.text, full.text.contains("\"offset\":0"))

            api.failChunkWithDiskFull = false
            val data = binaryBytes(1000, seed = 11)
            val resumed = request(port, "POST", "/api/upload/chunk?uploadId=$uploadId&offset=0", data, "application/octet-stream")
            assertEquals(200, resumed.status)
            assertTrue(resumed.text, resumed.text.contains("\"offset\":1000"))

            val finish = request(port, "POST", "/api/upload/finish", form("uploadId" to uploadId), "application/x-www-form-urlencoded")
            assertEquals(200, finish.status)
            assertArrayEquals(data, api.contents.getValue("file-1"))

            // Disk full while finishing keeps the session so the phone can retry.
            val secondId = "full-finish-0001"
            val startSecond = request(
                port, "POST", "/api/upload/start",
                form("name" to "photo.jpg", "mime" to "image/jpeg", "size" to "500", "uploadId" to secondId),
                "application/x-www-form-urlencoded",
            )
            assertEquals(200, startSecond.status)
            val photo = binaryBytes(500, seed = 3)
            assertEquals(200, request(port, "POST", "/api/upload/chunk?uploadId=$secondId&offset=0", photo, "application/octet-stream").status)

            api.failFinishWithDiskFull = true
            val fullFinish = request(port, "POST", "/api/upload/finish", form("uploadId" to secondId), "application/x-www-form-urlencoded")
            assertEquals(507, fullFinish.status)
            assertTrue(fullFinish.text, fullFinish.text.contains("\"code\":\"no_space\""))
            assertTrue(fullFinish.text, fullFinish.text.contains("\"offset\":500"))

            api.failFinishWithDiskFull = false
            val retry = request(port, "POST", "/api/upload/finish", form("uploadId" to secondId), "application/x-www-form-urlencoded")
            assertEquals(200, retry.status)
            assertTrue(retry.text, retry.text.contains("\"name\":\"photo.jpg\""))
            assertArrayEquals(photo, api.contents.getValue("file-2"))
        }
    }

    @Test
    fun pinGateBlocksSendAndNoteButNotDownloads() {
        val api = TestApi()
        val photo = binaryBytes(128, seed = 21)
        api.addFile("file-1", "photo.jpg", "image/jpeg", photo)
        withServer(api = api, pin = "2468") { port, server, _ ->
            val status = request(port, "GET", "/api/status")
            assertEquals(200, status.status)
            assertTrue(status.text, status.text.contains("\"pinRequired\":true"))
            assertTrue(status.text, status.text.contains("\"freeBytes\":${10L * 1024 * 1024 * 1024}"))
            assertTrue(status.text, status.text.contains("\"saveLocation\":\"app\""))

            val startBody = form("name" to "a.txt", "mime" to "text/plain", "size" to "5", "uploadId" to "pin-test-0001")
            val noPin = rawRequest(port, "POST", "/api/upload/start", startBody, "application/x-www-form-urlencoded")
            assertEquals(401, noPin.status)
            assertTrue(noPin.text, noPin.text.contains("\"code\":\"pin_required\""))

            val wrongPin = rawRequest(
                port, "POST", "/api/upload/start", startBody, "application/x-www-form-urlencoded",
                headers = mapOf("X-Beam-Pin" to "1111"),
            )
            assertEquals(401, wrongPin.status)
            assertTrue(wrongPin.text, wrongPin.text.contains("\"code\":\"pin_wrong\""))

            val goodPin = request(
                port, "POST", "/api/upload/start", startBody, "application/x-www-form-urlencoded",
                headers = mapOf("X-Beam-Pin" to "2468"),
            )
            assertEquals(200, goodPin.status)
            assertTrue(goodPin.text, goodPin.text.contains("\"uploadId\":\"pin-test-0001\""))

            val legacyNoPin = rawRequest(
                port, "POST", "/api/upload", "x".toByteArray(), "multipart/form-data; boundary=b",
            )
            assertEquals(401, legacyNoPin.status)
            assertTrue(legacyNoPin.text, legacyNoPin.text.contains("\"code\":\"pin_required\""))

            val noteNoPin = rawRequest(port, "POST", "/api/note", "Hello TV".toByteArray(), "text/plain")
            assertEquals(401, noteNoPin.status)
            assertTrue(noteNoPin.text, noteNoPin.text.contains("\"code\":\"pin_required\""))

            val noteWrong = rawRequest(
                port, "POST", "/api/note", "Hello TV".toByteArray(), "text/plain",
                headers = mapOf("X-Beam-Pin" to "0000"),
            )
            assertEquals(401, noteWrong.status)
            assertTrue(noteWrong.text, noteWrong.text.contains("\"code\":\"pin_wrong\""))

            val note = request(
                port, "POST", "/api/note", "  Hello TV  ".toByteArray(), "text/plain",
                headers = mapOf("X-Beam-Pin" to "2468"),
            )
            assertEquals(200, note.status)
            assertEquals(listOf("Hello TV"), api.notes.toList())

            val emptyNote = request(
                port, "POST", "/api/note", "   ".toByteArray(), "text/plain",
                headers = mapOf("X-Beam-Pin" to "2468"),
            )
            assertEquals(400, emptyNote.status)

            val longNote = request(
                port, "POST", "/api/note", "a".repeat(501).toByteArray(), "text/plain",
                headers = mapOf("X-Beam-Pin" to "2468"),
            )
            assertEquals(400, longNote.status)
            assertTrue(longNote.text, longNote.text.contains("500"))

            val wrongType = request(
                port, "POST", "/api/note", "{}".toByteArray(), "application/json",
                headers = mapOf("X-Beam-Pin" to "2468"),
            )
            assertEquals(415, wrongType.status)

            val abort = request(
                port, "POST", "/api/upload/abort", form("uploadId" to "pin-test-0001"), "application/x-www-form-urlencoded",
                headers = mapOf("X-Beam-Pin" to "2468"),
            )
            assertEquals(200, abort.status)

            // Listing and shared downloads do not need the PIN.
            assertEquals(200, request(port, "GET", "/api/files").status)
            val entry = server.createShare(listOf("file-1"))
            assertEquals(200, request(port, "GET", "/api/share/${entry.code}").status)
            val download = request(port, "GET", "/api/share/${entry.code}/file/file-1")
            assertEquals(200, download.status)
            assertArrayEquals(photo, download.body)
            assertEquals(200, request(port, "GET", "/d/${entry.code}").status)
        }
    }

    @Test
    fun sharedFileRoutesServeDownloadRangeZipAndPage() {
        val api = TestApi()
        val photo = "0123456789ABCDEF".toByteArray(StandardCharsets.UTF_8)
        val notes = "hello beam".toByteArray(StandardCharsets.UTF_8)
        api.addFile("file-1", "photo.jpg", "image/jpeg", photo)
        api.addFile("file-2", "notes.txt", "text/plain", notes)
        withServer(api = api) { port, server, _ ->
            val entry = server.createShare(listOf("file-1", "file-2"))
            assertTrue(entry.code.matches(Regex("\\d{4}")))
            assertEquals(2, entry.fileIds.size)

            val info = request(port, "GET", "/api/share/${entry.code}")
            assertEquals(200, info.status)
            assertTrue(info.text, info.text.contains("\"ok\":true"))
            assertTrue(info.text, info.text.contains("\"code\":\"${entry.code}\""))
            assertTrue(info.text, info.text.contains("\"count\":2"))
            assertTrue(info.text, info.text.contains("\"zipUrl\":\"/api/share/${entry.code}/zip\""))
            assertTrue(info.text, info.text.contains("\"name\":\"photo.jpg\""))
            assertTrue(info.text, info.text.contains("\"name\":\"notes.txt\""))

            val page = request(port, "GET", "/d/${entry.code}")
            assertEquals(200, page.status)
            assertTrue(page.headers.getValue("content-type").startsWith("text/html"))
            assertTrue(page.text.contains("Beam test page"))

            val full = request(port, "GET", "/api/share/${entry.code}/file/file-1")
            assertEquals(200, full.status)
            assertArrayEquals(photo, full.body)
            assertEquals("16", full.headers.getValue("content-length"))
            assertEquals("bytes", full.headers.getValue("accept-ranges"))
            assertTrue(full.headers.getValue("content-disposition").contains("attachment"))
            assertTrue(full.headers.getValue("content-disposition").contains("photo.jpg"))
            assertTrue(full.headers.getValue("content-type").startsWith("image/jpeg"))

            val range = request(
                port, "GET", "/api/share/${entry.code}/file/file-1",
                headers = mapOf("Range" to "bytes=4-7"),
            )
            assertEquals(206, range.status)
            assertEquals("4567", range.text)
            assertEquals("bytes 4-7/16", range.headers.getValue("content-range"))
            assertEquals("4", range.headers.getValue("content-length"))

            val openEnd = request(
                port, "GET", "/api/share/${entry.code}/file/file-1",
                headers = mapOf("Range" to "bytes=10-"),
            )
            assertEquals(206, openEnd.status)
            assertEquals("ABCDEF", openEnd.text)
            assertEquals("bytes 10-15/16", openEnd.headers.getValue("content-range"))

            val head = request(port, "HEAD", "/api/share/${entry.code}/file/file-1")
            assertEquals(200, head.status)
            assertEquals("16", head.headers.getValue("content-length"))
            assertEquals(0, head.body.size)

            val zip = request(port, "GET", "/api/share/${entry.code}/zip")
            assertEquals(200, zip.status)
            assertTrue(zip.headers.getValue("content-type").startsWith("application/zip"))
            assertTrue(zip.headers.getValue("content-disposition").contains("Beam-files-${entry.code}.zip"))
            val zipEntries = readZip(zip.body)
            assertEquals(setOf("photo.jpg", "notes.txt"), zipEntries.keys)
            assertArrayEquals(photo, zipEntries.getValue("photo.jpg"))
            assertArrayEquals(notes, zipEntries.getValue("notes.txt"))

            val oneZip = request(port, "GET", "/api/share/${entry.code}/zip?ids=file-2")
            assertEquals(200, oneZip.status)
            val oneEntries = readZip(oneZip.body)
            assertEquals(setOf("notes.txt"), oneEntries.keys)
            assertArrayEquals(notes, oneEntries.getValue("notes.txt"))

            val notShared = request(port, "GET", "/api/share/${entry.code}/file/not-in-share")
            assertEquals(404, notShared.status)
            assertTrue(notShared.text, notShared.text.contains("\"code\":\"file_not_shared\""))

            val unknown = request(port, "GET", "/api/share/0000")
            assertEquals(404, unknown.status)
            assertTrue(unknown.text, unknown.text.contains("\"code\":\"share_not_found\""))

            val wrongMethod = request(port, "POST", "/api/share/${entry.code}", "x".toByteArray(), "text/plain")
            assertEquals(405, wrongMethod.status)

            val missing = runCatching { server.createShare(listOf("missing-id")) }.exceptionOrNull()
            assertTrue(missing is HttpError)
            assertEquals(400, (missing as HttpError).status)

            // A second share gets a different code.
            val second = server.createShare(listOf("file-1"))
            assertTrue(second.code != entry.code)
            assertNotNull(server.shareEntry(second.code))
        }
    }

    private fun readZip(bytes: ByteArray): Map<String, ByteArray> {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                while (true) {
                    val read = zip.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                }
                entries[entry.name] = out.toByteArray()
                zip.closeEntry()
            }
        }
        return entries
    }
}
