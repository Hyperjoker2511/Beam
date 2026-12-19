package com.hyperjoker.beam.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hyperjoker.beam.ui.components.BeamBackground
import com.hyperjoker.beam.ui.components.BeamPill
import com.hyperjoker.beam.ui.components.ScreenHeader
import kotlinx.coroutines.delay

private data class LicenseEntry(
    val name: String,
    val version: String,
    val license: String,
    val note: String,
    val url: String,
)

private val libraries = listOf(
    LicenseEntry(
        name = "Beam",
        version = "1.1.2",
        license = "MIT",
        note = "Copyright (c) 2026 Hyperjoker2511. Free to use, change and share.",
        url = "github.com/Hyperjoker2511",
    ),
    LicenseEntry(
        name = "Kotlin",
        version = "2.1.21",
        license = "Apache 2.0",
        note = "Kotlin language and standard library.",
        url = "kotlinlang.org",
    ),
    LicenseEntry(
        name = "Jetpack Compose and Material 3",
        version = "Compose BOM 2025.06.01",
        license = "Apache 2.0",
        note = "Declarative UI toolkit and Material 3 design components.",
        url = "developer.android.com/jetpack/compose",
    ),
    LicenseEntry(
        name = "AndroidX Core, Activity and Lifecycle",
        version = "1.16.0 / 1.10.1 / 2.9.1",
        license = "Apache 2.0",
        note = "App compatibility, Compose activity support and ViewModel support.",
        url = "developer.android.com/jetpack/androidx",
    ),
    LicenseEntry(
        name = "AndroidX Media3 ExoPlayer",
        version = "1.7.1",
        license = "Apache 2.0",
        note = "Video playback for received files.",
        url = "developer.android.com/media/media3",
    ),
    LicenseEntry(
        name = "ZXing Core",
        version = "3.5.3",
        license = "Apache 2.0",
        note = "QR code generation for the phone address.",
        url = "github.com/zxing/zxing",
    ),
    LicenseEntry(
        name = "JUnit",
        version = "4.13.2",
        license = "Eclipse Public License 1.0",
        note = "Unit tests only. It is not part of the app.",
        url = "junit.org",
    ),
)

private val mitText = """
MIT License

Copyright (c) 2026 Hyperjoker2511

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
""".trimIndent()

/** Plain-text license list. No web view and no internet connection are needed. */
@Composable
fun LicensesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val backFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(180)
        runCatching { backFocus.requestFocus() }
    }

    BeamBackground(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val horizontalMargin = (maxWidth * 0.045f).coerceIn(24.dp, 72.dp)
            val verticalMargin = (maxHeight * 0.055f).coerceIn(18.dp, 56.dp)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = horizontalMargin, vertical = verticalMargin),
            ) {
                ScreenHeader(
                    title = "Open-source licenses",
                    onBack = onBack,
                    subtitle = "Libraries used inside Beam",
                    backFocusRequester = backFocus,
                )
                Spacer(Modifier.height(14.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Beam is built with open-source software. Thank you to every project below.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )

                    for (library in libraries) {
                        LicenseCard(library)
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surfaceContainer,
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.42f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Beam MIT license",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurface,
                            )
                            Text(
                                text = mitText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 19.sp,
                                ),
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun LicenseCard(entry: LicenseEntry) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.48f)),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurface,
            )
            Text(
                text = "Version ${entry.version}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            BeamPill(text = entry.license)
            Text(
                text = entry.note,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                text = entry.url,
                style = MaterialTheme.typography.bodySmall,
                color = colors.primary,
            )
        }
    }
}
