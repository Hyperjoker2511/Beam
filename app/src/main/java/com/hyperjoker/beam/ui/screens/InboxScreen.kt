@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.hyperjoker.beam.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Card
import androidx.tv.material3.Border as TvBorder
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.core.FileNames
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.storage.UploadProgress
import com.hyperjoker.beam.ui.BeamUiState
import com.hyperjoker.beam.ui.ServerStatus
import com.hyperjoker.beam.ui.components.BeamChipButton
import com.hyperjoker.beam.ui.components.BeamEmptyState
import com.hyperjoker.beam.ui.components.BeamPill
import com.hyperjoker.beam.ui.components.BeamProgressBar
import com.hyperjoker.beam.ui.components.BeamSpinner
import com.hyperjoker.beam.ui.components.BeamSurface
import com.hyperjoker.beam.ui.components.beamItemAppear
import com.hyperjoker.beam.ui.util.rememberThumbnail
import com.hyperjoker.beam.util.Formatters
import com.hyperjoker.beam.util.QrCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Home screen: scan-to-send panel with QR and address, plus the Inbox grid.
 * The shared TV frame around this screen draws the left navigation rail.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun InboxScreen(
    state: BeamUiState,
    onOpenFile: (BeamFile) -> Unit,
    onFileActions: (BeamFile) -> Unit,
    onRequestClearAll: () -> Unit,
    onOpenHotspot: () -> Unit,
    onCreateShare: (List<String>) -> Unit,
    onRefreshStorage: () -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val firstCardFocus = remember { FocusRequester() }
    val hotspotFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        onRefreshStorage()
        delay(240)
        runCatching {
            if (state.files.isNotEmpty()) firstCardFocus.requestFocus() else hotspotFocus.requestFocus()
        }
    }

    Row(
        modifier = modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        ConnectPanel(
            state = state,
            hotspotFocus = hotspotFocus,
            onOpenHotspot = onOpenHotspot,
            modifier = Modifier
                .width(300.dp)
                .fillMaxHeight(),
        )
        InboxPane(
            state = state,
            firstCardFocus = firstCardFocus,
            onOpenFile = onOpenFile,
            onFileActions = onFileActions,
            onRequestClearAll = onRequestClearAll,
            onCreateShare = onCreateShare,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
        )
    }
}

