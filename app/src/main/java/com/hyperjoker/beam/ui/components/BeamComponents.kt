package com.hyperjoker.beam.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border as TvBorder
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/**
 * TV surface with the TV Material 3 focus and colors. Border and color are
 * passed the same way as the old helper so every screen stays simple.
 */
@Composable
fun BeamSurface(
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(24.dp),
    color: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = Color.Unspecified,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val resolvedContent = if (contentColor == Color.Unspecified) {
        MaterialTheme.colorScheme.onSurface
    } else {
        contentColor
    }
    Surface(
        modifier = modifier,
        shape = shape,
        colors = SurfaceDefaults.colors(
            containerColor = color,
            contentColor = resolvedContent,
        ),
        tonalElevation = tonalElevation,
        border = border?.let { TvBorder(it, shape = shape) } ?: TvBorder.None,
        content = content,
    )
}

/** Full-screen dark background from the fixed TV Material 3 color scheme. */
@Composable
fun BeamBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val brush = remember(colors.background, colors.surface) {
        Brush.verticalGradient(
            colors = listOf(
                colors.surface,
                colors.background,
                colors.background,
            ),
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(brush),
        content = content,
    )
}

/**
 * TV button with the built-in TV Material 3 focus look, scale and border.
 * Works with D-pad OK and with touch.
 */
@Composable
fun BeamChipButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    emphasized: Boolean = false,
    destructive: Boolean = false,
    focusRequester: FocusRequester? = null,
    compact: Boolean = false,
    large: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val buttonColors = when {
        !enabled -> ButtonDefaults.colors()
        emphasized -> ButtonDefaults.colors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
            focusedContainerColor = colors.onSurface,
            focusedContentColor = colors.inverseOnSurface,
        )
        destructive -> ButtonDefaults.colors(
            containerColor = colors.errorContainer,
            contentColor = colors.onErrorContainer,
            focusedContainerColor = colors.onSurface,
            focusedContentColor = colors.inverseOnSurface,
        )
        else -> ButtonDefaults.colors(
            containerColor = colors.surfaceVariant,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.onSurface,
            focusedContentColor = colors.inverseOnSurface,
        )
    }
    Button(
        onClick = onClick,
        modifier = modifier.then(
            if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier,
        ),
        enabled = enabled,
        scale = ButtonDefaults.scale(focusedScale = 1.06f, pressedScale = 0.98f),
        border = ButtonDefaults.border(
            focusedBorder = TvBorder(BorderStroke(3.dp, colors.onSurface)),
        ),
        colors = buttonColors,
        contentPadding = PaddingValues(
            horizontal = when {
                large -> 24.dp
                compact -> 14.dp
                else -> 20.dp
            },
            vertical = when {
                large -> 14.dp
                compact -> 8.dp
                else -> 12.dp
            },
        ),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(
                    when {
                        large -> 28.dp
                        compact -> 20.dp
                        else -> 24.dp
                    },
                ),
            )
            Spacer(Modifier.width(if (large) 10.dp else 8.dp))
        }
        Text(
            text = text,
            style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Circular progress spinner drawn by Beam, because TV Material has none. */
@Composable
fun BeamSpinner(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    strokeWidth: Dp = 3.dp,
) {
    val motion = LocalBeamMotion.current
    val angle = if (motion) {
        val transition = rememberInfiniteTransition(label = "beamSpinner")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
            ),
            label = "beamSpinnerAngle",
        )
        value
    } else {
        90f
    }
    Canvas(modifier = modifier) {
        val stroke = strokeWidth.toPx().coerceAtMost(size.minDimension / 2f)
        val inset = stroke / 2f
        drawArc(
            color = color,
            startAngle = angle,
            sweepAngle = 250f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(
                width = (size.width - stroke).coerceAtLeast(0f),
                height = (size.height - stroke).coerceAtLeast(0f),
            ),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}

/** Back button plus large screen title for sub screens. */
@Composable
fun ScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    backFocusRequester: FocusRequester? = null,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BeamChipButton(
            text = "Back",
            onClick = onBack,
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            focusRequester = backFocusRequester,
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Rounded icon tile used in settings groups, empty states and status panels. */
@Composable
fun BeamIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    iconSize: Dp = 24.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** Centered empty or waiting state with a clear icon, title and helpful text. */
@Composable
fun BeamEmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    iconContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    iconColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        BeamIconBadge(
            icon = icon,
            size = 76.dp,
            iconSize = 38.dp,
            containerColor = iconContainerColor,
            contentColor = iconColor,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = colors.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 520.dp),
        )
        content()
    }
}

/**
 * TV-friendly confirm dialog. Focus starts on the safe choice (dismiss),
 * so one wrong OK press never deletes a file.
 */
@Composable
fun BeamDialog(
    title: String,
    message: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        val motion = LocalBeamMotion.current
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val progress by animateFloatAsState(
            targetValue = if (shown || !motion) 1f else 0f,
            animationSpec = if (motion) spring(dampingRatio = 0.86f, stiffness = 420f) else tween(0),
            label = "dialogIn",
        )
        val dismissFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(120)
            runCatching { dismissFocus.requestFocus() }
        }
        val colors = MaterialTheme.colorScheme

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.66f * progress))
                .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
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
                shape = RoundedCornerShape(28.dp),
                color = colors.surfaceVariant,
                contentColor = colors.onSurface,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, colors.borderVariant),
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.onSurface,
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    ) {
                        BeamChipButton(
                            text = dismissLabel,
                            onClick = onDismiss,
                            focusRequester = dismissFocus,
                        )
                        BeamChipButton(
                            text = confirmLabel,
                            onClick = onConfirm,
                            emphasized = !destructive,
                            destructive = destructive,
                        )
                    }
                }
            }
        }
    }
}

/** Simple rounded progress bar that works on every TV GPU. */
@Composable
fun BeamProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
) {
    val colors = MaterialTheme.colorScheme
    val shaped = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .clip(shaped)
            .background(colors.surfaceVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .height(height)
                .clip(shaped)
                .background(colors.primary),
        )
    }
}

/** Small pill label used for counts and states. */
@Composable
fun BeamPill(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    icon: ImageVector? = null,
    textAlign: TextAlign? = null,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(containerColor)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = textAlign,
        )
    }
}
