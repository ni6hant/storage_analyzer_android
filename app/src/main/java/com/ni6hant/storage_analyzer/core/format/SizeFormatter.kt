package com.ni6hant.storage_analyzer.core.format

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Presentation helpers. Sizes are always stored as integer bytes. */
object SizeFormatter {
    private val units = arrayOf("B", "KB", "MB", "GB", "TB", "PB")

    /** Formats bytes with binary units. Null or negative means unknown, never zero. */
    fun format(bytes: Long?): String {
        if (bytes == null || bytes < 0) return "Unknown"
        if (bytes < 1024) return "$bytes B"
        var value = bytes.toDouble()
        var index = 0
        while (value >= 1024.0 && index < units.lastIndex) {
            value /= 1024.0
            index++
        }
        val pattern = when {
            value >= 100.0 -> "%.0f %s"
            value >= 10.0 -> "%.1f %s"
            else -> "%.2f %s"
        }
        return String.format(Locale.US, pattern, value, units[index])
    }

    /**
     * Proportion of [itemBytes] inside [parentBytes], clamped to 0..1.
     * Unknown values or a zero parent give 0, so no false proportion is shown.
     */
    fun proportion(itemBytes: Long?, parentBytes: Long?): Float {
        if (itemBytes == null || parentBytes == null) return 0f
        if (itemBytes <= 0L || parentBytes <= 0L) return 0f
        return (itemBytes.toDouble() / parentBytes.toDouble()).coerceIn(0.0, 1.0).toFloat()
    }

    fun formatTimestamp(epochMillis: Long?): String {
        if (epochMillis == null) return "Never"
        return SimpleDateFormat("MMM d, yyyy HH:mm", Locale.US).format(Date(epochMillis))
    }

    /** Short type label from a MIME type or file name extension (FR-011). */
    fun typeLabel(name: String, mimeType: String?): String {
        if (!mimeType.isNullOrBlank() && mimeType != "application/octet-stream") {
            return mimeType.substringAfter('/').substringBefore(';').uppercase(Locale.US)
        }
        val ext = name.substringAfterLast('.', "")
        return if (ext.isNotEmpty() && ext.length <= 6) ext.uppercase(Locale.US) else "FILE"
    }
}
