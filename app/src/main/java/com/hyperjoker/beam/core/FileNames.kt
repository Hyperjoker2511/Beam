package com.hyperjoker.beam.core

import java.text.Normalizer
import java.util.Locale

/**
 * Safe file names for files that arrive from the local network.
 *
 * Pure Kotlin on purpose: the same rules run on the TV and in the unit tests.
 */
object FileNames {
    const val MAX_LENGTH = 120
    private const val MAX_EXTENSION_LENGTH = 16
    private const val FALLBACK_NAME = "file"

    private val windowsReserved = setOf(
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
    )

    /**
     * Turns an untrusted name into a safe display name with no folder parts.
     * Examples: "../../cat.jpg" -> "cat.jpg", "  ..  " -> "file".
     */
    fun sanitize(raw: String, fallback: String = FALLBACK_NAME): String {
        var name = raw.substringAfterLast('/').substringAfterLast('\\')
        name = Normalizer.normalize(name, Normalizer.Form.NFC)

        val cleaned = StringBuilder(name.length)
        for (ch in name) {
            cleaned.append(
                when {
                    ch.code < 32 || ch.code == 127 -> '_'
                    ch in "<>:\"|?*" -> '_'
                    else -> ch
                },
            )
        }

        name = cleaned.toString()
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
            .trim()

        if (name.isEmpty() || name == "." || name == "..") {
            name = fallback
        }

        val dot = name.lastIndexOf('.')
        if (dot > 0) {
            val base = name.substring(0, dot).uppercase(Locale.ROOT)
            if (base in windowsReserved) {
                name = "_$name"
            }
        } else if (name.uppercase(Locale.ROOT) in windowsReserved) {
            name = "_$name"
        }

        return limitLength(name)
    }

    /** Lower-case extension without the dot, or an empty string. */
    fun extensionOf(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.lastIndex) return ""
        return name.substring(dot + 1).lowercase(Locale.ROOT)
    }

    /** "photo.jpg" with index 2 becomes "photo (2).jpg". */
    fun withSequence(sanitizedName: String, index: Int): String {
        if (index <= 0) return sanitizedName
        val extension = extensionOf(sanitizedName)
        val hasExtension = extension.isNotEmpty() &&
            extension.length <= MAX_EXTENSION_LENGTH &&
            sanitizedName.length > extension.length + 1
        val base = if (hasExtension) sanitizedName.dropLast(extension.length + 1) else sanitizedName
        val suffix = " ($index)"
        val newName = if (hasExtension) "$base$suffix.$extension" else "$base$suffix"
        return limitLength(newName)
    }

    /**
     * Returns a safe name that does not exist yet.
     * [exists] must compare names in the target folder (usually case-insensitive).
     */
    fun uniqueName(raw: String, exists: (String) -> Boolean): String {
        val base = sanitize(raw)
        if (!exists(base)) return base
        var index = 1
        while (index < 100_000) {
            val candidate = withSequence(base, index)
            if (!exists(candidate)) return candidate
            index++
        }
        val extension = extensionOf(base)
        val stem = if (extension.isEmpty()) base else base.dropLast(extension.length + 1)
        val fallback = "${limitLength(stem, 60)}-${System.currentTimeMillis()}"
        return if (extension.isEmpty()) fallback else limitLength("$fallback.$extension")
    }

    private fun limitLength(name: String, maxLength: Int = MAX_LENGTH): String {
        if (name.length <= maxLength) return name
        val extension = extensionOf(name)
        val hasExtension = extension.isNotEmpty() && extension.length <= MAX_EXTENSION_LENGTH
        val extPart = if (hasExtension) ".$extension" else ""
        val baseLimit = (maxLength - extPart.length).coerceAtLeast(1)
        var base = safeTake(name, baseLimit).trimEnd(' ', '.')
        if (base.isEmpty()) base = FALLBACK_NAME
        return limitLength(base + extPart, maxLength)
    }

    private fun safeTake(text: String, count: Int): String {
        if (text.length <= count) return text
        var end = count
        if (end > 0 && Character.isHighSurrogate(text[end - 1])) end--
        return text.substring(0, end)
    }
}
