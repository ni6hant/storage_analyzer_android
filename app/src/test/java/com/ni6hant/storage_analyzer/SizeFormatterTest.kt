package com.ni6hant.storage_analyzer

import com.ni6hant.storage_analyzer.core.format.SizeFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

/** FR-002, FR-003, NFR-005: formatting, proportions, and unknown vs zero. */
class SizeFormatterTest {

    @Test
    fun format_unknownIsNotZero() {
        assertEquals("Unknown", SizeFormatter.format(null))
        assertEquals("Unknown", SizeFormatter.format(-1L))
        assertEquals("0 B", SizeFormatter.format(0L))
    }

    @Test
    fun format_binaryUnits() {
        assertEquals("1023 B", SizeFormatter.format(1023L))
        assertEquals("1.00 KB", SizeFormatter.format(1024L))
        assertEquals("1.50 KB", SizeFormatter.format(1536L))
        assertEquals("10.0 MB", SizeFormatter.format(10L * 1024 * 1024))
        assertEquals("1.50 GB", SizeFormatter.format((1.5 * 1024 * 1024 * 1024).toLong()))
        assertEquals("2.00 TB", SizeFormatter.format(2L * 1024 * 1024 * 1024 * 1024))
        assertEquals("100 MB", SizeFormatter.format(100L * 1024 * 1024))
    }

    @Test
    fun proportion_isClampedAndSafeForZeroDenominator() {
        assertEquals(0.5f, SizeFormatter.proportion(50L, 100L), 0.0001f)
        assertEquals(0f, SizeFormatter.proportion(null, 100L), 0.0001f)
        assertEquals(0f, SizeFormatter.proportion(50L, null), 0.0001f)
        assertEquals(0f, SizeFormatter.proportion(50L, 0L), 0.0001f)
        assertEquals(0f, SizeFormatter.proportion(0L, 100L), 0.0001f)
        assertEquals(1f, SizeFormatter.proportion(150L, 100L), 0.0001f)
        assertEquals(0f, SizeFormatter.proportion(-5L, 100L), 0.0001f)
    }

    @Test
    fun typeLabel_usesMimeOrExtension() {
        assertEquals("JPEG", SizeFormatter.typeLabel("photo.jpg", "image/jpeg"))
        assertEquals("MP4", SizeFormatter.typeLabel("clip.mp4", null))
        assertEquals("FILE", SizeFormatter.typeLabel("noextension", null))
        assertEquals("ZIP", SizeFormatter.typeLabel("archive.ZIP", "application/octet-stream"))
    }

    @Test
    fun timestamp_nullIsNever() {
        assertEquals("Never", SizeFormatter.formatTimestamp(null))
    }
}
