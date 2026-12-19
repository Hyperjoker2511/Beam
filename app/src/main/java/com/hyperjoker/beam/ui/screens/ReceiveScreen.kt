package com.hyperjoker.beam.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.core.FileNames
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.storage.UploadProgress
import com.hyperjoker.beam.ui.BeamUiState
import com.hyperjoker.beam.ui.ServerStatus
import com.hyperjoker.beam.ui.components.BeamBackground
import com.hyperjoker.beam.ui.components.BeamChipButton
import com.hyperjoker.beam.ui.components.BeamEmptyState
import com.hyperjoker.beam.ui.components.BeamIconBadge
import com.hyperjoker.beam.ui.components.BeamPill
import com.hyperjoker.beam.ui.components.BeamProgressBar
import com.hyperjoker.beam.ui.components.KeepScreenOn
import com.hyperjoker.beam.ui.components.ScreenHeader
import com.hyperjoker.beam.ui.components.beamItemAppear
import com.hyperjoker.beam.ui.util.rememberThumbnail
import com.hyperjoker.beam.util.Formatters
import com.hyperjoker.beam.util.QrCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Receive mode: a large QR code, the PIN when it is on, and a live list of
 * uploads and arriving files. The display stays on and Back asks first.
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
    LaunchedEffect(Unit) { onOpened() }

    BeamBackground(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val horizontalMargin = (maxWidth * 0.045f).coerceIn(24.dp, 72.dp)
            val verticalMargin = (maxHeight * 0.04f).coerceIn(16.dp, 44.dp)
            val compactHeight = maxHeight < 620.dp
            val panelWidth = (maxWidth * 0.35f).coerceIn(320.dp, 410.dp)
            val address = state.address
            val density = LocalDensity.current
            val qrSize = if (compactHeight) 148.dp else 190.dp
            val qrPx = with(density) { qrSize.roundToPx() }.coerceAtLeast(256)
            val qr by produceState<ImageBitmap?>(initialValue = null, address, qrPx) {
                value = if (address != null) {
                    withContext(Dispatchers.Default) { QrCode.generate(address, qrPx) }
                } else {
                    null
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = horizontalMargin, vertical = verticalMargin),
            ) {
                ScreenHeader(
                    title = "Receive mode",
                    onBack = onBack,
                    subtitle = "Keep this screen open while your phone sends files",
                )
                Spacer(Modifier.height(if (compactHeight) 10.dp else 16.dp))

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Surface(
                        modifier = Modifier
                            .width(panelWidth)
                            .fillMaxHeight(),
                        shape = RoundedCornerShape(30.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 2.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = if (compactHeight) 16.dp else 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (compactHeight) 7.dp else 10.dp),
                        ) {
                            Text(
                                text = "SCAN TO SEND",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.6.sp,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Box(
                                modifier = Modifier
                                    .size(qrSize)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(if (qr != null) Color.White else MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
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
                                    CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                                } else {
                                    Text(
                                        text = "No Wi-Fi address yet. Use Hotspot / Wi-Fi.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }

                            Text(
                                text = address ?: if (state.serverStatus == ServerStatus.FAILED) "Server is not running" else "Waiting for Wi-Fi...",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, lineHeight = 28.sp),
                                color = if (address != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )

                            if (state.pinActive) {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Lock,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = "PHONE PIN",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    letterSpacing = 1.2.sp,
                                                ),
                                            )
                                        }
                                        Text(
                                            text = state.pin,
                                            style = MaterialTheme.typography.headlineMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 8.sp,
                                            ),
                                        )
                                        Text(
                                            text = "Enter it once on the phone page.",
                                            style = MaterialTheme.typography.bodySmall,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "PIN is off. You can turn it on in Settings.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }

                            Text(
                                text = "Open the address or scan the QR on your phone. Files and notes sent from the phone show up here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )

                            wifiSummary?.let { summary ->
                                BeamPill(
                                    text = "Wi-Fi: $summary",
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Text(
                                text = "Free space on the TV: ${Formatters.formatBytes(state.freeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )

                            BeamChipButton(
                                text = "Hotspot / Wi-Fi",
                                onClick = onOpenHotspot,
                                emphasized = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 2.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 18.dp, vertical = if (compactHeight) 14.dp else 18.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                BeamIconBadge(
                                    icon = Icons.Filled.Notifications,
                                    size = 44.dp,
                                    iconSize = 23.dp,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Live arrivals",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = if (state.activeUploads.isEmpty()) {
                                            "${Formatters.fileCount(state.files.size)} in the Inbox"
                                        } else {
                                            "${state.activeUploads.size} sending now"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))

                            if (state.activeUploads.isEmpty() && state.files.isEmpty()) {
                                BeamEmptyState(
                                    icon = Icons.Filled.Notifications,
                                    title = "Waiting for your phone",
                                    message = "Keep the phone page open, then send a photo, video, file or note. New items show up here right away.",
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(bottom = 12.dp),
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
    }
}

@Composable
private fun ActiveUploadRow(upload: UploadProgress, index: Int) {
    val colors = MaterialTheme.colorScheme
    val fraction = if (upload.sizeBytes > 0L) upload.offset.toFloat() / upload.sizeBytes.toFloat() else 1f
    val paused = upload.speedBytesPerSecond <= 0.0 && upload.offset < upload.sizeBytes
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.32f)),
        modifier = Modifier
            .fillMaxWidth()
            .beamItemAppear(index),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = upload.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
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
            BeamProgressBar(progress = fraction, modifier = Modifier.fillMaxWidth())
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
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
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
                    .size(width = 88.dp, height = 58.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceContainerLowest),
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
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurfaceVariant,
                    )
                    else -> Icon(
                        imageVector = Icons.Filled.Notifications,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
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
