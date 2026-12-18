package com.hyperjoker.beam.server

import com.hyperjoker.beam.core.ChunkInterruptedException
import com.hyperjoker.beam.core.ChunkOffsetMismatchException
import com.hyperjoker.beam.core.ChunkStorageFullException
import com.hyperjoker.beam.core.ChunkTooLargeException
import com.hyperjoker.beam.core.ChunkedUpload
import com.hyperjoker.beam.core.FileKind
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Small HTTP server for the home network.
 *
 * It serves the phone page from APK assets, lists saved files, accepts uploads
 * and serves shared files. Bodies are streamed in 64 KB pieces and never held
 * whole in memory. Only local files are served; there is no internet access.
 *
 * Every route answers with JSON and a clear message on bad input. A failed
 * request never stops the server.
 */
class BeamHttpServer(
    private val preferredPort: Int,
    private val assets: WebAssets,
    private val api: BeamApi,
    private val logger: (String) -> Unit = {},
    private val pinProvider: () -> String? = { null },
    private val onError: (String) -> Unit = {},
) {
    private val stateLock = Any()
    private val uploadLock = Any()
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
    private val shares = ShareRegistry()

    @Volatile
    private var running = false

    @Volatile
    var lastError: String? = null
        private set

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workers: ExecutorService? = null

    @Volatile
    var port: Int = 0
        private set

    val isRunning: Boolean
        get() = running

    /**
     * Starts the server and returns the real port. If the preferred port is
     * busy, the next free port is used and the owner can see why in Settings.
     */
    fun start(): Int {
        synchronized(stateLock) {
            if (running) return port
            val socket = bindPort(preferredPort)
            serverSocket = socket
            port = socket.localPort
            running = true
            val executor = Executors.newFixedThreadPool(WORKER_COUNT) { task ->
                Thread(task, "BeamHttp-worker").apply { isDaemon = true }
            }
            workers = executor
            acceptThread = Thread({ acceptLoop(socket, executor) }, "BeamHttp-accept").apply {
                isDaemon = true
                start()
            }
            return port
        }
    }

    fun stop() {
        synchronized(stateLock) {
            if (!running) return
            running = false
            runCatching { serverSocket?.close() }
            activeSockets.forEach { runCatching { it.close() } }
            activeSockets.clear()
            acceptThread?.interrupt()
            workers?.shutdownNow()
            serverSocket = null
            acceptThread = null
            workers = null
            port = 0
        }
    }

    /** Makes a 4-digit download code for the given saved file ids. */
    fun createShare(fileIds: List<String>): ShareEntry {
        val validIds = fileIds.filter { api.findFile(it) != null }
        if (validIds.isEmpty()) {
            throw HttpError(400, "These files are no longer on the TV.")
        }
        return shares.create(validIds)
    }

    fun revokeShare(code: String) {
        shares.revoke(code)
    }

    fun shareEntry(code: String): ShareEntry? = shares.get(code)

    private fun bindPort(preferred: Int): ServerSocket {
        if (preferred == 0) return openSocket(0)

        val first = if (preferred in 1024..65535) preferred else DEFAULT_PORT
        val last = minOf(65535, first + 50)
        for (candidate in first..last) {
            try {
                return openSocket(candidate)
            } catch (e: IOException) {
                logger("Port $candidate is busy, trying the next port.")
                if (candidate == first) {
                    reportError("Port $first was already in use. Beam tried the next free port instead.")
                }
            }
        }
        // Let the OS pick any free port as a last resort.
        return openSocket(0)
    }

    private fun openSocket(portToOpen: Int): ServerSocket {
        val socket = ServerSocket()
        return try {
            socket.reuseAddress = true
            socket.bind(InetSocketAddress("0.0.0.0", portToOpen), 50)
            socket
        } catch (e: IOException) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun acceptLoop(server: ServerSocket, executor: ExecutorService) {
        while (running) {
            val socket = try {
                server.accept()
            } catch (e: SocketException) {
                if (!running) break
                logger("Server socket error: ${e.message}")
                continue
            } catch (e: IOException) {
                if (!running) break
                logger("Could not accept a connection: ${e.message}")
                continue
            }

            if (!running) {
                runCatching { socket.close() }
                break
            }

            activeSockets += socket
            try {
                executor.execute {
                    try {
                        handleConnection(socket)
                    } finally {
                        activeSockets -= socket
                        runCatching { socket.close() }
                    }
                }
            } catch (_: RejectedExecutionException) {
                activeSockets -= socket
                runCatching { socket.close() }
            }
        }
    }

    private fun handleConnection(socket: Socket) {
        var headOnly = false
        var writer: ResponseWriter? = null
        var requestHead: RequestHead? = null
        try {
            socket.soTimeout = SOCKET_TIMEOUT_MS
            socket.tcpNoDelay = true
            val counter = CountingInputStream(socket.getInputStream())
            val input = BufferedInputStream(counter, 64 * 1024)
            val output = BufferedOutputStream(socket.getOutputStream(), 64 * 1024)

            val head = readHead(input)
            requestHead = head
            headOnly = head.method == "HEAD"
            val response = ResponseWriter(output)
            writer = response
            try {
                dispatch(head, input, response)
            } catch (e: HttpError) {
                if (e.status >= 500 || e.status == 507) {
                    reportError(e.message ?: "The request failed.")
                }
                runCatching {
                    if (!response.started) {
                        response.json(
                            status = e.status,
                            includeBody = !headOnly,
                            json = errorJson(
                                message = e.message ?: "The request failed.",
                                code = e.code,
                                extraFields = e.extraFields,
                            ),
                        )
                    }
                }
                output.flush()
                // Read the rest of a small request body so closing the socket
                // does not reset the connection before the phone reads the error.
                drainRemaining(input, counter, head, socket)
            }
            output.flush()
        } catch (e: HttpError) {
            // Bad request line or headers before a response writer exists.
            runCatching {
                val output = BufferedOutputStream(socket.getOutputStream(), 4 * 1024)
                val response = ResponseWriter(output)
                response.json(
                    status = e.status,
                    includeBody = !headOnly,
                    json = errorJson(e.message ?: "The request is not valid.", e.code, e.extraFields),
                )
                output.flush()
            }
        } catch (_: SocketTimeoutException) {
            logger("A phone took too long to send data.")
        } catch (e: IOException) {
            logger("Connection closed: ${e.message}")
        } catch (e: Exception) {
            val message = e.message ?: e.javaClass.simpleName
            logger("Request failed: $message")
            reportError("A transfer failed: $message")
            if (writer?.started != true) {
                runCatching {
                    val output = BufferedOutputStream(socket.getOutputStream(), 4 * 1024)
                    val response = ResponseWriter(output)
                    response.json(500, !headOnly, errorJson("Something went wrong on the TV. Check Settings for the last error."))
                    output.flush()
                }
            }
        }
    }

    private fun dispatch(head: RequestHead, input: InputStream, writer: ResponseWriter) {
        val path = head.target.substringBefore('?')
        val query = head.target.substringAfter('?', "").let(::parseForm)
        when (head.method) {
            "GET", "HEAD" -> serveGet(path, query, head, head.method == "HEAD", writer)
            "POST" -> servePost(path, query, head, input, writer)
            "OPTIONS" -> writer.bytes(
                status = 204,
                contentType = "text/plain; charset=utf-8",
                body = ByteArray(0),
                includeBody = false,
                headers = mapOf("Allow" to "GET, HEAD, POST, OPTIONS"),
            )
            else -> if (isKnownPath(path)) {
                throw HttpError(405, "This method is not allowed here.")
            } else {
                notFound(path, writer, includeBody = head.method != "HEAD")
            }
        }
    }

    private fun serveGet(
        path: String,
        query: Map<String, String>,
        head: RequestHead,
        headOnly: Boolean,
        writer: ResponseWriter,
    ) {
        when {
            path == "/api/status" -> {
                val status = try {
                    api.getStatus()
                } catch (e: Exception) {
                    reportError("Could not read the free space: ${e.message ?: "unknown error"}")
                    BeamStatus()
                }
                writer.json(200, !headOnly, statusJson(status, pinRequired = activePin() != null))
                return
            }

            path == "/api/files" -> {
                val json = filesResponse(api.listFiles(), message = null)
                writer.json(200, !headOnly, json)
                return
            }

            path == "/api/upload/status" -> {
                val uploadId = query["uploadId"]?.trim().orEmpty()
                if (uploadId.isEmpty()) throw HttpError(400, "The upload id is missing.")
                val info = api.getResumableStatus(uploadId) ?: throw HttpError(
                    404,
                    "This upload has ended. Start the upload again.",
                    "upload_not_found",
                )
                writer.json(200, !headOnly, uploadStateJson(info))
                return
            }

            path == "/api/upload/start" || path == "/api/upload/chunk" ||
                path == "/api/upload/finish" || path == "/api/upload/abort" ||
                path == "/api/note" || path == "/api/upload" -> {
                throw HttpError(405, "This method is not allowed here.")
            }
        }

        val shareInfo = SHARE_INFO_PATH.matchEntire(path)
        if (shareInfo != null) {
            handleShareInfo(shareInfo.groupValues[1], headOnly, writer)
            return
        }

        val shareFile = SHARE_FILE_PATH.matchEntire(path)
        if (shareFile != null) {
            val fileId = decodePathPart(shareFile.groupValues[2])
            handleShareFile(shareFile.groupValues[1], fileId, head, headOnly, writer)
            return
        }

        val shareZip = SHARE_ZIP_PATH.matchEntire(path)
        if (shareZip != null) {
            handleShareZip(shareZip.groupValues[1], query["ids"], headOnly, writer)
            return
        }

        if (SHARE_PAGE_PATH.matches(path)) {
            serveAsset("index.html", headOnly, writer)
            return
        }

        val assetName = assetForPath[path]
        if (assetName != null) {
            serveAsset(assetName, headOnly, writer)
            return
        }

        notFound(path, writer, includeBody = !headOnly)
    }

    private fun servePost(
        path: String,
        query: Map<String, String>,
        head: RequestHead,
        input: InputStream,
        writer: ResponseWriter,
    ) {
        when (path) {
            "/api/upload" -> {
                authorize(head)
                handleUpload(head, input, writer)
            }
            "/api/upload/start" -> {
                authorize(head)
                handleUploadStart(head, input, writer)
            }
            "/api/upload/chunk" -> {
                authorize(head)
                handleUploadChunk(query, head, input, writer)
            }
            "/api/upload/finish" -> {
                authorize(head)
                handleUploadFinish(head, input, writer)
            }
            "/api/upload/abort" -> {
                authorize(head)
                handleUploadAbort(head, input, writer)
            }
            "/api/note" -> {
                authorize(head)
                handleNote(head, input, writer)
            }
            in assetForPath -> throw HttpError(405, "This method is not allowed here.")
            else -> if (isKnownPath(path)) {
                throw HttpError(405, "This method is not allowed here.")
            } else {
                notFound(path, writer)
            }
        }
    }

    private fun serveAsset(assetName: String, headOnly: Boolean, writer: ResponseWriter) {
        val bytes = assets.read(assetName)
        if (bytes == null) {
            writer.bytes(
                status = 404,
                contentType = "text/plain; charset=utf-8",
                body = "Not found.".toByteArray(StandardCharsets.UTF_8),
                includeBody = !headOnly,
            )
            return
        }
        val headers = LinkedHashMap<String, String>()
        headers["Cache-Control"] = "no-cache"
        headers["X-Content-Type-Options"] = "nosniff"
        headers["Referrer-Policy"] = "no-referrer"
        if (assetName.endsWith(".html")) {
            headers["Content-Security-Policy"] =
                "default-src 'self'; img-src 'self' data:; style-src 'self'; " +
                    "script-src 'self'; connect-src 'self'; form-action 'self'; " +
                    "base-uri 'none'; frame-ancestors 'none'"
        }
        writer.bytes(
            status = 200,
            contentType = assetTypes.getValue(assetName),
            body = bytes,
            includeBody = !headOnly,
            headers = headers,
        )
    }

    private fun notFound(path: String, writer: ResponseWriter, includeBody: Boolean = true) {
        when {
            path.startsWith("/api/") -> writer.json(404, includeBody, errorJson("Not found."))
            path.startsWith("/d/") -> writer.json(404, includeBody, errorJson("This download link is not valid."))
            else -> writer.bytes(
                status = 404,
                contentType = "text/plain; charset=utf-8",
                body = "Not found.".toByteArray(StandardCharsets.UTF_8),
                includeBody = includeBody,
            )
        }
    }

    private fun isKnownPath(path: String): Boolean =
        path in assetForPath ||
            path in fixedApiPaths ||
            SHARE_INFO_PATH.matches(path) ||
            SHARE_FILE_PATH.matches(path) ||
            SHARE_ZIP_PATH.matches(path) ||
            SHARE_PAGE_PATH.matches(path)

    // ---------------------------------------------------------------- PIN

    private fun activePin(): String? = pinProvider()?.trim()?.takeIf { it.length == 4 }

    private fun authorize(head: RequestHead) {
        val pin = activePin() ?: return
        val given = head.headers["x-beam-pin"]?.trim().orEmpty()
        if (given.isEmpty()) {
            throw HttpError(401, "This TV needs the 4-digit PIN. Enter it on the phone page.", "pin_required")
        }
        val same = MessageDigest.isEqual(
            pin.toByteArray(StandardCharsets.UTF_8),
            given.toByteArray(StandardCharsets.UTF_8),
        )
        if (!same) {
            throw HttpError(401, "That PIN is not correct. Check the PIN on the TV and try again.", "pin_wrong")
        }
    }

    // ------------------------------------------------------- Resumable upload

    private fun handleUploadStart(head: RequestHead, input: InputStream, writer: ResponseWriter) {
        val form = readForm(head, input)
        val name = form["name"]?.trim().orEmpty()
        if (name.isEmpty()) throw HttpError(400, "The file needs a name.")
        val size = form["size"]?.trim()?.toLongOrNull()
            ?: throw HttpError(400, "The file size is missing.")
        if (size < 0L) throw HttpError(400, "The file size is not valid.")
        val mime = form["mime"].orEmpty().trim()
        val uploadId = form["uploadId"]?.trim()?.takeIf { it.isNotEmpty() && it.length <= 64 }

        val info = try {
            api.startResumable(ResumableStartRequest(name, mime, size, uploadId))
        } catch (e: NoSpaceException) {
            throw HttpError(507, e.message ?: NO_SPACE_MESSAGE, "no_space")
        } catch (e: StorageFullException) {
            throw HttpError(507, e.message ?: NO_SPACE_MESSAGE, "no_space", offsetField(e.currentOffset))
        } catch (e: IllegalArgumentException) {
            throw HttpError(400, e.message ?: "The upload is not valid.")
        } catch (e: IOException) {
            throw HttpError(500, "The TV could not start the upload. Check the free space and try again.")
        }
        writer.json(200, true, uploadStateJson(info))
    }

    private fun handleUploadChunk(
        query: Map<String, String>,
        head: RequestHead,
        input: InputStream,
        writer: ResponseWriter,
    ) {
        val uploadId = query["uploadId"]?.trim().orEmpty()
        if (uploadId.isEmpty()) throw HttpError(400, "The upload id is missing.")
        val offset = query["offset"]?.trim()?.toLongOrNull()
            ?: throw HttpError(400, "The upload position is missing.")
        if (offset < 0L) throw HttpError(400, "The upload position is not valid.")

        val session = api.getResumable(uploadId) ?: throw HttpError(
            404,
            "This upload has ended. Start the upload again.",
            "upload_not_found",
            offsetField(0),
        )
        if (head.headers["transfer-encoding"]?.lowercase(Locale.ROOT)?.contains("chunked") == true) {
            throw HttpError(411, "The upload piece needs a size.", "length_required", offsetField(session.offset))
        }
        val length = head.headers["content-length"]?.trim()?.toLongOrNull()
            ?: throw HttpError(411, "The upload piece size is missing.", "length_required", offsetField(session.offset))
        if (length < 0L) throw HttpError(400, "The upload piece size is not valid.")
        if (offset != session.offset) {
            throw HttpError(
                409,
                "The upload position is out of date. Resume from the new position.",
                "offset_mismatch",
                offsetField(session.offset),
            )
        }
        if (offset + length > session.sizeBytes) {
            throw HttpError(
                400,
                "This upload piece is larger than the file.",
                "chunk_too_large",
                offsetField(session.offset),
            )
        }

        val bounded = BoundedInputStream(input, length)
        val newOffset = try {
            session.writeChunk(offset, bounded, length)
        } catch (e: ChunkOffsetMismatchException) {
            throw HttpError(
                409,
                "The upload position is out of date. Resume from the new position.",
                "offset_mismatch",
                offsetField(e.currentOffset),
            )
        } catch (e: ChunkTooLargeException) {
            throw HttpError(
                400,
                e.message ?: "This upload piece is larger than the file.",
                "chunk_too_large",
                offsetField(e.currentOffset),
            )
        } catch (e: ChunkStorageFullException) {
            throw HttpError(
                507,
                e.message ?: NO_SPACE_MESSAGE,
                "no_space",
                offsetField(e.currentOffset),
            )
        } catch (e: ChunkInterruptedException) {
            throw HttpError(
                500,
                e.message ?: "The upload stopped early. Tap Resume to continue.",
                "upload_interrupted",
                offsetField(e.currentOffset),
            )
        } catch (e: IOException) {
            throw HttpError(
                500,
                "The upload stopped early. Tap Resume to continue.",
                "upload_interrupted",
                offsetField(session.offset),
            )
        }

        val info = ResumableInfo(
            uploadId = session.uploadId,
            name = session.name,
            offset = newOffset,
            sizeBytes = session.sizeBytes,
            chunkSize = BeamApi.DEFAULT_CHUNK_SIZE,
            speedBytesPerSecond = session.speedBytesPerSecond,
            etaSeconds = session.etaSeconds,
        )
        writer.json(200, true, uploadStateJson(info))
    }

    private fun handleUploadFinish(head: RequestHead, input: InputStream, writer: ResponseWriter) {
        val form = readForm(head, input)
        val uploadId = form["uploadId"]?.trim().orEmpty()
        if (uploadId.isEmpty()) throw HttpError(400, "The upload id is missing.")

        val session = api.getResumable(uploadId)
        if (session == null) {
            val status = api.getResumableStatus(uploadId)
                ?: throw HttpError(404, "This upload has ended. Start the upload again.", "upload_not_found")
            val completed = status.completed
                ?: throw HttpError(
                    404,
                    "This upload has ended. Start the upload again.",
                    "upload_not_found",
                    offsetField(status.offset),
                )
            writer.json(200, true, uploadStateJson(status.copy(completed = completed)))
            return
        }

        if (session.offset != session.sizeBytes) {
            throw HttpError(
                409,
                "The file is not complete yet. Tap Resume to send the rest.",
                "not_complete",
                offsetField(session.offset),
            )
        }

        val saved = try {
            session.finish()
        } catch (e: StorageFullException) {
            throw HttpError(507, e.message ?: NO_SPACE_MESSAGE, "no_space", offsetField(e.currentOffset))
        } catch (e: NoSpaceException) {
            throw HttpError(507, e.message ?: NO_SPACE_MESSAGE, "no_space")
        } catch (e: IllegalStateException) {
            throw HttpError(
                409,
                e.message ?: "The file is not complete yet. Tap Resume to send the rest.",
                "not_complete",
                offsetField(session.offset),
            )
        } catch (e: IOException) {
            throw HttpError(
                500,
                e.message ?: "The TV could not finish saving the file. Check the free space and try again.",
                "finish_failed",
                offsetField(session.offset),
            )
        }
        writer.json(200, true, filesResponse(listOf(saved), message = "Saved 1 file."))
    }

    private fun handleUploadAbort(head: RequestHead, input: InputStream, writer: ResponseWriter) {
        val form = readForm(head, input)
        val uploadId = form["uploadId"]?.trim().orEmpty()
        if (uploadId.isEmpty()) throw HttpError(400, "The upload id is missing.")
        api.abortResumable(uploadId)
        writer.json(200, true, "{\"ok\":true}")
    }

    // ------------------------------------------------------------- Text note

    private fun handleNote(head: RequestHead, input: InputStream, writer: ResponseWriter) {
        val contentType = head.headers["content-type"]?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (contentType.isNotEmpty() && contentType != "text/plain") {
            throw HttpError(415, "Send the note as plain text.")
        }
        val raw = String(readSmallBody(head, input, MAX_NOTE_BYTES), StandardCharsets.UTF_8)
        val text = raw.trim()
        if (text.isEmpty()) throw HttpError(400, "Type a note first.")
        if (text.length > MAX_NOTE_CHARS) {
            throw HttpError(400, "The note is too long. Use 500 letters or fewer.")
        }
        api.onNote(text)
        writer.json(200, true, "{\"ok\":true}")
    }

    // ------------------------------------------------------- Legacy multipart

    private fun handleUpload(head: RequestHead, input: InputStream, writer: ResponseWriter) {
        val contentType = head.headers["content-type"] ?: throw HttpError(
            415,
            "Send files as multipart/form-data.",
        )
        val boundary = parseBoundary(contentType)
            ?: throw HttpError(415, "Send files as multipart/form-data.")

        val body: InputStream = if (head.headers["transfer-encoding"]?.lowercase(Locale.ROOT)?.contains("chunked") == true) {
            ChunkedInputStream(input)
        } else {
            val lengthText = head.headers["content-length"]
                ?: throw HttpError(411, "The upload size is missing.")
            val length = lengthText.toLongOrNull()
                ?: throw HttpError(400, "The upload size is not valid.")
            if (length <= 0) throw HttpError(400, "The upload is empty.")
            BoundedInputStream(input, length)
        }

        // One upload at a time keeps file names unique and keeps the TV disk calm.
        val saved = synchronized(uploadLock) {
            try {
                MultipartParser(body, boundary).parse { part ->
                    api.openUpload(part.fileName, part.mimeType)
                }
            } catch (e: MultipartParseException) {
                throw HttpError(400, e.message ?: "The upload is not valid.")
            } catch (e: IOException) {
                logger("Upload failed: ${e.message}")
                if (ChunkedUpload.isDiskFullMessage(e.message) || e is NoSpaceException) {
                    throw HttpError(507, NO_SPACE_MESSAGE, "no_space")
                }
                throw HttpError(500, "Could not save the file. Check the free space on the TV.")
            }
        }

        if (saved.isEmpty()) {
            throw HttpError(400, "No files were found in the upload.")
        }
        val message = if (saved.size == 1) {
            "Saved 1 file."
        } else {
            "Saved ${saved.size} files."
        }
        writer.json(200, true, filesResponse(saved, message))
    }

    // ------------------------------------------------------------- Sharing

    private fun requireShare(code: String): ShareEntry = shares.get(code) ?: throw HttpError(
        404,
        "This link has ended. Ask the TV for a new code.",
        "share_not_found",
    )

    private fun handleShareInfo(code: String, headOnly: Boolean, writer: ResponseWriter) {
        val entry = requireShare(code)
        val files = entry.fileIds.mapNotNull { id -> api.findFile(id) }
        if (files.isEmpty()) {
            throw HttpError(404, "These files are no longer on the TV.", "files_missing")
        }
        val json = buildString {
            append("{\"ok\":true")
            append(",\"code\":").append(jsonString(entry.code))
            append(",\"expiresAt\":").append(entry.expiresAt)
            append(",\"count\":").append(files.size)
            append(",\"zipUrl\":").append(jsonString("/api/share/${entry.code}/zip"))
            append(",\"files\":[")
            files.forEachIndexed { index, file ->
                if (index > 0) append(',')
                append(file.toJson())
            }
            append("]}")
        }
        writer.json(200, !headOnly, json)
    }

    private fun handleShareFile(
        code: String,
        fileId: String,
        head: RequestHead,
        headOnly: Boolean,
        writer: ResponseWriter,
    ) {
        val entry = requireShare(code)
        if (fileId !in entry.fileIds) {
            throw HttpError(404, "This file is not part of this link.", "file_not_shared")
        }
        val info = api.findFile(fileId)
            ?: throw HttpError(404, "This file is no longer on the TV.", "file_missing")
        val source = api.openFileContent(fileId)
            ?: throw HttpError(404, "This file cannot be opened on the TV.", "file_missing")

        val total = source.sizeBytes.coerceAtLeast(0L)
        val headers = LinkedHashMap<String, String>()
        headers["Content-Disposition"] = attachmentHeader(source.name)
        headers["Accept-Ranges"] = "bytes"
        headers["Cache-Control"] = "no-store"
        headers["X-Content-Type-Options"] = "nosniff"

        var status = 200
        var start = 0L
        var length = total
        val range = parseRange(head.headers["range"], total)
        if (range != null) {
            status = 206
            start = range.first
            length = range.last - range.first + 1
            headers["Content-Range"] = "bytes ${range.first}-${range.last}/$total"
        }

        val contentType = source.mimeType.ifBlank { "application/octet-stream" }
        val body: ((OutputStream) -> Unit)? = if (headOnly || length == 0L) {
            null
        } else {
            { output ->
                val stream = source.openStream(start)
                    ?: throw IOException("Could not open ${info.name} for reading.")
                stream.use { input -> copyRange(input, output, length) }
            }
        }
        writer.stream(status, contentType, length, headers, body)
    }

    private fun handleShareZip(
        code: String,
        idsParam: String?,
        headOnly: Boolean,
        writer: ResponseWriter,
    ) {
        val entry = requireShare(code)
        val requested = idsParam
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val selectedIds = if (requested.isEmpty()) entry.fileIds else requested.distinct()
        for (id in selectedIds) {
            if (id !in entry.fileIds) {
                throw HttpError(404, "A file is not part of this link.", "file_not_shared")
            }
        }
        if (selectedIds.isEmpty()) {
            throw HttpError(404, "There are no files to download.", "file_missing")
        }

        // Open all sources first so a missing file still gets a clean JSON error.
        val opened = ArrayList<Pair<ServerFileInfo, InputStream>>()
        try {
            for (id in selectedIds) {
                val info = api.findFile(id)
                    ?: throw HttpError(404, "A file is no longer on the TV.", "file_missing")
                val source = api.openFileContent(id)
                    ?: throw HttpError(404, "A file cannot be opened on the TV.", "file_missing")
                val stream = source.openStream(0)
                    ?: throw HttpError(404, "A file cannot be opened on the TV.", "file_missing")
                opened += info to stream
            }
        } catch (e: Exception) {
            opened.forEach { (_, stream) -> runCatching { stream.close() } }
            throw e
        }

        val headers = LinkedHashMap<String, String>()
        headers["Content-Disposition"] = attachmentHeader("Beam-files-${entry.code}.zip")
        headers["Cache-Control"] = "no-store"
        headers["X-Content-Type-Options"] = "nosniff"

        val body: ((OutputStream) -> Unit)? = if (headOnly) {
            null
        } else {
            { output ->
                try {
                    val zip = ZipOutputStream(output, StandardCharsets.UTF_8)
                    zip.setLevel(0)
                    val usedNames = HashSet<String>()
                    for ((info, stream) in opened) {
                        stream.use { input ->
                            zip.putNextEntry(ZipEntry(uniqueZipName(info.name, usedNames)))
                            copyStream(input, zip)
                            zip.closeEntry()
                        }
                    }
                    zip.finish()
                    output.flush()
                } finally {
                    opened.forEach { (_, stream) -> runCatching { stream.close() } }
                }
            }
        }
        writer.stream(200, "application/zip", null, headers, body)
        if (headOnly) {
            opened.forEach { (_, stream) -> runCatching { stream.close() } }
        }
    }

    // ------------------------------------------------------------- Helpers

    private fun readForm(head: RequestHead, input: InputStream): Map<String, String> {
        val contentType = head.headers["content-type"]?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (contentType.isNotEmpty() && contentType != "application/x-www-form-urlencoded") {
            throw HttpError(415, "Send this request as a form.")
        }
        return parseForm(String(readSmallBody(head, input, MAX_FORM_BYTES), StandardCharsets.UTF_8))
    }

    private fun readSmallBody(head: RequestHead, input: InputStream, maxBytes: Int): ByteArray {
        if (head.headers["transfer-encoding"]?.lowercase(Locale.ROOT)?.contains("chunked") == true) {
            val stream = ChunkedInputStream(input)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                total += read
                if (total > maxBytes) throw HttpError(413, "The request is too large.")
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
        val lengthText = head.headers["content-length"] ?: throw HttpError(411, "The request size is missing.")
        val length = lengthText.toLongOrNull() ?: throw HttpError(400, "The request size is not valid.")
        if (length < 0L) throw HttpError(400, "The request size is not valid.")
        if (length > maxBytes) throw HttpError(413, "The request is too large.")
        val bytes = ByteArray(length.toInt())
        var offset = 0
        while (offset < bytes.size) {
            val read = input.read(bytes, offset, bytes.size - offset)
            if (read < 0) throw HttpError(400, "The request ended too early.")
            offset += read
        }
        return bytes
    }

    private fun parseForm(text: String): Map<String, String> {
        if (text.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        try {
            for (part in text.split('&')) {
                if (part.isEmpty()) continue
                val equals = part.indexOf('=')
                val rawKey = if (equals >= 0) part.substring(0, equals) else part
                val rawValue = if (equals >= 0) part.substring(equals + 1) else ""
                result[URLDecoder.decode(rawKey, StandardCharsets.UTF_8.name())] =
                    URLDecoder.decode(rawValue, StandardCharsets.UTF_8.name())
            }
        } catch (_: IllegalArgumentException) {
            throw HttpError(400, "The form data is not valid.")
        }
        return result
    }

    private fun decodePathPart(value: String): String = try {
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
    } catch (_: IllegalArgumentException) {
        throw HttpError(400, "The file id is not valid.")
    }

    private fun parseRange(header: String?, total: Long): LongRange? {
        if (header == null || total <= 0L) return null
        val trimmed = header.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) return null
        val spec = trimmed.substring(6).substringBefore(',').trim()
        val dash = spec.indexOf('-')
        if (dash < 0) return null
        val startText = spec.substring(0, dash).trim()
        val endText = spec.substring(dash + 1).trim()
        return try {
            if (startText.isEmpty()) {
                val suffix = endText.toLongOrNull() ?: return null
                if (suffix <= 0L) return null
                val start = (total - suffix).coerceAtLeast(0L)
                start..(total - 1L)
            } else {
                val start = startText.toLongOrNull() ?: return null
                if (start < 0L || start >= total) return null
                val end = if (endText.isEmpty()) {
                    total - 1L
                } else {
                    (endText.toLongOrNull() ?: return null).coerceAtMost(total - 1L)
                }
                if (end < start) return null
                start..end
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun attachmentHeader(name: String): String {
        val fallback = name.map { ch ->
            if (ch.code in 0x20..0x7E && ch != '"' && ch != '\\') ch else '_'
        }.joinToString("").trim().ifEmpty { "file" }
        val encoded = URLEncoder.encode(name, StandardCharsets.UTF_8.name()).replace("+", "%20")
        return "attachment; filename=\"$fallback\"; filename*=UTF-8''$encoded"
    }

    private fun uniqueZipName(originalName: String, usedLowercase: MutableSet<String>): String {
        val sanitized = runCatching { com.hyperjoker.beam.core.FileNames.sanitize(originalName) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() && it != "." && it != ".." }
            ?: "file"
        var candidate = sanitized
        var counter = 1
        while (!usedLowercase.add(candidate.lowercase(Locale.ROOT))) {
            val dot = sanitized.lastIndexOf('.')
            val base = if (dot > 0) sanitized.substring(0, dot) else sanitized
            val ext = if (dot > 0) sanitized.substring(dot) else ""
            candidate = "$base ($counter)$ext"
            counter++
        }
        return candidate
    }

    private fun copyRange(input: InputStream, output: OutputStream, length: Long) {
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        var remaining = length
        while (remaining > 0L) {
            val want = minOf(buffer.size.toLong(), remaining).toInt()
            val read = input.read(buffer, 0, want)
            if (read < 0) break
            if (read == 0) continue
            output.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun copyStream(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) output.write(buffer, 0, read)
        }
    }

    private fun drainRemaining(
        input: InputStream,
        counter: CountingInputStream,
        head: RequestHead,
        socket: Socket,
    ) {
        val length = head.headers["content-length"]?.trim()?.toLongOrNull() ?: return
        var remaining = length - counter.count
        if (remaining <= 0L) return
        val cap = MAX_DRAIN_BYTES
        var left = minOf(remaining, cap)
        val oldTimeout = runCatching { socket.soTimeout }.getOrDefault(SOCKET_TIMEOUT_MS)
        runCatching { socket.soTimeout = DRAIN_TIMEOUT_MS }
        val buffer = ByteArray(16 * 1024)
        try {
            while (left > 0L) {
                val read = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                if (read < 0) break
                left -= read
            }
        } catch (_: IOException) {
            // The phone closed the connection. Nothing more to drain.
        } finally {
            runCatching { socket.soTimeout = oldTimeout }
        }
    }

    private class CountingInputStream(private val source: InputStream) : InputStream() {
        var count: Long = 0L
            private set

        override fun read(): Int {
            val value = source.read()
            if (value >= 0) count++
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val read = source.read(b, off, len)
            if (read > 0) count += read
            return read
        }

        override fun close() = source.close()
    }

    private fun offsetField(offset: Long): Map<String, String> = mapOf("offset" to offset.coerceAtLeast(0L).toString())

    private fun reportError(message: String) {
        val clean = message.trim().ifEmpty { "Unknown error." }.take(240)
        val stamped = "${timeStamp()} $clean"
        lastError = stamped
        logger("Error: $clean")
        runCatching { onError(stamped) }
    }

    private fun timeStamp(): String = SimpleDateFormat("HH:mm", Locale.US).format(Date())

    private fun readHead(input: InputStream): RequestHead {
        val requestLine = readHeaderLine(input, MAX_REQUEST_LINE)
            ?: throw HttpError(400, "The request is empty.")
        val parts = requestLine.split(' ')
        if (parts.size != 3 || !parts[2].startsWith("HTTP/") || !parts[1].startsWith("/")) {
            throw HttpError(400, "The request is not valid.")
        }

        val headers = LinkedHashMap<String, String>()
        var total = requestLine.length
        while (true) {
            val line = readHeaderLine(input, MAX_HEADER_LINE)
                ?: throw HttpError(400, "The request headers are not valid.")
            total += line.length + 2
            if (total > MAX_HEADER_BYTES) throw HttpError(431, "The request headers are too large.")
            if (line.isEmpty()) break
            if (headers.size >= MAX_HEADER_COUNT) throw HttpError(431, "There are too many headers.")
            val colon = line.indexOf(':')
            if (colon <= 0) throw HttpError(400, "A request header is not valid.")
            val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            headers[key] = line.substring(colon + 1).trim()
        }

        return RequestHead(
            method = parts[0].uppercase(Locale.ROOT),
            target = parts[1],
            headers = headers,
        )
    }

    private fun readHeaderLine(input: InputStream, maxBytes: Int): String? {
        val line = ByteArrayOutputStream()
        var readAny = false
        while (true) {
            val b = input.read()
            if (b < 0) {
                return if (readAny) throw HttpError(400, "The request ended too early.") else null
            }
            readAny = true
            if (b == '\n'.code) {
                val bytes = line.toByteArray()
                val size = if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) bytes.size - 1 else bytes.size
                return String(bytes, 0, size, StandardCharsets.ISO_8859_1)
            }
            if (line.size() >= maxBytes) throw HttpError(431, "A request line is too long.")
            line.write(b)
        }
    }

    private fun parseBoundary(contentType: String): String? {
        val parts = contentType.split(';')
        if (!parts.firstOrNull()?.trim().equals("multipart/form-data", ignoreCase = true)) return null
        for (part in parts.drop(1)) {
            val equals = part.indexOf('=')
            if (equals <= 0) continue
            val key = part.substring(0, equals).trim()
            if (!key.equals("boundary", ignoreCase = true)) continue
            val value = part.substring(equals + 1).trim().removeSurrounding("\"")
            if (value.isEmpty() || value.length > 70) return null
            return value
        }
        return null
    }

    private inner class ResponseWriter(private val output: OutputStream) {
        var started: Boolean = false
            private set

        fun json(
            status: Int,
            includeBody: Boolean,
            json: String,
            headers: Map<String, String> = emptyMap(),
        ) {
            bytes(
                status = status,
                contentType = "application/json; charset=utf-8",
                body = json.toByteArray(StandardCharsets.UTF_8),
                includeBody = includeBody,
                headers = mapOf("Cache-Control" to "no-store") + headers,
            )
        }

        fun bytes(
            status: Int,
            contentType: String,
            body: ByteArray,
            includeBody: Boolean,
            headers: Map<String, String> = emptyMap(),
        ) {
            val head = buildHead(status, contentType, body.size.toLong(), headers)
            started = true
            output.write(head)
            if (includeBody && body.isNotEmpty()) output.write(body)
            output.flush()
        }

        fun stream(
            status: Int,
            contentType: String,
            contentLength: Long?,
            headers: Map<String, String>,
            writeBody: ((OutputStream) -> Unit)?,
        ) {
            val head = buildHead(status, contentType, contentLength, headers)
            started = true
            output.write(head)
            if (writeBody != null) writeBody(output)
            output.flush()
        }

        private fun buildHead(
            status: Int,
            contentType: String,
            contentLength: Long?,
            headers: Map<String, String>,
        ): ByteArray {
            val reason = statusText[status] ?: "OK"
            val builder = StringBuilder()
            builder.append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
            builder.append("Content-Type: ").append(contentType).append("\r\n")
            if (contentLength != null) {
                builder.append("Content-Length: ").append(contentLength).append("\r\n")
            }
            builder.append("Connection: close\r\n")
            for ((key, value) in headers) {
                builder.append(key).append(": ").append(value).append("\r\n")
            }
            builder.append("\r\n")
            return builder.toString().toByteArray(StandardCharsets.ISO_8859_1)
        }
    }

    private data class RequestHead(
        val method: String,
        val target: String,
        val headers: Map<String, String>,
    )

    companion object {
        const val DEFAULT_PORT = 8080
        const val NO_SPACE_MESSAGE = "The TV is out of space. Free some space and try again."

        private const val WORKER_COUNT = 8
        private const val SOCKET_TIMEOUT_MS = 60_000
        private const val MAX_REQUEST_LINE = 8 * 1024
        private const val MAX_HEADER_LINE = 8 * 1024
        private const val MAX_HEADER_BYTES = 32 * 1024
        private const val MAX_HEADER_COUNT = 100
        private const val MAX_FORM_BYTES = 16 * 1024
        private const val MAX_NOTE_BYTES = 8 * 1024
        private const val MAX_NOTE_CHARS = 500
        private const val COPY_BUFFER_BYTES = 64 * 1024
        private const val MAX_DRAIN_BYTES = 8L * 1024 * 1024
        private const val DRAIN_TIMEOUT_MS = 500

        private val SHARE_INFO_PATH = Regex("^/api/share/(\\d{4})/?$")
        private val SHARE_FILE_PATH = Regex("^/api/share/(\\d{4})/file/([^/]+)/?$")
        private val SHARE_ZIP_PATH = Regex("^/api/share/(\\d{4})/zip/?$")
        private val SHARE_PAGE_PATH = Regex("^/d/\\d{4}/?$")

        private val assetForPath = mapOf(
            "/" to "index.html",
            "/index.html" to "index.html",
            "/styles.css" to "styles.css",
            "/app.js" to "app.js",
            "/favicon.svg" to "favicon.svg",
        )

        private val assetTypes = mapOf(
            "index.html" to "text/html; charset=utf-8",
            "styles.css" to "text/css; charset=utf-8",
            "app.js" to "text/javascript; charset=utf-8",
            "favicon.svg" to "image/svg+xml",
        )

        private val fixedApiPaths = setOf(
            "/api/status",
            "/api/files",
            "/api/upload",
            "/api/upload/start",
            "/api/upload/chunk",
            "/api/upload/finish",
            "/api/upload/abort",
            "/api/upload/status",
            "/api/note",
        )

        private val statusText = mapOf(
            200 to "OK",
            204 to "No Content",
            206 to "Partial Content",
            400 to "Bad Request",
            401 to "Unauthorized",
            404 to "Not Found",
            405 to "Method Not Allowed",
            409 to "Conflict",
            411 to "Length Required",
            413 to "Payload Too Large",
            415 to "Unsupported Media Type",
            431 to "Request Header Fields Too Large",
            500 to "Internal Server Error",
            507 to "Insufficient Storage",
        )

        internal fun statusJson(status: BeamStatus, pinRequired: Boolean): String = buildString {
            append("{\"ok\":true")
            append(",\"freeBytes\":").append(status.freeBytes.coerceAtLeast(0L))
            append(",\"totalBytes\":").append(status.totalBytes.coerceAtLeast(0L))
            append(",\"saveLocation\":").append(jsonString(status.saveLocation))
            append(",\"pinRequired\":").append(pinRequired)
            append('}')
        }

        internal fun uploadStateJson(info: ResumableInfo): String = buildString {
            append("{\"ok\":true")
            append(",\"uploadId\":").append(jsonString(info.uploadId))
            append(",\"name\":").append(jsonString(info.name))
            append(",\"offset\":").append(info.offset.coerceAtLeast(0L))
            append(",\"sizeBytes\":").append(info.sizeBytes.coerceAtLeast(0L))
            append(",\"chunkSize\":").append(info.chunkSize)
            val speed = if (info.speedBytesPerSecond.isFinite() && info.speedBytesPerSecond > 0.0) {
                info.speedBytesPerSecond
            } else {
                0.0
            }
            append(",\"speedBytesPerSecond\":").append(String.format(Locale.US, "%.1f", speed))
            append(",\"etaSeconds\":").append(info.etaSeconds?.toString() ?: "null")
            val completed = info.completed
            if (completed != null) {
                append(",\"completed\":true")
                append(",\"file\":").append(completed.toJson())
                append(",\"files\":[").append(completed.toJson()).append(']')
                append(",\"count\":1,\"message\":\"Saved 1 file.\"")
            } else {
                append(",\"completed\":false")
            }
            append('}')
        }

        internal fun filesResponse(files: List<ServerFileInfo>, message: String?): String {
            val builder = StringBuilder()
            builder.append("{\"ok\":true")
            if (message != null) {
                builder.append(",\"message\":").append(jsonString(message))
            }
            builder.append(",\"count\":").append(files.size)
            builder.append(",\"files\":[")
            files.forEachIndexed { index, file ->
                if (index > 0) builder.append(',')
                builder.append(file.toJson())
            }
            builder.append("]}")
            return builder.toString()
        }

        internal fun errorJson(
            message: String,
            code: String? = null,
            extraFields: Map<String, String> = emptyMap(),
        ): String = buildString {
            append("{\"ok\":false,\"error\":").append(jsonString(message))
            if (code != null) append(",\"code\":").append(jsonString(code))
            for ((key, value) in extraFields) {
                append(',').append(jsonString(key)).append(':').append(value)
            }
            append('}')
        }

        internal fun jsonString(value: String): String {
            val builder = StringBuilder(value.length + 2)
            builder.append('"')
            for (ch in value) {
                when (ch) {
                    '"' -> builder.append("\\\"")
                    '\\' -> builder.append("\\\\")
                    '\n' -> builder.append("\\n")
                    '\r' -> builder.append("\\r")
                    '\t' -> builder.append("\\t")
                    '\b' -> builder.append("\\b")
                    '\u000C' -> builder.append("\\f")
                    else -> if (ch.code < 0x20) {
                        builder.append("\\u")
                        builder.append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        builder.append(ch)
                    }
                }
            }
            builder.append('"')
            return builder.toString()
        }
    }
}

internal fun ServerFileInfo.toJson(): String {
    val kindKey = when (kind) {
        FileKind.IMAGE -> "image"
        FileKind.VIDEO -> "video"
        FileKind.FILE -> "file"
    }
    return buildString {
        append("{\"id\":").append(BeamHttpServer.jsonString(id))
        append(",\"name\":").append(BeamHttpServer.jsonString(name))
        append(",\"mimeType\":").append(BeamHttpServer.jsonString(mimeType))
        append(",\"kind\":").append(BeamHttpServer.jsonString(kindKey))
        append(",\"size\":").append(sizeBytes)
        append(",\"receivedAt\":").append(receivedAt)
        append(",\"savedPath\":").append(BeamHttpServer.jsonString(savedPath))
        append('}')
    }
}
