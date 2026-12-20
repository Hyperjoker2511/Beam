package com.hyperjoker.beam.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.hyperjoker.beam.ui.components.BeamIconBadge
import com.hyperjoker.beam.ui.components.BeamPill
import com.hyperjoker.beam.ui.components.BeamProgressBar
import com.hyperjoker.beam.ui.components.BeamSpinner
import com.hyperjoker.beam.ui.components.BeamSurface
import com.hyperjoker.beam.ui.components.KeepScreenOn
import com.hyperjoker.beam.ui.components.ScreenHeader
import com.hyperjoker.beam.ui.components.beamItemAppear
import com.hyperjoker.beam.ui.util.rememberThumbnail
import com.hyperjoker.beam.util.Formatters
import com.hyperjoker.beam.util.QrCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Receive mode: a large QR code, the PIN when it is on, and a live list of
 * uploads and arriving files. The display stays on and Back asks first.
 * The shared TV frame around this screen draws the left navigation rail.
 */
@Composable
fun ReceiveScreen(
    state: BeamUiState,
    wifiSummary: String?,
    onBack: () -> Unit,
    onOpened: () -> Unit,
    onOpenHotspot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KeepScreenOn()
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        onOpened()
        delay(240)
        runCatching { backFocus.requestFocus() }
    }

    val colors = MaterialTheme.colorScheme
    val address = state.address
    val density = LocalDensity.current
    val qrSize = 184.dp
    val qrPx = with(density) { qrSize.roundToPx() }.coerceAtLeast(360)
    val qr by produceState<ImageBitmap?>(initialValue = null, address, qrPx) {
        value = if (address != null) {
            withContext(Dispatchers.Default) { QrCode.generate(address, qrPx) }
        } else {
            null
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Receive mode",
            onBack = onBack,
            subtitle = "Keep this screen open while your phone sends files",
            backFocusRequester = backFocus,
        )
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Left card: big QR, address and PIN. Both cards use flexible
            // weights so the screen fills the TV width at every size.
            BeamSurface(
                modifier = Modifier
                    .weight(0.44f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(28.dp),
                color = colors.surfaceVariant.copy(alpha = 0.6f),
                contentColor = colors.onSurface,
                border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.55f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "SCAN TO SEND",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp,
                        ),
                        color = colors.primary,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Box(
                        modifier = Modifier
                            .size(qrSize)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.White)
                            .padding(6.dp),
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
                            BeamSpinner(modifier = Modifier.size(36.dp), strokeWidth = 4.dp)
                        } else {
                            Text(
                                text = "No Wi-Fi address yet. Open Hotspot.",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "OPEN THIS ADDRESS",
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
                                else -> "Waiting for Wi-Fi..."
                            },
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (address != null) colors.onSurface else colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (state.pinActive) {
                        BeamSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "PHONE PIN",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.2.sp,
                                        ),
                                    )
                                    Text(
                                        text = state.pin,
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 4.sp,
                                        ),
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "PIN is off. You can turn it on in Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            // Right card: live arrivals in big TV list rows, plus Hotspot.
            BeamSurface(
                modifier = Modifier
                    .weight(0.56f)
                    .fillMaxHeight(),
                shape = RoundedCornerShape(28.dp),
                color = colors.surfaceVariant.copy(alpha = 0.6f),
                contentColor = colors.onSurface,
                border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.55f)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        BeamIconBadge(
                            icon = Icons.Filled.Notifications,
                            size = 44.dp,
                            iconSize = 24.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Live arrivals",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (state.activeUploads.isEmpty()) {
                                    "${Formatters.fileCount(state.files.size)} in the Inbox"
                                } else {
                                    "${state.activeUploads.size} sending now"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BeamChipButton(
                            text = "Hotspot",
                            onClick = onOpenHotspot,
                            icon = Icons.Filled.Share,
                            emphasized = true,
                            compact = true,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        wifiSummary?.let { summary ->
                            BeamPill(
                                text = "Wi-Fi: $summary",
                                containerColor = colors.surface,
                                contentColor = colors.primary,
                            )
                        }
                        Text(
                            text = "Free: ${Formatters.formatBytes(state.freeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))

                    if (state.activeUploads.isEmpty() && state.files.isEmpty()) {
                        BeamEmptyState(
                            icon = Icons.Filled.Notifications,
                            title = "Waiting for your phone",
                            message = "Keep the phone page open, then send a photo, video, file or note. New items show up here right away.",
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentPadding = PaddingValues(bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            itemsIndexed(state.activeUploads, key = { _, upload -> "upload-${upload.uploadId}" }) { index, upload ->
                                ActiveUploadRow(upload = upload, index = index)
                            }
                            itemsIndexed(state.files.take(40), key = { _, file -> file.id }) { index, file ->
                                ArrivalRow(file = file, index = index, isNewest = index == 0)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveUploadRow(upload: UploadProgress, index: Int) {
    val colors = MaterialTheme.colorScheme
    val fraction = if (upload.sizeBytes > 0L) upload.offset.toFloat() / upload.sizeBytes.toFloat() else 1f
    val paused = upload.speedBytesPerSecond <= 0.0 && upload.offset < upload.sizeBytes
    BeamSurface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.32f)),
        modifier = Modifier
            .fillMaxWidth()
            .beamItemAppear(index),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = upload.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                BeamPill(
                    text = if (paused) "Paused" else "Sending",
                    containerColor = if (paused) colors.tertiary.copy(alpha = 0.2f) else colors.primaryContainer,
                    contentColor = if (paused) colors.tertiary else colors.onPrimaryContainer,
                )
            }
            BeamProgressBar(progress = fraction, modifier = Modifier.fillMaxWidth(), height = 10.dp)
            Text(
                text = if (paused) {
                    "${Formatters.formatBytes(upload.offset)} of ${Formatters.formatBytes(upload.sizeBytes)} received. Tap Resume on the phone."
                } else {
                    "${Formatters.formatSpeed(upload.speedBytesPerSecond)}  \u00b7  ${Formatters.formatEta(upload.etaSeconds)}  \u00b7  ${Formatters.formatBytes(upload.offset)} of ${Formatters.formatBytes(upload.sizeBytes)}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ArrivalRow(file: BeamFile, index: Int, isNewest: Boolean) {
    val colors = MaterialTheme.colorScheme
    val thumbnail by rememberThumbnail(file)
    BeamSurface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .beamItemAppear(index),
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 104.dp, height = 66.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = thumbnail
                when {
                    bitmap != null -> Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    file.kind == FileKind.FILE -> Text(
                        text = FileNames.extensionOf(file.name).uppercase(Locale.ROOT).ifEmpty { "FILE" }.take(5),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurfaceVariant,
                    )
                    else -> Icon(
                        imageVector = Icons.Filled.Notifications,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${Formatters.formatBytes(file.sizeBytes)}  \u00b7  saved to ${file.savedPath}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = Formatters.formatFileTime(file.receivedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                )
            }
            if (isNewest) {
                BeamPill(text = "New", containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer)
            }
        }
    }
}
