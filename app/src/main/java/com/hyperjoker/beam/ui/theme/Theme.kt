package com.hyperjoker.beam.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.hyperjoker.beam.ui.components.LocalBeamMotion
import com.hyperjoker.beam.ui.components.rememberSystemAnimationsEnabled

private val BeamShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

/**
 * Material 3 dark theme for the TV. Android 12+ uses the system dynamic
 * colors when they are ready. Older versions use the Beam palette.
 */
@Composable
fun BeamTheme(
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = remember(dynamicColor) {
        if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { dynamicDarkColorScheme(context) }.getOrElse { BeamDarkColors }
        } else {
            BeamDarkColors
        }
    }

    val motionEnabled = rememberSystemAnimationsEnabled()
    CompositionLocalProvider(LocalBeamMotion provides motionEnabled) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = BeamTypography,
            shapes = BeamShapes,
            content = content,
        )
    }
}
