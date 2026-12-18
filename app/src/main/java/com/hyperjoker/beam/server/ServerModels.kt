package com.hyperjoker.beam.server

import com.hyperjoker.beam.core.FileKind
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** One saved file as shown on the phone web page. */
data class ServerFileInfo(
    val id: String,
    val name: String,
    val mimeType: String,
    val kind: FileKind,
    val sizeBytes: Long,
    val receivedAt: Long,
    val savedPath: String,
)

/**
 * Legacy multipart upload target. The server writes the file body into
 * [output], then calls [commit]. [commit] must save the file and tell the TV
 * app about it.
 */
interface UploadTarget {
    val output: OutputStream
    fun commit(): ServerFileInfo
    fun abort()
}

/** Result of POST /api/upload/start. */
data class ResumableStartRequest(
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val uploadId: String?,
)

/** State of a resumable upload, also used for GET /api/upload/status. */
data class ResumableInfo(
    val uploadId: String,
    val name: String,
    val offset: Long,
    val sizeBytes: Long,
    val chunkSize: Int,
    val speedBytesPerSecond: Double,
    val etaSeconds: Long?,
    val completed: ServerFileInfo? = null,
)

/** One active resumable upload. Chunk data goes into a temp file keyed by uploadId. */
interface ResumableUpload {
    val uploadId: String
    val name: String
    val mimeType: String
    val sizeBytes: Long
    val offset: Long
    val speedBytesPerSecond: Double
    val etaSeconds: Long?

    @Throws(IOException::class)
    fun writeChunk(offset: Long, input: InputStream, length: Long): Long

    @Throws(IOException::class)
    fun finish(): ServerFileInfo
}

/** Stream source for a shared file. [openStream] starts at the given byte offset. */
data class SharedFileData(
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val openStream: (Long) -> InputStream?,
)

/** Free-space and save-location facts for the phone page. */
data class BeamStatus(
    val freeBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val saveLocation: String = "app",
)

/** No room for a new upload or finish step. The session is kept for retry. */
class NoSpaceException(message: String) : IOException(message)

/** The disk filled while writing. [currentOffset] is the last byte safely on disk. */
class StorageFullException(val currentOffset: Long, message: String) : IOException(message)

/** Storage, history and content hooks used by the HTTP server. */
interface BeamApi {
    fun listFiles(): List<ServerFileInfo>

    fun findFile(id: String): ServerFileInfo? = listFiles().firstOrNull { it.id == id }

    fun openFileContent(id: String): SharedFileData? = null

    /** Legacy multipart upload. */
    fun openUpload(fileName: String, mimeType: String): UploadTarget =
        throw UnsupportedOperationException("Multipart upload is not available.")

    fun startResumable(request: ResumableStartRequest): ResumableInfo =
        throw UnsupportedOperationException("Resumable upload is not available.")

    fun getResumable(uploadId: String): ResumableUpload? = null

    fun getResumableStatus(uploadId: String): ResumableInfo? =
        getResumable(uploadId)?.let { upload ->
            ResumableInfo(
                uploadId = upload.uploadId,
                name = upload.name,
                offset = upload.offset,
                sizeBytes = upload.sizeBytes,
                chunkSize = DEFAULT_CHUNK_SIZE,
                speedBytesPerSecond = upload.speedBytesPerSecond,
                etaSeconds = upload.etaSeconds,
            )
        }

    fun abortResumable(uploadId: String) = Unit

    fun getStatus(): BeamStatus = BeamStatus()

    fun onNote(text: String) = Unit

    companion object {
        const val DEFAULT_CHUNK_SIZE: Int = 4 * 1024 * 1024
    }
}

/** Small web files bundled in the APK assets. */
interface WebAssets {
    fun read(name: String): ByteArray?
}

/**
 * An error that becomes a clear JSON reply. [extraFields] are raw JSON values,
 * for example `offset` to `12345`.
 */
class HttpError(
    val status: Int,
    message: String,
    val code: String? = null,
    val extraFields: Map<String, String> = emptyMap(),
) : Exception(message)
