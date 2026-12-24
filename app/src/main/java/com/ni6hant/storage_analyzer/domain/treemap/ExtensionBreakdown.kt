package com.ni6hant.storage_analyzer.domain.treemap

import java.util.Locale

/** One file as seen by the extension breakdown: display name and known size. */
data class ExtensionFile(val name: String, val bytes: Long?)

/** Total size and file count for one file extension group. */
data class ExtensionTotal(
    val extension: String,
    val bytes: Long,
    val fileCount: Int
) {
    val label: String
        get() = when (extension) {
            ExtensionBreakdown.NO_EXTENSION -> "No extension"
            ExtensionBreakdown.OTHER -> "Other"
            else -> extension.uppercase(Locale.US)
        }
}

/**
 * Groups files by extension for the treemap (FR-018). Groups are ordered by
 * total bytes, largest first, then by extension name. Files with zero or
 * unknown size add no bytes and are skipped. When there are more than
 * [maxGroups] extensions, the smallest ones merge into one "Other" group.
 */
object ExtensionBreakdown {
    const val NO_EXTENSION = ""
    const val OTHER = "*other*"
    const val MAX_GROUPS = 20

    /** Lowercase extension without the dot, or [NO_EXTENSION] when there is none. */
    fun extensionOf(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return NO_EXTENSION
        val ext = name.substring(dot + 1).lowercase(Locale.US)
        return if (ext.length > 10 || !ext.all { it.isLetterOrDigit() }) NO_EXTENSION else ext
    }

    fun group(files: List<ExtensionFile>, maxGroups: Int = MAX_GROUPS): List<ExtensionTotal> {
        val totals = LinkedHashMap<String, LongArray>()
        for (file in files) {
            val bytes = file.bytes ?: 0L
            if (bytes <= 0L) continue
            val ext = extensionOf(file.name)
            val acc = totals.getOrPut(ext) { LongArray(2) }
            acc[0] += bytes
            acc[1] += 1L
        }
        val sorted = totals.map { (ext, acc) -> ExtensionTotal(ext, acc[0], acc[1].toInt()) }
            .sortedWith(compareByDescending<ExtensionTotal> { it.bytes }.thenBy { it.extension })
        if (maxGroups <= 0 || sorted.size <= maxGroups) return sorted
        val top = sorted.take(maxGroups - 1)
        val rest = sorted.drop(maxGroups - 1)
        return top + ExtensionTotal(OTHER, rest.sumOf { it.bytes }, rest.sumOf { it.fileCount })
    }
}
