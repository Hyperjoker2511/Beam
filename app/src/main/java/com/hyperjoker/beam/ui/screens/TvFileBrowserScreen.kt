package com.hyperjoker.beam.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border as TvBorder
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.core.FileNames
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.storage.TvBrowserMemory
import com.hyperjoker.beam.storage.TvFolderEntry
import com.hyperjoker.beam.storage.TvSort
import com.hyperjoker.beam.storage.TvVolume
import com.hyperjoker.beam.storage.joinTvPath
import com.hyperjoker.beam.storage.listTvDirectory
import com.hyperjoker.beam.storage.listTvVolumes
import com.hyperjoker.beam.storage.missingTvStoragePermissions
import com.hyperjoker.beam.storage.parentTvPath
import com.hyperjoker.beam.storage.resolveTvFolder
import com.hyperjoker.beam.storage.sortTvEntries
import com.hyperjoker.beam.storage.toBeamFile
import com.hyperjoker.beam.storage.tvBreadcrumb
import com.hyperjoker.beam.ui.components.BeamChipButton
import com.hyperjoker.beam.ui.components.BeamEmptyState
import com.hyperjoker.beam.ui.components.BeamSpinner
import com.hyperjoker.beam.ui.components.BeamSurface
import com.hyperjoker.beam.ui.components.ScreenHeader
import com.hyperjoker.beam.ui.components.TvScreenFrame
import com.hyperjoker.beam.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Full-screen TV file browser for "Add from TV".
 *
 * Left: mounted TV storage places with free space. Right: folders and files
 * with a breadcrumb, sorting, multi-select and a clear error or empty message.
 * Files are added as normal BeamFile entries by URI. File bytes are not read
 * here and are never loaded into memory.
 */
