package com.hyperjoker.beam.core

import java.util.Locale

/** MIME type rules shared by the web page, the upload store and the server. */
object MimeTypes {
    const val OCTET_STREAM = "application/octet-stream"

    private val imageExtensions = setOf(
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "tif", "tiff",
    )

    private val videoExtensions = setOf(
        "mp4", "m4v", "mov", "mkv", "webm", "avi", "3gp", "3g2", "ts", "m2ts", "mts",
        "mpg", "mpeg", "flv", "wmv", "ogv",
    )

    private val extensionMime = mapOf(
        // Images
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "bmp" to "image/bmp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "avif" to "image/avif",
        "tif" to "image/tiff",
        "tiff" to "image/tiff",
        // Video
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "mov" to "video/quicktime",
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "avi" to "video/x-msvideo",
        "3gp" to "video/3gpp",
        "3g2" to "video/3gpp2",
        "ts" to "video/mp2t",
        "m2ts" to "video/mp2t",
        "mts" to "video/mp2t",
        "mpg" to "video/mpeg",
        "mpeg" to "video/mpeg",
        "flv" to "video/x-flv",
        "wmv" to "video/x-ms-wmv",
        "ogv" to "video/ogg",
        // Audio (saved with other files)
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "oga" to "audio/ogg",
        "opus" to "audio/opus",
        "flac" to "audio/flac",
        // Documents and other files
        "pdf" to "application/pdf",
        "txt" to "text/plain",
        "md" to "text/markdown",
        "csv" to "text/csv",
        "json" to "application/json",
        "xml" to "application/xml",
        "zip" to "application/zip",
        "rar" to "application/vnd.rar",
        "7z" to "application/x-7z-compressed",
        "gz" to "application/gzip",
        "tar" to "application/x-tar",
        "apk" to "application/vnd.android.package-archive",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    )

    private val mimePattern = Regex("^[a-z0-9][a-z0-9!#$&^_.+-]*/[a-z0-9][a-z0-9!#$&^_.+-]*$")

    fun fromFileName(fileName: String): String =
        extensionMime[FileNames.extensionOf(fileName)] ?: OCTET_STREAM

    /**
     * Uses the browser value when it is a real type. Falls back to the file
     * extension when the browser sends nothing useful.
     */
    fun normalize(provided: String?, fileName: String): String {
        val candidate = provided
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        val fromExtension = fromFileName(fileName)
        if (!isValid(candidate)) return fromExtension
        if (fromExtension != OCTET_STREAM && isGeneric(candidate)) return fromExtension
        return candidate
    }

    fun kindOf(mimeType: String, fileName: String): FileKind {
        val mime = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
        if (mime == "image/svg+xml") return FileKind.FILE
        if (mime.startsWith("image/")) return FileKind.IMAGE
        if (mime.startsWith("video/")) return FileKind.VIDEO
        val extension = FileNames.extensionOf(fileName)
        return when {
            extension in imageExtensions -> FileKind.IMAGE
            extension in videoExtensions -> FileKind.VIDEO
            else -> FileKind.FILE
        }
    }

    fun isValid(mimeType: String): Boolean = mimePattern.matches(mimeType)

    private fun isGeneric(mimeType: String): Boolean =
        mimeType == OCTET_STREAM ||
            mimeType == "binary/octet-stream" ||
            mimeType == "application/unknown" ||
            mimeType == "application/binary"
}
