package com.hyperjoker.beam.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

private val LETTER_ROWS_UPPER = listOf("QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM")
private val LETTER_ROWS_LOWER = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
private val SYMBOL_ROWS = listOf(
    "1234567890",
    "!@#\$%^&*()",
    "-_=+[]{};:'\"",
    ",.<>/?|`~",
)

/**
 * D-pad friendly on-screen keyboard. Every key is a focus target, so the
 * owner can type an SSID or hotspot password with only a remote.
 */
@Composable
fun TvKeyboardDialog(
    title: String,
    hint: String,
    initialText: String,
    isPassword: Boolean,
    confirmLabel: String = "Done",
    allowEmpty: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initialText) }
    var caps by remember { mutableStateOf(false) }
    var symbols by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    val firstKeyFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(140)
        runCatching { firstKeyFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        val colors = MaterialTheme.colorScheme
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
                .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .padding(12.dp)
                    .widthIn(max = 860.dp)
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures(onTap = {}) },
                shape = RoundedCornerShape(28.dp),
                color = colors.surfaceContainerHigh,
                contentColor = colors.onSurface,
                tonalElevation = 6.dp,
                shadowElevation = 24.dp,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val shown = when {
                            text.isEmpty() -> hint
                            isPassword && !showPassword -> "\u2022".repeat(text.length)
                            else -> text
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceContainerLowest)
                                .border(1.dp, colors.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = shown,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = if (text.isEmpty()) FontWeight.Normal else FontWeight.SemiBold,
                                ),
                                color = if (text.isEmpty()) colors.onSurfaceVariant else colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isPassword) {
                            BeamChipButton(
                                text = if (showPassword) "Hide" else "Show",
                                onClick = { showPassword = !showPassword },
                            )
                        }
                    }

                    if (symbols) {
                        SYMBOL_ROWS.forEachIndexed { rowIndex, row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                row.forEachIndexed { index, ch ->
                                    KeyboardKey(
                                        label = ch.toString(),
                                        onClick = { text = (text + ch).take(MAX_TEXT) },
                                        modifier = Modifier.weight(1f),
                                        focusRequester = if (rowIndex == 0 && index == 0) firstKeyFocus else null,
                                    )
                                }
                            }
                        }
                    } else {
                        val rows = if (caps) LETTER_ROWS_UPPER else LETTER_ROWS_LOWER
                        rows.forEachIndexed { rowIndex, row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                row.forEachIndexed { index, ch ->
                                    KeyboardKey(
                                        label = ch.toString(),
                                        onClick = { text = (text + ch).take(MAX_TEXT) },
                                        modifier = Modifier.weight(1f),
                                        focusRequester = if (rowIndex == 0 && index == 0) firstKeyFocus else null,
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        KeyboardKey(
                            label = if (symbols) "ABC" else "123#",
                            onClick = { symbols = !symbols },
                            modifier = Modifier.weight(1.1f),
                        )
                        KeyboardKey(
                            label = if (caps) "abc" else "Caps",
                            onClick = { caps = !caps },
                            modifier = Modifier.weight(1.0f),
                        )
                        KeyboardKey(
                            label = "Space",
                            onClick = { text = (text + " ").take(MAX_TEXT) },
                            modifier = Modifier.weight(1.7f),
                        )
                        KeyboardKey(
                            label = "Backspace",
                            onClick = { if (text.isNotEmpty()) text = text.dropLast(1) },
                            modifier = Modifier.weight(1.5f),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BeamChipButton(
                            text = "Clear",
                            onClick = { text = "" },
                        )
                        Box(Modifier.weight(1f))
                        BeamChipButton(
                            text = "Cancel",
                            onClick = onDismiss,
                        )
                        BeamChipButton(
                            text = confirmLabel,
                            onClick = { onConfirm(text) },
                            enabled = allowEmpty || text.isNotBlank(),
                            emphasized = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyboardKey(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val pulse = rememberBeamPulse(focused)
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.94f
            focused -> 1.08f + 0.01f * pulse
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 540f),
        label = "keyScale",
    )
    val container by animateColorAsState(
        targetValue = if (focused) colors.primary else colors.surfaceContainerHighest,
        label = "keyContainer",
    )
    val content = if (focused) colors.onPrimary else colors.onSurface
    val shape = RoundedCornerShape(10.dp)

    Box(
        modifier = modifier
            .height(38.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(container)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) colors.onPrimary.copy(alpha = 0.55f + 0.45f * pulse) else colors.outlineVariant.copy(alpha = 0.45f),
                shape = shape,
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = content,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontSize = if (label.length <= 2) 16.sp else 13.sp,
        )
    }
}

/** D-pad friendly 4-digit PIN dialog. Used in Settings and Receive mode tips. */
@Composable
fun TvPinDialog(
    title: String,
    message: String,
    initialPin: String,
    confirmLabel: String = "Save PIN",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var pin by remember { mutableStateOf(initialPin.filter { it.isDigit() }.take(4)) }
    val firstKeyFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(140)
        runCatching { firstKeyFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        val colors = MaterialTheme.colorScheme
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
                .pointerInput(Unit) { detectTapGestures(onTap = { onDismiss() }) },
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .padding(20.dp)
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures(onTap = {}) },
                shape = RoundedCornerShape(28.dp),
                color = colors.surfaceContainerHigh,
                contentColor = colors.onSurface,
                tonalElevation = 6.dp,
                shadowElevation = 24.dp,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.7f)),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        repeat(4) { index ->
                            val filled = index < pin.length
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(58.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surfaceContainerLowest)
                                    .border(
                                        width = if (filled) 2.dp else 1.dp,
                                        color = if (filled) colors.primary else colors.outlineVariant.copy(alpha = 0.6f),
                                        shape = RoundedCornerShape(14.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (filled) pin[index].toString() else "",
                                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.onSurface,
                                )
                            }
                        }
                    }

                    val keyRows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"))
                    keyRows.forEachIndexed { rowIndex, row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEachIndexed { index, digit ->
                                PinDigitKey(
                                    label = digit,
                                    onClick = { if (pin.length < 4) pin += digit },
                                    modifier = Modifier.weight(1f),
                                    focusRequester = if (rowIndex == 0 && index == 0) firstKeyFocus else null,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PinDigitKey(
                            label = "Clear",
                            onClick = { pin = "" },
                            modifier = Modifier.weight(1f),
                        )
                        PinDigitKey(
                            label = "0",
                            onClick = { if (pin.length < 4) pin += "0" },
                            modifier = Modifier.weight(1f),
                        )
                        PinDigitKey(
                            label = "Back",
                            onClick = { pin = pin.dropLast(1) },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    ) {
                        BeamChipButton(text = "Cancel", onClick = onDismiss)
                        BeamChipButton(
                            text = confirmLabel,
                            onClick = { onConfirm(pin) },
                            enabled = pin.length == 4,
                            emphasized = true,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PinDigitKey(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val pulse = rememberBeamPulse(focused)
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.95f
            focused -> 1.06f + 0.01f * pulse
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.76f, stiffness = 540f),
        label = "pinKeyScale",
    )
    val container by animateColorAsState(
        targetValue = if (focused) colors.primary else colors.surfaceContainerHighest,
        label = "pinKeyContainer",
    )
    val content = if (focused) colors.onPrimary else colors.onSurface
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .height(46.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(container)
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) colors.onPrimary.copy(alpha = 0.55f + 0.45f * pulse) else colors.outlineVariant.copy(alpha = 0.45f),
                shape = shape,
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = content,
            maxLines = 1,
        )
    }
}

private const val MAX_TEXT = 64
