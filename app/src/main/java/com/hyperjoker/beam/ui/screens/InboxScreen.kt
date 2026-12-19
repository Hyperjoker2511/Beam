@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.hyperjoker.beam.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.core.FileNames
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.storage.UploadProgress
import com.hyperjoker.beam.ui.BeamUiState
import com.hyperjoker.beam.ui.ServerStatus
import com.hyperjoker.beam.ui.components.BeamBackground
import com.hyperjoker.beam.ui.components.BeamChipButton
import com.hyperjoker.beam.ui.components.BeamEmptyState
import com.hyperjoker.beam.ui.components.BeamPill
import com.hyperjoker.beam.ui.components.BeamProgressBar
import com.hyperjoker.beam.ui.components.RailButton
import com.hyperjoker.beam.ui.components.beamItemAppear
import com.hyperjoker.beam.ui.components.rememberBeamPulse
import com.hyperjoker.beam.ui.util.rememberThumbnail
import com.hyperjoker.beam.util.Formatters
import com.hyperjoker.beam.util.QrCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Home screen: left rail, "scan to send" panel with QR and address, and the
 * inbox grid. The layout uses safe margins and adapts from 720p to 4K.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun InboxScreen(
    state: BeamUiState,
    onOpenFile: (BeamFile) -> Unit,
    onFileActions: (BeamFile) -> Unit,
    onRequestClearAll: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReceive: () -> Unit,
    onOpenHotspot: () -> Unit,
    onOpenFrame: () -> Unit,
    onCreateShare: (List<String>) -> Unit,
    onRefreshStorage: () -> Unit,
    onRequestExit: () -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val inboxFocus = remember { FocusRequester() }
    val settingsFocus = remember { FocusRequester() }
    val firstCardFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        onRefreshStorage()
        delay(180)
        runCatching {
            if (state.files.isNotEmpty()) firstCardFocus.requestFocus() else inboxFocus.requestFocus()
        }
    }

    BeamBackground(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val compactHeight = maxHeight < 620.dp
            val narrowWidth = maxWidth < 820.dp
            val horizontalMargin = (maxWidth * 0.045f).coerceIn(24.dp, 72.dp)
            val verticalMargin = (maxHeight * 0.055f).coerceIn(18.dp, 56.dp)
            val gap = if (narrowWidth) 18.dp else 24.dp
            val panelWidth = (maxWidth * 0.37f).coerceIn(340.dp, 470.dp)

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = horizontalMargin, vertical = verticalMargin),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                NavRail(
                    selected = RailDestination.INBOX,
                    onInbox = { runCatching { firstCardFocus.requestFocus() } },
                    onReceive = onOpenReceive,
                    onFrame = onOpenFrame,
                    onSettings = onOpenSettings,
                    onExit = onRequestExit,
                    inboxFocus = inboxFocus,
                    settingsFocus = settingsFocus,
                )

                ConnectPanel(
                    state = state,
                    compactHeight = compactHeight,
                    onOpenHotspot = onOpenHotspot,
                    modifier = Modifier
                        .width(panelWidth)
                        .fillMaxHeight(),
                )

                InboxPane(
                    state = state,
                    compactHeight = compactHeight,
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
    }
}

private enum class RailDestination { INBOX, RECEIVE, FRAME, SETTINGS }

