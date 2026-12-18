package com.hyperjoker.beam.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileNamesTest {
    @Test
    fun sanitizeRemovesFolderParts() {
        assertEquals("cat.jpg", FileNames.sanitize("../../cat.jpg"))
        assertEquals("photo.png", FileNames.sanitize("C:\\Users\\me\\photo.png"))
        assertEquals("file.txt", FileNames.sanitize("/tmp/some folder/file.txt"))
    }

    @Test
    fun sanitizeReplacesUnsafeCharacters() {
        assertEquals("a_b_c_d_e_f_g_h.txt", FileNames.sanitize("a<b>c:d\"e|f?g*h.txt"))
        assertEquals("tab_here.txt", FileNames.sanitize("tab\there.txt"))
        assertEquals("null_name.jpg", FileNames.sanitize("null\u0000name.jpg"))
    }

    @Test
    fun sanitizeCleansSpacesAndDots() {
        assertEquals("my photo..jpg", FileNames.sanitize("  my   photo..jpg  "))
        assertEquals("file", FileNames.sanitize("..."))
        assertEquals("file", FileNames.sanitize("   "))
        assertEquals("file", FileNames.sanitize(""))
        assertEquals("file", FileNames.sanitize("..\\..\\"))
    }

    @Test
    fun sanitizeUsesNfcAndKeepsUnicode() {
        assertEquals("caf\u00e9 \u732b.jpg", FileNames.sanitize("cafe\u0301 \u732b.jpg"))
    }

    @Test
    fun sanitizeProtectsWindowsReservedNames() {
        assertEquals("_CON.txt", FileNames.sanitize("CON.txt"))
        assertEquals("_con", FileNames.sanitize("con"))
        assertEquals("_LPT1.log", FileNames.sanitize("LPT1.log"))
        assertEquals("console.txt", FileNames.sanitize("console.txt"))
    }

    @Test
    fun sanitizeKeepsLongNamesUnderTheLimitAndKeepsExtension() {
        val result = FileNames.sanitize("a".repeat(240) + ".jpeg")
        assertEquals(FileNames.MAX_LENGTH, result.length)
        assertTrue(result.endsWith(".jpeg"))
        assertEquals("a".repeat(115) + ".jpeg", result)
    }

    @Test
    fun extensionOfHandlesCommonCases() {
        assertEquals("jpg", FileNames.extensionOf("photo.JPG"))
        assertEquals("gz", FileNames.extensionOf("archive.tar.gz"))
        assertEquals("", FileNames.extensionOf("README"))
        assertEquals("", FileNames.extensionOf(".hidden"))
        assertEquals("", FileNames.extensionOf("name."))
    }

    @Test
    fun withSequenceAddsNumberBeforeExtension() {
        assertEquals("photo (2).jpg", FileNames.withSequence("photo.jpg", 2))
        assertEquals("photo (1)", FileNames.withSequence("photo", 1))
        assertEquals("archive.tar (3).gz", FileNames.withSequence("archive.tar.gz", 3))
        assertEquals("photo.jpg", FileNames.withSequence("photo.jpg", 0))
    }

    @Test
    fun uniqueNameFindsTheFirstFreeName() {
        val taken = setOf("cat.jpg", "cat (1).jpg", "cat (2).jpg")
        assertEquals("cat (3).jpg", FileNames.uniqueName("cat.jpg") { it in taken })
        assertEquals("dog.jpg", FileNames.uniqueName("dog.jpg") { it in taken })
    }

    @Test
    fun uniqueNameSanitizesBeforeChecking() {
        val seen = ArrayList<String>()
        val result = FileNames.uniqueName("../../evil name.txt") {
            seen += it
            false
        }
        assertEquals("evil name.txt", result)
        assertFalse(seen.any { it.contains("/") || it.contains("..") })
    }
}
