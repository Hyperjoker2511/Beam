package com.hyperjoker.beam.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.hyperjoker.beam.BuildConfig
import com.hyperjoker.beam.data.SettingsRepository
import com.hyperjoker.beam.data.StorageLocation
import com.hyperjoker.beam.ui.BeamUiState
import com.hyperjoker.beam.ui.components.BeamBackground
import com.hyperjoker.beam.ui.components.BeamChipButton
import com.hyperjoker.beam.ui.components.BeamIconBadge
import com.hyperjoker.beam.ui.components.BeamPill
import com.hyperjoker.beam.ui.components.LocalBeamMotion
import com.hyperjoker.beam.ui.components.ScreenHeader
import com.hyperjoker.beam.ui.components.TvPinDialog
import com.hyperjoker.beam.ui.components.rememberBeamPulse
import com.hyperjoker.beam.util.Formatters
import kotlinx.coroutines.delay

/**
 * Settings: server port, save folder, hotspot hint, about, licenses,
 * and an explicit Exit button. All controls work with the D-pad.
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

    // Focus the port row on entry and again after the port dialog closes.
    LaunchedEffect(showPortDialog) {
        if (!showPortDialog) {
            delay(180)
            runCatching { portFocus.requestFocus() }
        }
    }

    BeamBackground(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val horizontalMargin = (maxWidth * 0.045f).coerceIn(24.dp, 72.dp)
            val verticalMargin = (maxHeight * 0.055f).coerceIn(18.dp, 56.dp)
            val twoColumns = maxWidth >= 760.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = horizontalMargin, vertical = verticalMargin),
            ) {
                ScreenHeader(
                    title = "Settings",
                    onBack = onBack,
                    subtitle = "Server, save folder, PIN and app info",
                )
                Spacer(Modifier.height(16.dp))

                if (twoColumns) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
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
                            Spacer(Modifier.height(8.dp))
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
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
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
                        LastErrorCard(
                            state = state,
                            onClearLastError = onClearLastError,
                        )
                        HotspotCard(onOpenHotspot = onOpenHotspot)
                        AboutCard(
                            onOpenLicenses = onOpenLicenses,
                            onRequestExit = onRequestExit,
                        )
                        PrivacyCard()
                        Spacer(Modifier.height(8.dp))
                    }
                }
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
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.48f)),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BeamIconBadge(
                    icon = icon,
                    size = 38.dp,
                    iconSize = 21.dp,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                    ),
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
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceContainerHigh,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                containerColor = if (state.pinActive) colors.primaryContainer else colors.surfaceContainerHighest,
                contentColor = if (state.pinActive) colors.onPrimaryContainer else colors.onSurfaceVariant,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BeamChipButton(
                text = if (state.pin.length == 4) "Change PIN" else "Set PIN",
                onClick = onOpenPinDialog,
            )
            if (state.pinEnabled) {
                BeamChipButton(
                    text = "Turn PIN off",
                    onClick = { onPinEnabledChange(false) },
                )
            } else {
                BeamChipButton(
                    text = "Turn PIN on",
                    onClick = { onPinEnabledChange(true) },
                    enabled = state.pin.length == 4,
                    emphasized = true,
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
    val pressed by interactionSource.collectIsPressedAsState()
    val pulse = rememberBeamPulse(focused)
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.98f
            focused -> 1.025f + 0.006f * pulse
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f),
        label = "settingScale",
    )
    val shape = RoundedCornerShape(20.dp)
    val container by animateColorAsState(
        targetValue = if (focused) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
        label = "settingContainer",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(container)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) colors.primary.copy(alpha = 0.58f + 0.42f * pulse) else colors.outlineVariant.copy(alpha = 0.5f),
                shape = shape,
            )
            .focusRequester(focusRequester)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
        Text(
            text = valueText,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = if (focused) colors.primary else colors.onSurface,
        )
        BeamPill(
            text = "Change",
            containerColor = if (focused) colors.primary else colors.primaryContainer,
            contentColor = if (focused) colors.onPrimary else colors.onPrimaryContainer,
        )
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
    val pressed by interactionSource.collectIsPressedAsState()
    val pulse = rememberBeamPulse(focused)
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.98f
            focused -> 1.02f + 0.006f * pulse
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 480f),
        label = "locationScale",
    )
    val dotScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "locationDot",
    )
    val shape = RoundedCornerShape(20.dp)
    val container by animateColorAsState(
        targetValue = if (focused) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
        label = "locationContainer",
    )
    val borderColor = when {
        focused -> colors.primary.copy(alpha = 0.58f + 0.42f * pulse)
        selected -> colors.primary.copy(alpha = 0.55f)
        else -> colors.outlineVariant.copy(alpha = 0.5f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(container)
            .border(if (focused) 2.dp else 1.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(16.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp)
                .border(
                    width = 2.dp,
                    color = if (selected || focused) colors.primary else colors.outline,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .graphicsLayer {
                        scaleX = dotScale
                        scaleY = dotScale
                        alpha = dotScale
                    }
                    .clip(CircleShape)
                    .background(colors.primary),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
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
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BeamChipButton(
                text = "Open hotspot",
                onClick = onOpenHotspot,
                emphasized = true,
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
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BeamChipButton(
                text = "Open-source licenses",
                onClick = onOpenLicenses,
            )
            BeamChipButton(
                text = "Exit Beam",
                onClick = onRequestExit,
                icon = Icons.AutoMirrored.Filled.ExitToApp,
                destructive = true,
            )
        }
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
        val fieldFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(140)
            runCatching { fieldFocus.requestFocus() }
        }

        fun adjustPort(value: Int) {
            text = value.coerceIn(SettingsRepository.MIN_PORT, SettingsRepository.MAX_PORT).toString()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.66f * progress))
                .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .padding(20.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = progress
                        scaleX = 0.92f + 0.08f * progress
                        scaleY = 0.92f + 0.08f * progress
                    }
                    .pointerInput(Unit) { detectTapGestures(onTap = {}) },
                shape = RoundedCornerShape(30.dp),
                color = colors.surfaceContainerHigh,
                contentColor = colors.onSurface,
                tonalElevation = 6.dp,
                shadowElevation = 24.dp,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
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
                        text = "Pick a port from 1024 to 65535. If the port is busy, Beam uses the next free port.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = text,
                        onValueChange = { input ->
                            text = input.filter { it.isDigit() }.take(5)
                        },
                        label = { Text("Port") },
                        singleLine = true,
                        isError = text.isNotEmpty() && !valid,
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(fieldFocus),
                    )
                    if (!valid) {
                        Text(
                            text = if (text.isEmpty()) "Enter a port number." else "Use a number from 1024 to 65535.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.error,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(-100, -1, 1, 100).forEach { delta ->
                            BeamChipButton(
                                text = if (delta > 0) "+$delta" else "$delta",
                                onClick = { adjustPort((parsed ?: currentPort) + delta) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(8080, 8090, 9000, 9090).forEach { preset ->
                            BeamChipButton(
                                text = preset.toString(),
                                onClick = { text = preset.toString() },
                                emphasized = parsed == preset,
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