@Composable
fun TvFileBrowserScreen(
    onBack: () -> Unit,
    onAddFiles: (List<BeamFile>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val backFocus = remember { FocusRequester() }
    val sortFocus = remember { FocusRequester() }
    val firstEntryFocus = remember { FocusRequester() }

    var volumes by remember { mutableStateOf<List<TvVolume>>(emptyList()) }
    var volumesLoaded by remember { mutableStateOf(false) }
    var volumeId by remember { mutableStateOf(TvBrowserMemory.volumeId) }
    var relativePath by remember { mutableStateOf(TvBrowserMemory.relativePath) }
    var sort by remember { mutableStateOf(TvBrowserMemory.sort) }
    var entries by remember { mutableStateOf<List<TvFolderEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorTitle by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<Map<String, BeamFile>>(emptyMap()) }
    var permissionTick by remember { mutableStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissionTick += 1 }

    fun requestStorageAccess() {
        val needed = missingTvStoragePermissions(context)
        if (needed.isNotEmpty()) {
            runCatching { permissionLauncher.launch(needed.toTypedArray()) }
        } else {
            permissionTick += 1
        }
    }

    LaunchedEffect(Unit) {
        requestStorageAccess()
    }

    // Keep focus inside the browser while the first folder loads.
    LaunchedEffect(Unit) {
        delay(80)
        runCatching { backFocus.requestFocus() }
    }

    // Refresh mounted drives so a removed USB drive or SD card is reported.
    LaunchedEffect(Unit) {
        while (true) {
            val found = withContext(Dispatchers.IO) { listTvVolumes(context) }
            val previousId = volumeId
            volumes = found
            if (!volumesLoaded) {
                volumesLoaded = true
                val remembered = found.firstOrNull { it.id == previousId }
                val chosen = remembered
                    ?: found.firstOrNull { it.primary }
                    ?: found.firstOrNull()
                if (chosen != null) {
                    if (remembered == null) {
                        relativePath = ""
                        TvBrowserMemory.relativePath = ""
                    }
                    volumeId = chosen.id
                    TvBrowserMemory.volumeId = chosen.id
                } else {
                    entries = emptyList()
                    loading = false
                    errorTitle = "No storage places found"
                    errorMessage = "Beam could not find internal storage or a USB drive on this TV."
                }
            } else if (previousId != null && found.none { it.id == previousId }) {
                if (errorTitle != "Drive removed") {
                    entries = emptyList()
                    loading = false
                    errorTitle = "Drive removed"
                    errorMessage = "This USB drive or SD card was removed. Pick another storage place on the left."
                    selected = selected.filterKeys { path ->
                        !path.startsWith(previousId.trimEnd('/') + "/")
                    }
                }
            } else if (previousId == null && found.isNotEmpty()) {
                val chosen = found.firstOrNull { it.primary } ?: found.first()
                volumeId = chosen.id
                TvBrowserMemory.volumeId = chosen.id
                errorTitle = null
                errorMessage = null
            }
            delay(2_000L)
        }
    }

    val currentVolume = volumes.firstOrNull { it.id == volumeId }

    // Read the current folder from disk off the main thread.
    LaunchedEffect(volumeId, relativePath, permissionTick, currentVolume?.id) {
        if (!volumesLoaded) return@LaunchedEffect
        val volume = currentVolume
        if (volume == null) {
            return@LaunchedEffect
        }
        loading = true
        errorTitle = null
        errorMessage = null
        val folder = resolveTvFolder(volume.rootPath, relativePath)
        val result = withContext(Dispatchers.IO) { listTvDirectory(folder) }
        entries = result.entries
        errorTitle = result.errorTitle
        errorMessage = result.errorMessage
        loading = false
    }

    val sortedEntries = remember(entries, sort) { sortTvEntries(entries, sort) }
    val currentFiles = remember(sortedEntries) { sortedEntries.filterNot { it.isFolder } }
    val allCurrentSelected = currentFiles.isNotEmpty() && currentFiles.all { selected.containsKey(it.path) }

    // Focus the first row in a new folder. If the folder is empty or has an
    // error, focus the sort button so the remote still has a useful target.
    LaunchedEffect(loading, errorTitle, entries, relativePath, volumeId) {
        if (loading) return@LaunchedEffect
        delay(140)
        if (sortedEntries.isNotEmpty()) {
            runCatching { firstEntryFocus.requestFocus() }
        } else {
            runCatching { sortFocus.requestFocus() }
        }
    }

    fun goUpOrClose() {
        if (errorTitle == "Drive removed" || relativePath.isBlank()) {
            onBack()
        } else {
            val parent = parentTvPath(relativePath)
            relativePath = parent
            TvBrowserMemory.relativePath = parent
        }
    }

    fun selectVolume(volume: TvVolume) {
        if (volumeId != volume.id) {
            volumeId = volume.id
            relativePath = ""
            TvBrowserMemory.volumeId = volume.id
            TvBrowserMemory.relativePath = ""
        } else if (relativePath.isNotBlank()) {
            relativePath = ""
            TvBrowserMemory.relativePath = ""
        } else {
            requestStorageAccess()
        }
    }

    fun openFolder(entry: TvFolderEntry) {
        val child = joinTvPath(relativePath, entry.name)
        relativePath = child
        TvBrowserMemory.relativePath = child
    }

    fun toggleFile(entry: TvFolderEntry) {
        val volume = currentVolume ?: return
        selected = if (selected.containsKey(entry.path)) {
            selected - entry.path
        } else {
            selected + (entry.path to entry.toBeamFile(volume, relativePath))
        }
    }

    fun toggleSelectAll() {
        val volume = currentVolume ?: return
        if (currentFiles.isEmpty()) return
        selected = if (allCurrentSelected) {
            selected - currentFiles.map { it.path }.toSet()
        } else {
            selected + currentFiles.associate { it.path to it.toBeamFile(volume, relativePath) }
        }
    }

    BackHandler { goUpOrClose() }

    TvScreenFrame(
        selected = null,
        onNavigate = {},
        inset = true,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ScreenHeader(
                title = "Add from TV",
                onBack = { goUpOrClose() },
                subtitle = "Pick files from this TV to share with another device",
                backFocusRequester = backFocus,
            )
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Left column: storage places.
                BeamSurface(
                    modifier = Modifier
                        .width(232.dp)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(26.dp),
                    color = colors.surfaceVariant.copy(alpha = 0.55f),
                    contentColor = colors.onSurface,
                    border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.6f)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                    ) {
                        Text(
                            text = "STORAGE PLACES",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.3.sp,
                            ),
                            color = colors.primary,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(8.dp))
                        if (volumes.isEmpty()) {
                            Text(
                                text = if (volumesLoaded) "No storage places found." else "Looking for storage...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(volumes, key = { it.id }) { volume ->
                                    VolumeCard(
                                        volume = volume,
                                        current = volume.id == volumeId,
                                        onClick = { selectVolume(volume) },
                                    )
                                }
                            }
                        }
                    }
                }

                // Right column: breadcrumb, actions and folder contents.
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
                            .padding(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = tvBreadcrumb(currentVolume?.name ?: "TV storage", relativePath),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            BeamChipButton(
                                text = "Sort: ${sort.label}",
                                onClick = {
                                    val next = sort.next()
                                    sort = next
                                    TvBrowserMemory.sort = next
                                },
                                compact = true,
                                focusRequester = sortFocus,
                            )
                        }
                        Spacer(Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (selected.isEmpty()) "No files selected" else "${selected.size} selected",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected.isEmpty()) colors.onSurfaceVariant else colors.primary,
                                maxLines = 1,
                                modifier = Modifier.weight(1f),
                            )
                            BeamChipButton(
                                text = if (allCurrentSelected) "Select none" else "Select all",
                                onClick = { toggleSelectAll() },
                                enabled = currentFiles.isNotEmpty(),
                                compact = true,
                            )
                            BeamChipButton(
                                text = when (selected.size) {
                                    0 -> "Add 0 files"
                                    1 -> "Add 1 file"
                                    else -> "Add ${selected.size} files"
                                },
                                onClick = { if (selected.isNotEmpty()) onAddFiles(selected.values.toList()) },
                                enabled = selected.isNotEmpty(),
                                emphasized = true,
                                compact = true,
                            )
                        }
                        Spacer(Modifier.height(6.dp))

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        ) {
                            when {
                                loading -> Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    BeamSpinner(
                                        modifier = Modifier.size(42.dp),
                                        color = colors.primary,
                                        strokeWidth = 4.dp,
                                    )
                                }

                                errorTitle != null -> BeamEmptyState(
                                    icon = Icons.Filled.Warning,
                                    title = errorTitle.orEmpty(),
                                    message = errorMessage.orEmpty(),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    BeamChipButton(
                                        text = "Try again",
                                        onClick = { requestStorageAccess() },
                                        compact = true,
                                    )
                                }

                                sortedEntries.isEmpty() -> BeamEmptyState(
                                    icon = Icons.Filled.List,
                                    title = "This folder is empty",
                                    message = "There are no files in this folder. Back goes up one folder.",
                                    modifier = Modifier.fillMaxSize(),
                                )

                                else -> key(volumeId, relativePath) {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(bottom = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        itemsIndexed(sortedEntries, key = { _, entry -> entry.path }) { index, entry ->
                                            val isSelected = selected.containsKey(entry.path)
                                            TvEntryCard(
                                                entry = entry,
                                                selected = isSelected,
                                                focusRequester = if (index == 0) firstEntryFocus else null,
                                                onClick = {
                                                    if (entry.isFolder) openFolder(entry) else toggleFile(entry)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "OK: open folder or pick file  \u00b7  Back: up one folder or close",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VolumeCard(
    volume: TvVolume,
    current: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = CardDefaults.shape(shape = shape),
        border = CardDefaults.border(
            focusedBorder = TvBorder(BorderStroke(3.dp, colors.onSurface), shape = shape),
        ),
        colors = CardDefaults.colors(
            containerColor = if (current) colors.primaryContainer else colors.surface,
            contentColor = if (current) colors.onPrimaryContainer else colors.onSurface,
            focusedContainerColor = if (current) colors.primaryContainer else colors.surface,
            focusedContentColor = if (current) colors.onPrimaryContainer else colors.onSurface,
        ),
        scale = CardDefaults.scale(focusedScale = 1.03f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = volume.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${Formatters.formatBytes(volume.freeBytes)} free",
                style = MaterialTheme.typography.bodySmall,
                color = if (current) {
                    colors.onPrimaryContainer.copy(alpha = 0.82f)
                } else {
                    colors.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TvEntryCard(
    entry: TvFolderEntry,
    selected: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        shape = CardDefaults.shape(shape = shape),
        border = CardDefaults.border(
            focusedBorder = TvBorder(BorderStroke(3.dp, colors.onSurface), shape = shape),
        ),
        colors = CardDefaults.colors(
            containerColor = if (selected) colors.primaryContainer else colors.surface,
            contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
            focusedContainerColor = if (selected) colors.primaryContainer else colors.surface,
            focusedContentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        ),
        scale = CardDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BrowserEntryIcon(entry = entry, selected = selected)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (entry.isFolder) {
                        "Folder  \u00b7  OK opens"
                    } else {
                        val date = Formatters.formatFileTime(entry.modifiedAt)
                        if (date.isBlank()) {
                            Formatters.formatBytes(entry.sizeBytes)
                        } else {
                            "${Formatters.formatBytes(entry.sizeBytes)}  \u00b7  $date"
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) {
                        colors.onPrimaryContainer.copy(alpha = 0.82f)
                    } else {
                        colors.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!entry.isFolder) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (selected) colors.primary else colors.surfaceVariant),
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
        }
    }
}

@Composable
private fun BrowserEntryIcon(
    entry: TvFolderEntry,
    selected: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val container = when {
        selected -> colors.primary
        entry.isFolder -> colors.primaryContainer
        entry.kind == FileKind.IMAGE -> colors.primaryContainer
        entry.kind == FileKind.VIDEO -> colors.secondaryContainer
        else -> colors.tertiaryContainer
    }
    val content = when {
        selected -> colors.onPrimary
        entry.isFolder -> colors.onPrimaryContainer
        entry.kind == FileKind.IMAGE -> colors.onPrimaryContainer
        entry.kind == FileKind.VIDEO -> colors.onSecondaryContainer
        else -> colors.onTertiaryContainer
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        when {
            entry.isFolder -> Canvas(modifier = Modifier.size(28.dp)) {
                val w = size.width
                val h = size.height
                val path = Path().apply {
                    moveTo(0f, h * 0.24f)
                    lineTo(w * 0.38f, h * 0.24f)
                    lineTo(w * 0.50f, h * 0.40f)
                    lineTo(w, h * 0.40f)
                    lineTo(w, h * 0.92f)
                    lineTo(0f, h * 0.92f)
                    close()
                }
                drawPath(path, color = content)
            }

            entry.kind == FileKind.IMAGE -> Text(
                text = "PHOTO",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = content,
            )

            entry.kind == FileKind.VIDEO -> Icon(
                imageVector = Icons.Filled.PlayArrow,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(28.dp),
            )

            else -> Text(
                text = FileNames.extensionOf(entry.name).uppercase(Locale.ROOT).ifEmpty { "FILE" }.take(5),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = content,
            )
        }
    }
}
