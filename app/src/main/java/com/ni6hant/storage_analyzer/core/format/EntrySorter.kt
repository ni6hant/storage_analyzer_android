package com.ni6hant.storage_analyzer.core.format

import com.ni6hant.storage_analyzer.core.model.SortMode
import com.ni6hant.storage_analyzer.core.model.StorageEntry

/** Deterministic sorting and filtering for the current directory listing (FR-002, FR-017). */
object EntrySorter {
    fun sortAndFilter(children: List<StorageEntry>, sortMode: SortMode, filter: String): List<StorageEntry> {
        val query = filter.trim()
        val filtered = if (query.isEmpty()) children else children.filter { it.name.contains(query, ignoreCase = true) }
        val comparator: Comparator<StorageEntry> = when (sortMode) {
            SortMode.SIZE_DESC -> compareBy<StorageEntry> { if (it.isDirectory) 0 else 1 }
                .thenByDescending { it.knownSize }
                .thenBy { it.name.lowercase() }
                .thenBy { it.id }
            SortMode.SIZE_ASC -> compareBy<StorageEntry> { if (it.isDirectory) 0 else 1 }
                .thenBy { it.knownSize }
                .thenBy { it.name.lowercase() }
                .thenBy { it.id }
            SortMode.NAME_ASC -> compareBy<StorageEntry> { if (it.isDirectory) 0 else 1 }
                .thenBy { it.name.lowercase() }
                .thenBy { it.id }
            SortMode.NAME_DESC -> compareBy<StorageEntry> { if (it.isDirectory) 0 else 1 }
                .thenByDescending { it.name.lowercase() }
                .thenBy { it.id }
            SortMode.TYPE -> compareBy<StorageEntry> { if (it.isDirectory) 0 else 1 }
                .thenBy { if (it.isDirectory) "" else SizeFormatter.typeLabel(it.name, it.mimeType) }
                .thenByDescending { it.knownSize }
                .thenBy { it.name.lowercase() }
                .thenBy { it.id }
        }
        return filtered.sortedWith(comparator)
    }
}