@Composable
private fun NavRail(
    selected: RailDestination,
    onInbox: () -> Unit,
    onReceive: () -> Unit,
    onFrame: () -> Unit,
    onSettings: () -> Unit,
    onExit: () -> Unit,
    inboxFocus: FocusRequester,
    settingsFocus: FocusRequester,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .width(86.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(30.dp))
            .background(colors.surfaceContainerLow.copy(alpha = 0.78f))
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BeamMark(size = 46.dp)
        Spacer(Modifier.height(5.dp))
        Text(
            text = "Beam",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = colors.onSurface,
        )
        Spacer(Modifier.height(14.dp))

        RailButton(
            icon = Icons.Filled.Home,
            label = "Inbox",
            selected = selected == RailDestination.INBOX,
            onClick = onInbox,
            focusRequester = inboxFocus,
        )
        Spacer(Modifier.height(5.dp))
        RailButton(
            icon = Icons.Filled.Lock,
            label = "Receive",
            selected = selected == RailDestination.RECEIVE,
            onClick = onReceive,
        )
        Spacer(Modifier.height(5.dp))
        RailButton(
            icon = Icons.Filled.Star,
            label = "Frame",
            selected = selected == RailDestination.FRAME,
            onClick = onFrame,
        )
        Spacer(Modifier.height(5.dp))
        RailButton(
            icon = Icons.Filled.Settings,
            label = "Settings",
            selected = selected == RailDestination.SETTINGS,
            onClick = onSettings,
            focusRequester = settingsFocus,
        )

        Spacer(Modifier.weight(1f))

        RailButton(
            icon = Icons.AutoMirrored.Filled.ExitToApp,
            label = "Exit",
            selected = false,
            onClick = onExit,
        )
    }
}

/** The Beam mark: a teal disc with three signal bars. */
@Composable
private fun BeamMark(size: Dp) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier = Modifier.size(size)) {
        drawCircle(color = colors.primary)
        val stroke = this.size.width * 0.10f
        val yBottom = this.size.height * 0.66f
        drawLine(
            color = colors.onPrimary,
            start = Offset(this.size.width * 0.34f, this.size.height * 0.62f),
            end = Offset(this.size.width * 0.34f, yBottom),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = colors.onPrimary,
            start = Offset(this.size.width * 0.50f, this.size.height * 0.47f),
            end = Offset(this.size.width * 0.50f, yBottom),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = colors.onPrimary,
            start = Offset(this.size.width * 0.66f, this.size.height * 0.32f),
            end = Offset(this.size.width * 0.66f, yBottom),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun ConnectPanel(
    state: BeamUiState,
    compactHeight: Boolean,
    onOpenHotspot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val address = state.address
    val hasUploads = state.activeUploads.isNotEmpty()
    val shape = RoundedCornerShape(28.dp)
    val density = LocalDensity.current
    val qrSize = when {
        hasUploads && compactHeight -> 148.dp
        compactHeight -> 204.dp
        hasUploads -> 220.dp
        else -> 286.dp
    }
    val qrPx = with(density) { qrSize.roundToPx() }.coerceAtLeast(256)

    val qr by produceState<ImageBitmap?>(initialValue = null, address, qrPx) {
        value = if (address != null) {
            withContext(Dispatchers.Default) { QrCode.generate(address, qrPx) }
        } else {
            null
        }
    }

    Surface(
        modifier = modifier,
        shape = shape,
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        tonalElevation = 2.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "STEP 1",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp,
                        ),
                        color = colors.primary,
                    )
                    Text(
                        text = "Scan or open the link",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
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
                    containerColor = if (address != null) colors.primaryContainer else colors.surfaceContainerHigh,
                    contentColor = if (address != null) colors.onPrimaryContainer else colors.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(if (compactHeight) 10.dp else 14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactHeight) 12.dp else 16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(qrSize)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (qr != null) Color.White else colors.surfaceContainerHighest)
                        .border(1.dp, colors.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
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
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = colors.primary,
                            strokeWidth = 3.dp,
                        )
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
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (compactHeight) 5.dp else 8.dp),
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
                        style = when {
                            address == null -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, lineHeight = 24.sp)
                            compactHeight -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, lineHeight = 28.sp)
                            else -> MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, lineHeight = 31.sp)
                        },
                        color = if (address != null) colors.onSurface else colors.onSurfaceVariant,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (address != null) {
                            "Then pick files and tap Send."
                        } else {
                            "Join Wi-Fi, then scan here."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (hasUploads) {
                Spacer(Modifier.height(if (compactHeight) 6.dp else 10.dp))
                ActiveUploadsPanel(uploads = state.activeUploads, compact = compactHeight)
            }

            Spacer(Modifier.weight(1f))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = colors.surfaceContainerLow,
                    border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            when (state.serverStatus) {
                                ServerStatus.STARTING -> CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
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
                                text = "Use a phone hotspot if your home has no Wi-Fi.",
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
                    text = "Hotspot / Wi-Fi",
                    onClick = onOpenHotspot,
                    modifier = Modifier.fillMaxWidth(),
                    emphasized = address == null,
                )
            }
        }
    }
}

