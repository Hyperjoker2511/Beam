package com.hyperjoker.beam.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.math.min

/** The requested offset is not the current end of the temp file. */
class ChunkOffsetMismatchException(val currentOffset: Long) :
    IOException("The upload position is out of date. Current position: $currentOffset")

/** A piece would make the file larger than the size announced at start. */
class ChunkTooLargeException(val currentOffset: Long, message: String) : IOException(message)

/** The phone stopped sending before the piece was complete. The temp file is kept. */
class ChunkInterruptedException(
    val currentOffset: Long,
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/** The TV disk is full. Bytes already written are kept for resume. */
class ChunkStorageFullException(
    val currentOffset: Long,
    message: String = "The TV is out of space. Free some space and tap Resume.",
    cause: Throwable? = null,
) : IOException(message, cause)

/**
 * Resumable writer for one temp file.
 *
 * - The temp file is keyed by the upload id (the caller puts the id in the file name).
 * - [offset] is always the real number of bytes on disk, so a new instance can
 *   continue a file after a page reload or a dropped Wi-Fi link.
 * - Data is copied in 64 KB chunks. No whole file or chunk is held in memory.
 * - The final file is never created here. The caller renames the temp file only
 *   after the last byte is written.
 */
class ChunkedUpload(
    val uploadId: String,
    val fileName: String,
    val mimeType: String,
    val expectedSize: Long,
    val tempFile: File,
    private val bufferSize: Int = 64 * 1024,
) {
    init {
        require(uploadId.isNotBlank()) { "uploadId is empty" }
        require(expectedSize >= 0L) { "expectedSize is negative" }
    }

    /** Bytes already saved on the TV. This is read from the disk, not from memory. */
    val offset: Long
        get() = persistedOffset()

    /** Bytes the session still expects. */
    val remaining: Long
        get() = (expectedSize - offset).coerceAtLeast(0L)

    /**
     * Appends exactly [length] bytes from [input] at [requestedOffset].
     * Returns the new offset.
     */
    @Synchronized
    @Throws(IOException::class)
    fun writeChunk(requestedOffset: Long, input: InputStream, length: Long): Long {
        val current = persistedOffset()
        if (requestedOffset != current) {
            throw ChunkOffsetMismatchException(current)
        }
        if (length < 0L) {
            throw ChunkTooLargeException(current, "The upload piece has no size.")
        }
        if (length == 0L) return current
        if (current + length > expectedSize) {
            throw ChunkTooLargeException(current, "This upload piece is larger than the file.")
        }

        var written = 0L
        val buffer = ByteArray(bufferSize.coerceAtLeast(1024))
        try {
            tempFile.parentFile?.mkdirs()
            FileOutputStream(tempFile, true).use { output ->
                while (written < length) {
                    val want = min(buffer.size.toLong(), length - written).toInt()
                    val read = input.read(buffer, 0, want)
                    if (read < 0) {
                        throw ChunkInterruptedException(
                            persistedOffset(),
                            "The upload stopped early. Tap Resume to continue.",
                        )
                    }
                    if (read == 0) continue
                    output.write(buffer, 0, read)
                    written += read
                }
                output.flush()
            }
            return persistedOffset()
        } catch (e: ChunkInterruptedException) {
            throw ChunkInterruptedException(persistedOffset(), e.message ?: "The upload stopped early.", e)
        } catch (e: IOException) {
            val now = persistedOffset()
            if (isDiskFullMessage(e.message)) {
                throw ChunkStorageFullException(now, cause = e)
            }
            throw ChunkInterruptedException(now, "The upload stopped early. Tap Resume to continue.", e)
        }
    }

    fun deleteTemp() {
        runCatching { tempFile.delete() }
    }

    private fun persistedOffset(): Long {
        if (!tempFile.exists()) return 0L
        return tempFile.length().coerceIn(0L, expectedSize)
    }

    companion object {
        fun isDiskFullMessage(message: String?): Boolean {
            val text = message.orEmpty()
            return text.contains("ENOSPC", ignoreCase = true) ||
                text.contains("No space left", ignoreCase = true) ||
                text.contains("disk full", ignoreCase = true) ||
                text.contains("Quota exceeded", ignoreCase = true)
        }
    }
}
