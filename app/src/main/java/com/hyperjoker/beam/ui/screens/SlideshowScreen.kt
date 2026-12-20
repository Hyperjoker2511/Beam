package com.hyperjoker.beam.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.ui.components.BeamChipButton
import com.hyperjoker.beam.ui.components.BeamEmptyState
import com.hyperjoker.beam.ui.components.BeamSpinner
import com.hyperjoker.beam.ui.components.BeamSurface
import com.hyperjoker.beam.ui.components.KeepScreenOn
import com.hyperjoker.beam.ui.components.ScreenHeader
import com.hyperjoker.beam.ui.util.ImageLoadState
import com.hyperjoker.beam.ui.util.rememberFullImageState
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** All photos that sit in the same saved folder as [anchor], in saved order. */
fun imagesInSameFolder(files: List<BeamFile>, anchor: BeamFile): List<BeamFile> {
    if (anchor.kind != FileKind.IMAGE) return emptyList()
    val folder = anchor.savedPath.substringBeforeLast('/', "")
    return files.filter { it.kind == FileKind.IMAGE && it.savedPath.substringBeforeLast('/', "") == folder }
}

/**
 * Slideshow for a folder of photos. It advances every 4 seconds, Left/Right
 * change the photo by hand, and OK pauses or resumes. TV controls fade out
 * and come back on any remote key press.
 */
