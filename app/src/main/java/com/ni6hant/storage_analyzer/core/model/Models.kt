package com.ni6hant.storage_analyzer.core.model

/** The three supported storage access paths (ARCHITECTURE.md section 3). */
enum class SourceType { SAF, MEDIA_STORE, ALL_FILES }

enum class EntryKind { FILE, DIRECTORY }

enum class ScanStatus { COMPLETE, PARTIAL, CANCELLED, FAILED }

/**
 * Describes what a scan covers. [rootHandle] is opaque: a SAF document URI, a
 * virtual MediaStore root, or an absolute path for All files access.
 */
data class ScanScope(
    val sourceType: SourceType,
    val locationKey: String,
    val displayName: String,
    val rootHandle: String,
    val scopeDescription: String,
    val isRemovable: Boolean = false
)

data class AccessCapability(
    val sourceType: SourceType,
    val granted: Boolean,
    val readable: Boolean,
    val deletable: Boolean,
    val summary: String,
    val limitation: String
)

/**
 * One measured entry. [sizeBytes] is null when the size is unknown; unknown is
 * never the same as zero (NFR-005). For a directory, [sizeBytes] is the sum of
 * known descendant bytes and [isIncomplete] is true when any descendant could
 * not be read or measured.
 */
data class StorageEntry(
    val id: String,
    val sessionId: String,
    val parentId: String?,
    val name: String,
    val kind: EntryKind,
    val sizeBytes: Long?,
    val isIncomplete: Boolean,
    val fileCount: Long,
    val dirCount: Long,
    val handle: String,
    val mimeType: String?,
    val lastModified: Long?,
    val depth: Int
) {
    val isDirectory: Boolean get() = kind == EntryKind.DIRECTORY
    val knownSize: Long get() = sizeBytes ?: 0L
    val itemCount: Long get() = fileCount + dirCount
}

data class ScanSession(
    val id: String,
    val sourceType: SourceType,
    val locationKey: String,
    val scopeDescription: String,
    val rootName: String,
    val rootHandle: String,
    val startedAt: Long,
    val completedAt: Long?,
    val status: ScanStatus,
    val stale: Boolean,
    val totalBytes: Long,
    val fileCount: Long,
    val dirCount: Long,
    val issueCount: Int
)

data class ScanIssue(
    val entryHandle: String?,
    val category: String,
    val message: String
)

/** A raw entry returned by a storage provider before aggregation. */
data class RawEntry(
    val handle: String,
    val parentHandle: String?,
    val name: String,
    val kind: EntryKind,
    val sizeBytes: Long?,
    val mimeType: String? = null,
    val lastModified: Long? = null
)

data class ChildListing(
    val entries: List<RawEntry>,
    val issues: List<ScanIssue> = emptyList(),
    /** True when the provider could not list this directory at all. */
    val accessLost: Boolean = false
)

/** Exact identity of one file or folder selected for deletion. */
data class DeletionTarget(
    val sessionId: String,
    val entryId: String,
    val name: String,
    val handle: String,
    val sizeBytes: Long?,
    val sourceType: SourceType,
    val locationKey: String,
    val isDirectory: Boolean = false
)

enum class DeleteStatus { DELETED, DENIED, FAILED, UNSUPPORTED, SKIPPED }

data class DeletionOutcome(
    val target: DeletionTarget,
    val status: DeleteStatus,
    val message: String
)

data class DeletionSummary(
    val outcomes: List<DeletionOutcome>
) {
    val deleted: List<DeletionOutcome> get() = outcomes.filter { it.status == DeleteStatus.DELETED }
    val notDeleted: List<DeletionOutcome> get() = outcomes.filter { it.status != DeleteStatus.DELETED }
    val deletedBytes: Long get() = deleted.sumOf { it.target.sizeBytes ?: 0L }
}

data class ScanProgress(
    val processedEntries: Int,
    val measuredBytes: Long,
    val issues: Int,
    val currentDepth: Int
)

sealed interface ScanOutcome {
    data class Completed(val session: ScanSession) : ScanOutcome
    data class Cancelled(val entriesSeen: Int) : ScanOutcome
    data class Failed(val message: String, val entriesSeen: Int) : ScanOutcome
}
