package com.hyperjoker.beam.storage

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.core.MimeTypes
import com.hyperjoker.beam.data.BeamFile
import java.io.File
import java.util.Locale
import java.util.UUID

/** Sort choices for the TV file browser. */
enum class TvSort(val label: String) {
    NAME("Name"),
    DATE("Date"),
    SIZE("Size");

    fun next(): TvSort = entries[(ordinal + 1) % entries.size]
}

/**
 * Last folder and sort used in the TV file browser. It lives only in memory,
 * so the browser reopens where the owner left it while the app is open.
 */
object TvBrowserMemory {
    var volumeId: String? = null
    var relativePath: String = ""
    var sort: TvSort = TvSort.NAME
}

/** One storage place on the TV: internal storage, a USB drive or an SD card. */
data class TvVolume(
    val id: String,
    val name: String,
    val rootPath: String,
    val primary: Boolean,
    val removable: Boolean,
    val freeBytes: Long,
    val totalBytes: Long,
)

/** One folder or file shown in the TV file browser. */
data class TvFolderEntry(
    val path: String,
    val name: String,
    val isFolder: Boolean,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val mimeType: String,
    val kind: FileKind,
)

/** Result of reading one folder. An error carries a clear message for the TV. */
data class TvDirectoryResult(
    val entries: List<TvFolderEntry> = emptyList(),
    val errorTitle: String? = null,
    val errorMessage: String? = null,
)

/** Lists mounted TV storage places with real drive names and free space. */
fun listTvVolumes(context: Context): List<TvVolume> {
    val manager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager ?: return emptyList()
    val volumes = runCatching { manager.storageVolumes }.getOrNull().orEmpty()
    val found = LinkedHashMap<String, TvVolume>()

    for (volume in volumes) {
        val state = runCatching { volume.state }.getOrNull()
        if (state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY) continue
        val directory = volumeDirectory(context, volume) ?: continue
        if (!directory.exists()) continue
        val path = runCatching { directory.canonicalPath }.getOrDefault(directory.absolutePath)
        if (found.containsKey(path)) continue

        val primary = runCatching { volume.isPrimary }.getOrDefault(false)
        val removable = runCatching { volume.isRemovable }.getOrDefault(false)
        val description = runCatching { volume.getDescription(context) }.getOrNull()?.trim().orEmpty()
        val name = when {
            primary -> "Internal storage"
            description.isNotEmpty() -> description
            removable -> "USB drive"
            else -> "Storage"
        }
        val stat = runCatching { StatFs(path) }.getOrNull()
        val free = runCatching { stat?.availableBytes ?: 0L }.getOrDefault(0L).coerceAtLeast(0L)
        val total = runCatching { stat?.totalBytes ?: 0L }.getOrDefault(0L).coerceAtLeast(0L)
        found[path] = TvVolume(
            id = path,
            name = name,
            rootPath = path,
            primary = primary,
            removable = removable,
            freeBytes = free,
            totalBytes = total,
        )
    }

    return found.values.sortedWith(
        compareBy<TvVolume> { if (it.primary) 0 else 1 }
            .thenBy { it.name.lowercase(Locale.ROOT) },
    )
}

@Suppress("DEPRECATION")
private fun volumeDirectory(context: Context, volume: StorageVolume): File? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val directory = runCatching { volume.directory }.getOrNull()
        if (directory != null) return directory
    }
    val viaMethod = runCatching {
        volume.javaClass.getMethod("getPath").invoke(volume) as? String
    }.getOrNull()
    if (!viaMethod.isNullOrBlank()) return File(viaMethod)
    val viaField = runCatching {
        val field = volume.javaClass.getDeclaredField("mPath")
        field.isAccessible = true
        field.get(volume) as? String
    }.getOrNull()
    if (!viaField.isNullOrBlank()) return File(viaField)

    val primary = runCatching { volume.isPrimary }.getOrDefault(false)
    if (primary) return Environment.getExternalStorageDirectory()
    val uuid = runCatching { volume.uuid }.getOrNull()
    if (uuid != null) {
        val dirs = context.getExternalFilesDirs(null)
        dirs.firstOrNull { it != null && it.absolutePath.contains(uuid, ignoreCase = true) }?.let { return it }
    }
    return null
}

