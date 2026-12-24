package com.ni6hant.storage_analyzer

import com.ni6hant.storage_analyzer.domain.treemap.ExtensionBreakdown
import com.ni6hant.storage_analyzer.domain.treemap.ExtensionFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** FR-018: treemap groups files by extension, largest group first. */
class ExtensionBreakdownTest {

    @Test
    fun groupsByExtensionIgnoringCaseAndSumsBytes() {
        val groups = ExtensionBreakdown.group(
            listOf(
                ExtensionFile("a.jpg", 100L),
                ExtensionFile("b.JPG", 50L),
                ExtensionFile("c.png", 200L)
            )
        )
        assertEquals(listOf("png", "jpg"), groups.map { it.extension })
        assertEquals(200L, groups[0].bytes)
        assertEquals(1, groups[0].fileCount)
        assertEquals(150L, groups[1].bytes)
        assertEquals(2, groups[1].fileCount)
    }

    @Test
    fun largestGroupComesFirstThenAlphabeticalOnTies() {
        val groups = ExtensionBreakdown.group(
            listOf(
                ExtensionFile("a.txt", 100L),
                ExtensionFile("b.zip", 300L),
                ExtensionFile("c.mp4", 900L),
                ExtensionFile("d.abc", 300L)
            )
        )
        assertEquals(listOf("mp4", "abc", "zip", "txt"), groups.map { it.extension })
    }

    @Test
    fun zeroAndUnknownSizesAreSkipped() {
        val groups = ExtensionBreakdown.group(
            listOf(
                ExtensionFile("empty.jpg", 0L),
                ExtensionFile("unknown.png", null),
                ExtensionFile("real.pdf", 42L)
            )
        )
        assertEquals(1, groups.size)
        assertEquals("pdf", groups[0].extension)
        assertEquals(42L, groups[0].bytes)
    }

    @Test
    fun extensionDetectionHandlesOddNames() {
        assertEquals("jpg", ExtensionBreakdown.extensionOf("photo.JPG"))
        assertEquals("gz", ExtensionBreakdown.extensionOf("archive.tar.gz"))
        assertEquals(ExtensionBreakdown.NO_EXTENSION, ExtensionBreakdown.extensionOf("Makefile"))
        assertEquals(ExtensionBreakdown.NO_EXTENSION, ExtensionBreakdown.extensionOf(".nomedia"))
        assertEquals(ExtensionBreakdown.NO_EXTENSION, ExtensionBreakdown.extensionOf("trailing."))
        assertEquals(ExtensionBreakdown.NO_EXTENSION, ExtensionBreakdown.extensionOf("bad.we-ird"))
    }

    @Test
    fun noExtensionGroupIsLabelledAndSorted() {
        val groups = ExtensionBreakdown.group(
            listOf(
                ExtensionFile("Makefile", 500L),
                ExtensionFile("a.jpg", 500L),
                ExtensionFile(".nomedia", 10L)
            )
        )
        assertEquals(listOf(ExtensionBreakdown.NO_EXTENSION, "jpg"), groups.map { it.extension })
        assertEquals("No extension", groups[0].label)
        assertEquals(510L, groups[0].bytes)
        assertEquals(2, groups[0].fileCount)
    }

    @Test
    fun smallExtensionsMergeIntoOtherWhenLimitIsReached() {
        val files = listOf(
            ExtensionFile("a.a", 1000L),
            ExtensionFile("b.b", 500L),
            ExtensionFile("c.c", 200L),
            ExtensionFile("d.d", 50L)
        )
        val groups = ExtensionBreakdown.group(files, maxGroups = 3)
        assertEquals(3, groups.size)
        assertEquals(listOf("a", "b", ExtensionBreakdown.OTHER), groups.map { it.extension })
        assertEquals("Other", groups[2].label)
        assertEquals(250L, groups[2].bytes)
        assertEquals(2, groups[2].fileCount)
    }

    @Test
    fun emptyInputReturnsEmptyList() {
        assertTrue(ExtensionBreakdown.group(emptyList()).isEmpty())
    }
}
