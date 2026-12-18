package com.hyperjoker.beam.core

import kotlin.math.max

/**
 * Sliding-window speed meter. It uses only a few samples in memory, so it is
 * safe to call for very large uploads.
 */
class SpeedMeter(
    private val windowMs: Long = 3_000L,
    private val minimumSampleMs: Long = 200L,
) {
    private val times = ArrayDeque<Long>()
    private val totals = ArrayDeque<Long>()
    private var totalBytes = 0L

    @Synchronized
    fun add(bytes: Long, nowMs: Long = System.currentTimeMillis()): Double {
        if (bytes > 0) totalBytes += bytes
        prune(nowMs)
        times.addLast(nowMs)
        totals.addLast(totalBytes)
        return speedAt(nowMs)
    }

    @Synchronized
    fun speed(nowMs: Long = System.currentTimeMillis()): Double {
        prune(nowMs)
        return speedAt(nowMs)
    }

    private fun prune(nowMs: Long) {
        while (times.isNotEmpty() && nowMs - times.first() > windowMs) {
            times.removeFirst()
            totals.removeFirst()
        }
    }

    private fun speedAt(nowMs: Long): Double {
        if (times.size < 2) return 0.0
        val firstTime = times.first()
        val lastTime = times.last()
        if (nowMs - lastTime > windowMs) return 0.0
        val elapsed = lastTime - firstTime
        if (elapsed < minimumSampleMs) return 0.0
        val bytes = totals.last() - totals.first()
        return max(0L, bytes) * 1000.0 / elapsed.toDouble()
    }
}

/** Rules for free-space checks before a new upload or resume. */
object StorageRules {
    const val SAFETY_MARGIN_BYTES: Long = 16L * 1024L * 1024L

    /**
     * Bytes still needed on the TV. A plain rename needs only the rest of the
     * file. A MediaStore save also needs room for the final copy.
     */
    fun requiredAdditionalBytes(totalBytes: Long, offset: Long, needsFinalCopy: Boolean): Long {
        val remaining = (totalBytes - offset).coerceAtLeast(0L)
        return remaining + if (needsFinalCopy) totalBytes.coerceAtLeast(0L) else 0L
    }

    fun canAccept(
        freeBytes: Long,
        reservedByOtherSessions: Long,
        requiredBytes: Long,
        safetyMargin: Long = SAFETY_MARGIN_BYTES,
    ): Boolean {
        if (freeBytes <= 0L) return false
        return freeBytes - reservedByOtherSessions >= requiredBytes + safetyMargin
    }
}

/** Small text helpers shared by the TV and the phone page data. */
object TimeText {
    fun etaSeconds(remainingBytes: Long, bytesPerSecond: Double): Long? {
        if (remainingBytes <= 0L) return 0L
        if (bytesPerSecond <= 1.0) return null
        return (remainingBytes / bytesPerSecond).toLong().coerceAtLeast(1L)
    }

    fun etaText(seconds: Long?): String = when {
        seconds == null -> "Time left: --"
        seconds <= 1 -> "Less than 1 sec left"
        seconds < 60 -> "$seconds sec left"
        seconds < 3_600 -> "${seconds / 60} min ${seconds % 60} sec left"
        else -> "${seconds / 3_600} hr ${(seconds % 3_600) / 60} min left"
    }
}
