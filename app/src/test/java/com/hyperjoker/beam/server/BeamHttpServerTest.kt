package com.hyperjoker.beam.server

import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.core.MimeTypes
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class BeamHttpServerTest {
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

    private class FakeApi : BeamApi {
        val files = Collections.synchronizedList(ArrayList<ServerFileInfo>())
        val contents = ConcurrentHashMap<String, ByteArray>()
        private val counter = AtomicInteger(0)

        override fun listFiles(): List<ServerFileInfo> = synchronized(files) { files.toList() }

        override fun openUpload(fileName: String, mimeType: String): UploadTarget {
            val bytes = ByteArrayOutputStream()
            return object : UploadTarget {
                override val output: java.io.OutputStream = bytes

                override fun commit(): ServerFileInfo {
                    val id = "file-${counter.incrementAndGet()}"
                    val info = ServerFileInfo(
                        id = id,
                        name = fileName,
                        mimeType = mimeType,
                        kind = MimeTypes.kindOf(mimeType, fileName),
                        sizeBytes = bytes.size().toLong(),
                        receivedAt = 1_700_000_000_000L,
                        savedPath = "Saved/$fileName",
                    )
                    synchronized(files) { files.add(0, info) }
                    contents[id] = bytes.toByteArray()
                    return info
                }

                override fun abort() = Unit
            }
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
        chunked: Boolean = false,
        chunkSize: Int = 0,
    ): Response {
        val connection = URL("http://127.0.0.1:$port$path").openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 5_000
        connection.readTimeout = 20_000
        connection.instanceFollowRedirects = false
        if (contentType != null) connection.setRequestProperty("Content-Type", contentType)
        if (body != null) {
            connection.doOutput = true
            if (chunked) {
                connection.setChunkedStreamingMode(chunkSize)
            } else {
                connection.setFixedLengthStreamingMode(body.size)
            }
            connection.outputStream.use { it.write(body) }
        }
        val status = connection.responseCode
        val stream = if (status in 200..399) connection.inputStream else connection.errorStream
        val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
        val headers = HashMap<String, String>()
        for ((key, values) in connection.headerFields) {
            if (key != null) headers[key.lowercase()] = values.joinToString(", ")
        }
        connection.disconnect()
        return Response(status, bytes, headers)
    }

    private fun multipartBody(boundary: String, vararg files: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((name, content) in files) {
            out.write("--$boundary\r\n".toByteArray(StandardCharsets.UTF_8))
            out.write(
                (
                    "Content-Disposition: form-data; name=\"files\"; filename=\"$name\"\r\n" +
                        "Content-Type: application/octet-stream\r\n\r\n"
                    ).toByteArray(StandardCharsets.UTF_8),
            )
            out.write(content)
            out.write("\r\n".toByteArray(StandardCharsets.UTF_8))
        }
        out.write("--$boundary--\r\n".toByteArray(StandardCharsets.UTF_8))
        return out.toByteArray()
    }

    private fun binaryBytes(size: Int, seed: Int = 17): ByteArray {
        val data = ByteArray(size)
        for (i in 0 until size) {
            data[i] = ((i * 31 + seed) % 256).toByte()
        }
        return data
    }

    @Test
    fun servesPageAssetsAndFileList() {
        val api = FakeApi()
        val server = BeamHttpServer(0, assets, api)
        val port = server.start()
        try {
            assertTrue(port > 0)
            assertTrue(server.isRunning)

            val root = request(port, "GET", "/")
            assertEquals(200, root.status)
            assertTrue(root.headers.getValue("content-type").startsWith("text/html"))
            assertTrue(root.headers.getValue("content-security-policy").contains("default-src 'self'"))
            assertTrue(root.text.contains("Beam test page"))
            assertFalse(root.text.contains("http://"))

            val styles = request(port, "GET", "/styles.css?cache=1")
            assertEquals(200, styles.status)
            assertTrue(styles.headers.getValue("content-type").startsWith("text/css"))
            assertEquals(css, styles.text)

            val script = request(port, "GET", "/app.js")
            assertEquals(200, script.status)
            assertTrue(script.headers.getValue("content-type").startsWith("text/javascript"))
            assertEquals(js, script.text)

            val icon = request(port, "GET", "/favicon.svg")
            assertEquals(200, icon.status)
            assertEquals("image/svg+xml", icon.headers.getValue("content-type"))

            val head = request(port, "HEAD", "/")
            assertEquals(200, head.status)
            assertEquals(html.toByteArray().size.toString(), head.headers.getValue("content-length"))
            assertEquals(0, head.body.size)

            val list = request(port, "GET", "/api/files")
            assertEquals(200, list.status)
            assertTrue(list.headers.getValue("content-type").startsWith("application/json"))
            assertEquals("no-store", list.headers.getValue("cache-control"))
            assertEquals("{\"ok\":true,\"count\":0,\"files\":[]}", list.text)

            val missing = request(port, "GET", "/not-here")
            assertEquals(404, missing.status)
            assertEquals("Not found.", missing.text)

            val missingApi = request(port, "GET", "/api/not-here")
            assertEquals(404, missingApi.status)
            assertTrue(missingApi.text.contains("\"ok\":false"))

            val wrongMethod = request(port, "POST", "/api/files", "x".toByteArray(), "text/plain")
            assertEquals(405, wrongMethod.status)
            assertTrue(wrongMethod.text.contains("\"ok\":false"))

            val options = request(port, "OPTIONS", "/")
            assertEquals(204, options.status)
            assertTrue(options.headers.getValue("allow").contains("POST"))
        } finally {
            server.stop()
        }
        assertFalse(server.isRunning)
    }

    @Test
    fun uploadsFixedLengthAndChunkedFiles() {
        val api = FakeApi()
        val server = BeamHttpServer(0, assets, api)
        val port = server.start()
        try {
            val boundary = "BeamTestBoundary"
            val photo = binaryBytes(250_000, seed = 3)
            val video = binaryBytes(40_000, seed = 91)
            val body = multipartBody(boundary, "photo.jpg" to photo, "clip.mp4" to video)

            val response = request(
                port = port,
                method = "POST",
                path = "/api/upload",
                body = body,
                contentType = "multipart/form-data; boundary=$boundary",
            )
            assertEquals(200, response.status)
            assertTrue(response.text.contains("\"ok\":true"))
            assertTrue(response.text.contains("\"count\":2"))
            assertTrue(response.text.contains("\"message\":\"Saved 2 files.\""))
            assertTrue(response.text.contains("\"name\":\"photo.jpg\""))
            assertTrue(response.text.contains("\"name\":\"clip.mp4\""))
            assertTrue(response.text.contains("\"kind\":\"video\""))
            assertTrue(response.text.contains("\"savedPath\":\"Saved/photo.jpg\""))
            assertTrue(response.text.contains("\"size\":${photo.size}"))
            assertArrayEquals(photo, api.contents.getValue("file-1"))
            assertArrayEquals(video, api.contents.getValue("file-2"))
            assertEquals(listOf("clip.mp4", "photo.jpg"), api.listFiles().map { it.name })

            val listed = request(port, "GET", "/api/files")
            assertEquals(200, listed.status)
            assertTrue(listed.text.contains("\"count\":2"))
            assertTrue(listed.text.contains("\"name\":\"photo.jpg\""))

            // Chunked transfer encoding from the phone browser.
            val chunkedContent = binaryBytes(300_000, seed = 55)
            val chunkedBody = multipartBody(boundary, "chunked.bin" to chunkedContent)
            val chunked = request(
                port = port,
                method = "POST",
                path = "/api/upload",
                body = chunkedBody,
                contentType = "multipart/form-data; boundary=\"$boundary\"",
                chunked = true,
                chunkSize = 1024,
            )
            assertEquals(200, chunked.status)
            assertTrue(chunked.text.contains("\"count\":1"))
            assertTrue(chunked.text.contains("\"name\":\"chunked.bin\""))
            assertArrayEquals(chunkedContent, api.contents.getValue("file-3"))
            assertEquals(3, api.listFiles().size)

            val chunkedSmall = request(
                port = port,
                method = "POST",
                path = "/api/upload",
                body = multipartBody(boundary, "tiny.txt" to "hello".toByteArray()),
                contentType = "multipart/form-data; boundary=$boundary",
                chunked = true,
                chunkSize = 0,
            )
            assertEquals(200, chunkedSmall.status)
            assertEquals("hello", String(api.contents.getValue("file-4"), StandardCharsets.UTF_8))
        } finally {
            server.stop()
        }
    }

    @Test
    fun rejectsBadUploadsWithoutSavingFiles() {
        val api = FakeApi()
        val server = BeamHttpServer(0, assets, api)
        val port = server.start()
        try {
            val wrongType = request(
                port = port,
                method = "POST",
                path = "/api/upload",
                body = "{}".toByteArray(),
                contentType = "application/json",
            )
            assertEquals(415, wrongType.status)
            assertTrue(wrongType.text.contains("\"ok\":false"))

            val badBody = request(
                port = port,
                method = "POST",
                path = "/api/upload",
                body = "this is not multipart".toByteArray(),
                contentType = "multipart/form-data; boundary=xyz",
            )
            assertEquals(400, badBody.status)
            assertTrue(badBody.text.contains("\"ok\":false"))
            assertTrue(badBody.text, badBody.text.contains("not valid multipart"))

            val fieldOnly = "--b\r\nContent-Disposition: form-data; name=\"note\"\r\n\r\nhello\r\n--b--\r\n"
            val noFiles = request(
                port = port,
                method = "POST",
                path = "/api/upload",
                body = fieldOnly.toByteArray(),
                contentType = "multipart/form-data; boundary=b",
            )
            assertEquals(400, noFiles.status)
            assertTrue(noFiles.text.contains("No files were found in the upload."))
            assertEquals(0, api.listFiles().size)
            assertTrue(api.contents.isEmpty())

            val emptyBody = request(
                port = port,
                method = "POST",
                path = "/api/upload",
                body = ByteArray(0),
                contentType = "multipart/form-data; boundary=b",
            )
            assertEquals(400, emptyBody.status)
            assertTrue(emptyBody.text.contains("\"ok\":false"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun fallsBackToNextFreePortWhenPreferredPortIsBusy() {
        val busy = ServerSocket()
        busy.reuseAddress = true
        busy.bind(InetSocketAddress("0.0.0.0", 0))
        val busyPort = busy.localPort
        val server = BeamHttpServer(busyPort, assets, FakeApi())
        try {
            val port = server.start()
            assertNotEquals(busyPort, port)
            assertTrue(port in 1..65535)
            assertEquals(200, request(port, "GET", "/").status)
        } finally {
            server.stop()
            busy.close()
        }
    }

    @Test
    fun jsonStringsAreEscaped() {
        assertEquals(
            "\"a\\\"b\\\\c\\n\\u0001\"",
            BeamHttpServer.jsonString("a\"b\\c\n\u0001"),
        )
        assertEquals("\"caf\u00e9 \u732b\"", BeamHttpServer.jsonString("caf\u00e9 \u732b"))
    }

    @Test
    fun phonePageAssetsHaveNoExternalResources() {
        var directory: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        var web: File? = null
        while (directory != null && web == null) {
            for (candidate in listOf(
                File(directory, "src/main/assets/web"),
                File(directory, "app/src/main/assets/web"),
            )) {
                if (candidate.isDirectory) {
                    web = candidate
                    break
                }
            }
            directory = directory.parentFile
        }
        assertNotNull("Could not find the web assets folder.", web)

        val folder = web!!
        val pageHtml = File(folder, "index.html").readText(StandardCharsets.UTF_8)
        val pageCss = File(folder, "styles.css").readText(StandardCharsets.UTF_8)
        val pageJs = File(folder, "app.js").readText(StandardCharsets.UTF_8)
        val combined = pageHtml + "\n" + pageCss + "\n" + pageJs

        assertFalse(combined.contains("http://"))
        assertFalse(combined.contains("https://"))
        assertFalse(combined.contains("//cdn"))
        assertFalse(combined.contains("@import"))
        assertFalse(combined.contains("fonts.googleapis"))
        assertFalse(combined.contains("fonts.gstatic"))

        assertTrue(pageHtml.contains("href=\"/styles.css\""))
        assertTrue(pageHtml.contains("src=\"/app.js\""))
        assertTrue(File(folder, "favicon.svg").isFile)
        assertTrue(pageJs.contains("XMLHttpRequest"))
        assertTrue(pageJs.contains("/api/upload"))
        assertTrue(pageJs.contains("/api/files"))
        assertTrue(pageCss.contains("@media"))
    }

    @Test
    fun pageModelContainsExpectedKind() {
        // Small guard so a FileKind key change cannot silently break the JSON API.
        assertEquals("image", FileKind.IMAGE.key)
        assertEquals("video", FileKind.VIDEO.key)
        assertEquals("file", FileKind.FILE.key)
    }
}
