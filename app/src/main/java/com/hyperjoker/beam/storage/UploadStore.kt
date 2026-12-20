package com.hyperjoker.beam.storage

import android.Manifest
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.hyperjoker.beam.core.ChunkInterruptedException
import com.hyperjoker.beam.core.ChunkOffsetMismatchException
import com.hyperjoker.beam.core.ChunkStorageFullException
import com.hyperjoker.beam.core.ChunkTooLargeException
import com.hyperjoker.beam.core.ChunkedUpload
import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.core.FileNames
import com.hyperjoker.beam.core.MimeTypes
import com.hyperjoker.beam.core.SpeedMeter
import com.hyperjoker.beam.core.StorageRules
import com.hyperjoker.beam.core.TimeText
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.data.FileRepository
import com.hyperjoker.beam.data.SettingsRepository
import com.hyperjoker.beam.data.StorageLocation
import com.hyperjoker.beam.server.BeamApi
import com.hyperjoker.beam.server.BeamStatus
import com.hyperjoker.beam.server.NoSpaceException
import com.hyperjoker.beam.server.ResumableInfo
import com.hyperjoker.beam.server.ResumableStartRequest
import com.hyperjoker.beam.server.ResumableUpload
import com.hyperjoker.beam.server.ServerFileInfo
import com.hyperjoker.beam.server.SharedFileData
import com.hyperjoker.beam.server.StorageFullException
import com.hyperjoker.beam.server.UploadTarget
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Live progress of one upload, sent to the TV UI and the phone page. */
data class UploadProgress(
    val uploadId: String,
    val name: String,
    val offset: Long,
    val sizeBytes: Long,
    val speedBytesPerSecond: Double,
    val etaSeconds: Long?,
    val active: Boolean,
    val completed: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Saves uploads and reports each saved file back to the app.
 *
 * - Public folders: MediaStore on Android 10+ (no permission), or the public
 *   folders with storage permission on Android 8 and 9.
 * - App folder: always available, never needs a permission.
 *
 * Every upload goes to a hidden temp file keyed by the upload id first. The
 * final file (or a finished MediaStore item) is created only after the last
 * byte arrived. A cut connection keeps the temp file so the phone can resume.
 */
class UploadStore(
    context: Context,
    private val repository: FileRepository,
    private val settings: SettingsRepository,
    private val onStored: (BeamFile) -> Unit,
    private val onProgress: (UploadProgress) -> Unit = {},
) : BeamApi {
    private val appContext = context.applicationContext
    private val resolver: ContentResolver
        get() = appContext.contentResolver

    private val nameLock = Any()
    private val reserved = HashSet<String>()

    private val sessionLock = Any()
    private val sessions = ConcurrentHashMap<String, ResumableSession>()
    private val completedUploads = ConcurrentHashMap<String, CompletedUpload>()

    override fun listFiles(): List<ServerFileInfo> =
        repository.snapshot().map { it.toServerInfo() }

    // --------------------------------------------------------- Shared files

    override fun openFileContent(id: String): SharedFileData? {
        val file = repository.snapshot().firstOrNull { it.id == id } ?: return null
        return sharedDataFor(file)
    }

    /** Streams any Beam file, including files picked from TV storage, by URI. */
    fun sharedDataFor(file: BeamFile): SharedFileData {
        val uri = Uri.parse(file.uri)
        return SharedFileData(
            name = file.name,
            mimeType = file.mimeType,
            sizeBytes = file.sizeBytes,
            openStream = { offset -> openUriStream(uri, offset) },
        )
    }

    private fun openUriStream(uri: Uri, offset: Long): InputStream? {
        if (offset < 0L) return null
        return try {
            if (uri.scheme == "file") {
                val path = uri.path ?: return null
                val file = File(path)
                if (!file.isFile) return null
                openFileStream(file, offset)
            } else {
                openContentStream(uri, offset)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun openFileStream(file: File, offset: Long): InputStream? {
        val first = FileInputStream(file)
        if (offset == 0L) return first
        val positioned = runCatching { first.channel.position(offset) }.isSuccess
        if (positioned) return first
        runCatching { first.close() }
        val second = FileInputStream(file)
        skipFully(second, offset)
        return second
    }

    private fun openContentStream(uri: Uri, offset: Long): InputStream? {
        val descriptor = resolver.openFileDescriptor(uri, "r") ?: return null
        val stream = ParcelFileDescriptor.AutoCloseInputStream(descriptor)
        if (offset == 0L) return stream
        val positioned = runCatching { stream.channel.position(offset) }.isSuccess
        if (positioned) return stream
        runCatching { stream.close() }
        val fallback = resolver.openInputStream(uri) ?: return null
        skipFully(fallback, offset)
        return fallback
    }

    private fun skipFully(stream: InputStream, offset: Long) {
        var left = offset
        val buffer = ByteArray(64 * 1024)
        while (left > 0L) {
            val want = minOf(buffer.size.toLong(), left).toInt()
            val read = runCatching { stream.read(buffer, 0, want) }.getOrDefault(-1)
            if (read <= 0) break
            left -= read
        }
    }

    // ----------------------------------------------------- Free space facts

    override fun getStatus(): BeamStatus {
        val path = try {
            Environment.getExternalStorageDirectory().absolutePath
        } catch (_: Exception) {
            appContext.filesDir.absolutePath
        }
        val stat = runCatching { StatFs(path) }.getOrNull()
        val free = runCatching { stat?.availableBytes ?: 0L }.getOrDefault(0L)
        val total = runCatching { stat?.totalBytes ?: 0L }.getOrDefault(0L)
        return BeamStatus(
            freeBytes = free.coerceAtLeast(0L),
            totalBytes = total.coerceAtLeast(0L),
            saveLocation = effectiveSaveLocationKey(),
        )
    }

    private fun effectiveSaveLocationKey(): String {
        val usePublic = settings.storageLocation == StorageLocation.PUBLIC &&
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q || hasLegacyStoragePermission())
        return if (usePublic) StorageLocation.PUBLIC.key else StorageLocation.APP.key
    }

    // ------------------------------------------------- Legacy multipart path

    override fun openUpload(fileName: String, mimeType: String): UploadTarget {
        val safeName = FileNames.sanitize(fileName)
        val normalizedMime = MimeTypes.normalize(mimeType, safeName)
        val kind = MimeTypes.kindOf(normalizedMime, safeName)

        if (settings.storageLocation == StorageLocation.PUBLIC) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return openMediaStore(safeName, normalizedMime, kind)
            }
            if (hasLegacyStoragePermission()) {
                return openLegacyPublic(safeName, normalizedMime, kind)
            }
            // No storage permission on Android 8/9: the app folder always works.
        }
        return openAppFolder(safeName, normalizedMime, kind)
    }

    private fun openAppFolder(safeName: String, mimeType: String, kind: FileKind): UploadTarget {
        val base = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        val subfolder = appSubfolder(kind)
        val folder = File(File(base, "Beam"), subfolder)
        return openFileTarget(folder, "App folder/Beam/$subfolder", safeName, mimeType, kind)
    }

    @Suppress("DEPRECATION")
    private fun openLegacyPublic(safeName: String, mimeType: String, kind: FileKind): UploadTarget {
        val publicFolder = Environment.getExternalStoragePublicDirectory(publicFolderName(kind))
        val folder = File(publicFolder, "Beam")
        return openFileTarget(folder, "${publicFolderName(kind)}/Beam", safeName, mimeType, kind)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun openMediaStore(safeName: String, mimeType: String, kind: FileKind): UploadTarget {
        val collection = collectionFor(kind)
        val relativeDir = relativeDirFor(kind)

        val (chosenName, reservationKey) = reservePublicName(collection, relativeDir, safeName)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, chosenName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$relativeDir/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            put(MediaStore.MediaColumns.DATE_ADDED, System.currentTimeMillis() / 1000L)
        }

        val uri = try {
            resolver.insert(collection, values)
        } catch (e: Exception) {
            release(reservationKey)
            throw IOException("Could not create the file on the TV.", e)
        } ?: run {
            release(reservationKey)
            throw IOException("Could not create the file on the TV.")
        }

        return try {
            MediaStoreUploadTarget(
                uri = uri,
                relativeDir = relativeDir,
                displayName = chosenName,
                mimeType = mimeType,
                kind = kind,
                reservationKey = reservationKey,
            )
        } catch (e: Exception) {
            release(reservationKey)
            runCatching { resolver.delete(uri, null, null) }
            throw if (e is IOException) e else IOException("Could not open the file on the TV.", e)
        }
    }

    private fun openFileTarget(
        folder: File,
        savedPrefix: String,
        safeName: String,
        mimeType: String,
        kind: FileKind,
    ): UploadTarget {
        if (!folder.exists() && !folder.mkdirs()) {
            throw IOException("Could not create the save folder on the TV.")
        }
        if (!folder.isDirectory) {
            throw IOException("The save folder is not available on the TV.")
        }

        val (chosenName, reservationKey) = reserveAppName(folder, safeName)
        val finalFile = File(folder, chosenName)
        val tempFile = File(folder, ".beam-${UUID.randomUUID()}.part")
        return try {
            FileUploadTarget(
                finalFile = finalFile,
                tempFile = tempFile,
                reservationKey = reservationKey,
                savedPrefix = savedPrefix,
                mimeType = mimeType,
                kind = kind,
            )
        } catch (e: Exception) {
            release(reservationKey)
            runCatching { tempFile.delete() }
            if (e is IOException) throw e else throw IOException(e.message ?: "Could not save the file.", e)
        }
    }

    // ---------------------------------------------------- Resumable uploads

    override fun startResumable(request: ResumableStartRequest): ResumableInfo {
        val safeName = FileNames.sanitize(request.name)
        val normalizedMime = MimeTypes.normalize(request.mimeType, safeName)
        val kind = MimeTypes.kindOf(normalizedMime, safeName)
        val requestedId = request.uploadId?.trim()?.takeIf { UPLOAD_ID_PATTERN.matches(it) }
        val now = System.currentTimeMillis()

        synchronized(sessionLock) {
            pruneExpiredLocked(now)

            if (requestedId != null) {
                val existing = sessions[requestedId]
                if (existing != null && existing.originalName == safeName && existing.sizeBytes == request.sizeBytes) {
                    existing.touch(now)
                    return existing.toInfo()
                }
                val done = completedUploads[requestedId]
                if (done != null && done.file.name == safeName && done.sizeBytes == request.sizeBytes) {
                    return done.toInfo()
                }
            }

            val uploadId = requestedId?.takeIf { !sessions.containsKey(it) && !completedUploads.containsKey(it) } ?: newUploadId()
            val plan = planTarget(kind)
            val required = StorageRules.requiredAdditionalBytes(
                totalBytes = request.sizeBytes,
                offset = 0L,
                needsFinalCopy = plan.mediaStore,
            )
            if (!hasRoomForLocked(required)) {
                throw NoSpaceException(noSpaceMessage(required, plan.mediaStore))
            }

            val tempFile: File
            if (plan.mediaStore) {
                val cacheBase = appContext.externalCacheDir ?: appContext.cacheDir
                val dir = File(cacheBase, UPLOAD_CACHE_DIR)
                if (!dir.exists() && !dir.mkdirs()) {
                    throw IOException("Could not create a temp folder on the TV. Check the free space.")
                }
                tempFile = File(dir, "$uploadId.part")
            } else {
                val folder = plan.folder
                    ?: throw IOException("The save folder is not available on the TV.")
                if (!folder.exists() && !folder.mkdirs()) {
                    throw IOException("Could not create the save folder on the TV. Check the save location in Settings.")
                }
                if (!folder.isDirectory) {
                    throw IOException("The save folder is not available on the TV. Check the save location in Settings.")
                }
                tempFile = File(folder, ".beam-upload-$uploadId.part")
            }

            if (tempFile.exists()) tempFile.delete()
            if (!tempFile.exists() && !tempFile.createNewFile() && !tempFile.exists()) {
                throw IOException("Could not create a temp file on the TV. Check the free space.")
            }

            val session = ResumableSession(
                uploadId = uploadId,
                originalName = safeName,
                mimeType = normalizedMime,
                kind = kind,
                sizeBytes = request.sizeBytes,
                tempFile = tempFile,
                plan = plan,
                createdAt = now,
            )
            sessions[uploadId] = session
            return session.toInfo()
        }
    }

    override fun getResumable(uploadId: String): ResumableUpload? {
        pruneExpired()
        return sessions[uploadId]
    }

    override fun getResumableStatus(uploadId: String): ResumableInfo? {
        synchronized(sessionLock) {
            pruneExpiredLocked(System.currentTimeMillis())
            sessions[uploadId]?.let { return it.toInfo() }
            completedUploads[uploadId]?.let { return it.toInfo() }
            return null
        }
    }

    override fun abortResumable(uploadId: String) {
        val session = synchronized(sessionLock) { sessions.remove(uploadId) }
        session?.abort()
        completedUploads.remove(uploadId)
    }

    private fun pruneExpired() {
        val now = System.currentTimeMillis()
        val expired = ArrayList<ResumableSession>()
        synchronized(sessionLock) {
            val iterator = sessions.entries.iterator()
            while (iterator.hasNext()) {
                val session = iterator.next().value
                if (now - session.lastActivity > SESSION_TIMEOUT_MS) {
                    iterator.remove()
                    expired += session
                }
            }
            val doneIterator = completedUploads.entries.iterator()
            while (doneIterator.hasNext()) {
                if (now - doneIterator.next().value.at > COMPLETED_RETENTION_MS) doneIterator.remove()
            }
        }
        expired.forEach { it.abort() }
    }

    /** Call only when no upload can be active, for example at app start. */
    private fun pruneExpiredLocked(now: Long) {
        val expired = ArrayList<ResumableSession>()
        val iterator = sessions.entries.iterator()
        while (iterator.hasNext()) {
            val session = iterator.next().value
            if (now - session.lastActivity > SESSION_TIMEOUT_MS) {
                iterator.remove()
                expired += session
            }
        }
        val doneIterator = completedUploads.entries.iterator()
        while (doneIterator.hasNext()) {
            if (now - doneIterator.next().value.at > COMPLETED_RETENTION_MS) doneIterator.remove()
        }
        // Deleting temp files is quick; notify after removing from the map.
        expired.forEach { it.abort() }
    }

    private fun newUploadId(): String {
        while (true) {
            val id = UUID.randomUUID().toString().replace("-", "")
            if (!sessions.containsKey(id) && !completedUploads.containsKey(id)) return id
        }
    }

    private fun hasRoomForLocked(requiredBytes: Long): Boolean {
        val free = getStatus().freeBytes
        var reservedByOthers = 0L
        for (session in sessions.values) {
            if (session.isFinishedOrAborted) continue
            reservedByOthers += StorageRules.requiredAdditionalBytes(
                totalBytes = session.sizeBytes,
                offset = session.offset,
                needsFinalCopy = session.plan.mediaStore,
            )
        }
        return StorageRules.canAccept(
            freeBytes = free,
            reservedByOtherSessions = reservedByOthers,
            requiredBytes = requiredBytes,
        )
    }

    private fun noSpaceMessage(requiredBytes: Long, needsCopy: Boolean): String {
        val status = getStatus()
        val freeText = "Only ${formatBytes(status.freeBytes)} free on the TV."
        if (requiredBytes <= 0L) {
            return "The TV is out of space. Free some space and try again."
        }
        val needText = if (needsCopy) {
            "This file needs about ${formatBytes(requiredBytes)} free (the file is saved to a public folder, so it needs room for the file twice while it finishes). $freeText Free some space, or choose the app folder in Settings."
        } else {
            "This file needs about ${formatBytes(requiredBytes)} free. $freeText Free some space and try again, or choose another save folder in Settings."
        }
        return needText
    }

    private fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            safe >= gb -> String.format(Locale.US, "%.1f GB", safe / gb)
            safe >= mb -> String.format(Locale.US, "%.1f MB", safe / mb)
            safe >= kb -> String.format(Locale.US, "%.1f KB", safe / kb)
            else -> "$safe bytes"
        }
    }

    /** Removes temp files left from an earlier app run. */
    fun cleanupLeftoverTemps() {
        runCatching {
            File(appContext.cacheDir, UPLOAD_CACHE_DIR).listFiles()
                ?.forEach { runCatching { it.delete() } }
        }
        runCatching {
            val externalCache = appContext.externalCacheDir ?: return@runCatching
            File(externalCache, UPLOAD_CACHE_DIR).listFiles()
                ?.forEach { runCatching { it.delete() } }
        }

        val folders = ArrayList<File>()
        val appBase = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        for (kind in FileKind.values()) {
            folders += File(File(appBase, "Beam"), appSubfolder(kind))
            @Suppress("DEPRECATION")
            runCatching {
                folders += File(Environment.getExternalStoragePublicDirectory(publicFolderName(kind)), "Beam")
            }
        }
        for (folder in folders) {
            runCatching {
                folder.listFiles()?.forEach { file ->
                    if (file.isFile && (file.name.startsWith(".beam-upload-") || file.name.startsWith(".beam-writing-") || file.name.startsWith(".beam-")) && file.name.endsWith(".part")) {
                        runCatching { file.delete() }
                    }
                }
            }
        }
    }

    private data class TargetPlan(
        val mediaStore: Boolean,
        val folder: File?,
        val savedPrefix: String?,
        val collection: Uri? = null,
        val relativeDir: String? = null,
    )

    private fun planTarget(kind: FileKind): TargetPlan {
        if (settings.storageLocation == StorageLocation.PUBLIC) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                return TargetPlan(
                    mediaStore = true,
                    folder = null,
                    savedPrefix = null,
                    collection = collectionFor(kind),
                    relativeDir = relativeDirFor(kind),
                )
            }
            if (hasLegacyStoragePermission()) {
                val publicFolderName = publicFolderName(kind)
                @Suppress("DEPRECATION")
                val folder = File(Environment.getExternalStoragePublicDirectory(publicFolderName), "Beam")
                return TargetPlan(
                    mediaStore = false,
                    folder = folder,
                    savedPrefix = "$publicFolderName/Beam",
                )
            }
            // No storage permission on Android 8/9: the app folder always works.
        }
        val base = appContext.getExternalFilesDir(null) ?: appContext.filesDir
        val subfolder = appSubfolder(kind)
        return TargetPlan(
            mediaStore = false,
            folder = File(File(base, "Beam"), subfolder),
            savedPrefix = "App folder/Beam/$subfolder",
        )
    }

    private data class CompletedUpload(
        val uploadId: String,
        val file: ServerFileInfo,
        val sizeBytes: Long,
        val at: Long,
    ) {
        fun toInfo(): ResumableInfo = ResumableInfo(
            uploadId = uploadId,
            name = file.name,
            offset = sizeBytes,
            sizeBytes = sizeBytes,
            chunkSize = BeamApi.DEFAULT_CHUNK_SIZE,
            speedBytesPerSecond = 0.0,
            etaSeconds = 0L,
            completed = file,
        )
    }

    private inner class ResumableSession(
        override val uploadId: String,
        val originalName: String,
        override val mimeType: String,
        val kind: FileKind,
        override val sizeBytes: Long,
        val tempFile: File,
        val plan: TargetPlan,
        createdAt: Long,
    ) : ResumableUpload {
        private val chunked = ChunkedUpload(uploadId, originalName, mimeType, sizeBytes, tempFile)
        private val meter = SpeedMeter()

        @Volatile
        var lastActivity: Long = createdAt
            private set

        @Volatile
        private var aborted = false

        @Volatile
        private var completedFile: ServerFileInfo? = null

        val isFinishedOrAborted: Boolean
            get() = aborted || completedFile != null

        override val name: String
            get() = originalName

        override val offset: Long
            get() = if (aborted) 0L else chunked.offset

        override val speedBytesPerSecond: Double
            get() = if (aborted) 0.0 else meter.speed()

        override val etaSeconds: Long?
            get() {
                if (aborted) return null
                val remaining = (sizeBytes - offset).coerceAtLeast(0L)
                return TimeText.etaSeconds(remaining, speedBytesPerSecond)
            }

        fun touch(now: Long = System.currentTimeMillis()) {
            lastActivity = now
        }

        fun toInfo(): ResumableInfo {
            val currentSpeed = speedBytesPerSecond
            return ResumableInfo(
                uploadId = uploadId,
                name = originalName,
                offset = offset,
                sizeBytes = sizeBytes,
                chunkSize = BeamApi.DEFAULT_CHUNK_SIZE,
                speedBytesPerSecond = currentSpeed,
                etaSeconds = TimeText.etaSeconds((sizeBytes - offset).coerceAtLeast(0L), currentSpeed),
            )
        }

        @Synchronized
        override fun writeChunk(offset: Long, input: InputStream, length: Long): Long {
            if (aborted) {
                throw ChunkInterruptedException(chunked.offset, "This upload was cancelled.")
            }
            val now = System.currentTimeMillis()
            val before = chunked.offset
            return try {
                val newOffset = chunked.writeChunk(offset, input, length)
                lastActivity = now
                meter.add(newOffset - before, now)
                notifyProgress()
                newOffset
            } catch (e: ChunkOffsetMismatchException) {
                lastActivity = now
                throw e
            } catch (e: ChunkTooLargeException) {
                lastActivity = now
                throw e
            } catch (e: ChunkStorageFullException) {
                lastActivity = now
                val written = chunked.offset - before
                if (written > 0) meter.add(written, now)
                notifyProgress(speedOverride = 0.0)
                throw e
            } catch (e: ChunkInterruptedException) {
                lastActivity = now
                val written = chunked.offset - before
                if (written > 0) meter.add(written, now)
                notifyProgress(speedOverride = 0.0)
                throw e
            }
        }

        @Synchronized
        override fun finish(): ServerFileInfo {
            completedFile?.let { return it }
            if (aborted) throw IOException("This upload was cancelled. Start the upload again.")
            val currentOffset = chunked.offset
            if (currentOffset != sizeBytes) {
                throw IllegalStateException("The file is not complete yet. Tap Resume to send the rest.")
            }
            lastActivity = System.currentTimeMillis()
            val saved = if (plan.mediaStore) finishToMediaStore() else finishToFile()
            val info = saved.toServerInfo()
            completedFile = info
            sessions.remove(uploadId, this)
            completedUploads[uploadId] = CompletedUpload(uploadId, info, sizeBytes, System.currentTimeMillis())
            onProgress(
                UploadProgress(
                    uploadId = uploadId,
                    name = originalName,
                    offset = sizeBytes,
                    sizeBytes = sizeBytes,
                    speedBytesPerSecond = 0.0,
                    etaSeconds = 0L,
                    active = false,
                    completed = true,
                ),
            )
            return info
        }

        private fun finishToFile(): BeamFile {
            val folder = plan.folder
                ?: throw IOException("The save folder is not available on the TV.")
            val savedPrefix = plan.savedPrefix ?: ""
            synchronized(nameLock) {
                if (!folder.exists() && !folder.mkdirs()) {
                    throw IOException("The TV could not create the save folder. Check the save location in Settings.")
                }
            }

            var pair = reserveAppName(folder, originalName)
            var attempts = 0
            while (File(folder, pair.first).exists() && attempts < 5) {
                release(pair.second)
                pair = reserveAppName(folder, originalName)
                attempts++
            }
            val chosenName = pair.first
            val reservationKey = pair.second
            val finalFile = File(folder, chosenName)
            val staging = File(folder, ".beam-writing-$uploadId.part")
            try {
                var renamed = tempFile.renameTo(finalFile)
                if (!renamed) {
                    try {
                        FileInputStream(tempFile).use { input ->
                            FileOutputStream(staging).use { output ->
                                copyWithBuffer(input, output)
                            }
                        }
                        renamed = staging.renameTo(finalFile)
                        if (!renamed) {
                            throw IOException("The TV could not finish saving the file.")
                        }
                        runCatching { tempFile.delete() }
                    } catch (e: IOException) {
                        runCatching { staging.delete() }
                        if (ChunkedUpload.isDiskFullMessage(e.message)) {
                            throw StorageFullException(sizeBytes, NO_SPACE_FINISH)
                        }
                        if (e is StorageFullException) throw e
                        throw IOException("The TV could not finish saving the file. Free some space and try again.", e)
                    }
                }
                // Only now, after the rename, does a file with the final name exist.
                val file = BeamFile(
                    id = UUID.randomUUID().toString(),
                    name = finalFile.name,
                    mimeType = mimeType,
                    kind = kind,
                    sizeBytes = sizeBytes,
                    receivedAt = System.currentTimeMillis(),
                    uri = Uri.fromFile(finalFile).toString(),
                    savedPath = "$savedPrefix/${finalFile.name}",
                )
                runCatching { onStored(file) }
                return file
            } finally {
                release(reservationKey)
            }
        }

        @RequiresApi(Build.VERSION_CODES.Q)
        private fun finishToMediaStore(): BeamFile {
            val collection = plan.collection
                ?: throw IOException("The public folder is not available on the TV.")
            val relativeDir = plan.relativeDir
                ?: throw IOException("The public folder is not available on the TV.")
            val (chosenName, reservationKey) = reservePublicName(collection, relativeDir, originalName)
            var uri: Uri? = null
            try {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, chosenName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "$relativeDir/")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                    put(MediaStore.MediaColumns.DATE_ADDED, System.currentTimeMillis() / 1000L)
                }
                uri = resolver.insert(collection, values)
                    ?: throw IOException("The TV could not create the file in the public folder.")
                val output = try {
                    resolver.openOutputStream(uri, "w")
                } catch (e: IOException) {
                    throw e
                } ?: throw IOException("The TV could not open the file in the public folder.")

                val copied = FileInputStream(tempFile).use { input ->
                    output.use { out ->
                        copyWithBuffer(input, out)
                    }
                }
                val doneValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                val updated = resolver.update(uri, doneValues, null, null)
                if (updated <= 0) throw IOException("The TV could not finish the file in the public folder.")
                runCatching { tempFile.delete() }

                val file = BeamFile(
                    id = UUID.randomUUID().toString(),
                    name = chosenName,
                    mimeType = mimeType,
                    kind = kind,
                    sizeBytes = copied,
                    receivedAt = System.currentTimeMillis(),
                    uri = uri.toString(),
                    savedPath = "$relativeDir/$chosenName",
                )
                runCatching { onStored(file) }
                return file
            } catch (e: Exception) {
                runCatching { uri?.let { resolver.delete(it, null, null) } }
                if (e is StorageFullException) throw e
                if (e is NoSpaceException) throw e
                val diskFull = ChunkedUpload.isDiskFullMessage(e.message) || e.cause?.message?.let { ChunkedUpload.isDiskFullMessage(it) } == true
                if (diskFull && e is IOException) {
                    throw StorageFullException(sizeBytes, NO_SPACE_FINISH)
                }
                if (e is IOException) {
                    throw IOException(
                        "The TV could not finish saving the file in the public folder. Free some space and try again, or choose the app folder in Settings.",
                        e,
                    )
                }
                throw IOException(
                    "The TV could not save the file in the public folder. Choose the app folder in Settings and try again.",
                    e,
                )
            } finally {
                release(reservationKey)
            }
        }

        @Synchronized
        fun abort() {
            if (aborted) return
            aborted = true
            runCatching { tempFile.delete() }
            sessions.remove(uploadId, this)
            onProgress(
                UploadProgress(
                    uploadId = uploadId,
                    name = originalName,
                    offset = 0L,
                    sizeBytes = sizeBytes,
                    speedBytesPerSecond = 0.0,
                    etaSeconds = null,
                    active = false,
                    completed = false,
                ),
            )
        }

        private fun notifyProgress(speedOverride: Double? = null) {
            val currentSpeed = speedOverride ?: speedBytesPerSecond
            val currentOffset = offset
            val remaining = (sizeBytes - currentOffset).coerceAtLeast(0L)
            onProgress(
                UploadProgress(
                    uploadId = uploadId,
                    name = originalName,
                    offset = currentOffset,
                    sizeBytes = sizeBytes,
                    speedBytesPerSecond = currentSpeed.coerceAtLeast(0.0),
                    etaSeconds = if (currentSpeed > 0.0) TimeText.etaSeconds(remaining, currentSpeed) else null,
                    active = true,
                    completed = false,
                ),
            )
        }
    }

    private fun copyWithBuffer(input: InputStream, output: OutputStream): Long {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) {
                output.write(buffer, 0, read)
                total += read
            }
        }
        output.flush()
        return total
    }

    // ------------------------------------------------------------ Names

    private fun reserveAppName(folder: File, safeName: String): Pair<String, String> {
        synchronized(nameLock) {
            val prefix = "file:${folder.absolutePath}/"
            val chosen = FileNames.uniqueName(safeName) { candidate ->
                val lower = candidate.lowercase(Locale.ROOT)
                File(folder, candidate).exists() || (prefix + lower) in reserved
            }
            val key = prefix + chosen.lowercase(Locale.ROOT)
            reserved += key
            return chosen to key
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun reservePublicName(
        collection: Uri,
        relativeDir: String,
        safeName: String,
    ): Pair<String, String> {
        synchronized(nameLock) {
            val prefix = "public:${collection}:$relativeDir/"
            val existing = HashSet<String>()

            for (file in repository.snapshot()) {
                if (file.savedPath.startsWith("$relativeDir/")) {
                    existing += file.name.lowercase(Locale.ROOT)
                }
            }

            // Also ask MediaStore, so names stay unique after Clear all or an app restart.
            runCatching {
                val projection = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME)
                val selection = "${MediaStore.MediaColumns.RELATIVE_PATH}=?"
                resolver.query(
                    collection,
                    projection,
                    selection,
                    arrayOf("$relativeDir/"),
                    null,
                )?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) {
                        while (cursor.moveToNext()) {
                            cursor.getString(nameIndex)?.let { existing += it.lowercase(Locale.ROOT) }
                        }
                    }
                }
            }

            val chosen = FileNames.uniqueName(safeName) { candidate ->
                val lower = candidate.lowercase(Locale.ROOT)
                lower in existing || (prefix + lower) in reserved
            }
            val key = prefix + chosen.lowercase(Locale.ROOT)
            reserved += key
            return chosen to key
        }
    }

    private fun release(reservationKey: String) {
        synchronized(nameLock) {
            reserved.remove(reservationKey)
        }
    }

    private fun hasLegacyStoragePermission(): Boolean =
        appContext.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED

    private fun publicFolderName(kind: FileKind): String = when (kind) {
        FileKind.IMAGE -> Environment.DIRECTORY_PICTURES
        FileKind.VIDEO -> Environment.DIRECTORY_MOVIES
        FileKind.FILE -> Environment.DIRECTORY_DOWNLOADS
    }

    private fun appSubfolder(kind: FileKind): String = when (kind) {
        FileKind.IMAGE -> "Images"
        FileKind.VIDEO -> "Videos"
        FileKind.FILE -> "Files"
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun collectionFor(kind: FileKind): Uri = when (kind) {
        FileKind.IMAGE -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        FileKind.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        FileKind.FILE -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun relativeDirFor(kind: FileKind): String = when (kind) {
        FileKind.IMAGE -> "${Environment.DIRECTORY_PICTURES}/Beam"
        FileKind.VIDEO -> "${Environment.DIRECTORY_MOVIES}/Beam"
        FileKind.FILE -> "${Environment.DIRECTORY_DOWNLOADS}/Beam"
    }

    // -------------------------------------------- Legacy upload targets

    private inner class FileUploadTarget(
        private val finalFile: File,
        private val tempFile: File,
        private val reservationKey: String,
        private val savedPrefix: String,
        private val mimeType: String,
        private val kind: FileKind,
    ) : UploadTarget {
        private val fileStream = FileOutputStream(tempFile)
        private val counter = CountingOutputStream(fileStream)
        private var renamed = false

        override val output: OutputStream = counter

        override fun commit(): ServerFileInfo {
            try {
                fileStream.close()
                if (finalFile.exists() || !tempFile.renameTo(finalFile)) {
                    throw IOException("Could not finish the file on the TV.")
                }
                renamed = true
                val file = BeamFile(
                    id = UUID.randomUUID().toString(),
                    name = finalFile.name,
                    mimeType = mimeType,
                    kind = kind,
                    sizeBytes = counter.count,
                    receivedAt = System.currentTimeMillis(),
                    uri = Uri.fromFile(finalFile).toString(),
                    savedPath = "$savedPrefix/${finalFile.name}",
                )
                onStored(file)
                return file.toServerInfo()
            } catch (e: Exception) {
                runCatching { fileStream.close() }
                runCatching { tempFile.delete() }
                if (renamed) runCatching { finalFile.delete() }
                throw if (e is IOException) e else IOException(e.message ?: "Could not save the file.", e)
            } finally {
                release(reservationKey)
            }
        }

        override fun abort() {
            runCatching { fileStream.close() }
            runCatching { tempFile.delete() }
            if (renamed) runCatching { finalFile.delete() }
            release(reservationKey)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private inner class MediaStoreUploadTarget(
        private val uri: Uri,
        private val relativeDir: String,
        private val displayName: String,
        private val mimeType: String,
        private val kind: FileKind,
        private val reservationKey: String,
    ) : UploadTarget {
        private val stream: OutputStream = resolver.openOutputStream(uri, "w")
            ?: throw IOException("Could not open the file on the TV.")
        private val counter = CountingOutputStream(stream)

        override val output: OutputStream = counter

        override fun commit(): ServerFileInfo {
            try {
                stream.close()
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                val updated = resolver.update(uri, values, null, null)
                if (updated <= 0) throw IOException("Could not finish the file on the TV.")

                val file = BeamFile(
                    id = UUID.randomUUID().toString(),
                    name = displayName,
                    mimeType = mimeType,
                    kind = kind,
                    sizeBytes = counter.count,
                    receivedAt = System.currentTimeMillis(),
                    uri = uri.toString(),
                    savedPath = "$relativeDir/$displayName",
                )
                onStored(file)
                return file.toServerInfo()
            } catch (e: Exception) {
                runCatching { stream.close() }
                runCatching { resolver.delete(uri, null, null) }
                throw if (e is IOException) e else IOException(e.message ?: "Could not save the file.", e)
            } finally {
                release(reservationKey)
            }
        }

        override fun abort() {
            runCatching { stream.close() }
            runCatching { resolver.delete(uri, null, null) }
            release(reservationKey)
        }
    }

    companion object {
        private const val UPLOAD_CACHE_DIR = "beam_uploads"
        private const val SESSION_TIMEOUT_MS = 24L * 60L * 60L * 1000L
        private const val COMPLETED_RETENTION_MS = 30L * 60L * 1000L
        private const val NO_SPACE_FINISH =
            "The TV is out of space and could not finish saving the file. Free some space and tap Resume, or choose another save folder in Settings."
        private val UPLOAD_ID_PATTERN = Regex("^[A-Za-z0-9_-]{8,64}$")
    }
}

private class CountingOutputStream(private val target: OutputStream) : OutputStream() {
    var count: Long = 0L
        private set

    override fun write(byte: Int) {
        target.write(byte)
        count++
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        target.write(buffer, offset, length)
        count += length
    }

    override fun flush() = target.flush()
    override fun close() = target.close()
}
