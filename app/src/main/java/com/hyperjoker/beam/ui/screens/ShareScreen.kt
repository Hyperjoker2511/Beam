package com.hyperjoker.beam.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.tv.material3.Card
import androidx.tv.material3.Border as TvBorder
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.core.FileNames
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.ui.BeamUiState
import com.hyperjoker.beam.ui.components.BeamChipButton
import com.hyperjoker.beam.ui.components.BeamEmptyState
import com.hyperjoker.beam.ui.components.BeamIconBadge
import com.hyperjoker.beam.ui.components.BeamPill
import com.hyperjoker.beam.ui.components.BeamSpinner
import com.hyperjoker.beam.ui.components.BeamSurface
import com.hyperjoker.beam.ui.components.KeepScreenOn
import com.hyperjoker.beam.ui.components.TvPageHeader
import com.hyperjoker.beam.ui.components.beamItemAppear
import com.hyperjoker.beam.ui.util.rememberThumbnail
import com.hyperjoker.beam.util.Formatters
import com.hyperjoker.beam.util.QrCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * "Send to device": pick files on the TV, then share a link with a QR code
 * and a 4-digit download code with a phone, tablet or PC on the same network.
 */
@Composable
fun ShareScreen(
    state: BeamUiState,
    onBack: () -> Unit,
    onCreateShare: (List<String>) -> Unit,
    onOpenInbox: () -> Unit,
    onOpenTvBrowser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    KeepScreenOn()
    val allFiles = state.tvFiles + state.files
    val code = state.shareCode
    val shared = allFiles.filter { it.id in state.shareFileIds }
    val hasShare = code != null && shared.isNotEmpty()
    var picking by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val pickerMode = picking || !hasShare
    val firstFocus = remember { FocusRequester() }
    val tvIds = remember(state.tvFiles) { state.tvFiles.map { it.id }.toSet() }
    var knownTvIds by remember { mutableStateOf(tvIds) }

    // Files added from the TV browser are picked in the existing grid.
    LaunchedEffect(tvIds) {
        val added = tvIds - knownTvIds
        if (added.isNotEmpty()) selectedIds = selectedIds + added
        knownTvIds = tvIds
    }

    BackHandler(enabled = pickerMode && hasShare) { picking = false }

    LaunchedEffect(pickerMode, hasShare, allFiles.size) {
        delay(220)
        runCatching { firstFocus.requestFocus() }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (pickerMode) {
            SendPicker(
                state = state,
                allFiles = allFiles,
                selectedIds = selectedIds,
                firstFocus = firstFocus,
                onToggle = { id ->
                    selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                },
                onSelectAll = {
                    selectedIds = if (allFiles.isNotEmpty() && allFiles.all { it.id in selectedIds }) {
                        emptySet()
                    } else {
                        allFiles.map { it.id }.toSet()
                    }
                },
                onCreateLink = {
                    picking = false
                    onCreateShare(selectedIds.toList())
                },
                onOpenInbox = onOpenInbox,
                onOpenTvBrowser = onOpenTvBrowser,
            )
        } else {
            SendLinkPage(
                code = code.orEmpty(),
                shared = shared,
                address = state.address,
                firstFocus = firstFocus,
                onChooseOtherFiles = {
                    selectedIds = state.shareFileIds.toSet()
                    picking = true
                },
            )
        }
    }
}

@Composable
private fun SendPicker(
    state: BeamUiState,
    allFiles: List<BeamFile>,
    selectedIds: Set<String>,
    firstFocus: FocusRequester,
    onToggle: (String) -> Unit,
    onSelectAll: () -> Unit,
    onCreateLink: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenTvBrowser: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TvPageHeader(
                title = "Send to device",
                subtitle = "Pick files on the TV, then open the link on a phone or PC",
                modifier = Modifier.weight(1f),
            )
            if (allFiles.isNotEmpty()) {
                BeamPill(
                    text = if (selectedIds.isEmpty()) "No files picked" else "${selectedIds.size} picked",
                    containerColor = if (selectedIds.isEmpty()) colors.surfaceVariant else colors.primaryContainer,
                    contentColor = if (selectedIds.isEmpty()) colors.onSurfaceVariant else colors.onPrimaryContainer,
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        if (allFiles.isEmpty()) {
            BeamSurface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(26.dp),
                color = colors.surfaceVariant.copy(alpha = 0.55f),
                contentColor = colors.onSurface,
                border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.6f)),
            ) {
                BeamEmptyState(
                    icon = Icons.AutoMirrored.Filled.Send,
                    title = "Nothing to send yet",
                    message = "Add files from this TV, or send a file from your phone to the TV first, then come back here to share it with another device.",
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BeamChipButton(
                            text = "Add from TV",
                            onClick = onOpenTvBrowser,
                            icon = Icons.Filled.Add,
                            emphasized = true,
                            focusRequester = firstFocus,
                        )
                        BeamChipButton(
                            text = "Open Inbox",
                            onClick = onOpenInbox,
                        )
                    }
                }
            }
            return@Column
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BeamChipButton(
                text = "Add from TV",
                onClick = onOpenTvBrowser,
                icon = Icons.Filled.Add,
                compact = true,
            )
            BeamChipButton(
                text = if (allFiles.isNotEmpty() && allFiles.all { it.id in selectedIds }) "Select none" else "Select all",
                onClick = onSelectAll,
                compact = true,
            )
            Spacer(Modifier.weight(1f))
            BeamChipButton(
                text = if (selectedIds.isEmpty()) "Create link" else "Create link (${selectedIds.size})",
                onClick = onCreateLink,
                icon = Icons.AutoMirrored.Filled.Send,
                enabled = selectedIds.isNotEmpty(),
                emphasized = true,
                compact = true,
            )
        }
        Spacer(Modifier.height(8.dp))

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 140.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 2.dp, bottom = 14.dp, start = 2.dp, end = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            gridItemsIndexed(
                items = allFiles,
                key = { _, file -> file.id },
            ) { index, file ->
                val selected = file.id in selectedIds
                PickerFileCard(
                    file = file,
                    index = index,
                    selected = selected,
                    onClick = { onToggle(file.id) },
                    focusRequester = if (index == 0) firstFocus else null,
                )
            }
        }
    }
}

