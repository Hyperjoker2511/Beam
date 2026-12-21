package com.hyperjoker.beam.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border as TvBorder
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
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
        version = "1.2.2",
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
        name = "Jetpack Compose and TV Material 3",
        version = "Compose BOM 2026.02.00 / TV Material 1.1.0",
        license = "Apache 2.0",
        note = "Declarative UI toolkit and Material 3 design components for TV.",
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

/**
 * Plain-text license list. No web view and no internet connection are needed.
 * Each card can take remote focus, so D-pad Down scrolls the TV list.
 */
@Composable
fun LicensesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val backFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    var focusedIndex by remember { mutableStateOf(-1) }

    LaunchedEffect(Unit) {
        delay(180)
        runCatching { backFocus.requestFocus() }
    }
    LaunchedEffect(focusedIndex) {
        if (focusedIndex >= 0) {
            listState.animateScrollToItem(focusedIndex)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Open-source licenses",
            onBack = onBack,
            subtitle = "Libraries used inside Beam",
            backFocusRequester = backFocus,
        )
        Spacer(Modifier.height(12.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "intro") {
                Text(
                    text = "Beam is built with open-source software. Thank you to every project below. Move down the list with the remote to read more.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceVariant,
                )
            }

            itemsIndexed(libraries, key = { _, library -> library.name }) { index, library ->
                LicenseCard(
                    entry = library,
                    onFocused = { focusedIndex = index + 1 },
                )
            }

            item(key = "mit") {
                LicenseCard(
                    onFocused = { focusedIndex = libraries.size + 1 },
                ) {
                    Text(
                        text = "Beam MIT license",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                    )
                    Text(
                        text = mitText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 26.sp,
                        ),
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LicenseCard(
    entry: LicenseEntry,
    onFocused: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    LicenseCard(onFocused = onFocused) {
        Text(
            text = entry.name,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = colors.onSurface,
        )
        Text(
            text = "Version ${entry.version}",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(2.dp))
        BeamPill(text = entry.license)
        Text(
            text = entry.note,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            text = entry.url,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.primary,
        )
    }
}

@Composable
private fun LicenseCard(
    onFocused: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        onClick = { },
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { state ->
                if (state.isFocused) onFocused()
            },
        shape = CardDefaults.shape(shape = RoundedCornerShape(24.dp)),
        border = CardDefaults.border(
            focusedBorder = TvBorder(BorderStroke(3.dp, colors.onSurface), shape = RoundedCornerShape(24.dp)),
        ),
        colors = CardDefaults.colors(
            containerColor = colors.surfaceVariant,
            contentColor = colors.onSurface,
            focusedContainerColor = colors.surfaceVariant,
            focusedContentColor = colors.onSurface,
        ),
        scale = CardDefaults.scale(focusedScale = 1.02f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}
