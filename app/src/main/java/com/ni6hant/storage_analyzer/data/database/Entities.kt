package com.ni6hant.storage_analyzer.data.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ni6hant.storage_analyzer.core.model.EntryKind
import com.ni6hant.storage_analyzer.core.model.ScanIssue
import com.ni6hant.storage_analyzer.core.model.ScanSession
import com.ni6hant.storage_analyzer.core.model.ScanStatus
import com.ni6hant.storage_analyzer.core.model.SourceType
import com.ni6hant.storage_analyzer.core.model.StorageEntry

@Entity(tableName = "scan_session")
data class ScanSessionEntity(
    @PrimaryKey val id: String,
    val sourceType: String,
    val locationKey: String,
    val scopeDescription: String,
    val rootName: String,
    val rootHandle: String,
    val startedAt: Long,
    val completedAt: Long?,
    val status: String,
    val stale: Boolean,
    val totalBytes: Long,
    val fileCount: Long,
    val dirCount: Long,
    val issueCount: Int
)

@Entity(
    tableName = "storage_entry",
    primaryKeys = ["sessionId", "id"],
    indices = [Index(value = ["sessionId", "parentId"])]
)
data class StorageEntryEntity(
    val sessionId: String,
    val id: String,
    val parentId: String?,
    val name: String,
    val kind: String,
    val sizeBytes: Long?,
    val isIncomplete: Boolean,
    val fileCount: Long,
    val dirCount: Long,
    val handle: String,
    val mimeType: String?,
    val lastModified: Long?,
    val depth: Int
)

@Entity(tableName = "scan_issue")
data class ScanIssueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: String,
    val entryHandle: String?,
    val category: String,
    val message: String
)

@Entity(tableName = "granted_tree")
data class GrantedTreeEntity(
    @PrimaryKey val uri: String,
    val displayName: String,
    val addedAt: Long,
    val lastScannedAt: Long?
)

fun StorageEntry.toEntity() = StorageEntryEntity(
    sessionId = sessionId,
    id = id,
    parentId = parentId,
    name = name,
    kind = kind.name,
    sizeBytes = sizeBytes,
    isIncomplete = isIncomplete,
    fileCount = fileCount,
    dirCount = dirCount,
    handle = handle,
    mimeType = mimeType,
    lastModified = lastModified,
    depth = depth
)

fun StorageEntryEntity.toModel() = StorageEntry(
    id = id,
    sessionId = sessionId,
    parentId = parentId,
    name = name,
    kind = runCatching { EntryKind.valueOf(kind) }.getOrDefault(EntryKind.FILE),
    sizeBytes = sizeBytes,
    isIncomplete = isIncomplete,
    fileCount = fileCount,
    dirCount = dirCount,
    handle = handle,
    mimeType = mimeType,
    lastModified = lastModified,
    depth = depth
)

fun ScanSession.toEntity() = ScanSessionEntity(
    id = id,
    sourceType = sourceType.name,
    locationKey = locationKey,
    scopeDescription = scopeDescription,
    rootName = rootName,
    rootHandle = rootHandle,
    startedAt = startedAt,
    completedAt = completedAt,
    status = status.name,
    stale = stale,
    totalBytes = totalBytes,
    fileCount = fileCount,
    dirCount = dirCount,
    issueCount = issueCount
)

fun ScanSessionEntity.toModel() = ScanSession(
    id = id,
    sourceType = runCatching { SourceType.valueOf(sourceType) }.getOrDefault(SourceType.SAF),
    locationKey = locationKey,
    scopeDescription = scopeDescription,
    rootName = rootName,
    rootHandle = rootHandle,
    startedAt = startedAt,
    completedAt = completedAt,
    status = runCatching { ScanStatus.valueOf(status) }.getOrDefault(ScanStatus.COMPLETE),
    stale = stale,
    totalBytes = totalBytes,
    fileCount = fileCount,
    dirCount = dirCount,
    issueCount = issueCount
)

fun ScanIssueEntity.toModel() = ScanIssue(entryHandle = entryHandle, category = category, message = message)
