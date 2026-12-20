package com.hyperjoker.beam.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.ui.components.BeamChipButton
import com.hyperjoker.beam.ui.components.BeamSpinner
import com.hyperjoker.beam.ui.components.BeamSurface
import com.hyperjoker.beam.ui.util.ImageLoadState
import com.hyperjoker.beam.ui.util.rememberFullImageState
import kotlinx.coroutines.delay

/**
 * Full-screen photo viewer. For photos, the image itself moves from the
 * inbox card into the viewer with a shared-element transition.
 *
 * The photo is full-bleed. TV controls fade out after a few seconds and
 * come back on any remote key press.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ImageViewerScreen(
    file: BeamFile,
    onBack: () -> Unit,
    onRequestDelete: () -> Unit,
    onRequestSend: () -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val colors = MaterialTheme.colorScheme
    val loadState by rememberFullImageState(file)
    val rootFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    var controlsVisible by remember { mutableStateOf(true) }
    var activity by remember { mutableStateOf(0) }
    var restoreFocus by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(220)
        runCatching { backFocus.requestFocus() }
    }

    // Hide the TV controls after a short idle time. Move focus to the root
    // first, so the next remote key still reaches this screen.
    LaunchedEffect(controlsVisible, activity, restoreFocus) {
        if (!controlsVisible) return@LaunchedEffect
        if (restoreFocus) {
            delay(80)
            runCatching { backFocus.requestFocus() }
            restoreFocus = false
            return@LaunchedEffect
        }
        delay(CONTROLS_HIDE_MS)
        runCatching { rootFocus.requestFocus() }
        controlsVisible = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF040708))
            .focusRequester(rootFocus)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    if (!controlsVisible) restoreFocus = true
                    controlsVisible = true
                    activity += 1
                }
                false
            }
            .focusable(),
    ) {
        when (val current = loadState) {
            is ImageLoadState.Ready -> {
                val imageModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                    with(sharedTransitionScope) {
                        Modifier
                            .fillMaxSize()
                            .sharedElement(
                                sharedContentState = rememberSharedContentState(key = "beam-image-${file.id}"),
                                animatedVisibilityScope = animatedVisibilityScope,
                            )
                    }
                } else {
                    Modifier.fillMaxSize()
                }
                Image(
                    bitmap = current.bitmap,
                    contentDescription = file.name,
                    contentScale = ContentScale.Fit,
                    modifier = imageModifier,
                )
            }

            ImageLoadState.Loading -> BeamSurface(
                modifier = Modifier.align(Alignment.Center),
                shape = RoundedCornerShape(26.dp),
                color = Color.Black.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 34.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    BeamSpinner(modifier = Modifier.size(52.dp), color = colors.primary, strokeWidth = 4.dp)
                    Text(
                        text = "Loading photo...",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.86f),
                    )
                }
            }

            ImageLoadState.Failed -> Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 540.dp)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = colors.tertiary,
                    modifier = Modifier.size(56.dp),
                )
                Text(
                    text = "Cannot show this photo",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "The file may be damaged or in a format this TV cannot read. You can go back and delete it.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.72f),
                    textAlign = TextAlign.Center,
                )
            }
        }

        // Top bar: big TV buttons, then the file name and saved path.
        AnimatedVisibility(
            visible = controlsVisible,
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth(),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.86f), Color.Black.copy(alpha = 0.42f), Color.Transparent),
                        ),
                    )
                    .padding(start = 28.dp, end = 28.dp, top = 18.dp, bottom = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BeamChipButton(
                    text = "Back",
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    focusRequester = backFocus,
                    large = true,
                )
                BeamChipButton(
                    text = "Delete",
                    onClick = onRequestDelete,
                    icon = Icons.Filled.Delete,
                    destructive = true,
                    large = true,
                )
                BeamChipButton(
                    text = "Send",
                    onClick = onRequestSend,
                    icon = Icons.AutoMirrored.Filled.Send,
                    large = true,
                )
                Spacer(Modifier.weight(1f))
                BeamSurface(
                    modifier = Modifier.widthIn(max = 432.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.End,
                    ) {
                        Text(
                            text = file.name,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 360.dp),
                        )
                        Text(
                            text = "Saved to ${file.savedPath}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 400.dp),
                        )
                    }
                }
            }
        }

        // Short remote hint line.
        AnimatedVisibility(
            visible = controlsVisible,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 22.dp),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(220)),
        ) {
            BeamSurface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.66f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
            ) {
                Text(
                    text = "OK: select button  \u00b7  Back: close",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                )
            }
        }
    }
}

private const val CONTROLS_HIDE_MS = 4_000L