@Composable
private fun PickerFileCard(
    file: BeamFile,
    index: Int,
    selected: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val thumbnail by rememberThumbnail(file)

    Card(
        onClick = onClick,
        modifier = Modifier
            .beamItemAppear(index)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(colors.background),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = thumbnail
                if (bitmap != null && (file.kind == FileKind.IMAGE || file.kind == FileKind.VIDEO)) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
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
                            .size(56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(badgeContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (file.kind) {
                            FileKind.IMAGE -> Text(
                                text = "PHOTO",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = badgeContent,
                            )
                            FileKind.VIDEO -> Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = badgeContent,
                                modifier = Modifier.size(30.dp),
                            )
                            FileKind.FILE -> Text(
                                text = FileNames.extensionOf(file.name).uppercase(Locale.ROOT).ifEmpty { "FILE" }.take(4),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = badgeContent,
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(if (selected) colors.primary else Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = colors.onPrimary,
                        modifier = Modifier.size(18.dp),
                    )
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
                text = Formatters.formatBytes(file.sizeBytes),
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SendLinkPage(
    code: String,
    shared: List<BeamFile>,
    address: String?,
    firstFocus: FocusRequester,
    onChooseOtherFiles: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val downloadUrl = if (address != null) "$address/d/$code" else null
    val density = LocalDensity.current
    val qrSize = 150.dp
    val qrPx = with(density) { qrSize.roundToPx() }.coerceAtLeast(256)
    val qr by produceState<ImageBitmap?>(initialValue = null, downloadUrl, qrPx) {
        value = if (downloadUrl != null) {
            withContext(Dispatchers.Default) { QrCode.generate(downloadUrl, qrPx) }
        } else {
            null
        }
    }

    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        BeamSurface(
            modifier = Modifier
                .width(292.dp)
                .fillMaxHeight(),
            shape = RoundedCornerShape(26.dp),
            color = colors.surfaceVariant.copy(alpha = 0.55f),
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.6f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BeamIconBadge(
                        icon = Icons.AutoMirrored.Filled.Send,
                        size = 32.dp,
                        iconSize = 18.dp,
                    )
                    Text(
                        text = "SCAN OR OPEN THIS LINK",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.3.sp,
                        ),
                        color = colors.primary,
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
                            contentDescription = "Download QR code",
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        BeamSpinner(modifier = Modifier.size(28.dp), color = colors.primary)
                    }
                }

                Text(
                    text = downloadUrl ?: "No Wi-Fi address yet. Connect the TV to Wi-Fi or a hotspot first.",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (downloadUrl != null) colors.onSurface else colors.tertiary,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )

                BeamSurface(
                    shape = RoundedCornerShape(18.dp),
                    color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                letterSpacing = 8.sp,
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
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Keep this screen open until the download ends. The link works on the same Wi-Fi or hotspot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                BeamChipButton(
                    text = "Choose other files",
                    onClick = onChooseOtherFiles,
                    modifier = Modifier.fillMaxWidth(),
                    focusRequester = firstFocus,
                )
            }
        }

        BeamSurface(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            shape = RoundedCornerShape(26.dp),
            color = colors.surfaceVariant.copy(alpha = 0.55f),
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.6f)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BeamIconBadge(
                        icon = Icons.AutoMirrored.Filled.Send,
                        size = 40.dp,
                        iconSize = 22.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (shared.size == 1) "1 file to send" else "${shared.size} files to send",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (shared.size > 1) {
                                "Total ${Formatters.formatBytes(shared.sumOf { it.sizeBytes })}. Download all makes a ZIP."
                            } else {
                                "${Formatters.formatBytes(shared.first().sizeBytes)}  \u00b7  tap the file name on the phone page"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BeamPill(text = "Link open")
                }
                Spacer(Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(shared, key = { _, file -> file.id }) { index, file ->
                        SharedFileRow(file = file, index = index)
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedFileRow(file: BeamFile, index: Int) {
    val colors = MaterialTheme.colorScheme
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
    BeamSurface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .beamItemAppear(index),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(badgeContainer),
                contentAlignment = Alignment.Center,
            ) {
                when (file.kind) {
                    FileKind.IMAGE -> Text(
                        text = "PHOTO",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = badgeContent,
                    )
                    FileKind.VIDEO -> Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = badgeContent,
                        modifier = Modifier.size(26.dp),
                    )
                    FileKind.FILE -> Text(
                        text = FileNames.extensionOf(file.name).uppercase(Locale.ROOT).ifEmpty { "FILE" }.take(4),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = badgeContent,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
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
                    FileKind.IMAGE -> "Photo"
                    FileKind.VIDEO -> "Video"
                    FileKind.FILE -> "File"
                },
                containerColor = colors.surfaceVariant,
                contentColor = colors.onSurfaceVariant,
            )
        }
    }
}
