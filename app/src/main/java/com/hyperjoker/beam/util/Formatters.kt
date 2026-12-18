package com.hyperjoker.beam.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Text helpers for file sizes and times on the TV and on the phone page. */
object Formatters {
    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "0 B"
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble() / 1024.0
        var unitIndex = 0
        while (value >= 1024.0 && unitIndex < units.lastIndex) {
            value /= 1024.0
            unitIndex++
        }
        return if (value >= 100.0) {
            String.format(Locale.US, "%.0f %s", value, units[unitIndex])
        } else {
            String.format(Locale.US, "%.1f %s", value, units[unitIndex])
        }
    }

    fun formatFileTime(timestamp: Long, now: Long = System.currentTimeMillis()): String {
        if (timestamp <= 0L) return ""
        val date = Date(timestamp)
        val today = Date(now)
        val sameDay = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(date) ==
            SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(today)
        return if (sameDay) {
            "Today, " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
        } else {
            SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(date)
        }
    }

    /** Live speed for the TV progress cards. */
    fun formatSpeed(bytesPerSecond: Double): String {
        if (!bytesPerSecond.isFinite() || bytesPerSecond <= 0.0) return "0 MB/s"
        val mb = bytesPerSecond / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB/s", mb)
        } else {
            val kb = bytesPerSecond / 1024.0
            String.format(Locale.US, "%.0f KB/s", kb)
        }
    }

    /** Plain-English time left for an upload. */
    fun formatEta(seconds: Long?): String = when {
        seconds == null -> "Time left: --"
        seconds <= 1 -> "Less than 1 sec left"
        seconds < 60 -> "$seconds sec left"
        seconds < 3_600 -> "${seconds / 60} min ${seconds % 60} sec left"
        else -> "${seconds / 3_600} hr ${(seconds % 3_600) / 60} min left"
    }

    /** "3 files" / "1 file" / "No files". */
    fun fileCount(count: Int): String = when (count) {
        0 -> "No files"
        1 -> "1 file"
        else -> "$count files"
    }
}
