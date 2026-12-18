package com.hyperjoker.beam.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MimeTypesTest {
    @Test
    fun unknownOrEmptyBrowserValueFallsBackToExtension() {
        assertEquals("image/jpeg", MimeTypes.normalize("", "cat.JPG"))
        assertEquals("image/jpeg", MimeTypes.normalize(null, "cat.jpeg"))
        assertEquals("video/x-matroska", MimeTypes.normalize("", "movie.MKV"))
        assertEquals("video/mp4", MimeTypes.normalize("application/octet-stream", "clip.mp4"))
        assertEquals("application/pdf", MimeTypes.normalize("not a mime", "doc.pdf"))
        assertEquals("application/octet-stream", MimeTypes.normalize("", "blob.unknown"))
    }

    @Test
    fun goodBrowserValueIsKeptAndParametersAreRemoved() {
        assertEquals("image/jpeg", MimeTypes.normalize("image/jpeg; charset=binary", "photo.jpg"))
        assertEquals("text/plain", MimeTypes.normalize("TEXT/PLAIN; charset=utf-8", "notes.txt"))
        assertEquals("video/mp4", MimeTypes.normalize("video/mp4", "clip.unknown"))
    }

    @Test
    fun kindOfUsesMimeTypeThenExtension() {
        assertEquals(FileKind.IMAGE, MimeTypes.kindOf("image/jpeg", "photo.jpg"))
        assertEquals(FileKind.VIDEO, MimeTypes.kindOf("video/x-matroska", "clip.mkv"))
        assertEquals(FileKind.FILE, MimeTypes.kindOf("application/pdf", "doc.pdf"))
        assertEquals(FileKind.FILE, MimeTypes.kindOf("audio/mpeg", "song.mp3"))
        assertEquals(FileKind.FILE, MimeTypes.kindOf("image/svg+xml", "drawing.svg"))
        assertEquals(FileKind.IMAGE, MimeTypes.kindOf("application/octet-stream", "photo.png"))
        assertEquals(FileKind.VIDEO, MimeTypes.kindOf("application/octet-stream", "clip.webm"))
    }

    @Test
    fun mimeValidation() {
        assertTrue(MimeTypes.isValid("image/jpeg"))
        assertTrue(MimeTypes.isValid("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
        assertTrue(MimeTypes.isValid("video/x-matroska"))
        assertFalse(MimeTypes.isValid(""))
        assertFalse(MimeTypes.isValid("image"))
        assertFalse(MimeTypes.isValid("image/"))
        assertFalse(MimeTypes.isValid("image/jpeg\r\nX-Bad: 1"))
        assertFalse(MimeTypes.isValid("image/jpeg; charset=utf-8"))
    }
}
