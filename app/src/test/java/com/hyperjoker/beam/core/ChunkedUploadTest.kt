package com.hyperjoker.beam.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

class ChunkedUploadTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun pattern(size: Int, seed: Int = 9): ByteArray {
        val data = ByteArray(size)
        for (i in 0 until size) data[i] = ((i * 17 + seed) % 251).toByte()
        return data
    }

    private fun upload(temp: File, size: Int, uploadId: String = "upload-abc123"): ChunkedUpload =
        ChunkedUpload(
            uploadId = uploadId,
            fileName = "movie.mp4",
            mimeType = "video/mp4",
            expectedSize = size.toLong(),
            tempFile = temp,
        )

    @Test
    fun writesChunksInOrderAndAssemblesTheWholeFile() {
        val data = pattern(200_000)
        val temp = File(tempFolder.root, "upload-abc123.part")
        val upload = upload(temp, data.size)

        assertEquals(0L, upload.offset)
        val first = upload.writeChunk(0, ByteArrayInputStream(data, 0, 70_000), 70_000)
        assertEquals(70_000L, first)
        assertEquals(70_000L, upload.offset)
        assertEquals(data.size - 70_000L, upload.remaining)

        val second = upload.writeChunk(70_000, ByteArrayInputStream(data, 70_000, data.size - 70_000), (data.size - 70_000).toLong())
        assertEquals(data.size.toLong(), second)
        assertEquals(0L, upload.remaining)
        assertTrue(temp.name.contains("upload-abc123"))
        assertArrayEquals(data, temp.readBytes())
    }

    @Test
    fun resumesFromTheLastByteOnDiskAfterAnInterruption() {
        val data = pattern(150_000, seed = 4)
        val temp = File(tempFolder.root, "upload-resume01.part")
        val first = upload(temp, data.size, "upload-resume01")

        val broken = object : InputStream() {
            private var sent = 0
            override fun read(): Int {
                if (sent >= 50_000) throw IOException("connection reset")
                return data[sent++].toInt() and 0xFF
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (sent >= 50_000) throw IOException("connection reset")
                val count = minOf(len, 50_000 - sent)
                System.arraycopy(data, sent, b, off, count)
                sent += count
                return count
            }
        }

        val error = runCatching { first.writeChunk(0, broken, data.size.toLong()) }.exceptionOrNull()
        assertTrue(error is ChunkInterruptedException)
        assertEquals(50_000L, (error as ChunkInterruptedException).currentOffset)
        assertEquals(50_000L, temp.length())
        assertEquals(50_000L, first.offset)

        // A page reload makes a new object. The temp file keyed by upload id keeps the bytes.
        val resumed = upload(temp, data.size, "upload-resume01")
        assertEquals(50_000L, resumed.offset)
        val newOffset = resumed.writeChunk(
            requestedOffset = 50_000L,
            input = ByteArrayInputStream(data, 50_000, data.size - 50_000),
            length = (data.size - 50_000).toLong(),
        )
        assertEquals(data.size.toLong(), newOffset)
        assertArrayEquals(data, temp.readBytes())
    }

    @Test
    fun rejectsWrongOffsetAndOversizedChunks() {
        val temp = File(tempFolder.root, "upload-check.part")
        val upload = upload(temp, 1_000, "upload-check")
        upload.writeChunk(0, ByteArrayInputStream(pattern(100)), 100)

        val wrong = runCatching { upload.writeChunk(0, ByteArrayInputStream(pattern(10)), 10) }.exceptionOrNull()
        assertTrue(wrong is ChunkOffsetMismatchException)
        assertEquals(100L, (wrong as ChunkOffsetMismatchException).currentOffset)

        val tooLarge = runCatching { upload.writeChunk(100, ByteArrayInputStream(pattern(1_000)), 1_000) }.exceptionOrNull()
        assertTrue(tooLarge is ChunkTooLargeException)
        assertEquals(100L, (tooLarge as ChunkTooLargeException).currentOffset)

        val negative = runCatching { upload.writeChunk(100, ByteArrayInputStream(ByteArray(0)), -5) }.exceptionOrNull()
        assertTrue(negative is ChunkTooLargeException)
        assertEquals(100L, upload.offset)
    }

    @Test
    fun diskFullKeepsWrittenBytesForResume() {
        val temp = File(tempFolder.root, "upload-full.part")
        val upload = upload(temp, 1_000, "upload-full")
        val full = object : InputStream() {
            private var sent = 0
            override fun read(): Int {
                if (sent >= 100) throw IOException("ENOSPC (No space left on device)")
                return 7
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (sent >= 100) throw IOException("ENOSPC (No space left on device)")
                val count = minOf(len, 100 - sent)
                for (i in 0 until count) b[off + i] = 7
                sent += count
                return count
            }
        }
        val error = runCatching { upload.writeChunk(0, full, 1_000) }.exceptionOrNull()
        assertTrue(error is ChunkStorageFullException)
        assertEquals(100L, (error as ChunkStorageFullException).currentOffset)
        assertEquals(100L, temp.length())

        val rest = ByteArray(900) { 3 }
        val newOffset = upload.writeChunk(100, ByteArrayInputStream(rest), 900)
        assertEquals(1_000L, newOffset)
        val saved = temp.readBytes()
        assertEquals(1_000, saved.size)
        assertTrue(saved.take(100).all { it == 7.toByte() })
        assertTrue(saved.drop(100).all { it == 3.toByte() })
    }

    @Test
    fun storageRulesReserveRoomForTheFinalCopy() {
        val gb = 1024L * 1024L * 1024L
        val total = 4L * gb
        assertEquals(8L * gb, StorageRules.requiredAdditionalBytes(total, 0L, needsFinalCopy = true))
        assertEquals(7L * gb, StorageRules.requiredAdditionalBytes(total, 1L * gb, needsFinalCopy = true))
        assertEquals(3L * gb, StorageRules.requiredAdditionalBytes(total, 1L * gb, needsFinalCopy = false))
        assertEquals(0L, StorageRules.requiredAdditionalBytes(total, total, needsFinalCopy = false))

        val margin = StorageRules.SAFETY_MARGIN_BYTES
        assertTrue(StorageRules.canAccept(freeBytes = 8L * gb + margin, reservedByOtherSessions = 0L, requiredBytes = 8L * gb))
        assertFalse(StorageRules.canAccept(freeBytes = 8L * gb, reservedByOtherSessions = 0L, requiredBytes = 8L * gb))
        assertFalse(StorageRules.canAccept(freeBytes = 9L * gb, reservedByOtherSessions = 1L * gb, requiredBytes = 8L * gb))
        assertFalse(StorageRules.canAccept(freeBytes = 0L, reservedByOtherSessions = 0L, requiredBytes = 0L))
    }

    @Test
    fun speedMeterAndEtaUseRecentSamplesOnly() {
        val meter = SpeedMeter(windowMs = 3_000L, minimumSampleMs = 200L)
        meter.add(0, nowMs = 0L)
        val speed = meter.add(1_000_000, nowMs = 1_000L)
        assertEquals(1_000_000.0, speed, 1.0)
        assertEquals(1_000_000.0, meter.add(1_000_000, nowMs = 2_000L), 1.0)
        assertEquals(0.0, meter.speed(nowMs = 10_000L), 0.0)

        assertEquals(10L, TimeText.etaSeconds(10_000_000, 1_000_000.0))
        assertEquals(null, TimeText.etaSeconds(10_000_000, 0.0))
        assertEquals(0L, TimeText.etaSeconds(0, 1_000_000.0))
        assertEquals("Less than 1 sec left", TimeText.etaText(0))
        assertEquals("Time left: --", TimeText.etaText(null))
        assertNotNull(TimeText.etaText(125))
    }
}
