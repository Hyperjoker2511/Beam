package com.hyperjoker.beam.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.storage.UploadProgress
import com.hyperjoker.beam.ui.BeamUiState
import com.hyperjoker.beam.ui.components.BeamBackground
import com.hyperjoker.beam.ui.components.BeamDialog
import com.hyperjoker.beam.ui.components.BeamIconBadge
import com.hyperjoker.beam.ui.components.BeamPill
import com.hyperjoker.beam.ui.components.BeamProgressBar
import com.hyperjoker.beam.ui.components.ScreenHeader
import com.hyperjoker.beam.ui.components.TvKeyboardDialog
import com.hyperjoker.beam.ui.components.beamItemAppear
import com.hyperjoker.beam.ui.components.rememberBeamPulse
import com.hyperjoker.beam.util.Formatters
import com.hyperjoker.beam.util.QrCode
import com.hyperjoker.beam.wifi.WifiNetwork
import com.hyperjoker.beam.wifi.WifiPhase
import com.hyperjoker.beam.wifi.WifiUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class JoinTarget(val ssid: String)

private val WizardStepLabels = listOf(
    "Turn on hotspot",
    "Join and scan",
    "Wait for file",
)

/**
 * Share by hotspot wizard:
 * 1. Turn on the TV hotspot with one button.
 * 2. Show the address and a large QR code for the phone.
 * 3. Show upload progress and a clear done screen.
 *
 * If the TV cannot start its own hotspot, the same step 1 offers one
 * fallback: connect the TV to a phone hotspot.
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
    val step1Focus = remember { FocusRequester() }
    val scanFocus = remember { FocusRequester() }
    val step2Focus = remember { FocusRequester() }
    val step3Focus = remember { FocusRequester() }

    fun hasWifiPermission(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    var hasPermission by remember { mutableStateOf(hasWifiPermission()) }
    var permissionDenied by remember { mutableStateOf(false) }
    var pendingAfterPermission by remember { mutableStateOf<(() -> Unit)?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val granted = hasWifiPermission()
        hasPermission = granted
        permissionDenied = !granted
        val action = pendingAfterPermission
        pendingAfterPermission = null
        if (granted && action != null) action()
    }

    fun runWithPermission(action: () -> Unit) {
        if (hasWifiPermission()) {
            hasPermission = true
            permissionDenied = false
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

    var step by remember { mutableStateOf(0) }
    var usePhoneHotspot by remember { mutableStateOf(false) }
    var showSsidDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var joinTarget by remember { mutableStateOf<JoinTarget?>(null) }
    var noticeShown by remember { mutableStateOf(joinNoticeShown) }
    var pendingJoin by remember { mutableStateOf<Pair<String, String>?>(null) }

    // Files that already existed before step 2 started. New files are the upload result.
    var baselineIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var sawActiveUpload by remember { mutableStateOf(false) }
    var autoMovedForUpload by remember { mutableStateOf(false) }

    fun startConnectStep() {
        baselineIds = state.files.map { it.id }.toSet()
        sawActiveUpload = false
        autoMovedForUpload = false
        step = 1
    }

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

    DisposableEffect(Unit) {
        onDispose { onStopHotspot() }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = hasWifiPermission()
                if (hasPermission) permissionDenied = false
                onCheckNow()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val address = state.address
    val qr by produceState<ImageBitmap?>(initialValue = null, address) {
        value = if (address != null) {
            withContext(Dispatchers.Default) { QrCode.generate(address, 900) }
        } else {
            null
        }
    }

    val hotspotSsid = wifi.hotspotSsid
    val hotspotPassword = wifi.hotspotPassword
    val hotspotReady = wifi.hotspotRunning && hotspotSsid != null
    val hotspotError = wifi.hotspotMessage?.takeIf { message ->
        !wifi.hotspotStarting && !wifi.hotspotRunning && message.isNotBlank() &&
            !message.equals("The TV hotspot is off.", ignoreCase = true)
    }
    val phoneHotspotName = wifi.connectedSsid ?: wifi.connectionName
    val phoneHotspotReady = usePhoneHotspot && wifi.connected

    // Step 1 -> Step 2 when the TV hotspot starts.
    LaunchedEffect(wifi.hotspotRunning, hotspotSsid) {
        if (wifi.hotspotRunning && hotspotSsid != null && step == 0) {
            delay(220)
            startConnectStep()
        }
    }

    // Step 1 fallback -> Step 2 when the TV joins the phone hotspot.
    LaunchedEffect(wifi.connected, usePhoneHotspot) {
        if (usePhoneHotspot && wifi.connected && step == 0) {
            delay(220)
            startConnectStep()
        }
    }

    // Step 2 -> Step 3 when an upload starts. Do not trap a manual Back press.
    LaunchedEffect(state.activeUploads.isNotEmpty(), step) {
        val sending = state.activeUploads.isNotEmpty()
        if (!sending) {
            autoMovedForUpload = false
        } else {
            sawActiveUpload = true
            if (step == 1 && !autoMovedForUpload) {
                autoMovedForUpload = true
                step = 2
            }
        }
    }

    val newFiles = state.files.filter { it.id !in baselineIds }

    fun handleBack() {
        when {
            step > 0 -> step -= 1
            usePhoneHotspot -> usePhoneHotspot = false
            else -> onBack()
        }
    }

    BackHandler(enabled = step > 0 || usePhoneHotspot) { handleBack() }

    BeamBackground(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val horizontalMargin = (maxWidth * 0.045f).coerceIn(24.dp, 72.dp)
            val verticalMargin = (maxHeight * 0.04f).coerceIn(16.dp, 42.dp)
            val compactHeight = maxHeight < 640.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = horizontalMargin, vertical = verticalMargin),
            ) {
                ScreenHeader(
                    title = "Share by hotspot",
                    onBack = { handleBack() },
                    subtitle = "Three simple steps from phone to TV",
                )
                Spacer(Modifier.height(if (compactHeight) 10.dp else 14.dp))
                WizardStepper(
                    currentStep = step,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(if (compactHeight) 10.dp else 16.dp))

                AnimatedContent(
                    targetState = step,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    transitionSpec = {
                        val forward = targetState > initialState
                        val enter = slideInHorizontally(tween(260)) { width ->
                            if (forward) width / 8 else -width / 8
                        } + fadeIn(tween(220))
                        val exit = slideOutHorizontally(tween(190)) { width ->
                            if (forward) -width / 10 else width / 10
                        } + fadeOut(tween(150))
                        enter togetherWith exit
                    },
                    label = "hotspotWizardStep",
                ) { currentStep ->
                    when (currentStep) {
                        0 -> StepTurnOn(
                            wifi = wifi,
                            hotspotReady = hotspotReady,
                            hotspotSsid = hotspotSsid,
                            hotspotError = hotspotError,
                            permissionDenied = permissionDenied,
                            usePhoneHotspot = usePhoneHotspot,
                            hasPermission = hasPermission,
                            compactHeight = compactHeight,
                            primaryFocus = step1Focus,
                            scanFocus = scanFocus,
                            onStartHotspot = { runWithPermission { onStartHotspot() } },
                            onStopHotspot = onStopHotspot,
                            onContinue = { step = 1 },
                            onUsePhoneHotspot = {
                                usePhoneHotspot = true
                                runWithPermission { onScan() }
                            },
                            onUseTvHotspot = { usePhoneHotspot = false },
                            onScan = { runWithPermission { onScan() } },
                            onChooseNetwork = { network -> chooseNetwork(network) },
                            onTypeName = { showSsidDialog = true },
                            onAllowPermission = { runWithPermission { onScan() } },
                            modifier = Modifier.fillMaxSize(),
                        )
                        1 -> StepConnect(
                            address = address,
                            qr = qr,
                            hotspotReady = hotspotReady,
                            hotspotSsid = hotspotSsid,
                            hotspotPassword = hotspotPassword,
                            phoneHotspotReady = phoneHotspotReady,
                            phoneHotspotName = phoneHotspotName,
                            compactHeight = compactHeight,
                            primaryFocus = step2Focus,
                            onBackStep = { step = 0 },
                            onNext = {
                                baselineIds = state.files.map { it.id }.toSet()
                                sawActiveUpload = state.activeUploads.isNotEmpty()
                                autoMovedForUpload = state.activeUploads.isNotEmpty()
                                step = 2
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        else -> StepWait(
                            activeUploads = state.activeUploads,
                            newFiles = newFiles,
                            sawActiveUpload = sawActiveUpload,
                            compactHeight = compactHeight,
                            primaryFocus = step3Focus,
                            onShowQr = { step = 1 },
                            onDone = onBack,
                            onSendAnother = {
                                baselineIds = state.files.map { it.id }.toSet()
                                sawActiveUpload = false
                                autoMovedForUpload = false
                                step = 1
                            },
                            onRestartWaiting = { sawActiveUpload = false },
                            modifier = Modifier.fillMaxSize(),
                        )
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
private fun WizardStepper(
    currentStep: Int,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        WizardStepLabels.forEachIndexed { index, label ->
            val active = index == currentStep
            val done = index < currentStep
            val container = when {
                active -> colors.primaryContainer
                done -> colors.surfaceContainerHigh
                else -> colors.surfaceContainer
            }
            val content = when {
                active -> colors.onPrimaryContainer
                done -> colors.onSurface
                else -> colors.onSurfaceVariant
            }
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(18.dp),
                color = container,
                contentColor = content,
                border = BorderStroke(
                    width = if (active) 2.dp else 1.dp,
                    color = if (active) colors.primary else colors.outlineVariant.copy(alpha = 0.45f),
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    active -> colors.primary
                                    done -> colors.primaryContainer
                                    else -> colors.surfaceContainerHighest
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Done",
                                tint = colors.onPrimaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = if (active) colors.onPrimary else colors.onSurfaceVariant,
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "STEP ${index + 1}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp,
                            ),
                            color = if (active) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant,
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = content,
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
private fun StepTurnOn(
    wifi: WifiUiState,
    hotspotReady: Boolean,
    hotspotSsid: String?,
    hotspotError: String?,
    permissionDenied: Boolean,
    usePhoneHotspot: Boolean,
    hasPermission: Boolean,
    compactHeight: Boolean,
    primaryFocus: FocusRequester,
    scanFocus: FocusRequester,
    onStartHotspot: () -> Unit,
    onStopHotspot: () -> Unit,
    onContinue: () -> Unit,
    onUsePhoneHotspot: () -> Unit,
    onUseTvHotspot: () -> Unit,
    onScan: () -> Unit,
    onChooseNetwork: (WifiNetwork) -> Unit,
    onTypeName: () -> Unit,
    onAllowPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(usePhoneHotspot) {
        delay(180)
        runCatching {
            (if (usePhoneHotspot) scanFocus else primaryFocus).requestFocus()
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(30.dp),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
    ) {
        if (usePhoneHotspot) {
            PhoneHotspotPanel(
                wifi = wifi,
                permissionDenied = permissionDenied,
                hasPermission = hasPermission,
                compactHeight = compactHeight,
                scanFocus = scanFocus,
                onScan = onScan,
                onAllowPermission = onAllowPermission,
                onChooseNetwork = onChooseNetwork,
                onTypeName = onTypeName,
                onUseTvHotspot = onUseTvHotspot,
            )
        } else {
            val errorText = if (permissionDenied) {
                "Beam needs Nearby devices (or Location on older Android) permission. Allow it for Beam in the TV settings, then tap Try again."
            } else {
                hotspotError
            }
            val statusTitle: String
            val statusSub: String
            when {
                wifi.hotspotStarting -> {
                    statusTitle = "Starting hotspot..."
                    statusSub = "This takes a few seconds."
                }
                hotspotReady -> {
                    statusTitle = "Hotspot is on"
                    statusSub = "\"${hotspotSsid ?: "Beam"}\" is ready for your phone."
                }
                errorText != null -> {
                    statusTitle = "Hotspot did not start"
                    statusSub = errorText.orEmpty()
                }
                else -> {
                    statusTitle = "Hotspot is off"
                    statusSub = "Tap Turn on hotspot to start."
                }
            }
            val statusError = errorText != null && !hotspotReady && !wifi.hotspotStarting

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (compactHeight) 16.dp else 24.dp, vertical = if (compactHeight) 14.dp else 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compactHeight) 9.dp else 13.dp),
                ) {
                    BeamIconBadge(
                        icon = Icons.Filled.Share,
                        size = if (compactHeight) 62.dp else 82.dp,
                        iconSize = if (compactHeight) 32.dp else 42.dp,
                    )
                    Text(
                        text = "STEP 1 OF 3",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp,
                        ),
                        color = colors.primary,
                    )
                    Text(
                        text = "Turn on your TV hotspot",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Your TV shares its own Wi-Fi. Your phone does not need home Wi-Fi.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 680.dp),
                    )

                    Surface(
                        modifier = Modifier
                            .widthIn(max = 660.dp)
                            .fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surfaceContainerHigh,
                        contentColor = colors.onSurface,
                        border = BorderStroke(
                            width = 1.dp,
                            color = when {
                                statusError -> colors.error.copy(alpha = 0.55f)
                                hotspotReady -> colors.primary.copy(alpha = 0.55f)
                                else -> colors.outlineVariant.copy(alpha = 0.45f)
                            },
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(13.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            statusError -> colors.errorContainer
                                            hotspotReady -> colors.primaryContainer
                                            else -> colors.surfaceContainerHighest
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    wifi.hotspotStarting -> CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        strokeWidth = 2.5.dp,
                                        color = colors.primary,
                                    )
                                    hotspotReady -> Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = colors.onPrimaryContainer,
                                        modifier = Modifier.size(24.dp),
                                    )
                                    statusError -> Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = colors.onErrorContainer,
                                        modifier = Modifier.size(24.dp),
                                    )
                                    else -> Icon(
                                        imageVector = Icons.Filled.Share,
                                        contentDescription = null,
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = statusTitle,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (statusError) colors.error else colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = statusSub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (statusError) colors.error else colors.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (hotspotReady) {
                                BeamPill(
                                    text = "On",
                                    containerColor = colors.primaryContainer,
                                    contentColor = colors.onPrimaryContainer,
                                )
                            }
                        }
                    }

                    val buttonText = when {
                        hotspotReady -> "Continue to Step 2"
                        wifi.hotspotStarting -> "Starting hotspot..."
                        errorText != null -> "Try again"
                        else -> "Turn on hotspot"
                    }
                    val buttonIcon = when {
                        hotspotReady -> Icons.Filled.Check
                        wifi.hotspotStarting -> Icons.Filled.Refresh
                        errorText != null -> Icons.Filled.Refresh
                        else -> Icons.Filled.Share
                    }
                    WizardButton(
                        text = buttonText,
                        onClick = if (hotspotReady) onContinue else onStartHotspot,
                        icon = buttonIcon,
                        emphasized = true,
                        enabled = !wifi.hotspotStarting,
                        loading = wifi.hotspotStarting,
                        focusRequester = primaryFocus,
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxWidth(),
                    )

                    if (hotspotReady) {
                        WizardButton(
                            text = "Turn off hotspot",
                            onClick = onStopHotspot,
                            icon = Icons.Filled.Lock,
                            modifier = Modifier
                                .widthIn(max = 560.dp)
                                .fillMaxWidth(),
                        )
                    } else if (errorText != null && !wifi.hotspotStarting) {
                        WizardButton(
                            text = "Use phone hotspot instead",
                            onClick = onUsePhoneHotspot,
                            icon = Icons.Filled.Lock,
                            modifier = Modifier
                                .widthIn(max = 560.dp)
                                .fillMaxWidth(),
                        )
                    }

                    Text(
                        text = "On the phone, you will join this hotspot and scan a QR code. Keep the TV on this screen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 660.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneHotspotPanel(
    wifi: WifiUiState,
    permissionDenied: Boolean,
    hasPermission: Boolean,
    compactHeight: Boolean,
    scanFocus: FocusRequester,
    onScan: () -> Unit,
    onAllowPermission: () -> Unit,
    onChooseNetwork: (WifiNetwork) -> Unit,
    onTypeName: () -> Unit,
    onUseTvHotspot: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val (statusTitle, statusSub, statusError) = when {
        permissionDenied -> Triple(
            "Permission needed",
            "Allow Nearby devices (or Location on older Android) for Beam, then tap Allow permission.",
            true,
        )
        wifi.connected -> Triple(
            "Connected to ${wifi.connectionName ?: wifi.connectedSsid ?: "your phone"}",
            "Your TV uses this phone hotspot. Go to Step 2.",
            false,
        )
        wifi.phase == WifiPhase.JOINING -> Triple(
            "Joining \"${wifi.busySsid ?: "hotspot"}\"...",
            wifi.message ?: "Accept the TV prompt if it shows.",
            false,
        )
        wifi.phase == WifiPhase.FAILED -> Triple(
            "Could not connect",
            wifi.message ?: "Check the hotspot name and password, then try again.",
            true,
        )
        wifi.phase == WifiPhase.SCANNING -> Triple(
            "Looking for hotspots...",
            "Turn on the phone hotspot and keep it near the TV.",
            false,
        )
        else -> Triple(
            "Not connected yet",
            wifi.message ?: "Turn on your phone hotspot, then tap Scan for hotspots.",
            false,
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = if (compactHeight) 16.dp else 24.dp, vertical = if (compactHeight) 14.dp else 20.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
                            modifier = Modifier
                    .widthIn(max = 900.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(if (compactHeight) 9.dp else 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BeamIconBadge(
                    icon = Icons.Filled.Lock,
                    size = if (compactHeight) 52.dp else 64.dp,
                    iconSize = if (compactHeight) 27.dp else 34.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "STEP 1 OF 3 · PHONE HOTSPOT",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp,
                        ),
                        color = colors.primary,
                    )
                    Text(
                        text = "Use your phone hotspot",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                    )
                }
            }
            Text(
                text = "Turn on your phone's hotspot first. Then scan for it below and pick it on the TV.",
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant,
            )

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = colors.surfaceContainerHigh,
                contentColor = colors.onSurface,
                border = BorderStroke(
                    width = 1.dp,
                    color = when {
                        statusError -> colors.error.copy(alpha = 0.55f)
                        wifi.connected -> colors.primary.copy(alpha = 0.55f)
                        else -> colors.outlineVariant.copy(alpha = 0.45f)
                    },
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                ) {
                    when {
                        wifi.phase == WifiPhase.SCANNING || wifi.phase == WifiPhase.JOINING -> CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp,
                            color = colors.primary,
                        )
                        wifi.connected -> Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(26.dp),
                        )
                        statusError -> Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = null,
                            tint = colors.error,
                            modifier = Modifier.size(26.dp),
                        )
                        else -> Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = statusTitle,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (statusError) colors.error else colors.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = statusSub,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (statusError) colors.error else colors.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            WizardButton(
                text = if (wifi.phase == WifiPhase.SCANNING) "Looking for hotspots..." else "Scan for hotspots",
                onClick = onScan,
                icon = Icons.Filled.Refresh,
                emphasized = !wifi.connected,
                enabled = wifi.phase != WifiPhase.SCANNING && wifi.phase != WifiPhase.JOINING,
                loading = wifi.phase == WifiPhase.SCANNING,
                focusRequester = scanFocus,
                modifier = Modifier.fillMaxWidth(),
            )

            if (permissionDenied || !hasPermission) {
                WizardButton(
                    text = "Allow permission",
                    onClick = onAllowPermission,
                    icon = Icons.Filled.Warning,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (wifi.networks.isNotEmpty()) {
                Text(
                    text = "Pick your phone hotspot",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    wifi.networks.take(6).forEachIndexed { index, network ->
                        WizardNetworkRow(
                            network = network,
                            index = index,
                            joining = wifi.phase == WifiPhase.JOINING && wifi.busySsid == network.ssid,
                            onClick = { onChooseNetwork(network) },
                        )
                    }
                }
                if (wifi.networks.size > 6) {
                    Text(
                        text = "${wifi.networks.size} hotspots found. If yours is not listed, type its name by hand.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            } else if (wifi.phase == WifiPhase.IDLE && wifi.message.isNullOrBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surfaceContainerHigh,
                    border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = "No hotspots listed yet. Turn on the phone hotspot, then tap Scan for hotspots.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }

            WizardButton(
                text = "Type hotspot name by hand",
                onClick = onTypeName,
                icon = Icons.Filled.Lock,
                modifier = Modifier.fillMaxWidth(),
            )
            WizardButton(
                text = "Use the TV hotspot instead",
                onClick = onUseTvHotspot,
                icon = Icons.Filled.Share,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun StepConnect(
    address: String?,
    qr: ImageBitmap?,
    hotspotReady: Boolean,
    hotspotSsid: String?,
    hotspotPassword: String?,
    phoneHotspotReady: Boolean,
    phoneHotspotName: String?,
    compactHeight: Boolean,
    primaryFocus: FocusRequester,
    onBackStep: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val qrSize = if (compactHeight) 190.dp else 270.dp
    val networkReady = hotspotReady || phoneHotspotReady
    val hasCredentials = hotspotReady && hotspotSsid != null

    LaunchedEffect(Unit) {
        delay(180)
        runCatching { primaryFocus.requestFocus() }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(30.dp),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (compactHeight) 18.dp else 26.dp, vertical = if (compactHeight) 14.dp else 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 8.dp else 12.dp),
            ) {
                Text(
                    text = "STEP 2 OF 3",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp,
                    ),
                    color = colors.primary,
                )
                Text(
                    text = "Scan this code on your phone",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )

                Row(
                    modifier = Modifier
                        .widthIn(max = 1180.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (compactHeight) 18.dp else 26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(qrSize)
                            .clip(RoundedCornerShape(24.dp))
                            .background(if (qr != null) Color.White else colors.surfaceContainerHighest)
                            .border(
                                width = 1.dp,
                                color = colors.outlineVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(24.dp),
                            )
                            .padding(if (qr != null) 8.dp else 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val image = qr
                        if (image != null) {
                            Image(
                                bitmap = image,
                                contentDescription = "QR code for $address",
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 3.dp,
                                    color = colors.primary,
                                )
                                Text(
                                    text = if (address == null) "Waiting for address..." else "Making QR code...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(if (compactHeight) 8.dp else 10.dp),
                    ) {
                        if (hasCredentials) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer,
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "1 · JOIN THIS WI-FI ON YOUR PHONE",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.1.sp,
                                        ),
                                    )
                                    Text(
                                        text = hotspotSsid.orEmpty(),
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = colors.onPrimaryContainer,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (hotspotPassword.isNullOrEmpty()) {
                                            "No password needed"
                                        } else {
                                            "Password: $hotspotPassword"
                                        },
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onPrimaryContainer,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        } else if (phoneHotspotReady) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = colors.primaryContainer,
                                contentColor = colors.onPrimaryContainer,
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "CONNECTED TO YOUR PHONE HOTSPOT",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.1.sp,
                                        ),
                                    )
                                    Text(
                                        text = phoneHotspotName ?: "Phone hotspot",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Keep the phone on its hotspot while you send.",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        } else {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = colors.errorContainer,
                                contentColor = colors.onErrorContainer,
                                border = BorderStroke(1.dp, colors.error.copy(alpha = 0.45f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = colors.onErrorContainer,
                                        modifier = Modifier.size(24.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Hotspot is off",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        )
                                        Text(
                                            text = "Go back one step and turn it on again.",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = "2 · OPEN THIS ADDRESS",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.1.sp,
                            ),
                            color = colors.primary,
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = colors.surfaceContainerHigh,
                            contentColor = colors.onSurface,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (address != null) colors.primary.copy(alpha = 0.45f) else colors.outlineVariant.copy(alpha = 0.45f),
                            ),
                        ) {
                            Text(
                                text = address ?: if (networkReady) "Waiting for the TV address..." else "Turn on the hotspot to get the address.",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, lineHeight = 28.sp),
                                color = if (address != null) colors.primary else colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                            )
                        }
                        Text(
                            text = if (phoneHotspotReady) {
                                "On the phone that shares the hotspot: open this address, pick a file and tap Send to TV."
                            } else {
                                "On your phone: join the Wi-Fi above, scan this QR or type this address, pick a file and tap Send to TV."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            WizardButton(
                                text = "Back",
                                onClick = onBackStep,
                                icon = Icons.AutoMirrored.Filled.ArrowBack,
                                modifier = Modifier.weight(0.42f),
                            )
                            WizardButton(
                                text = "Next: Wait for file",
                                onClick = onNext,
                                icon = Icons.AutoMirrored.Filled.Send,
                                emphasized = true,
                                enabled = address != null,
                                focusRequester = primaryFocus,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepWait(
    activeUploads: List<UploadProgress>,
    newFiles: List<BeamFile>,
    sawActiveUpload: Boolean,
    compactHeight: Boolean,
    primaryFocus: FocusRequester,
    onShowQr: () -> Unit,
    onDone: () -> Unit,
    onSendAnother: () -> Unit,
    onRestartWaiting: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val doneFile = newFiles.maxByOrNull { it.receivedAt }
    val interrupted = sawActiveUpload && activeUploads.isEmpty() && newFiles.isEmpty()
    val stage = when {
        activeUploads.isNotEmpty() -> "progress"
        doneFile != null -> "done"
        interrupted -> "interrupted"
        else -> "waiting"
    }

    LaunchedEffect(stage) {
        delay(180)
        runCatching { primaryFocus.requestFocus() }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(30.dp),
        color = colors.surfaceContainer,
        contentColor = colors.onSurface,
        tonalElevation = 2.dp,
        border = BorderStroke(
            width = if (stage == "done") 1.5.dp else 1.dp,
            color = when (stage) {
                "done" -> colors.primary.copy(alpha = 0.6f)
                "interrupted" -> colors.tertiary.copy(alpha = 0.55f)
                else -> colors.outlineVariant.copy(alpha = 0.5f)
            },
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = if (compactHeight) 16.dp else 24.dp, vertical = if (compactHeight) 14.dp else 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 9.dp else 13.dp),
            ) {
                when (stage) {
                    "progress" -> {
                        val single = activeUploads.firstOrNull()
                        BeamIconBadge(
                            icon = Icons.AutoMirrored.Filled.Send,
                            size = if (compactHeight) 62.dp else 78.dp,
                            iconSize = if (compactHeight) 31.dp else 39.dp,
                            containerColor = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                        )
                        Text(
                            text = "STEP 3 OF 3 · SENDING",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.5.sp,
                            ),
                            color = colors.primary,
                        )
                        Text(
                            text = when {
                                single == null -> "Sending..."
                                activeUploads.size == 1 -> "Sending ${single.name}"
                                else -> "Sending ${activeUploads.size} files"
                            },
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Keep this screen open. Keep the phone near the TV.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        activeUploads.forEach { upload ->
                            val fraction = if (upload.sizeBytes > 0L) {
                                upload.offset.toFloat() / upload.sizeBytes.toFloat()
                            } else {
                                1f
                            }
                            val paused = upload.speedBytesPerSecond <= 0.0 && upload.offset < upload.sizeBytes
                            val percent = (fraction.coerceIn(0f, 1f) * 100f).toInt()
                            Surface(
                                modifier = Modifier
                                    .widthIn(max = 840.dp)
                                    .fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                color = colors.surfaceContainerHigh,
                                contentColor = colors.onSurface,
                                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = upload.name,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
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
                                    BeamProgressBar(
                                        progress = fraction,
                                        height = 14.dp,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "$percent%",
                                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                            color = colors.primary,
                                        )
                                        Text(
                                            text = if (paused) {
                                                Formatters.formatBytes(upload.offset)
                                            } else {
                                                "${Formatters.formatSpeed(upload.speedBytesPerSecond)}  ·  ${Formatters.formatEta(upload.etaSeconds)}"
                                            },
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Text(
                                        text = if (paused) {
                                            "${Formatters.formatBytes(upload.offset)} of ${Formatters.formatBytes(upload.sizeBytes)} received. Tap Resume on the phone."
                                        } else {
                                            "${Formatters.formatBytes(upload.offset)} of ${Formatters.formatBytes(upload.sizeBytes)} received"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        WizardButton(
                            text = "Back to QR",
                            onClick = onShowQr,
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            focusRequester = primaryFocus,
                            modifier = Modifier
                                .widthIn(max = 420.dp)
                                .fillMaxWidth(),
                        )
                    }

                    "done" -> {
                        BeamIconBadge(
                            icon = Icons.Filled.Check,
                            size = if (compactHeight) 76.dp else 96.dp,
                            iconSize = if (compactHeight) 40.dp else 52.dp,
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        )
                        Text(
                            text = "STEP 3 OF 3 · DONE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.5.sp,
                            ),
                            color = colors.primary,
                        )
                        Text(
                            text = "File received!",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        val received = doneFile
                        if (received != null) {
                            Surface(
                                modifier = Modifier
                                    .widthIn(max = 780.dp)
                                    .fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = colors.surfaceContainerHigh,
                                contentColor = colors.onSurface,
                                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 15.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = received.name,
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = colors.onSurface,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${Formatters.formatBytes(received.sizeBytes)}  ·  saved to ${received.savedPath}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (newFiles.size > 1) {
                                        Text(
                                            text = "${newFiles.size} files received. The newest is shown above. The rest are in your Inbox.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.primary,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = "The file is in your Inbox on the TV.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Row(
                            modifier = Modifier
                                .widthIn(max = 780.dp)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            WizardButton(
                                text = "Done",
                                onClick = onDone,
                                icon = Icons.Filled.Check,
                                emphasized = true,
                                focusRequester = primaryFocus,
                                modifier = Modifier.weight(1f),
                            )
                            WizardButton(
                                text = "Send another file",
                                onClick = onSendAnother,
                                icon = Icons.AutoMirrored.Filled.Send,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    "interrupted" -> {
                        BeamIconBadge(
                            icon = Icons.Filled.Warning,
                            size = if (compactHeight) 68.dp else 86.dp,
                            iconSize = if (compactHeight) 36.dp else 46.dp,
                            containerColor = colors.tertiaryContainer,
                            contentColor = colors.onTertiaryContainer,
                        )
                        Text(
                            text = "STEP 3 OF 3 · UPLOAD PAUSED",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.5.sp,
                            ),
                            color = colors.tertiary,
                        )
                        Text(
                            text = "Upload stopped before it finished",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "On the phone, tap Resume in the Beam page. If the page closed, show the QR code again and send the file once more.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 680.dp),
                        )
                        Row(
                            modifier = Modifier
                                .widthIn(max = 780.dp)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            WizardButton(
                                text = "Show QR again",
                                onClick = onShowQr,
                                icon = Icons.Filled.Refresh,
                                emphasized = true,
                                focusRequester = primaryFocus,
                                modifier = Modifier.weight(1f),
                            )
                            WizardButton(
                                text = "Keep waiting",
                                onClick = onRestartWaiting,
                                icon = Icons.Filled.Notifications,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    else -> {
                        val pulse = rememberBeamPulse(true)
                        BeamIconBadge(
                            icon = Icons.Filled.Notifications,
                            size = if (compactHeight) 72.dp else 90.dp,
                            iconSize = if (compactHeight) 38.dp else 48.dp,
                            modifier = Modifier.graphicsLayer {
                                val scale = 1f + 0.045f * pulse
                                scaleX = scale
                                scaleY = scale
                            },
                        )
                        Text(
                            text = "STEP 3 OF 3",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.5.sp,
                            ),
                            color = colors.primary,
                        )
                        Text(
                            text = "Waiting for your file",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "On the phone, pick a file and tap Send to TV. This screen changes by itself when the file starts.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 660.dp),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.5.dp,
                                color = colors.primary,
                            )
                            Text(
                                text = "Listening for your phone...",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.primary,
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .widthIn(max = 660.dp)
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = colors.surfaceContainerHigh,
                            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f)),
                        ) {
                            Text(
                                text = "Phone tip: stay on the TV hotspot and keep the Beam page open while the file sends.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
                            )
                        }
                        WizardButton(
                            text = "Show QR again",
                            onClick = onShowQr,
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            focusRequester = primaryFocus,
                            modifier = Modifier
                                .widthIn(max = 440.dp)
                                .fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WizardButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    emphasized: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
    focusRequester: FocusRequester? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val pulse = rememberBeamPulse(focused && enabled)
    val scale by animateFloatAsState(
        targetValue = when {
            !enabled -> 1f
            pressed -> 0.975f
            focused -> 1.03f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f),
        label = "wizardButtonScale",
    )
    val shape = RoundedCornerShape(22.dp)
    val container by animateColorAsState(
        targetValue = when {
            !enabled -> colors.surfaceContainerHigh.copy(alpha = 0.55f)
            emphasized -> colors.primary
            focused -> colors.primaryContainer
            else -> colors.surfaceContainerHigh
        },
        label = "wizardButtonContainer",
    )
    val content = when {
        !enabled -> colors.onSurface.copy(alpha = 0.45f)
        emphasized -> colors.onPrimary
        focused -> colors.onPrimaryContainer
        else -> colors.onSurface
    }
    val borderColor = when {
        !enabled -> colors.outlineVariant.copy(alpha = 0.35f)
        emphasized -> colors.primary.copy(alpha = if (focused) 0.6f + 0.4f * pulse else 0.92f)
        focused -> colors.primary
        else -> colors.outlineVariant.copy(alpha = 0.55f)
    }

    Row(
        modifier = modifier
            .heightIn(min = 62.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(container)
            .border(if (focused || emphasized) 2.dp else 1.dp, borderColor, shape)
            .then(
                if (enabled) {
                    Modifier
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button,
                            onClick = onClick,
                        )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.5.dp,
                color = content,
            )
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(26.dp),
            )
        }
        if (loading || icon != null) {
            Spacer(Modifier.size(10.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = content,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WizardNetworkRow(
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
            pressed -> 0.985f
            focused -> 1.02f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 500f),
        label = "networkRowScale",
    )
    val shape = RoundedCornerShape(20.dp)
    val container by animateColorAsState(
        targetValue = if (focused) colors.primaryContainer else colors.surfaceContainerHigh,
        label = "networkRowContainer",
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
                color = if (focused) colors.primary.copy(alpha = 0.58f + 0.42f * pulse) else colors.outlineVariant.copy(alpha = 0.42f),
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = if (network.secured) "Locked" else "Open",
            tint = if (network.secured) titleColor else subColor.copy(alpha = 0.45f),
            modifier = Modifier.size(24.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = network.ssid,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${signalText(network.signalLevel)}  ·  ${if (network.secured) "Password needed" else "Open network"}",
                style = MaterialTheme.typography.bodySmall,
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
