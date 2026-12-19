package com.hyperjoker.beam.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.hyperjoker.beam.ui.BeamUiState
import com.hyperjoker.beam.ui.components.BeamBackground
import com.hyperjoker.beam.ui.components.BeamChipButton
import com.hyperjoker.beam.ui.components.BeamDialog
import com.hyperjoker.beam.ui.components.BeamPill
import com.hyperjoker.beam.ui.components.ScreenHeader
import com.hyperjoker.beam.ui.components.TvKeyboardDialog
import com.hyperjoker.beam.ui.components.beamItemAppear
import com.hyperjoker.beam.ui.components.rememberBeamPulse
import com.hyperjoker.beam.util.QrCode
import com.hyperjoker.beam.wifi.WifiNetwork
import com.hyperjoker.beam.wifi.WifiPhase
import com.hyperjoker.beam.wifi.WifiUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class JoinTarget(val ssid: String)

/**
 * Hotspot / Wi-Fi screen: scan nearby networks, type an SSID and password
 * with the remote, join with a plain-English reason on failure, and use the
 * TV hotspot or the two-step phone hotspot guide.
 */
@Composable
fun HotspotScreen(
    state: BeamUiState,
    wifi: WifiUiState,
    joinNoticeShown: Boolean,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onJoin: (String, String) -> Unit,
    onCheckNow: () -> Unit,
    onStartHotspot: () -> Unit,
    onStopHotspot: () -> Unit,
    onMarkJoinNoticeShown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scanFocus = remember { FocusRequester() }
    val goFocus = remember { FocusRequester() }

    fun hasWifiPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    var hasPermission by remember { mutableStateOf(hasWifiPermission()) }
    var pendingAfterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val granted = hasWifiPermission()
        hasPermission = granted
        val action = pendingAfterPermission
        pendingAfterPermission = null
        if (granted && action != null) action()
    }

    fun runWithPermission(action: () -> Unit) {
        if (hasWifiPermission()) {
            hasPermission = true
            action()
        } else {
            pendingAfterPermission = action
            val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            permissionLauncher.launch(permissions)
        }
    }

    var showSsidDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var joinTarget by remember { mutableStateOf<JoinTarget?>(null) }
    var noticeShown by remember { mutableStateOf(joinNoticeShown) }
    var pendingJoin by remember { mutableStateOf<Pair<String, String>?>(null) }

    fun askJoin(ssid: String, password: String) {
        val cleanSsid = ssid.trim()
        if (cleanSsid.isEmpty()) return
        if (!noticeShown) {
            pendingJoin = cleanSsid to password
        } else {
            runWithPermission { onJoin(cleanSsid, password) }
        }
    }

    fun chooseNetwork(network: WifiNetwork) {
        if (!network.secured) {
            askJoin(network.ssid, "")
        } else {
            joinTarget = JoinTarget(network.ssid)
            showPasswordDialog = true
        }
    }

    LaunchedEffect(wifi.connected) {
        if (wifi.connected) {
            delay(140)
            runCatching { goFocus.requestFocus() }
        } else {
            runWithPermission { onScan() }
            delay(220)
            runCatching { scanFocus.requestFocus() }
        }
    }

    DisposableEffect(Unit) {
        onDispose { onStopHotspot() }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = hasWifiPermission()
                onCheckNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val address = state.address
    val beamQr by produceState<ImageBitmap?>(initialValue = null, address) {
        value = if (address != null) {
            withContext(Dispatchers.Default) { QrCode.generate(address, 640) }
        } else {
            null
        }
    }

    val hotspotSsid = wifi.hotspotSsid
    val hotspotPassword = wifi.hotspotPassword
    val hotspotQrText = if (hotspotSsid != null) {
        if (hotspotPassword.isNullOrEmpty()) {
            "WIFI:T:nopass;S:${escapeWifiQr(hotspotSsid)};;"
        } else {
            "WIFI:T:WPA;S:${escapeWifiQr(hotspotSsid)};P:${escapeWifiQr(hotspotPassword)};;"
        }
    } else {
        null
    }
    val hotspotQr by produceState<ImageBitmap?>(initialValue = null, hotspotQrText) {
        value = if (hotspotQrText != null) {
            withContext(Dispatchers.Default) { QrCode.generate(hotspotQrText, 560) }
        } else {
            null
        }
    }

    BeamBackground(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val horizontalMargin = (maxWidth * 0.045f).coerceIn(24.dp, 72.dp)
            val verticalMargin = (maxHeight * 0.045f).coerceIn(16.dp, 48.dp)
            val compactHeight = maxHeight < 620.dp
            val rightWidth = (maxWidth * 0.36f).coerceIn(310.dp, 430.dp)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = horizontalMargin, vertical = verticalMargin),
            ) {
                ScreenHeader(
                    title = "Hotspot / Wi-Fi",
                    onBack = onBack,
                    subtitle = "Check the network, join Wi-Fi or share a hotspot",
                )
                Spacer(Modifier.height(if (compactHeight) 10.dp else 14.dp))

                if (wifi.connected) {
                    ConnectedNetworkCard(
                        wifi = wifi,
                        onBack = onBack,
                        focusRequester = goFocus,
                    )
                } else {
                if (!hasPermission) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = "Permission denied: Beam needs Nearby devices (or Location on older Android) to scan Wi-Fi and join a hotspot.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            BeamChipButton(
                                text = "Allow permission",
                                onClick = { runWithPermission { onScan() } },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Nearby networks
                    Surface(
                        modifier = Modifier
                            .weight(1.15f)
                            .fillMaxHeight(),
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 2.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 18.dp, vertical = if (compactHeight) 14.dp else 18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Nearby Wi-Fi and hotspots",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = when {
                                            wifi.phase == WifiPhase.SCANNING -> "Looking for networks..."
                                            wifi.networks.isEmpty() -> "Tap Scan to look again."
                                            wifi.networks.size == 1 -> "1 network found"
                                            else -> "${wifi.networks.size} networks found"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                BeamChipButton(
                                    text = if (wifi.phase == WifiPhase.SCANNING) "Scanning..." else "Scan",
                                    onClick = { runWithPermission { onScan() } },
                                    icon = Icons.Filled.Refresh,
                                    enabled = wifi.phase != WifiPhase.SCANNING && wifi.phase != WifiPhase.JOINING,
                                    emphasized = true,
                                    focusRequester = scanFocus,
                                )
                            }

                            if (wifi.phase == WifiPhase.SCANNING) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "Looking for nearby Wi-Fi and phone hotspots...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            when {
                                wifi.networks.isNotEmpty() -> {
                                    LazyColumn(
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(top = 2.dp, bottom = 4.dp),
                                        verticalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        itemsIndexed(wifi.networks, key = { _, network -> network.ssid }) { index, network ->
                                            NetworkRow(
                                                network = network,
                                                index = index,
                                                joining = wifi.phase == WifiPhase.JOINING && wifi.busySsid == network.ssid,
                                                onClick = { chooseNetwork(network) },
                                            )
                                        }
                                    }
                                }

                                wifi.message != null -> {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = wifi.message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (wifi.phase == WifiPhase.FAILED) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(horizontal = 18.dp),
                                        )
                                    }
                                }

                                else -> {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "No networks listed yet. Tap Scan. If the phone's hotspot is hidden, type its name below.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(horizontal = 18.dp),
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BeamChipButton(
                                    text = "Type name by hand",
                                    onClick = { showSsidDialog = true },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Text(
                                text = "On a remote: OK picks, Back returns. The keyboard opens for Wi-Fi names.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            )
                        }
                    }

                    // Right column: status and hotspot guide
                    Column(
                        modifier = Modifier
                            .width(rightWidth)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ConnectionCard(wifi = wifi)

                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            tonalElevation = 1.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "HOTSPOT / AP GUIDE",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.5.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                )

                                if (wifi.hotspotRunning && hotspotSsid != null) {
                                    Text(
                                        text = "TV hotspot is on",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "On the phone, open Wi-Fi settings and join \"$hotspotSsid\".",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        val qr = hotspotQr
                                        if (qr != null) {
                                            Box(
                                                modifier = Modifier
                                                    .size(92.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(Color.White)
                                                    .padding(5.dp),
                                            ) {
                                                Image(
                                                    bitmap = qr,
                                                    contentDescription = "QR code to join the TV hotspot",
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            }
                                        }
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                text = "Name: $hotspotSsid",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = "Password: ${if (hotspotPassword.isNullOrEmpty()) "(none)" else hotspotPassword}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = "Scan the QR with the phone camera to join.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    BeamChipButton(
                                        text = "Turn TV hotspot off",
                                        onClick = onStopHotspot,
                                    )
                                } else {
                                    BeamChipButton(
                                        text = if (wifi.hotspotStarting) "Starting TV hotspot..." else "Start TV hotspot",
                                        onClick = { runWithPermission { onStartHotspot() } },
                                        enabled = !wifi.hotspotStarting,
                                        emphasized = true,
                                    )
                                    if (!wifi.hotspotMessage.isNullOrBlank()) {
                                        Text(
                                            text = wifi.hotspotMessage,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (wifi.hotspotRunning) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.tertiary
                                            },
                                        )
                                    }
                                }

                                Text(
                                    text = "If the TV cannot share a hotspot, use the phone hotspot in two steps:",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                                Text(
                                    text = "1. On the phone, open Personal hotspot and turn it on. Keep the phone near the TV.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "2. On the TV, tap Scan (or Type name by hand), pick the phone hotspot name, and enter its password. Accept the TV's one-time allow prompt.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(top = 2.dp),
                                ) {
                                    if (beamQr != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(80.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color.White)
                                                .padding(4.dp),
                                        ) {
                                            Image(
                                                bitmap = beamQr!!,
                                                contentDescription = "QR code for the Beam phone page",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = "Then open the Beam page on the phone:",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = address ?: "Connect the TV to Wi-Fi first, then the address and QR show here.",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (address != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.tertiary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Text(
                                    text = "On Android 10 and newer, the TV shows its own Wi-Fi prompt once. Accept it to allow the join. On some TV boxes the prompt opens the Wi-Fi settings screen.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.9f),
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                    }
                }
                }
            }
        }
    }

    if (showSsidDialog) {
        TvKeyboardDialog(
            title = "Hotspot name",
            hint = "Type the Wi-Fi or hotspot name exactly as it shows on the phone.",
            initialText = "",
            isPassword = false,
            confirmLabel = "Next",
            onDismiss = { showSsidDialog = false },
            onConfirm = { typedSsid ->
                val cleanSsid = typedSsid.trim()
                showSsidDialog = false
                if (cleanSsid.isEmpty()) return@TvKeyboardDialog
                val scanned = wifi.networks.firstOrNull { it.ssid == cleanSsid }
                if (scanned != null && !scanned.secured) {
                    askJoin(cleanSsid, "")
                } else {
                    joinTarget = JoinTarget(cleanSsid)
                    showPasswordDialog = true
                }
            },
        )
    }

    val target = joinTarget
    if (showPasswordDialog && target != null) {
        TvKeyboardDialog(
            title = "Password for \"${target.ssid}\"",
            hint = "Type the password. Leave it empty if this Wi-Fi has no password.",
            initialText = "",
            isPassword = true,
            confirmLabel = "Join",
            allowEmpty = true,
            onDismiss = { showPasswordDialog = false },
            onConfirm = { password ->
                showPasswordDialog = false
                askJoin(target.ssid, password)
            },
        )
    }

    val pending = pendingJoin
    if (pending != null) {
        BeamDialog(
            title = "Android will ask once",
            message = "Before the TV joins \"${pending.first}\", Android shows a one-time \"Allow\" dialog on the TV. You must accept it. On some TV boxes, Android opens the TV's Wi-Fi settings instead of a dialog.",
            confirmLabel = "Join",
            dismissLabel = "Cancel",
            onConfirm = {
                noticeShown = true
                onMarkJoinNoticeShown()
                pendingJoin = null
                runWithPermission { onJoin(pending.first, pending.second) }
            },
            onDismiss = { pendingJoin = null },
        )
    }
}

@Composable
private fun ConnectedNetworkCard(
    wifi: WifiUiState,
    onBack: () -> Unit,
    focusRequester: FocusRequester,
) {
    val colors = MaterialTheme.colorScheme
    val name = wifi.connectionName ?: wifi.connectedSsid ?: "Connected"
    Surface(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(28.dp),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(colors.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = colors.onPrimaryContainer,
                    modifier = Modifier.size(34.dp),
                )
            }
            Text(
                text = "YOU ARE CONNECTED",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp,
                ),
                color = colors.primary,
            )
            Text(
                text = name,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Beam can use this network. The phone page address is ready on the Inbox screen.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            BeamChipButton(
                text = "Let's Go",
                onClick = onBack,
                icon = Icons.Filled.Check,
                emphasized = true,
                focusRequester = focusRequester,
            )
        }
    }
}

