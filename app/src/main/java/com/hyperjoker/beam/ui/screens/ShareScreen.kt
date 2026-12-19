package com.hyperjoker.beam.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.ui.BeamUiState
import com.hyperjoker.beam.ui.components.BeamBackground
import com.hyperjoker.beam.ui.components.BeamPill
import com.hyperjoker.beam.ui.components.KeepScreenOn
import com.hyperjoker.beam.ui.components.ScreenHeader
import com.hyperjoker.beam.ui.components.beamItemAppear
import com.hyperjoker.beam.util.Formatters
import com.hyperjoker.beam.util.QrCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Send to device": a receive page on the local server with a QR code, a
 * short link that ends in a 4-digit code, and the shared file list.
 */
@Composable
fun ShareScreen(
    state: BeamUiState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KeepScreenOn()
    val code = state.shareCode
    val shared = state.files.filter { it.id in state.shareFileIds }
    val downloadUrl = if (code != null && state.address != null) "${state.address}/d/$code" else null

    BeamBackground(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val horizontalMargin = (maxWidth * 0.045f).coerceIn(24.dp, 72.dp)
            val verticalMargin = (maxHeight * 0.04f).coerceIn(16.dp, 44.dp)
            val compactHeight = maxHeight < 620.dp
            val panelWidth = (maxWidth * 0.38f).coerceIn(310.dp, 420.dp)

            val qr by produceState<ImageBitmap?>(initialValue = null, downloadUrl) {
                value = if (downloadUrl != null) {
                    withContext(Dispatchers.Default) { QrCode.generate(downloadUrl, 720) }
                } else {
                    null
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = horizontalMargin, vertical = verticalMargin),
            ) {
                ScreenHeader(title = "Send to device", onBack = onBack)
                Spacer(Modifier.height(if (compactHeight) 10.dp else 16.dp))

                if (code == null || shared.isEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 2.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(38.dp),
                            )
                            Text(
                                text = "This link has ended",
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Go back to the Inbox, pick one or more files, and tap Send to device again.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    return@Column
                }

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
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(if (compactHeight) 7.dp else 10.dp),
                        ) {
                            Text(
                                text = "SCAN OR OPEN THIS LINK",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.6.sp,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            val qrSize = if (compactHeight) 132.dp else 172.dp
                            Box(
                                modifier = Modifier
                                    .size(qrSize)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(if (qr != null) Color.White else MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .padding(8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (qr != null) {
                                    Image(
                                        bitmap = qr!!,
                                        contentDescription = "Download QR code",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 3.dp)
                                }
                            }

                            Text(
                                text = downloadUrl ?: "No Wi-Fi address yet. Connect the TV to Wi-Fi or a hotspot first.",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (downloadUrl != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.tertiary,
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )

                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "CODE",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.2.sp,
                                        ),
                                    )
                                    Text(
                                        text = code,
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 7.sp,
                                        ),
                                    )
                                }
                            }

                            Text(
                                text = if (shared.size > 1) {
                                    "Open the link on a phone, tablet or PC. The browser downloads each file with progress. \"Download all\" makes one ZIP file."
                                } else {
                                    "Open the link on a phone, tablet or PC. The browser downloads the file with progress."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Keep this screen open until the download ends. The link works on the same Wi-Fi or hotspot.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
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
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (shared.size == 1) "1 file to send" else "${shared.size} files to send",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = if (shared.size > 1) {
                                            "Total ${Formatters.formatBytes(shared.sumOf { it.sizeBytes })}. Download all makes a ZIP."
                                        } else {
                                            "${Formatters.formatBytes(shared.first().sizeBytes)}  \u00b7  tap the file name on the phone page"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                BeamPill(text = "Link open")
                            }
                            Spacer(Modifier.height(10.dp))

                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                itemsIndexed(shared, key = { _, file -> file.id }) { index, file ->
                                    SharedFileRow(file = file, index = index)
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
private fun SharedFileRow(file: BeamFile, index: Int) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .beamItemAppear(index),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${Formatters.formatBytes(file.sizeBytes)}  \u00b7  ${file.savedPath}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BeamPill(
                text = when (file.kind) {
                    com.hyperjoker.beam.core.FileKind.IMAGE -> "Photo"
                    com.hyperjoker.beam.core.FileKind.VIDEO -> "Video"
                    com.hyperjoker.beam.core.FileKind.FILE -> "File"
                },
                containerColor = colors.surfaceContainerHighest,
                contentColor = colors.onSurfaceVariant,
            )
        }
    }
}
