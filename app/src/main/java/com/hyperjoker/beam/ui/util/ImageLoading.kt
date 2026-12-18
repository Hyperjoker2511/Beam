package com.hyperjoker.beam.ui.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.data.BeamFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * In-memory picture cache. It keeps only decoded, down-scaled bitmaps, so a
 * 4K photo never sits in memory at full size.
 */
private object ImageCache {
    private val cache = object : LruCache<String, ImageBitmap>(cacheSizeBytes()) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }

    private fun cacheSizeBytes(): Int {
        val maxMemory = Runtime.getRuntime().maxMemory()
        return min(maxMemory / 6, 72L * 1024 * 1024).toInt().coerceAtLeast(8 * 1024 * 1024)
    }

    fun get(key: String): ImageBitmap? = cache.get(key)
    fun put(key: String, bitmap: ImageBitmap) {
        cache.put(key, bitmap)
    }
}

private fun thumbKey(file: BeamFile) = "thumb:${file.id}"
private fun fullKey(file: BeamFile) = "full:${file.id}"

@Composable
fun rememberThumbnail(file: BeamFile): State<ImageBitmap?> {
    val context = LocalContext.current
    return produceState<ImageBitmap?>(
        initialValue = ImageCache.get(thumbKey(file)),
        key1 = file.id,
        key2 = file.uri,
    ) {
        if (value == null) {
            value = loadThumbnail(context, file)
        }
    }
}

sealed interface ImageLoadState {
    data object Loading : ImageLoadState
    data class Ready(val bitmap: ImageBitmap) : ImageLoadState
    data object Failed : ImageLoadState
}

@Composable
fun rememberFullImageState(file: BeamFile): State<ImageLoadState> {
    val context = LocalContext.current
    return produceState<ImageLoadState>(
        initialValue = ImageCache.get(fullKey(file))
            ?.let { ImageLoadState.Ready(it) }
            ?: ImageLoadState.Loading,
        key1 = file.id,
        key2 = file.uri,
    ) {
        if (value is ImageLoadState.Loading) {
            val bitmap = loadFullImage(context, file)
            value = if (bitmap != null) ImageLoadState.Ready(bitmap) else ImageLoadState.Failed
        }
    }
}

private suspend fun loadThumbnail(context: Context, file: BeamFile): ImageBitmap? {
    val key = thumbKey(file)
    ImageCache.get(key)?.let { return it }
    val loaded = withContext(Dispatchers.IO) {
        when (file.kind) {
            FileKind.IMAGE -> decodeImage(context, file.uri, THUMB_WIDTH, THUMB_HEIGHT)
            FileKind.VIDEO -> decodeVideoFrame(context, file.uri, THUMB_WIDTH, THUMB_HEIGHT)
            FileKind.FILE -> null
        }
    }
    if (loaded != null) ImageCache.put(key, loaded)
    return loaded
}

private suspend fun loadFullImage(context: Context, file: BeamFile): ImageBitmap? {
    val key = fullKey(file)
    ImageCache.get(key)?.let { return it }
    val loaded = withContext(Dispatchers.IO) {
        decodeImage(context, file.uri, FULL_WIDTH, FULL_HEIGHT)
    }
    if (loaded != null) ImageCache.put(key, loaded)
    return loaded
}

private fun decodeImage(context: Context, uriString: String, reqWidth: Int, reqHeight: Int): ImageBitmap? {
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(context, uri, reqWidth, reqHeight)
        } else {
            decodeWithBitmapFactory(context, uri, reqWidth, reqHeight)
        }
    } catch (_: Throwable) {
        null
    }
}

private fun decodeWithImageDecoder(
    context: Context,
    uri: Uri,
    reqWidth: Int,
    reqHeight: Int,
): ImageBitmap? {
    val source = if (uri.scheme == "file") {
        val path = uri.path ?: return null
        ImageDecoder.createSource(File(path))
    } else {
        ImageDecoder.createSource(context.contentResolver, uri)
    }
    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.isMutableRequired = false
        val width = info.size.width
        val height = info.size.height
        if (width > 0 && height > 0) {
            val scale = min(reqWidth.toFloat() / width, reqHeight.toFloat() / height).coerceAtMost(1f)
            if (scale < 1f) {
                decoder.setTargetSize(
                    max(1, (width * scale).roundToInt()),
                    max(1, (height * scale).roundToInt()),
                )
            }
        }
    }
    return bitmap.asImageBitmap()
}

private fun decodeWithBitmapFactory(
    context: Context,
    uri: Uri,
    reqWidth: Int,
    reqHeight: Int,
): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return null
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val options = BitmapFactory.Options().apply {
        inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
    }
    return openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, options) }?.asImageBitmap()
}

private fun openStream(context: Context, uri: Uri): InputStream? {
    return runCatching {
        if (uri.scheme == "file") {
            FileInputStream(uri.path ?: return null)
        } else {
            context.contentResolver.openInputStream(uri)
        }
    }.getOrNull()
}

private fun calculateInSampleSize(width: Int, height: Int, reqWidth: Int, reqHeight: Int): Int {
    var sample = 1
    if (height > reqHeight || width > reqWidth) {
        val halfHeight = height / 2
        val halfWidth = width / 2
        while (halfHeight / sample >= reqHeight && halfWidth / sample >= reqWidth) {
            sample *= 2
        }
    }
    return sample
}

private fun decodeVideoFrame(
    context: Context,
    uriString: String,
    reqWidth: Int,
    reqHeight: Int,
): ImageBitmap? {
    val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
    val retriever = MediaMetadataRetriever()
    return try {
        if (uri.scheme == "file") {
            retriever.setDataSource(uri.path)
        } else {
            retriever.setDataSource(context, uri)
        }
        val frame = frameAt(retriever, 1_000_000L, reqWidth, reqHeight)
            ?: frameAt(retriever, 0L, reqWidth, reqHeight)
        frame?.asImageBitmap()
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

private fun frameAt(
    retriever: MediaMetadataRetriever,
    timeUs: Long,
    reqWidth: Int,
    reqHeight: Int,
): Bitmap? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        return retriever.getScaledFrameAtTime(
            timeUs,
            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
            reqWidth,
            reqHeight,
        )
    }
    val full = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
    val scale = min(reqWidth.toFloat() / full.width, reqHeight.toFloat() / full.height).coerceAtMost(1f)
    if (scale >= 1f) return full
    return Bitmap.createScaledBitmap(
        full,
        max(1, (full.width * scale).roundToInt()),
        max(1, (full.height * scale).roundToInt()),
        true,
    )
}

private const val THUMB_WIDTH = 560
private const val THUMB_HEIGHT = 360
private const val FULL_WIDTH = 2560
private const val FULL_HEIGHT = 1600
