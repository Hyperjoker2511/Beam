package com.hyperjoker.beam.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hyperjoker.beam.core.FileKind
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.ui.components.BeamChipButton
import com.hyperjoker.beam.ui.components.BeamDestination
import com.hyperjoker.beam.ui.components.BeamDialog
import com.hyperjoker.beam.ui.components.BeamSurface
import com.hyperjoker.beam.ui.components.LocalBeamMotion
import com.hyperjoker.beam.ui.components.TvScreenFrame
import com.hyperjoker.beam.ui.screens.HotspotScreen
import com.hyperjoker.beam.ui.screens.ImageViewerScreen
import com.hyperjoker.beam.ui.screens.InboxScreen
import com.hyperjoker.beam.ui.screens.LicensesScreen
import com.hyperjoker.beam.ui.screens.PhotoFrameScreen
import com.hyperjoker.beam.ui.screens.ReceiveScreen
import com.hyperjoker.beam.ui.screens.SettingsScreen
import com.hyperjoker.beam.ui.screens.ShareScreen
import com.hyperjoker.beam.ui.screens.SlideshowScreen
import com.hyperjoker.beam.ui.screens.TvFileBrowserScreen
import com.hyperjoker.beam.ui.screens.VideoPlayerScreen
import com.hyperjoker.beam.ui.screens.imagesInSameFolder
import com.hyperjoker.beam.util.Formatters
import com.hyperjoker.beam.wifi.WifiPhase
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Screens on the small in-app back stack. */
sealed interface BeamScreen {
    data object Inbox : BeamScreen
    data object Settings : BeamScreen
    data object Licenses : BeamScreen
    data object Receive : BeamScreen
    data object Hotspot : BeamScreen
    data object Frame : BeamScreen
    data object Share : BeamScreen
    data class Slideshow(val images: List<BeamFile>, val startIndex: Int) : BeamScreen
    data class Viewer(val file: BeamFile) : BeamScreen
    data class Player(val file: BeamFile) : BeamScreen
}

private sealed interface DialogState {
    data class DeleteFile(val file: BeamFile) : DialogState
    data object ClearAll : DialogState
    data object Exit : DialogState
    data object LeaveReceive : DialogState
}

private fun screenDepth(screen: BeamScreen): Int = when (screen) {
    BeamScreen.Inbox -> 0
    BeamScreen.Settings, BeamScreen.Licenses, BeamScreen.Receive, BeamScreen.Hotspot,
    BeamScreen.Frame, is BeamScreen.Slideshow -> 1
    is BeamScreen.Viewer, is BeamScreen.Player, BeamScreen.Share -> 2
}

private fun railDestination(screen: BeamScreen): BeamDestination? = when (screen) {
    BeamScreen.Inbox -> BeamDestination.INBOX
    BeamScreen.Share -> BeamDestination.SEND
    BeamScreen.Receive -> BeamDestination.RECEIVE
    BeamScreen.Hotspot -> BeamDestination.HOTSPOT
    BeamScreen.Settings -> BeamDestination.SETTINGS
    else -> null
}

private fun destinationScreen(destination: BeamDestination): BeamScreen = when (destination) {
    BeamDestination.INBOX -> BeamScreen.Inbox
    BeamDestination.SEND -> BeamScreen.Share
    BeamDestination.RECEIVE -> BeamScreen.Receive
    BeamDestination.HOTSPOT -> BeamScreen.Hotspot
    BeamDestination.SETTINGS -> BeamScreen.Settings
}

