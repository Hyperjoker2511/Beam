package com.hyperjoker.beam.server

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

class MultipartParseException(message: String) : IOException(message)

/** File part from a multipart form. */
data class UploadPart(
    val fileName: String,
    val mimeType: String,
)

/**
 * Streaming multipart/form-data parser.
 *
 * File bodies are copied in chunks from the socket to the target stream.
 * The parser never holds a whole file in memory.
 */
class MultipartParser(
    private val input: InputStream,
    private val boundary: String,
    private val maxHeaderBytes: Int = 32 * 1024,
    private val maxHeaderCount: Int = 64,
) {
    private val body = BodyReader(input)

    /**
     * Reads all parts. [openTarget] is called for each part that has a file
     * name. Non-file form fields are read and discarded.
     */
    fun parse(openTarget: (UploadPart) -> UploadTarget?): List<ServerFileInfo> {
        if (boundary.isEmpty() || boundary.length > 70) {
            throw MultipartParseException("The upload boundary is not valid.")
        }

        val firstLine = try {
            body.readLine(8 * 1024).trim()
        } catch (_: MultipartParseException) {
            throw MultipartParseException("The upload is not valid multipart data.")
        }
        if (firstLine != "--$boundary") {
            throw MultipartParseException("The upload is not valid multipart data.")
        }

        val saved = ArrayList<ServerFileInfo>()
        while (true) {
            val headers = readHeaders()
            val disposition = headers["content-disposition"]
            if (disposition == null) {
                throw MultipartParseException("The upload part has no name.")
            }

            val fileName = extractFileName(disposition)
            val target = if (fileName.isNullOrEmpty()) {
                null
            } else {
                val mimeType = headers["content-type"]
                    ?.substringBefore(';')
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: "application/octet-stream"
                openTarget(UploadPart(fileName, mimeType))
            }

            try {
                if (target == null) {
                    body.copyUntilBoundary(null)
                } else {
                    body.copyUntilBoundary(target.output)
                    target.output.flush()
                    saved += target.commit()
                }
            } catch (e: Exception) {
                if (target != null) {
                    runCatching { target.abort() }
                }
                throw e
            }

            val next = body.readLine(1024).trim()
            when (next) {
                "--" -> return saved
                "" -> Unit
                else -> throw MultipartParseException("The upload boundary is not valid.")
            }
        }
    }

    private fun readHeaders(): Map<String, String> {
        val headers = LinkedHashMap<String, String>()
        var total = 0
        while (true) {
            val line = body.readLine(maxHeaderBytes)
            total += line.length + 2
            if (total > maxHeaderBytes) {
                throw MultipartParseException("The upload headers are too large.")
            }
            if (line.isEmpty()) break
            if (headers.size >= maxHeaderCount) {
                throw MultipartParseException("There are too many upload headers.")
            }
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            val value = line.substring(colon + 1).trim()
            headers[key] = value
        }
        return headers
    }

    private fun extractFileName(disposition: String): String? {
        val extended = parameterValue(disposition, "filename*")
        if (extended != null) {
            val decoded = decodeExtendedValue(extended)
            if (!decoded.isNullOrEmpty()) return decoded
        }
        return parameterValue(disposition, "filename")
    }

    /**
     * Finds `key=value` in a header such as
     * `form-data; name="files"; filename="cat.jpg"`.
     */
    private fun parameterValue(header: String, key: String): String? {
        val lower = header.lowercase(Locale.ROOT)
        var from = 0
        while (true) {
            val start = lower.indexOf(key, from)
            if (start < 0) return null
            from = start + key.length
            val before = if (start == 0) ';' else header[start - 1]
            if (before != ';' && before != ' ' && before != '\t') continue
            var i = from
            while (i < header.length && header[i].isWhitespace()) i++
            if (i >= header.length || header[i] != '=') continue
            i++
            while (i < header.length && header[i].isWhitespace()) i++
            if (i >= header.length) return ""
            if (header[i] == '"') {
                i++
                val value = StringBuilder()
                while (i < header.length) {
                    val ch = header[i]
                    if (ch == '\\' && i + 1 < header.length) {
                        value.append(header[i + 1])
                        i += 2
                    } else if (ch == '"') {
                        return value.toString()
                    } else {
                        value.append(ch)
                        i++
                    }
                }
                return value.toString()
            }
            val end = header.indexOf(';', i).let { if (it < 0) header.length else it }
            return header.substring(i, end).trim()
        }
    }

    private fun decodeExtendedValue(value: String): String? {
        // Format: charset'language'percent-encoded-value
        val firstQuote = value.indexOf('\'')
        val secondQuote = if (firstQuote >= 0) value.indexOf('\'', firstQuote + 1) else -1
        val encoded = if (firstQuote >= 0 && secondQuote >= 0) {
            value.substring(secondQuote + 1)
        } else {
            value
        }
        return try {
            // URLDecoder turns '+' into a space. In RFC 5987 a plus is a literal plus.
            URLDecoder.decode(encoded.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Buffered sliding window that can find the boundary across reads. */
    private inner class BodyReader(private val source: InputStream) {
        private val delimiter = "\r\n--$boundary".toByteArray(StandardCharsets.ISO_8859_1)
        private var buffer = ByteArray(64 * 1024)
        private var length = 0

        fun readLine(maxBytes: Int): String {
            val line = ByteArrayOutputStream()
            while (true) {
                val b = readByte()
                if (b < 0) {
                    throw MultipartParseException("The upload ended too early.")
                }
                if (b == '\n'.code) {
                    var bytes = line.toByteArray()
                    var size = bytes.size
                    if (size > 0 && bytes[size - 1] == '\r'.code.toByte()) size--
                    return String(bytes, 0, size, StandardCharsets.UTF_8)
                }
                if (line.size() >= maxBytes) {
                    throw MultipartParseException("An upload header line is too long.")
                }
                line.write(b)
            }
        }

        /**
         * Copies bytes to [sink] until the next boundary. Pass null to discard.
         * Returns the number of copied bytes.
         */
        fun copyUntilBoundary(sink: OutputStream?): Long {
            var total = 0L
            while (true) {
                val index = findDelimiter()
                if (index >= 0) {
                    if (sink != null && index > 0) sink.write(buffer, 0, index)
                    total += index
                    val after = index + delimiter.size
                    val rest = length - after
                    System.arraycopy(buffer, after, buffer, 0, rest)
                    length = rest
                    return total
                }

                // Keep a tail that may hold a boundary plus its two suffix bytes
                // (CRLF or "--") when the boundary is split across reads.
                val keep = delimiter.size + 1
                val safe = length - keep
                if (safe > 0) {
                    if (sink != null) sink.write(buffer, 0, safe)
                    total += safe
                    System.arraycopy(buffer, safe, buffer, 0, length - safe)
                    length -= safe
                }

                val before = length
                fill()
                if (length == before) {
                    throw MultipartParseException("The upload ended before the final boundary.")
                }
            }
        }

        private fun readByte(): Int {
            if (length == 0) fill()
            if (length == 0) return -1
            val value = buffer[0].toInt() and 0xFF
            System.arraycopy(buffer, 1, buffer, 0, length - 1)
            length--
            return value
        }

        private fun fill() {
            if (length + 16 * 1024 > buffer.size) {
                buffer = buffer.copyOf(maxOf(buffer.size * 2, length + 16 * 1024))
            }
            val read = source.read(buffer, length, buffer.size - length)
            if (read > 0) length += read
        }

        /**
         * Finds `CRLF--boundary` that is followed by CRLF (next part) or `--`
         * (last part). A longer token such as `--boundary4` is just file data.
         */
        private fun findDelimiter(): Int {
            val lastStart = length - delimiter.size
            var i = 0
            outer@ while (i <= lastStart) {
                var j = 0
                while (j < delimiter.size) {
                    if (buffer[i + j] != delimiter[j]) {
                        i++
                        continue@outer
                    }
                    j++
                }
                val suffix = i + delimiter.size
                if (suffix + 1 < length) {
                    val first = buffer[suffix].toInt() and 0xFF
                    val second = buffer[suffix + 1].toInt() and 0xFF
                    val nextPart = first == '\r'.code && second == '\n'.code
                    val lastPart = first == '-'.code && second == '-'.code
                    if (nextPart || lastPart) return i
                }
                i++
            }
            return -1
        }
    }
}

/** OutputStream that throws away bytes (used for non-file form fields). */
internal class NullOutputStream : OutputStream() {
    override fun write(b: Int) = Unit
    override fun write(b: ByteArray, off: Int, len: Int) = Unit
}

/** Request body reader that stops after Content-Length bytes. */
internal class BoundedInputStream(
    private val source: InputStream,
    private var remaining: Long,
) : InputStream() {
    override fun read(): Int {
        if (remaining <= 0) return -1
        val value = source.read()
        if (value >= 0) remaining--
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (remaining <= 0) return -1
        val want = minOf(len.toLong(), remaining).toInt()
        val read = source.read(b, off, want)
        if (read > 0) remaining -= read
        return read
    }
}

/** Decodes HTTP/1.1 chunked transfer encoding for request bodies. */
internal class ChunkedInputStream(private val source: InputStream) : InputStream() {
    private var chunkLeft = 0L
    private var finished = false
    private var firstChunk = true

    override fun read(): Int {
        if (!prepareChunk()) return -1
        val value = source.read()
        if (value < 0) throw IOException("Chunked upload ended too early.")
        chunkLeft--
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (!prepareChunk()) return -1
        val want = minOf(len.toLong(), chunkLeft).toInt()
        val read = source.read(b, off, want)
        if (read < 0) throw IOException("Chunked upload ended too early.")
        chunkLeft -= read
        return read
    }

    private fun prepareChunk(): Boolean {
        if (finished) return false
        if (chunkLeft > 0) return true

        // Every chunk body is followed by CRLF before the next chunk size.
        if (!firstChunk) {
            val endOfChunk = readAsciiLine()
            if (endOfChunk.isNotEmpty()) throw IOException("Chunk data is not valid.")
        }
        firstChunk = false

        val sizeLine = readAsciiLine()
        val sizeText = sizeLine.substringBefore(';').trim()
        val size = sizeText.toLongOrNull(16)
            ?: throw IOException("The chunk size is not valid.")
        if (size < 0) throw IOException("The chunk size is not valid.")
        if (size == 0L) {
            // Read trailer headers until the empty line.
            while (true) {
                val trailer = readAsciiLine()
                if (trailer.isEmpty()) break
            }
            finished = true
            return false
        }
        chunkLeft = size
        return true
    }

    private fun readAsciiLine(): String {
        val line = ByteArrayOutputStream()
        while (true) {
            val b = source.read()
            if (b < 0) throw IOException("Chunked upload ended too early.")
            if (b == '\n'.code) {
                val bytes = line.toByteArray()
                val size = if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) bytes.size - 1 else bytes.size
                return String(bytes, 0, size, StandardCharsets.US_ASCII)
            }
            if (line.size() > 4096) throw IOException("The chunk line is too long.")
            line.write(b)
        }
    }
}