/** Reads one folder without loading file bytes into memory. */
fun listTvDirectory(directory: File): TvDirectoryResult {
    if (!directory.exists()) {
        return TvDirectoryResult(
            errorTitle = "Folder not found",
            errorMessage = "This folder is no longer on the TV. It may be on a drive that was removed.",
        )
    }
    if (!directory.isDirectory) {
        return TvDirectoryResult(
            errorTitle = "Not a folder",
            errorMessage = "This place is not a folder. Pick another storage place.",
        )
    }
    if (!directory.canRead()) {
        return TvDirectoryResult(
            errorTitle = "Folder cannot be read",
            errorMessage = "Beam cannot read this folder. Check the drive, or allow storage access for Beam.",
        )
    }
    val files = runCatching { directory.listFiles() }.getOrNull()
        ?: return TvDirectoryResult(
            errorTitle = "Folder cannot be read",
            errorMessage = "Beam cannot read this folder. Check the drive, or allow storage access for Beam.",
        )
    val entries = files.asSequence()
        .filter { !it.name.startsWith(".") }
        .map { file ->
            val isFolder = runCatching { file.isDirectory }.getOrDefault(false)
            val size = if (isFolder) 0L else runCatching { file.length() }.getOrDefault(0L).coerceAtLeast(0L)
            val modified = runCatching { file.lastModified() }.getOrDefault(0L).coerceAtLeast(0L)
            val mime = if (isFolder) "" else MimeTypes.fromFileName(file.name)
            TvFolderEntry(
                path = file.absolutePath,
                name = file.name,
                isFolder = isFolder,
                sizeBytes = size,
                modifiedAt = modified,
                mimeType = mime,
                kind = if (isFolder) FileKind.FILE else MimeTypes.kindOf(mime, file.name),
            )
        }
        .toList()
    return TvDirectoryResult(entries = entries)
}

/** Folders stay first. Files use the chosen sort. */
fun sortTvEntries(entries: List<TvFolderEntry>, sort: TvSort): List<TvFolderEntry> {
    val folders = entries.filter { it.isFolder }.sortedBy { it.name.lowercase(Locale.ROOT) }
    val files = entries.filterNot { it.isFolder }
    val sortedFiles = when (sort) {
        TvSort.NAME -> files.sortedBy { it.name.lowercase(Locale.ROOT) }
        TvSort.DATE -> files.sortedWith(
            compareByDescending<TvFolderEntry> { it.modifiedAt }
                .thenBy { it.name.lowercase(Locale.ROOT) },
        )
        TvSort.SIZE -> files.sortedWith(
            compareByDescending<TvFolderEntry> { it.sizeBytes }
                .thenBy { it.name.lowercase(Locale.ROOT) },
        )
    }
    return folders + sortedFiles
}

fun resolveTvFolder(rootPath: String, relativePath: String): File {
    val root = File(rootPath)
    if (relativePath.isBlank()) return root
    val candidate = File(root, relativePath)
    return try {
        val rootCanonical = root.canonicalPath
        val candidateCanonical = candidate.canonicalPath
        if (candidateCanonical == rootCanonical ||
            candidateCanonical.startsWith(rootCanonical.trimEnd(File.separatorChar) + File.separatorChar)
        ) {
            candidate
        } else {
            root
        }
    } catch (_: Exception) {
        root
    }
}

fun joinTvPath(parent: String, child: String): String =
    if (parent.isBlank()) child else "$parent/$child"

fun parentTvPath(current: String): String = current.substringBeforeLast('/', "")

fun tvBreadcrumb(volumeName: String, relativePath: String): String = buildString {
    append(volumeName)
    relativePath.split('/').filter { it.isNotBlank() }.forEach { part ->
        append("  \u203a  ")
        append(part)
    }
}

/** Turns a TV file into a normal BeamFile. Only the address is kept, not bytes. */
fun TvFolderEntry.toBeamFile(volume: TvVolume, folderRelativePath: String): BeamFile {
    val uri = Uri.fromFile(File(path)).toString()
    val id = "tv-" + UUID.nameUUIDFromBytes(path.toByteArray(Charsets.UTF_8)).toString()
    val folder = folderRelativePath.trim('/')
    val saved = if (folder.isEmpty()) "${volume.name}/$name" else "${volume.name}/$folder/$name"
    val mime = mimeType.ifBlank { MimeTypes.fromFileName(name) }
    return BeamFile(
        id = id,
        name = name,
        mimeType = mime,
        kind = MimeTypes.kindOf(mime, name),
        sizeBytes = sizeBytes,
        receivedAt = modifiedAt,
        uri = uri,
        savedPath = saved,
        sourceIp = "tv",
    )
}

/** Runtime read permissions that this Android version needs for TV files. */
fun missingTvStoragePermissions(context: Context): List<String> {
    val needed = ArrayList<String>()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        listOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO,
        ).forEach { permission ->
            if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                needed += permission
            }
        }
    } else if (context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
        needed += Manifest.permission.READ_EXTERNAL_STORAGE
    }
    return needed
}