@Composable
private fun ConnectPanel(
    state: BeamUiState,
    hotspotFocus: FocusRequester,
    onOpenHotspot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val address = state.address
    val hasUploads = state.activeUploads.isNotEmpty()
    val density = LocalDensity.current
    val qrSize = if (hasUploads) 108.dp else 136.dp
    val qrPx = with(density) { qrSize.roundToPx() }.coerceAtLeast(256)

    val qr by produceState<ImageBitmap?>(initialValue = null, address, qrPx) {
        value = if (address != null) {
            withContext(Dispatchers.Default) { QrCode.generate(address, qrPx) }
        } else {
            null
        }
    }

    BeamSurface(
        modifier = modifier,
        shape = RoundedCornerShape(26.dp),
        color = colors.surfaceVariant.copy(alpha = 0.55f),
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.6f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "STEP 1",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp,
                        ),
                        color = colors.primary,
                    )
                    Text(
                        text = "Scan or open the link",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BeamPill(
                    text = when {
                        address != null -> "Ready"
                        state.serverStatus == ServerStatus.STARTING -> "Starting"
                        state.serverStatus == ServerStatus.FAILED -> "Server off"
                        else -> "No network"
                    },
                    containerColor = if (address != null) colors.primaryContainer else colors.surface,
                    contentColor = if (address != null) colors.onPrimaryContainer else colors.onSurfaceVariant,
                )
            }

            Box(
                modifier = Modifier
                    .size(qrSize)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (qr != null) Color.White else colors.surface)
                    .padding(if (qr != null) 5.dp else 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (qr != null) {
                    Image(
                        bitmap = qr!!,
                        contentDescription = "QR code for $address",
                        contentScale = ContentScale.Fit,
                        filterQuality = FilterQuality.None,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (state.serverStatus == ServerStatus.STARTING) {
                    BeamSpinner(modifier = Modifier.size(28.dp), color = colors.primary)
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = colors.tertiary,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = if (state.serverStatus == ServerStatus.FAILED) "Server stopped" else "No network",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "ADDRESS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.3.sp,
                    ),
                    color = colors.primary,
                    maxLines = 1,
                )
                Text(
                    text = address ?: when {
                        state.serverStatus == ServerStatus.STARTING -> "Starting server..."
                        state.serverStatus == ServerStatus.FAILED -> "Server is not running"
                        else -> "Waiting for a network..."
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (address != null) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = if (address != null) {
                        "Then pick files and tap Send."
                    } else {
                        "Join Wi-Fi, then scan here."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }

            if (hasUploads) {
                ActiveUploadsPanel(uploads = state.activeUploads)
            }

            Spacer(Modifier.weight(1f))

            BeamSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = colors.surface,
                contentColor = colors.onSurface,
                border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.5f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when (state.serverStatus) {
                            ServerStatus.STARTING -> BeamSpinner(
                                modifier = Modifier.size(16.dp),
                                color = colors.primary,
                                strokeWidth = 2.dp,
                            )
                            ServerStatus.FAILED -> Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = colors.error,
                                modifier = Modifier.size(18.dp),
                            )
                            ServerStatus.RUNNING -> Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (address != null) colors.primary else colors.tertiary),
                            )
                        }
                        Text(
                            text = when (state.serverStatus) {
                                ServerStatus.STARTING -> "Starting server..."
                                ServerStatus.FAILED -> "Server could not start"
                                ServerStatus.RUNNING -> if (address != null) "Ready for your phone" else "No Wi-Fi connection"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = when (state.serverStatus) {
                                ServerStatus.FAILED -> colors.error
                                ServerStatus.RUNNING -> if (address != null) colors.onSurface else colors.tertiary
                                ServerStatus.STARTING -> colors.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "Free space: ${Formatters.formatBytes(state.freeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                    if (state.serverStatus == ServerStatus.RUNNING && state.portWasBusy) {
                        Text(
                            text = "Port ${state.preferredPort} is busy. Using ${state.activePort}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.tertiary,
                        )
                    }
                    if (state.serverStatus == ServerStatus.RUNNING && address == null) {
                        Text(
                            text = "No home Wi-Fi? Open Hotspot to share in three steps.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (state.serverStatus == ServerStatus.FAILED) {
                        Text(
                            text = state.serverError ?: "Try another port in Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }

            BeamChipButton(
                text = "Hotspot",
                onClick = onOpenHotspot,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Filled.Share,
                emphasized = address == null,
                focusRequester = hotspotFocus,
            )
        }
    }
}

@Composable
private fun ActiveUploadsPanel(uploads: List<UploadProgress>) {
    val colors = MaterialTheme.colorScheme
    val visible = uploads.take(1)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        visible.forEach { upload ->
            val fraction = if (upload.sizeBytes > 0L) upload.offset.toFloat() / upload.sizeBytes.toFloat() else 1f
            val paused = upload.speedBytesPerSecond <= 0.0 && upload.offset < upload.sizeBytes
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = upload.name,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = if (paused) "Paused" else Formatters.formatSpeed(upload.speedBytesPerSecond),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (paused) colors.tertiary else colors.primary,
                        maxLines = 1,
                    )
                }
                BeamProgressBar(progress = fraction, modifier = Modifier.fillMaxWidth(), height = 6.dp)
                Text(
                    text = if (paused) {
                        "Resume on the phone  \u00b7  ${Formatters.formatBytes(upload.offset)} of ${Formatters.formatBytes(upload.sizeBytes)}"
                    } else {
                        "${Formatters.formatEta(upload.etaSeconds)}  \u00b7  ${Formatters.formatBytes(upload.offset)} of ${Formatters.formatBytes(upload.sizeBytes)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (uploads.size > visible.size) {
            Text(
                text = "+${uploads.size - visible.size} more sending",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InboxPane(
    state: BeamUiState,
    firstCardFocus: FocusRequester,
    onOpenFile: (BeamFile) -> Unit,
    onFileActions: (BeamFile) -> Unit,
    onRequestClearAll: () -> Unit,
    onCreateShare: (List<String>) -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    // Inbox filter + sort. Recent is the repository order (newest first).
    var kindFilter by remember { mutableStateOf<FileKind?>(null) }
    var sortMode by remember { mutableStateOf(0) } // 0 recent, 1 name, 2 size
    val visibleFiles = remember(state.files, kindFilter, sortMode) {
        val filtered = if (kindFilter == null) state.files else state.files.filter { it.kind == kindFilter }
        when (sortMode) {
            1 -> filtered.sortedBy { it.name.lowercase(Locale.ROOT) }
            2 -> filtered.sortedByDescending { it.sizeBytes }
            else -> filtered
        }
    }
    val totalBytes = remember(state.files) { state.files.sumOf { it.sizeBytes } }
    val fileIds = state.files.map { it.id }.toSet()

    LaunchedEffect(fileIds) {
        val kept = selectedIds.filter { it in fileIds }.toSet()
        if (kept.size != selectedIds.size) selectedIds = kept
        if (fileIds.isEmpty() && selectionMode) {
            selectionMode = false
            selectedIds = emptySet()
        }
    }
    BackHandler(enabled = selectionMode) {
        selectionMode = false
        selectedIds = emptySet()
    }

    Column(modifier = modifier) {
        if (selectionMode) {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${selectedIds.size} selected",
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.onBackground,
                            maxLines = 1,
                        )
                        Text(
                            text = "Pick files below, then tap Send to device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BeamChipButton(
                        text = if (selectedIds.size == state.files.size && state.files.isNotEmpty()) "None" else "All",
                        onClick = {
                            selectedIds = if (selectedIds.size == state.files.size) {
                                emptySet()
                            } else {
                                state.files.map { it.id }.toSet()
                            }
                        },
                        compact = true,
                    )
                    BeamChipButton(
                        text = "Done",
                        onClick = {
                            selectionMode = false
                            selectedIds = emptySet()
                        },
                        emphasized = true,
                        compact = true,
                    )
                }
                BeamChipButton(
                    text = if (selectedIds.isEmpty()) "Send to device" else "Send to device (${selectedIds.size})",
                    onClick = { onCreateShare(selectedIds.toList()) },
                    icon = Icons.AutoMirrored.Filled.Send,
                    enabled = selectedIds.isNotEmpty(),
                    emphasized = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Inbox",
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.onBackground,
                            maxLines = 1,
                        )
                        Text(
                            text = Formatters.fileCount(state.files.size) + "  \u00b7  " + Formatters.formatBytes(totalBytes) + "  \u00b7  press Menu for more",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    AnimatedVisibility(
                        visible = state.newFilesCount > 0,
                        enter = fadeIn() + scaleIn(initialScale = 0.82f),
                        exit = fadeOut() + scaleOut(targetScale = 0.9f),
                    ) {
                        BeamPill(
                            text = if (state.newFilesCount == 1) "1 new" else "${state.newFilesCount} new",
                            icon = Icons.Filled.Notifications,
                        )
                    }
                }
                if (state.files.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BeamChipButton(
                            text = "Select",
                            onClick = {
                                selectedIds = emptySet()
                                selectionMode = true
                            },
                            icon = Icons.Filled.Check,
                            compact = true,
                        )
                        BeamChipButton(
                            text = when (sortMode) {
                                1 -> "Sort: Name"
                                2 -> "Sort: Size"
                                else -> "Sort: Recent"
                            },
                            onClick = { sortMode = (sortMode + 1) % 3 },
                            compact = true,
                        )
                        BeamChipButton(
                            text = "Clear all",
                            onClick = onRequestClearAll,
                            icon = Icons.Filled.Delete,
                            destructive = true,
                            compact = true,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf<Pair<String, FileKind?>>(
                            "All" to null,
                            "Photos" to FileKind.IMAGE,
                            "Videos" to FileKind.VIDEO,
                            "Files" to FileKind.FILE,
                        ).forEach { (label, kind) ->
                            BeamChipButton(
                                text = label,
                                onClick = { kindFilter = kind },
                                emphasized = kindFilter == kind,
                                compact = true,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (state.files.isEmpty()) {
            EmptyInbox(modifier = Modifier.fillMaxSize())
        } else if (visibleFiles.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                BeamEmptyState(
                    icon = Icons.AutoMirrored.Filled.Send,
                    title = "Nothing here yet",
                    message = "No files in this group. Pick All above to see everything.",
                    modifier = Modifier.widthIn(max = 520.dp),
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 140.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 2.dp, bottom = 14.dp, start = 2.dp, end = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(
                    items = visibleFiles,
                    key = { _, file -> file.id },
                ) { index, file ->
                    val selected = file.id in selectedIds
                    FileCard(
                        file = file,
                        index = index,
                        selectionMode = selectionMode,
                        selected = selected,
                        onClick = {
                            if (selectionMode) {
                                selectedIds = if (selected) selectedIds - file.id else selectedIds + file.id
                            } else {
                                onOpenFile(file)
                            }
                        },
                        onRequestActions = { onFileActions(file) },
                        focusRequester = if (index == 0) firstCardFocus else null,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyInbox(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        BeamEmptyState(
            icon = Icons.AutoMirrored.Filled.Send,
            title = "Ready for your first file",
            message = "Use the QR or the address on the left. Then follow these steps on your phone:",
            modifier = Modifier
                .widthIn(max = 560.dp)
                .padding(bottom = 10.dp, start = 8.dp, end = 8.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                HomeStep(number = "1", text = "Open the link on your phone.")
                HomeStep(number = "2", text = "Pick photos, videos or files.")
                HomeStep(number = "3", text = "Tap Send to TV. Files show up here.")
            }
        }
    }
}

@Composable
private fun HomeStep(number: String, text: String) {
    val colors = MaterialTheme.colorScheme
    BeamSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceVariant,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colors.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = number,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.onPrimaryContainer,
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun FileCard(
    file: BeamFile,
    index: Int,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onRequestActions: () -> Unit,
    focusRequester: FocusRequester?,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }

    Card(
        onClick = onClick,
        modifier = Modifier
            .beamItemAppear(index)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp && event.key == Key.Menu) {
                    onRequestActions()
                    true
                } else {
                    false
                }
            },
        onLongClick = onRequestActions,
        colors = CardDefaults.colors(
            containerColor = if (selected) colors.primaryContainer else colors.surfaceVariant,
            contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
            focusedContainerColor = if (selected) colors.primaryContainer else colors.surfaceVariant,
            focusedContentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        ),
        border = CardDefaults.border(
            focusedBorder = TvBorder(BorderStroke(3.dp, colors.onSurface), shape = RoundedCornerShape(18.dp)),
        ),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        interactionSource = interactionSource,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            ThumbnailArea(
                file = file,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
            )
            if (selectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (selected) colors.primary else Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = colors.onPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${Formatters.formatBytes(file.sizeBytes)}  \u00b7  ${Formatters.formatFileTime(file.receivedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = file.savedPath,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) colors.onPrimaryContainer.copy(alpha = 0.7f) else colors.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun ThumbnailArea(
    file: BeamFile,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val colors = MaterialTheme.colorScheme
    val showPicture = file.kind == FileKind.IMAGE || file.kind == FileKind.VIDEO
    val thumbnail by rememberThumbnail(file)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .background(colors.background),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = thumbnail
        if (showPicture && bitmap != null) {
            val imageModifier = if (file.kind == FileKind.IMAGE && sharedTransitionScope != null && animatedVisibilityScope != null) {
                with(sharedTransitionScope) {
                    Modifier
                        .fillMaxSize()
                        .sharedElement(
                            sharedContentState = rememberSharedContentState(key = "beam-image-${file.id}"),
                            animatedVisibilityScope = animatedVisibilityScope,
                        )
                }
            } else {
                Modifier.fillMaxSize()
            }
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = imageModifier,
            )
            if (file.kind == FileKind.VIDEO) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Video",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        } else {
            val badgeContainer = when (file.kind) {
                FileKind.IMAGE -> colors.primaryContainer
                FileKind.VIDEO -> colors.secondaryContainer
                FileKind.FILE -> colors.tertiaryContainer
            }
            val badgeContent = when (file.kind) {
                FileKind.IMAGE -> colors.onPrimaryContainer
                FileKind.VIDEO -> colors.onSecondaryContainer
                FileKind.FILE -> colors.onTertiaryContainer
            }
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(badgeContainer),
                contentAlignment = Alignment.Center,
            ) {
                when (file.kind) {
                    FileKind.IMAGE -> Text(
                        text = "PHOTO",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                        ),
                        color = badgeContent,
                    )
                    FileKind.VIDEO -> Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = badgeContent,
                        modifier = Modifier.size(34.dp),
                    )
                    FileKind.FILE -> Text(
                        text = fileExtension(file.name),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = badgeContent,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(7.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.6f))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text(
                text = when (file.kind) {
                    FileKind.IMAGE -> "Photo"
                    FileKind.VIDEO -> "Video"
                    FileKind.FILE -> "File"
                },
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

private fun fileExtension(name: String): String {
    val extension = FileNames.extensionOf(name).uppercase(Locale.ROOT)
    return if (extension.isEmpty()) "FILE" else extension.take(5)
}
