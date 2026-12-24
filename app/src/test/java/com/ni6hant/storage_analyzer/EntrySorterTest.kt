package com.ni6hant.storage_analyzer

import com.ni6hant.storage_analyzer.core.format.EntrySorter
import com.ni6hant.storage_analyzer.core.model.EntryKind
import com.ni6hant.storage_analyzer.core.model.SortMode
import com.ni6hant.storage_analyzer.core.model.StorageEntry
import org.junit.Assert.assertEquals
import org.junit.Test

/** FR-002, FR-017: deterministic sorting and filtering. */
class EntrySorterTest {

    private fun entry(
        id: String,
        name: String,
        kind: EntryKind,
        size: Long?,
        mime: String? = null
    ) = StorageEntry(
        id = id,
        sessionId = "s",
        parentId = "root",
        name = name,
        kind = kind,
        sizeBytes = size,
        isIncomplete = size == null,
        fileCount = 0,
        dirCount = 0,
        handle = id,
        mimeType = mime,
        lastModified = null,
        depth = 1
    )

    private val items = listOf(
        entry("f1", "zeta.jpg", EntryKind.FILE, 300L, "image/jpeg"),
        entry("d1", "beta", EntryKind.DIRECTORY, 300L),
        entry("d2", "alpha", EntryKind.DIRECTORY, 100L),
        entry("f2", "alpha.txt", EntryKind.FILE, 100L, "text/plain"),
        entry("f3", "unknown.bin", EntryKind.FILE, null)
    )

    @Test
    fun sizeDescendingPutsDirectoriesFirstAndTiesByName() {
        val sorted = EntrySorter.sortAndFilter(items, SortMode.SIZE_DESC, "")
        assertEquals(listOf("d1", "d2", "f1", "f2", "f3"), sorted.map { it.id })
    }

    @Test
    fun sizeAscendingOrdersWithinGroups() {
        val sorted = EntrySorter.sortAndFilter(items, SortMode.SIZE_ASC, "")
        assertEquals(listOf("d2", "d1", "f3", "f2", "f1"), sorted.map { it.id })
    }

    @Test
    fun nameSortingIsCaseInsensitive() {
        val sorted = EntrySorter.sortAndFilter(items, SortMode.NAME_ASC, "")
        assertEquals(listOf("d2", "d1", "f2", "f3", "f1"), sorted.map { it.id })
    }

    @Test
    fun filterIsCaseInsensitiveSubstring() {
        val filtered = EntrySorter.sortAndFilter(items, SortMode.SIZE_DESC, "ALPHA")
        assertEquals(listOf("d2", "f2"), filtered.map { it.id })
    }

    @Test
    fun typeSortGroupsDirectoriesThenFilesByType() {
        // Directories first (largest first), then files by type label: BIN, JPEG, TEXT.
        val sorted = EntrySorter.sortAndFilter(items, SortMode.TYPE, "")
        assertEquals(listOf("d1", "d2", "f3", "f1", "f2"), sorted.map { it.id })
    }
}
