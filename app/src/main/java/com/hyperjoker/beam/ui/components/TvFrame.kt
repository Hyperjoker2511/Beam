package com.hyperjoker.beam.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border as TvBorder
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/** Main destinations in the always-visible left navigation rail. */
enum class BeamDestination(
    val label: String,
    val icon: ImageVector,
) {
    INBOX("Inbox", Icons.Filled.Home),
    SEND("Send", Icons.AutoMirrored.Filled.Send),
    RECEIVE("Receive", Icons.Filled.Lock),
    HOTSPOT("Hotspot", Icons.Filled.Share),
    SETTINGS("Settings", Icons.Filled.Settings),
}

/** Safe margins for the 960 x 540 dp TV design frame. */
val BeamSafeHorizontal: Dp = 58.dp
val BeamSafeVertical: Dp = 28.dp

/**
 * One shared TV screen frame used by every screen.
 *
 * The layout is designed on a 960 x 540 dp base. It scales to 720p, 1080p
 * and 4K boxes, keeps the TV safe margins, and shows the left navigation
 * rail on main screens. Sub screens can turn the rail off or go full-bleed.
 */
@Composable
fun TvScreenFrame(
    selected: BeamDestination?,
    onNavigate: (BeamDestination) -> Unit,
    modifier: Modifier = Modifier,
    inset: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val backgroundBrush = remember(colors.background, colors.surface, colors.primary) {
        Brush.verticalGradient(
            colors = listOf(
                colors.surface,
                colors.background,
                colors.background,
            ),
        )
    }
    val glow = colors.primary.copy(alpha = 0.08f)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundBrush)
            .background(
                Brush.radialGradient(
                    colors = listOf(glow, androidx.compose.ui.graphics.Color.Transparent),
                    center = Offset(1700f, 0f),
                    radius = 1800f,
                ),
            ),
    ) {
        val density = LocalDensity.current
        val scale = minOf(
            maxWidth.value / 960f,
            maxHeight.value / 540f,
        ).coerceAtLeast(0.25f)
        CompositionLocalProvider(
            LocalDensity provides Density(
                density = density.density * scale,
                fontScale = density.fontScale,
            ),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                when {
                    selected != null -> {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    horizontal = BeamSafeHorizontal,
                                    vertical = BeamSafeVertical,
                                ),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            BeamNavRail(
                                selected = selected,
                                onNavigate = onNavigate,
                                modifier = Modifier.fillMaxHeight(),
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                content = content,
                            )
                        }
                    }

                    inset -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    horizontal = BeamSafeHorizontal,
                                    vertical = BeamSafeVertical,
                                ),
                            content = content,
                        )
                    }

                    else -> Box(
                        modifier = Modifier.fillMaxSize(),
                        content = content,
                    )
                }
            }
        }
    }
}

@Composable
private fun BeamNavRail(
    selected: BeamDestination,
    onNavigate: (BeamDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    BeamSurface(
        modifier = modifier.width(176.dp),
        shape = RoundedCornerShape(28.dp),
        color = colors.surface,
        contentColor = colors.onSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.borderVariant.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BeamMark(size = 34.dp)
                Text(
                    text = "Beam",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurface,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(4.dp))
            BeamDestination.entries.forEach { destination ->
                ListItem(
                    selected = selected == destination,
                    onClick = { onNavigate(destination) },
                    headlineContent = {
                        Text(
                            text = destination.label,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                        )
                    },
                    leadingContent = {
                        Icon(
                            imageVector = destination.icon,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    colors = ListItemDefaults.colors(
                        containerColor = androidx.compose.ui.graphics.Color.Transparent,
                        contentColor = colors.onSurfaceVariant,
                        selectedContainerColor = colors.primaryContainer,
                        selectedContentColor = colors.onPrimaryContainer,
                        focusedContainerColor = colors.onSurface,
                        focusedContentColor = colors.inverseOnSurface,
                        focusedSelectedContainerColor = colors.onSurface,
                        focusedSelectedContentColor = colors.inverseOnSurface,
                    ),
                    scale = ListItemDefaults.scale(focusedScale = 1.04f),
                    border = ListItemDefaults.border(
                        focusedBorder = TvBorder(BorderStroke(3.dp, colors.onSurface)),
                        focusedSelectedBorder = TvBorder(BorderStroke(3.dp, colors.onSurface)),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** The Beam mark: a primary disc with three signal bars. */
@Composable
fun BeamMark(
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier = modifier.size(size)) {
        drawCircle(color = colors.primary)
        val stroke = this.size.width * 0.10f
        val yBottom = this.size.height * 0.66f
        drawLine(
            color = colors.onPrimary,
            start = Offset(this.size.width * 0.34f, this.size.height * 0.62f),
            end = Offset(this.size.width * 0.34f, yBottom),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = colors.onPrimary,
            start = Offset(this.size.width * 0.50f, this.size.height * 0.47f),
            end = Offset(this.size.width * 0.50f, yBottom),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = colors.onPrimary,
            start = Offset(this.size.width * 0.66f, this.size.height * 0.32f),
            end = Offset(this.size.width * 0.66f, yBottom),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/** Big page title for main screens that live in the navigation rail. */
@Composable
fun TvPageHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge,
            color = colors.onBackground,
            maxLines = 1,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