@Composable
private fun ActiveUploadsPanel(uploads: List<UploadProgress>, compact: Boolean) {
    val colors = MaterialTheme.colorScheme
    val visible = uploads.take(if (compact) 1 else 2)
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
    compactHeight: Boolean,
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    )
                    BeamChipButton(
                        text = "Done",
                        onClick = {
                            selectionMode = false
                            selectedIds = emptySet()
                        },
                        emphasized = true,
                    )
                }
                BeamChipButton(
                    text = if (selectedIds.isEmpty()) "Send to device" else "Send to device (${selectedIds.size})",
                    onClick = { onCreateShare(selectedIds.toList()) },
                    icon = Icons.AutoMirrored.Filled.Send,
                    enabled = selectedIds.isNotEmpty(),
                    emphasized = true,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Inbox",
                        style = MaterialTheme.typography.headlineLarge,
                        color = colors.onBackground,
                        maxLines = 1,
                    )
                    Text(
                        text = Formatters.fileCount(state.files.size) + "  \u00b7  press Menu on a file for more",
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

                AnimatedVisibility(visible = state.files.isNotEmpty()) {
                    BeamChipButton(
                        text = "Select",
                        onClick = {
                            selectedIds = emptySet()
                            selectionMode = true
                        },
                        icon = Icons.Filled.Check,
                    )
                }

                AnimatedVisibility(visible = state.files.isNotEmpty()) {
                    BeamChipButton(
                        text = "Clear all",
                        onClick = onRequestClearAll,
                        icon = Icons.Filled.Delete,
                        destructive = true,
                    )
                }
            }
        }

        Spacer(Modifier.height(if (compactHeight) 10.dp else 14.dp))

        if (state.files.isEmpty()) {
            EmptyInbox(modifier = Modifier.fillMaxSize())
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 154.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 22.dp, start = 2.dp, end = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(
                    items = state.files,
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
                .widthIn(max = 520.dp)
                .padding(bottom = 18.dp, start = 8.dp, end = 8.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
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
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainer.copy(alpha = 0.86f),
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.38f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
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
    val focused by interactionSource.collectIsFocusedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.965f
            focused -> 1.045f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f),
        label = "cardScale",
    )

    val pulse = rememberBeamPulse(focused)

    val shape = RoundedCornerShape(22.dp)
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.primary else if (focused) colors.primary.copy(alpha = 0.6f) else colors.outlineVariant.copy(alpha = 0.4f),
        label = "cardBorder",
    )
    val finalBorderColor = if (focused) colors.primary.copy(alpha = 0.58f + 0.42f * pulse) else borderColor
    val containerColor by animateColorAsState(
        targetValue = if (focused) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
        label = "cardContainer",
    )

    Column(
        modifier = Modifier
            .beamItemAppear(index)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(containerColor)
            .border(if (focused) 2.dp else 1.dp, finalBorderColor, shape)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp && event.key == Key.Menu) {
                    onRequestActions()
                    true
                } else {
                    false
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            ThumbnailArea(
                file = file,
                focused = focused,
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
                        .background(if (selected) colors.primary else Color.Black.copy(alpha = 0.55f))
                        .border(2.dp, if (selected) colors.onPrimary else Color.White.copy(alpha = 0.85f), CircleShape),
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
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${Formatters.formatBytes(file.sizeBytes)}  \u00b7  ${Formatters.formatFileTime(file.receivedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = file.savedPath,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant.copy(alpha = 0.78f),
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
    focused: Boolean,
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
            .background(colors.surfaceContainerLowest),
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
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = "Video",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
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
                    .size(66.dp)
                    .clip(RoundedCornerShape(20.dp))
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
                        modifier = Modifier.size(36.dp),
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
                .padding(8.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.58f))
                .padding(horizontal = 9.dp, vertical = 4.dp),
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