@Composable
fun SlideshowScreen(
    images: List<BeamFile>,
    startIndex: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KeepScreenOn()
    val photos = remember(images) { images.filter { it.kind == FileKind.IMAGE } }
    if (photos.isEmpty()) {
        EmptyPhotoScreen(
            title = "No photos to show",
            message = "This folder has no photos Beam can show. Go back to the Inbox and pick a photo.",
            onBack = onBack,
            modifier = modifier,
        )
        return
    }

    var index by remember { mutableStateOf(startIndex.coerceIn(0, photos.lastIndex)) }
    var paused by remember { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }
    var controlsVisible by remember { mutableStateOf(true) }
    var activity by remember { mutableStateOf(0) }
    var rootFocused by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(160)
        runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(index, paused, photos.size) {
        if (!paused && photos.size > 1) {
            delay(SLIDESHOW_STEP_MS)
            index = (index + 1) % photos.size
        }
    }
    // Auto-hide the TV overlay. Focus returns to the root first, so the next
    // remote key still reaches the slideshow.
    LaunchedEffect(controlsVisible, activity) {
        if (!controlsVisible) return@LaunchedEffect
        delay(CONTROLS_HIDE_MS)
        runCatching { rootFocus.requestFocus() }
        controlsVisible = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .onFocusChanged { rootFocused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                controlsVisible = true
                activity += 1
                // When a button has focus, let the button handle OK and
                // D-pad moves. When the slideshow root has focus, handle keys.
                if (!rootFocused) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        index = (index - 1 + photos.size) % photos.size
                        true
                    }
                    Key.DirectionRight -> {
                        index = (index + 1) % photos.size
                        true
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        paused = !paused
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
    ) {
        Crossfade(targetState = index, animationSpec = tween(600), label = "slideshowFade") { i ->
            PhotoSlide(file = photos[i], modifier = Modifier.fillMaxSize())
        }

        // Big paused mark, so the state reads from the sofa.
        if (paused) {
            BeamSurface(
                modifier = Modifier.align(Alignment.Center),
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.58f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
            ) {
                Box(
                    modifier = Modifier.size(120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Paused",
                        tint = Color.White,
                        modifier = Modifier.size(72.dp),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth(),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.86f), Color.Black.copy(alpha = 0.42f), Color.Transparent),
                        ),
                    )
                    .padding(start = 28.dp, end = 28.dp, top = 18.dp, bottom = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BeamChipButton(
                    text = "Back",
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    large = true,
                )
                BeamChipButton(
                    text = if (paused) "Play" else "Pause",
                    onClick = { paused = !paused },
                    icon = Icons.Filled.PlayArrow,
                    large = true,
                )
                Text(
                    text = "${index + 1} / ${photos.size}",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.padding(start = 6.dp),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (paused) "Paused" else "Playing",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f), Color.Black.copy(alpha = 0.9f)),
                        ),
                    )
                    .padding(start = 28.dp, end = 28.dp, top = 40.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val current = photos[index]
                Text(
                    text = current.name,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = current.savedPath,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.74f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "OK: pause  \u00b7  Left/Right: change photo  \u00b7  Back: close",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * Screensaver-style photo frame. It shows the folder of the pinned photo and
 * changes every 8 seconds with a large clock in the corner. Back returns.
 */
@Composable
fun PhotoFrameScreen(
    files: List<BeamFile>,
    pinnedFileId: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pinned = files.firstOrNull { it.id == pinnedFileId && it.kind == FileKind.IMAGE }
    val photos = remember(files, pinnedFileId) {
        if (pinned == null) emptyList() else imagesInSameFolder(files, pinned)
    }
    if (pinned == null || photos.isEmpty()) {
        EmptyPhotoScreen(
            title = "No photo frame pinned",
            message = "Go to the Inbox, focus a photo, press the Menu button on the remote, then choose \"Pin as photo frame\". The photo's folder becomes the frame.",
            onBack = onBack,
            modifier = modifier,
        )
        return
    }

    KeepScreenOn()
    val startIndex = photos.indexOfFirst { it.id == pinned.id }.coerceAtLeast(0)
    var index by remember { mutableStateOf(startIndex) }
    val rootFocus = remember { FocusRequester() }
    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            delay(20_000L)
            value = System.currentTimeMillis()
        }
    }

    LaunchedEffect(Unit) {
        delay(160)
        runCatching { rootFocus.requestFocus() }
    }
    LaunchedEffect(index, photos.size) {
        delay(FRAME_STEP_MS)
        index = (index + 1) % photos.size
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        index = (index - 1 + photos.size) % photos.size
                        true
                    }
                    Key.DirectionRight -> {
                        index = (index + 1) % photos.size
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
    ) {
        Crossfade(targetState = index, animationSpec = tween(1200), label = "frameFade") { i ->
            PhotoSlide(file = photos[i], modifier = Modifier.fillMaxSize())
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(start = 28.dp, end = 34.dp, top = 26.dp, bottom = 18.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.62f), Color.Transparent),
                    ),
                )
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                ),
                color = Color.White.copy(alpha = 0.94f),
            )
            Text(
                text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date(now)),
                style = MaterialTheme.typography.titleLarge,
                color = Color.White.copy(alpha = 0.84f),
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 28.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BeamChipButton(
                text = "Back",
                onClick = onBack,
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                large = true,
            )
            Text(
                text = "Photo frame  \u00b7  ${photos.size} photos  \u00b7  Back: close",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.78f),
            )
        }
    }
}

@Composable
private fun PhotoSlide(file: BeamFile, modifier: Modifier = Modifier) {
    val loadState by rememberFullImageState(file)
    Box(
        modifier = modifier.background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        when (val current = loadState) {
            is ImageLoadState.Ready -> Image(
                bitmap = current.bitmap,
                contentDescription = file.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )

            ImageLoadState.Loading -> BeamSpinner(
                modifier = Modifier.size(56.dp),
                color = Color.White.copy(alpha = 0.8f),
                strokeWidth = 5.dp,
            )

            ImageLoadState.Failed -> Column(
                modifier = Modifier
                    .widthIn(max = 540.dp)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier.size(56.dp),
                )
                Text(
                    text = "Cannot show this photo: ${file.name}",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "The file may be damaged or in a format this TV cannot read.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun EmptyPhotoScreen(
    title: String,
    message: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    com.hyperjoker.beam.ui.components.BeamBackground(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 58.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ScreenHeader(title = "Photo frame", onBack = onBack, subtitle = "Show a folder of photos on the TV")
            BeamEmptyState(
                icon = Icons.Filled.PlayArrow,
                title = title,
                message = message,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }
}

private const val SLIDESHOW_STEP_MS = 4_000L
private const val FRAME_STEP_MS = 8_000L
private const val CONTROLS_HIDE_MS = 4_000L
