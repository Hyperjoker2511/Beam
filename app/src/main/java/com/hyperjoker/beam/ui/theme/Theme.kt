package com.hyperjoker.beam.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Shapes
import com.hyperjoker.beam.ui.components.LocalBeamMotion
import com.hyperjoker.beam.ui.components.rememberSystemAnimationsEnabled

private val BeamShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/**
 * TV Material 3 theme for the whole app. It uses the default TV dark color
 * scheme and a large TV type scale. No phone Material 3 theme is mixed in.
 */
@Composable
fun BeamTheme(
    content: @Composable () -> Unit,
) {
    val motionEnabled = rememberSystemAnimationsEnabled()
    CompositionLocalProvider(LocalBeamMotion provides motionEnabled) {
        MaterialTheme(
            colorScheme = BeamDarkColors,
            typography = BeamTypography,
            shapes = BeamShapes,
            content = content,
        )
    }
}
