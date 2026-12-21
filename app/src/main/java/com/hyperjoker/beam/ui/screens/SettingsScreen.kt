package com.hyperjoker.beam.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.hyperjoker.beam.BuildConfig
import com.hyperjoker.beam.data.SettingsRepository
import com.hyperjoker.beam.data.StorageLocation
import com.hyperjoker.beam.ui.BeamUiState
import com.hyperjoker.beam.ui.components.BeamChipButton
import com.hyperjoker.beam.ui.components.BeamIconBadge
import com.hyperjoker.beam.ui.components.BeamPill
import com.hyperjoker.beam.ui.components.BeamSurface
import com.hyperjoker.beam.ui.components.LocalBeamMotion
import com.hyperjoker.beam.ui.components.TvPageHeader
import com.hyperjoker.beam.ui.components.TvPinDialog
import com.hyperjoker.beam.util.Formatters
import kotlinx.coroutines.delay

/**
 * Settings: server port, save folder, hotspot, PIN, errors, about, licenses
 * and Exit. All controls work with the D-pad and use TV Material 3 cards.
 */
@Composable
fun SettingsScreen(
    state: BeamUiState,
    onBack: () -> Unit,
    onPortChange: (Int) -> Unit,
    onStorageLocationChange: (StorageLocation) -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenHotspot: () -> Unit,
    onPinEnabledChange: (Boolean) -> Unit,
    onPinChange: (String) -> Unit,
    onClearLastError: () -> Unit,
    onRefreshStorage: () -> Unit,
    onRequestExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val portFocus = remember { FocusRequester() }
    var showPortDialog by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshStorage()
        delay(220)
        runCatching { portFocus.requestFocus() }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onStorageLocationChange(StorageLocation.PUBLIC)
        } else {
            Toast.makeText(
                context,
                "Storage permission was not granted. Files stay in the App folder.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val selectPublic: () -> Unit = {
        val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            onStorageLocationChange(StorageLocation.PUBLIC)
        }
    }

    LaunchedEffect(showPortDialog) {
        if (!showPortDialog) {
            delay(220)
            runCatching { portFocus.requestFocus() }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TvPageHeader(
            title = "Settings",
            subtitle = "Server, save folder, PIN and app info",
        )
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ServerCard(
                    state = state,
                    portFocus = portFocus,
                    onChangePort = { showPortDialog = true },
                )
                SaveFolderCard(
                    state = state,
                    onSelectPublic = selectPublic,
                    onSelectApp = { onStorageLocationChange(StorageLocation.APP) },
                )
                PinCard(
                    state = state,
                    onOpenPinDialog = { showPinDialog = true },
                    onPinEnabledChange = onPinEnabledChange,
                )
                HotspotCard(onOpenHotspot = onOpenHotspot)
                Spacer(Modifier.height(10.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                LastErrorCard(
                    state = state,
                    onClearLastError = onClearLastError,
                )
                AboutCard(
                    onOpenLicenses = onOpenLicenses,
                    onRequestExit = onRequestExit,
                )
                PrivacyCard()
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showPortDialog) {
        PortDialog(
            currentPort = state.preferredPort,
            onDismiss = { showPortDialog = false },
            onConfirm = { port ->
                showPortDialog = false
                onPortChange(port)
            },
        )
    }

    if (showPinDialog) {
        TvPinDialog(
            title = "Set a 4-digit PIN",
            message = "The phone must enter this PIN once before sending files or notes. Keep it simple to type with the remote.",
            initialPin = state.pin,
            onDismiss = { showPinDialog = false },
            onConfirm = { pin ->
                showPinDialog = false
                onPinChange(pin)
                if (!state.pinEnabled) onPinEnabledChange(true)
            },
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    BeamSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceVariant.copy(alpha = 0.55f),
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.6f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BeamIconBadge(
                    icon = icon,
                    size = 36.dp,
                    iconSize = 20.dp,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface,
                )
            }
            content()
        }
    }
}

@Composable
private fun ServerCard(
    state: BeamUiState,
    portFocus: FocusRequester,
    onChangePort: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SettingsCard(title = "SERVER", icon = Icons.Filled.Settings) {
        SettingRow(
            title = "Server port",
            description = when {
                state.address != null -> "Open ${state.address} on your phone."
                else -> "The phone address is shown on the Inbox screen."
            },
            valueText = state.preferredPort.toString(),
            onClick = onChangePort,
            focusRequester = portFocus,
        )
        if (state.portWasBusy && state.actualPort != null) {
            Text(
                text = "Port ${state.preferredPort} was busy. Beam is using ${state.actualPort}.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.tertiary,
            )
        } else if (state.serverStatus == com.hyperjoker.beam.ui.ServerStatus.FAILED) {
            Text(
                text = state.serverError ?: "The server could not start. Try another port.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
            )
        } else if (state.actualPort != null) {
            Text(
                text = "The server is running on port ${state.actualPort}.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SaveFolderCard(
    state: BeamUiState,
    onSelectPublic: () -> Unit,
    onSelectApp: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val legacyNote = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
    SettingsCard(title = "SAVE FOLDER", icon = Icons.Filled.Home) {
        LocationOption(
            title = "Public folders",
            description = "Photos go to Pictures/Beam, videos to Movies/Beam, other files to Download/Beam.",
            selected = state.saveLocation == StorageLocation.PUBLIC,
            onClick = onSelectPublic,
        )
        LocationOption(
            title = "App folder",
            description = "Files stay in the Beam app folder. No storage permission is needed.",
            selected = state.saveLocation == StorageLocation.APP,
            onClick = onSelectApp,
        )
        Text(
            text = if (legacyNote) {
                "Android 8 and 9 need storage permission for public folders. Without it, files go to the App folder."
            } else {
                "Public folders use MediaStore. No storage permission is needed on Android 10 and newer."
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        BeamSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = colors.surface,
            contentColor = colors.onSurface,
            border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.5f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Free space on the TV",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = if (state.totalBytes > 0L) {
                        "${Formatters.formatBytes(state.freeBytes)} of ${Formatters.formatBytes(state.totalBytes)}"
                    } else {
                        Formatters.formatBytes(state.freeBytes)
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun PinCard(
    state: BeamUiState,
    onOpenPinDialog: () -> Unit,
    onPinEnabledChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SettingsCard(title = "SEND PIN", icon = Icons.Filled.Lock) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = if (state.pinActive) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (state.pinActive) "PIN is on" else "PIN is off",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
                Text(
                    text = if (state.pinActive) {
                        "The phone must enter the 4-digit PIN once before sending files or notes."
                    } else {
                        "Anyone on your Wi-Fi can send files. Turn the PIN on to ask for a 4-digit code on the phone page."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            BeamPill(
                text = if (state.pinActive) "On" else "Off",
                containerColor = if (state.pinActive) colors.primaryContainer else colors.surface,
                contentColor = if (state.pinActive) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BeamChipButton(
                text = if (state.pin.length == 4) "Change PIN" else "Set PIN",
                onClick = onOpenPinDialog,
                compact = true,
            )
            if (state.pinEnabled) {
                BeamChipButton(
                    text = "Turn PIN off",
                    onClick = { onPinEnabledChange(false) },
                    compact = true,
                )
            } else {
                BeamChipButton(
                    text = "Turn PIN on",
                    onClick = { onPinEnabledChange(true) },
                    enabled = state.pin.length == 4,
                    emphasized = true,
                    compact = true,
                )
            }
        }
        Text(
            text = "Current PIN: ${if (state.pin.length == 4) state.pin else "not set"}. The PIN blocks sending and notes from the phone page. Download links work without it.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun LastErrorCard(
    state: BeamUiState,
    onClearLastError: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val error = state.lastError
    SettingsCard(title = "LAST ERROR", icon = Icons.Filled.Warning) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = if (error != null) colors.tertiary else colors.primary,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp),
            )
            Text(
                text = error ?: "No errors. Everything is working.",
                style = MaterialTheme.typography.bodyMedium,
                color = if (error != null) colors.onSurface else colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        if (error != null) {
            BeamChipButton(
                text = "Clear this line",
                onClick = onClearLastError,
                compact = true,
            )
        }
        Text(
            text = "If a transfer or Wi-Fi join fails, this line shows the reason in plain words. Tell the developer what it says.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingRow(
    title: String,
    description: String,
    valueText: String,
    onClick: () -> Unit,
    focusRequester: FocusRequester,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester),
        colors = CardDefaults.colors(
            containerColor = colors.surface,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.onSurface,
            focusedContentColor = colors.inverseOnSurface,
        ),
        scale = CardDefaults.scale(focusedScale = 1.02f),
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (focused) colors.inverseOnSurface else colors.onSurface,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (focused) colors.inverseOnSurface.copy(alpha = 0.75f) else colors.onSurfaceVariant,
                )
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = if (focused) colors.inverseOnSurface else colors.primary,
            )
            BeamPill(text = "Change")
        }
    }
}

@Composable
private fun LocationOption(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.colors(
            containerColor = if (selected) colors.primaryContainer else colors.surface,
            contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
            focusedContainerColor = colors.onSurface,
            focusedContentColor = colors.inverseOnSurface,
        ),
        scale = CardDefaults.scale(focusedScale = 1.02f),
        interactionSource = interactionSource,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp)
                    .border(
                        width = 2.dp,
                        color = if (selected) colors.primary else colors.border,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(colors.primary),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = when {
                        focused -> colors.inverseOnSurface
                        selected -> colors.onPrimaryContainer
                        else -> colors.onSurface
                    },
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        focused -> colors.inverseOnSurface.copy(alpha = 0.75f)
                        selected -> colors.onPrimaryContainer.copy(alpha = 0.8f)
                        else -> colors.onSurfaceVariant
                    },
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

@Composable
private fun HotspotCard(onOpenHotspot: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    SettingsCard(title = "WI-FI & HOTSPOT", icon = Icons.Filled.Share) {
        Text(
            text = "Share with a hotspot in three simple steps.",
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
        )
        Text(
            text = "Turn on the hotspot, scan the big QR code on your phone, then wait for the file. If the TV cannot share a hotspot, connect it to your phone hotspot. Beam reminds you before the one-time Android allow dialog.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BeamChipButton(
                text = "Open hotspot",
                onClick = onOpenHotspot,
                emphasized = true,
                modifier = Modifier.fillMaxWidth(),
            )
            BeamChipButton(
                text = "Open Wi-Fi settings",
                onClick = {
                    val opened = runCatching {
                        val intent = Intent(AndroidSettings.ACTION_WIFI_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    }.isSuccess
                    if (!opened) {
                        Toast.makeText(
                            context,
                            "Open Wi-Fi settings from your TV menu.",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AboutCard(
    onOpenLicenses: () -> Unit,
    onRequestExit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SettingsCard(title = "ABOUT", icon = Icons.Filled.Info) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = "Beam ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.titleLarge,
                color = colors.onSurface,
            )
        }
        Text(
            text = "Send photos, videos and files from your phone to this TV over Wi-Fi. No app is needed on the phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Text(
            text = "Made by Hyperjoker2511. Free and open source under the MIT license.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
        BeamChipButton(
            text = "Open-source licenses",
            onClick = onOpenLicenses,
            modifier = Modifier.fillMaxWidth(),
        )
        BeamChipButton(
            text = "Exit Beam",
            onClick = onRequestExit,
            icon = Icons.AutoMirrored.Filled.ExitToApp,
            destructive = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PrivacyCard() {
    val colors = MaterialTheme.colorScheme
    SettingsCard(title = "PRIVACY", icon = Icons.Filled.Check) {
        Text(
            text = "No ads. No tracking. No accounts.",
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
        )
        Text(
            text = "Files move only between your phone and this TV on your local network. Beam does not send them to the internet and has no Google Play services, Firebase or Cast dependency.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun PortDialog(
    currentPort: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        val colors = MaterialTheme.colorScheme
        val motion = LocalBeamMotion.current
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val progress by animateFloatAsState(
            targetValue = if (shown || !motion) 1f else 0f,
            animationSpec = if (motion) spring(dampingRatio = 0.86f, stiffness = 420f) else tween(0),
            label = "portDialogIn",
        )
        var text by remember(currentPort) { mutableStateOf(currentPort.toString()) }
        val parsed = text.toIntOrNull()
        val valid = parsed != null && parsed in SettingsRepository.MIN_PORT..SettingsRepository.MAX_PORT
        val firstFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(160)
            runCatching { firstFocus.requestFocus() }
        }

        fun adjustPort(delta: Int) {
            text = ((parsed ?: currentPort) + delta)
                .coerceIn(SettingsRepository.MIN_PORT, SettingsRepository.MAX_PORT)
                .toString()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.66f * progress))
                .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
            contentAlignment = Alignment.Center,
        ) {
            BeamSurface(
                modifier = Modifier
                    .padding(20.dp)
                    .widthIn(max = 580.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = progress
                        scaleX = 0.92f + 0.08f * progress
                        scaleY = 0.92f + 0.08f * progress
                    }
                    .pointerInput(Unit) { detectTapGestures(onTap = {}) },
                shape = RoundedCornerShape(28.dp),
                color = colors.surfaceVariant,
                contentColor = colors.onSurface,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, colors.borderVariant),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Change port",
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "Pick a port from 1024 to 65535 with the + and - buttons. If the port is busy, Beam uses the next free port.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    BeamSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        contentColor = colors.onSurface,
                        border = BorderStroke(1.dp, colors.borderVariant),
                    ) {
                        Text(
                            text = text.ifEmpty { "-" },
                            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                            color = if (valid) colors.primary else colors.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                        )
                    }
                    if (!valid) {
                        Text(
                            text = "Use a number from 1024 to 65535.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.error,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(-1000, -100, -1, 1, 100, 1000).forEach { delta ->
                            BeamChipButton(
                                text = if (delta > 0) "+$delta" else "$delta",
                                onClick = { adjustPort(delta) },
                                modifier = Modifier.weight(1f),
                                compact = true,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(8080, 8090, 9000, 9090).forEachIndexed { index, preset ->
                            BeamChipButton(
                                text = preset.toString(),
                                onClick = { text = preset.toString() },
                                emphasized = parsed == preset,
                                focusRequester = if (index == 0) firstFocus else null,
                                modifier = Modifier.weight(1f),
                                compact = true,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    ) {
                        BeamChipButton(
                            text = "Cancel",
                            onClick = onDismiss,
                        )
                        BeamChipButton(
                            text = "Save port",
                            onClick = { if (valid) parsed?.let(onConfirm) },
                            emphasized = true,
                            enabled = valid,
                        )
                    }
                }
            }
        }
    }
}