@Composable
private fun ConnectionCard(wifi: WifiUiState) {
    val colors = MaterialTheme.colorScheme
    val message = wifi.message
    val phase = wifi.phase
    val connected = wifi.connected

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        tonalElevation = 1.dp,
        border = BorderStroke(
            width = 1.dp,
            color = when {
                connected && phase != WifiPhase.JOINING -> colors.primary.copy(alpha = 0.7f)
                phase == WifiPhase.FAILED -> colors.error.copy(alpha = 0.55f)
                else -> colors.outlineVariant.copy(alpha = 0.42f)
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = "CONNECTION",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp,
                ),
                color = colors.primary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    phase == WifiPhase.JOINING -> CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary,
                    )
                    connected -> Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(colors.primary),
                    )
                    phase == WifiPhase.SCANNING -> CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary,
                    )
                    phase == WifiPhase.FAILED -> Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = colors.error,
                        modifier = Modifier.size(18.dp),
                    )
                    else -> Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(colors.outline),
                    )
                }
                Text(
                    text = when {
                        phase == WifiPhase.JOINING && wifi.busySsid != null -> "Joining \"${wifi.busySsid}\"..."
                        connected && wifi.connectedSsid != null -> "Connected to \"${wifi.connectedSsid}\""
                        connected -> wifi.connectionName ?: "Connected"
                        phase == WifiPhase.FAILED -> "Not joined"
                        else -> "Not joined yet"
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!message.isNullOrBlank()) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        connected -> colors.primary
                        phase == WifiPhase.FAILED -> colors.error
                        else -> colors.onSurfaceVariant
                    },
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (wifi.rememberedSsid != null) {
                Text(
                    text = "Saved network: \"${wifi.rememberedSsid}\". Beam tries it again when Receive mode opens.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.85f),
                )
            }
            if (message.isNullOrBlank() && !connected && phase == WifiPhase.IDLE) {
                Text(
                    text = "Pick a network on the left, or type the hotspot name by hand.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun NetworkRow(
    network: WifiNetwork,
    index: Int,
    joining: Boolean,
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
            focused -> 1.025f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f),
        label = "wifiRowScale",
    )
    val shape = RoundedCornerShape(18.dp)
    val container by animateColorAsState(
        targetValue = if (focused) colors.primaryContainer else colors.surfaceContainerHigh,
        label = "wifiRowContainer",
    )
    val titleColor = if (focused) colors.onPrimaryContainer else colors.onSurface
    val subColor = if (focused) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .beamItemAppear(index)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(container)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) colors.primary.copy(alpha = 0.58f + 0.42f * pulse) else colors.outlineVariant.copy(alpha = 0.4f),
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = if (network.secured) "Locked" else "Open",
            tint = if (network.secured) titleColor else subColor.copy(alpha = 0.45f),
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = network.ssid,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${signalText(network.signalLevel)}  \u00b7  ${if (network.secured) "Password needed" else "Open network"}",
                style = MaterialTheme.typography.labelSmall,
                color = subColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (joining) {
            BeamPill(
                text = "Joining...",
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
            )
        } else if (network.saved) {
            BeamPill(
                text = "Saved",
                containerColor = if (focused) colors.primary else colors.primaryContainer,
                contentColor = if (focused) colors.onPrimary else colors.onPrimaryContainer,
            )
        }
    }
}

private fun signalText(level: Int): String = when {
    level >= -55 -> "Strong signal"
    level >= -70 -> "Okay signal"
    else -> "Weak signal"
}

private fun escapeWifiQr(value: String): String = value
    .replace("\\", "\\\\")
    .replace(";", "\\;")
    .replace(",", "\\,")
    .replace(":", "\\:")
    .replace("\"", "\\\"")