/**
 * App root: back stack, ColorOS-style screen motion, dialogs, snackbar,
 * note popups and shared-element photo opening.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun BeamApp(
    viewModel: BeamViewModel,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val wifi by viewModel.wifiState.collectAsStateWithLifecycle()
    val backStack = remember { mutableStateListOf<BeamScreen>(BeamScreen.Inbox) }
    val current = backStack.lastOrNull() ?: BeamScreen.Inbox
    var dialog by remember { mutableStateOf<DialogState?>(null) }
    var detailsFile by remember { mutableStateOf<BeamFile?>(null) }
    var actionFile by remember { mutableStateOf<BeamFile?>(null) }
    var tvBrowserOpen by remember { mutableStateOf(false) }
    var notePopup by remember { mutableStateOf<String?>(null) }
    var startedOnce by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<String?>(null) }

    fun push(screen: BeamScreen) {
        if (backStack.lastOrNull() != screen) {
            backStack.add(screen)
        }
    }

    fun goBack() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    fun navigateTo(destination: BeamDestination) {
        val target = destinationScreen(destination)
        if (backStack.lastOrNull() == target) return
        backStack.clear()
        backStack.add(BeamScreen.Inbox)
        if (target != BeamScreen.Inbox) backStack.add(target)
    }

    fun openFile(file: BeamFile) {
        when (file.kind) {
            FileKind.IMAGE -> if (backStack.lastOrNull() != BeamScreen.Viewer(file)) {
                backStack.add(BeamScreen.Viewer(file))
            }
            FileKind.VIDEO -> if (backStack.lastOrNull() != BeamScreen.Player(file)) {
                backStack.add(BeamScreen.Player(file))
            }
            FileKind.FILE -> detailsFile = file
        }
    }

    fun sendToDevice(fileIds: List<String>) {
        actionFile = null
        if (viewModel.createShare(fileIds)) {
            push(BeamScreen.Share)
        }
    }

    fun openSlideshow(anchor: BeamFile) {
        val images = imagesInSameFolder(state.files, anchor)
        actionFile = null
        if (images.isEmpty()) {
            viewModel.showMessage("No photos in this folder to show.")
            return
        }
        val start = images.indexOfFirst { it.id == anchor.id }.coerceAtLeast(0)
        push(BeamScreen.Slideshow(images, start))
    }

    fun pinPhotoFrame(anchor: BeamFile) {
        actionFile = null
        viewModel.setPinnedFrame(anchor.id)
        val folder = anchor.savedPath.substringBeforeLast('/', "")
        viewModel.showMessage(
            if (folder.isEmpty()) "Photo frame pinned to this photo's folder." else "Photo frame pinned: photos in $folder.",
        )
        push(BeamScreen.Frame)
    }

    fun confirmDelete(file: BeamFile) {
        viewModel.deleteFile(file)
        val top = backStack.lastOrNull()
        if ((top is BeamScreen.Viewer && top.file.id == file.id) ||
            (top is BeamScreen.Player && top.file.id == file.id)
        ) {
            goBack()
        }
        dialog = null
    }

    BackHandler {
        val top = backStack.lastOrNull()
        when {
            notePopup != null -> notePopup = null
            detailsFile != null -> detailsFile = null
            actionFile != null -> actionFile = null
            dialog != null -> dialog = null
            top is BeamScreen.Receive -> dialog = DialogState.LeaveReceive
            backStack.size > 1 -> goBack()
            else -> dialog = DialogState.Exit
        }
    }

    LaunchedEffect(viewModel) {
        launch {
            viewModel.messages.collectLatest { message ->
                banner = message
            }
        }
        launch {
            viewModel.noteEvents.collect { text -> notePopup = text }
        }
    }

    LaunchedEffect(banner) {
        val message = banner ?: return@LaunchedEffect
        delay(3200)
        if (banner == message) banner = null
    }

    // The owner used Receive mode before: open it right away and try the saved network.
    LaunchedEffect(Unit) {
        if (!startedOnce) {
            startedOnce = true
            if (viewModel.shouldOpenReceiveOnLaunch() && backStack.lastOrNull() == BeamScreen.Inbox) {
                backStack.add(BeamScreen.Receive)
            }
        }
    }

    val motionEnabled = LocalBeamMotion.current
    val wifiSummary = when {
        wifi.phase == WifiPhase.JOINING && wifi.busySsid != null -> "Joining ${wifi.busySsid}..."
        wifi.connected -> wifi.connectionName ?: wifi.connectedSsid ?: "Connected"
        wifi.connectedSsid != null -> wifi.connectedSsid
        else -> null
    }

    val immersive = current is BeamScreen.Viewer ||
        current is BeamScreen.Player ||
        current is BeamScreen.Slideshow ||
        current is BeamScreen.Frame
    Box(modifier = modifier.fillMaxSize()) {
        TvScreenFrame(
            selected = railDestination(current),
            onNavigate = { destination -> navigateTo(destination) },
            inset = !immersive,
            modifier = Modifier.fillMaxSize(),
        ) {
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = current,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    if (!motionEnabled) {
                        return@AnimatedContent EnterTransition.None togetherWith ExitTransition.None
                    }
                    val forward = screenDepth(targetState) > screenDepth(initialState)
                    val openingPhoto = targetState is BeamScreen.Viewer
                    val closingPhoto = initialState is BeamScreen.Viewer

                    if (openingPhoto || closingPhoto) {
                        // Photos zoom and fade like a shared element change.
                        val enter = fadeIn(tween(220)) + scaleIn(
                            initialScale = if (openingPhoto) 0.94f else 1.02f,
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 360f),
                        )
                        val exit = fadeOut(tween(180)) + scaleOut(
                            targetScale = if (openingPhoto) 1.02f else 0.94f,
                            animationSpec = tween(180),
                        )
                        (enter togetherWith exit).using(SizeTransform(clip = false))
                    } else {
                        // Soft spring slide and fade for all other screens.
                        val direction = if (forward) 1 else -1
                        val enter = slideInHorizontally(
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 320f),
                            initialOffsetX = { width -> direction * width / 7 },
                        ) + fadeIn(tween(220))
                        val exit = slideOutHorizontally(
                            animationSpec = tween(190),
                            targetOffsetX = { width -> -direction * width / 10 },
                        ) + fadeOut(tween(160))
                        (enter togetherWith exit).using(SizeTransform(clip = false))
                    }
                },
                label = "beamScreen",
            ) { screen ->
                when (screen) {
                    BeamScreen.Inbox -> InboxScreen(
                        state = state,
                        onOpenFile = { openFile(it) },
                        onFileActions = { actionFile = it },
                        onRequestClearAll = { dialog = DialogState.ClearAll },
                        onOpenHotspot = { push(BeamScreen.Hotspot) },
                        onCreateShare = { ids -> sendToDevice(ids) },
                        onRefreshStorage = { viewModel.refreshStorage() },
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@AnimatedContent,
                    )

                    BeamScreen.Settings -> SettingsScreen(
                        state = state,
                        onBack = { goBack() },
                        onPortChange = { viewModel.setPort(it) },
                        onStorageLocationChange = { viewModel.setStorageLocation(it) },
                        onOpenLicenses = { push(BeamScreen.Licenses) },
                        onOpenHotspot = { push(BeamScreen.Hotspot) },
                        onPinEnabledChange = { viewModel.setPinEnabled(it) },
                        onPinChange = { viewModel.setPin(it) },
                        onClearLastError = { viewModel.clearLastError() },
                        onRefreshStorage = { viewModel.refreshStorage() },
                        onRequestExit = { dialog = DialogState.Exit },
                    )

                    BeamScreen.Licenses -> LicensesScreen(
                        onBack = { goBack() },
                    )

                    BeamScreen.Receive -> ReceiveScreen(
                        state = state,
                        wifiSummary = wifiSummary,
                        onBack = { dialog = DialogState.LeaveReceive },
                        onOpened = { viewModel.onReceiveOpened() },
                        onOpenHotspot = { push(BeamScreen.Hotspot) },
                    )

                    BeamScreen.Hotspot -> HotspotScreen(
                        state = state,
                        wifi = wifi,
                        joinNoticeShown = viewModel.joinNoticeShown(),
                        onBack = { goBack() },
                        onScan = { viewModel.scanWifi() },
                        onJoin = { ssid, password -> viewModel.joinWifi(ssid, password) },
                        onCheckNow = { viewModel.checkWifiNow() },
                        onStartHotspot = { viewModel.startTvHotspot() },
                        onStopHotspot = { viewModel.stopTvHotspot() },
                        onMarkJoinNoticeShown = { viewModel.markJoinNoticeShown() },
                    )

                    BeamScreen.Share -> ShareScreen(
                        state = state,
                        onBack = { goBack() },
                        onCreateShare = { ids -> sendToDevice(ids) },
                        onOpenInbox = { navigateTo(BeamDestination.INBOX) },
                        onOpenTvBrowser = { tvBrowserOpen = true },
                    )

                    BeamScreen.Frame -> PhotoFrameScreen(
                        files = state.files,
                        pinnedFileId = state.pinnedFrameId,
                        onBack = { goBack() },
                    )

                    is BeamScreen.Slideshow -> SlideshowScreen(
                        images = screen.images,
                        startIndex = screen.startIndex,
                        onBack = { goBack() },
                    )

                    is BeamScreen.Viewer -> ImageViewerScreen(
                        file = screen.file,
                        onBack = { goBack() },
                        onRequestDelete = { dialog = DialogState.DeleteFile(screen.file) },
                        onRequestSend = { sendToDevice(listOf(screen.file.id)) },
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@AnimatedContent,
                    )

                    is BeamScreen.Player -> VideoPlayerScreen(
                        file = screen.file,
                        onBack = { goBack() },
                        onRequestDelete = { dialog = DialogState.DeleteFile(screen.file) },
                        onRequestSend = { sendToDevice(listOf(screen.file.id)) },
                    )
                }
            }
        }

        // Short notice for new files and other messages.
        val message = banner
        if (message != null) {
            val colors = MaterialTheme.colorScheme
            BeamSurface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                shape = RoundedCornerShape(50),
                color = colors.inverseSurface,
                contentColor = colors.inverseOnSurface,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.5f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Notifications,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 640.dp),
                    )
                }
            }
        }
    }

        if (tvBrowserOpen) {
            TvFileBrowserScreen(
                onBack = { tvBrowserOpen = false },
                onAddFiles = { files ->
                    viewModel.addTvFiles(files)
                    tvBrowserOpen = false
                },
            )
        }
    }

    // Non-media file: show details first, then let the user delete or send it.
    val details = detailsFile
    if (details != null) {
        DetailsDialog(
            file = details,
            onClose = { detailsFile = null },
            onSend = {
                detailsFile = null
                sendToDevice(listOf(details.id))
            },
            onDelete = {
                detailsFile = null
                dialog = DialogState.DeleteFile(details)
            },
        )
    }

    // File menu from the remote Menu key or the Select workflow.
    val action = actionFile
    if (action != null) {
        val photoCount = imagesInSameFolder(state.files, action).size
        FileActionsDialog(
            file = action,
            folderPhotoCount = photoCount,
            onOpen = {
                actionFile = null
                openFile(action)
            },
            onSend = { sendToDevice(listOf(action.id)) },
            onSlideshow = { openSlideshow(action) },
            onPinFrame = { pinPhotoFrame(action) },
            onDelete = {
                actionFile = null
                dialog = DialogState.DeleteFile(action)
            },
            onClose = { actionFile = null },
        )
    }

    // Short text note sent from the phone page.
    val note = notePopup
    if (note != null) {
        BeamDialog(
            title = "Note from your phone",
            message = note,
            confirmLabel = "Close",
            dismissLabel = "Dismiss",
            onConfirm = { notePopup = null },
            onDismiss = { notePopup = null },
        )
    }

    when (val activeDialog = dialog) {
        is DialogState.DeleteFile -> {
            val file = activeDialog.file
            BeamDialog(
                title = "Delete file?",
                message = "Delete \"${file.name}\" from the TV?\n\nThis removes the file from ${file.savedPath}. It cannot be undone.",
                confirmLabel = "Delete",
                dismissLabel = "Cancel",
                onConfirm = { confirmDelete(file) },
                onDismiss = { dialog = null },
                destructive = true,
            )
        }

        DialogState.ClearAll -> BeamDialog(
            title = "Clear all files?",
            message = "Remove all ${Formatters.fileCount(state.files.size).lowercase()} from the TV? This deletes the saved files and cannot be undone.",
            confirmLabel = "Clear all",
            dismissLabel = "Cancel",
            onConfirm = {
                dialog = null
                viewModel.clearAll()
            },
            onDismiss = { dialog = null },
            destructive = true,
        )

        DialogState.Exit -> BeamDialog(
            title = "Exit Beam?",
            message = "The phone page stops working when Beam closes. Files already sent stay on the TV.",
            confirmLabel = "Exit",
            dismissLabel = "Stay",
            onConfirm = {
                dialog = null
                onExit()
            },
            onDismiss = { dialog = null },
        )

        DialogState.LeaveReceive -> BeamDialog(
            title = "Leave receive mode?",
            message = "The phone page keeps working, but the big QR, PIN and live arrivals view will close. You can open Receive again from the left rail.",
            confirmLabel = "Leave",
            dismissLabel = "Stay",
            onConfirm = {
                dialog = null
                goBack()
            },
            onDismiss = { dialog = null },
        )

        null -> Unit
    }
}

@Composable
private fun DetailsDialog(
    file: BeamFile,
    onClose: () -> Unit,
    onSend: () -> Unit,
    onDelete: () -> Unit,
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        val colors = MaterialTheme.colorScheme
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val progress by animateFloatAsState(
            targetValue = if (shown) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
            label = "detailsIn",
        )
        val closeFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(120)
            runCatching { closeFocus.requestFocus() }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.66f * progress))
                .pointerInput(Unit) { detectTapGestures(onTap = { onClose() }) },
            contentAlignment = Alignment.Center,
        ) {
            BeamSurface(
                modifier = Modifier
                    .padding(24.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = progress
                        scaleX = 0.92f + 0.08f * progress
                        scaleY = 0.92f + 0.08f * progress
                    }
                    .pointerInput(Unit) { detectTapGestures(onTap = {}) },
                shape = RoundedCornerShape(30.dp),
                color = colors.surfaceVariant,
                contentColor = colors.onSurface,
                tonalElevation = 6.dp,
                shadowElevation = 24.dp,
                border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.7f)),
            ) {
                Column(
                    modifier = Modifier.padding(26.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append("Size: ").append(Formatters.formatBytes(file.sizeBytes)).append('\n')
                            append("Saved to: ").append(file.savedPath).append('\n')
                            append("Received: ").append(Formatters.formatFileTime(file.receivedAt)).append("\n\n")
                            append("Beam cannot open this file type on the TV. You can send it to another device or delete it here.")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BeamChipButton(
                            text = "Delete",
                            onClick = onDelete,
                            icon = Icons.Filled.Delete,
                            destructive = true,
                        )
                        BeamChipButton(
                            text = "Send to device",
                            onClick = onSend,
                            icon = Icons.AutoMirrored.Filled.Send,
                            emphasized = true,
                        )
                        BeamChipButton(
                            text = "Close",
                            onClick = onClose,
                            focusRequester = closeFocus,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FileActionsDialog(
    file: BeamFile,
    folderPhotoCount: Int,
    onOpen: () -> Unit,
    onSend: () -> Unit,
    onSlideshow: () -> Unit,
    onPinFrame: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        val colors = MaterialTheme.colorScheme
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val progress by animateFloatAsState(
            targetValue = if (shown) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
            label = "actionsIn",
        )
        val firstFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(130)
            runCatching { firstFocus.requestFocus() }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.66f * progress))
                .pointerInput(Unit) { detectTapGestures(onTap = { onClose() }) },
            contentAlignment = Alignment.Center,
        ) {
            BeamSurface(
                modifier = Modifier
                    .padding(20.dp)
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = progress
                        scaleX = 0.92f + 0.08f * progress
                        scaleY = 0.92f + 0.08f * progress
                    }
                    .pointerInput(Unit) { detectTapGestures(onTap = {}) },
                shape = RoundedCornerShape(30.dp),
                color = colors.surfaceVariant,
                contentColor = colors.onSurface,
                tonalElevation = 6.dp,
                shadowElevation = 24.dp,
                border = BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.7f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = "FILE ACTIONS",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.5.sp,
                        ),
                        color = colors.primary,
                    )
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${Formatters.formatBytes(file.sizeBytes)}  \u00b7  ${file.savedPath}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    MenuAction(
                        text = "Open",
                        icon = Icons.Filled.PlayArrow,
                        onClick = onOpen,
                        focusRequester = firstFocus,
                    )
                    MenuAction(
                        text = "Send to device",
                        icon = Icons.AutoMirrored.Filled.Send,
                        onClick = onSend,
                        emphasized = true,
                    )
                    if (folderPhotoCount > 0) {
                        MenuAction(
                            text = if (folderPhotoCount == 1) {
                                "Slideshow of this folder (1 photo)"
                            } else {
                                "Slideshow of this folder ($folderPhotoCount photos)"
                            },
                            icon = Icons.Filled.PlayArrow,
                            onClick = onSlideshow,
                        )
                    }
                    if (file.kind == FileKind.IMAGE) {
                        MenuAction(
                            text = "Pin as photo frame",
                            icon = Icons.Filled.Star,
                            onClick = onPinFrame,
                        )
                    }
                    MenuAction(
                        text = "Delete",
                        icon = Icons.Filled.Delete,
                        onClick = onDelete,
                        destructive = true,
                    )
                    MenuAction(
                        text = "Close",
                        icon = Icons.Filled.Close,
                        onClick = onClose,
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuAction(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    destructive: Boolean = false,
    emphasized: Boolean = false,
    focusRequester: FocusRequester? = null,
) {
    BeamChipButton(
        text = text,
        onClick = onClick,
        icon = icon,
        destructive = destructive,
        emphasized = emphasized,
        focusRequester = focusRequester,
        modifier = Modifier.fillMaxWidth(),
    )
}
