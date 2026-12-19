package com.hyperjoker.beam.ui.screens

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.hyperjoker.beam.ui.components.BeamSpinner
import com.hyperjoker.beam.ui.components.BeamSurface
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hyperjoker.beam.data.BeamFile
import com.hyperjoker.beam.ui.components.BeamChipButton
import com.hyperjoker.beam.ui.util.ImageLoadState
import com.hyperjoker.beam.ui.util.rememberFullImageState
import kotlinx.coroutines.delay

/**
 * Full-screen photo viewer. For photos, the image itself moves from the
 * inbox card into the viewer with a shared-element transition.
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
    val backFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(220)
        runCatching { backFocus.requestFocus() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF040708)),
    ) {
        when (val current = loadState) {
            is ImageLoadState.Ready -> {
                val imageModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                    with(sharedTransitionScope) {
                        Modifier
                            .fillMaxSize()
                            .padding(start = 36.dp, end = 36.dp, top = 82.dp, bottom = 26.dp)
                            .sharedElement(
                                sharedContentState = rememberSharedContentState(key = "beam-image-${file.id}"),
                                animatedVisibilityScope = animatedVisibilityScope,
                            )
                    }
                } else {
                    Modifier
                        .fillMaxSize()
                        .padding(start = 36.dp, end = 36.dp, top = 82.dp, bottom = 26.dp)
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
                shape = RoundedCornerShape(22.dp),
                color = Color.Black.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BeamSpinner(modifier = Modifier.size(40.dp), color = colors.primary)
                    Text(
                        text = "Loading photo...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.82f),
                    )
                }
            }

            ImageLoadState.Failed -> Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 460.dp)
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = colors.tertiary,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = "Cannot show this photo",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "The file may be damaged or in a format this TV cannot read. You can go back and delete it.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                )
            }
        }

        // Top bar: Back, Delete, then the file name and saved path.
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent),
                    ),
                )
                .padding(horizontal = 26.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BeamChipButton(
                text = "Back",
                onClick = onBack,
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                focusRequester = backFocus,
            )
            BeamChipButton(
                text = "Delete",
                onClick = onRequestDelete,
                icon = Icons.Filled.Delete,
                destructive = true,
            )
            BeamChipButton(
                text = "Send",
                onClick = onRequestSend,
                icon = Icons.AutoMirrored.Filled.Send,
            )
            Spacer(Modifier.weight(1f))
            BeamSurface(
                shape = RoundedCornerShape(18.dp),
                color = Color.Black.copy(alpha = 0.46f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        text = file.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 420.dp),
                    )
                    Text(
                        text = "Saved to ${file.savedPath}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.76f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 520.dp),
                    )
                }
            }
        }
    }
}
