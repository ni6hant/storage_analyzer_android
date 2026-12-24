package com.ni6hant.storage_analyzer.data.database

import androidx.room.withTransaction
import com.ni6hant.storage_analyzer.core.model.EntryKind
import com.ni6hant.storage_analyzer.core.model.ScanIssue
import com.ni6hant.storage_analyzer.core.model.ScanSession
import com.ni6hant.storage_analyzer.core.model.StorageEntry
import com.ni6hant.storage_analyzer.domain.scan.ScanIssueRecord
import com.ni6hant.storage_analyzer.domain.scan.ScanSink

data class GrantedTree(
    val uri: String,
    val displayName: String,
    val addedAt: Long,
    val lastScannedAt: Long?
)

/**
 * Room-backed snapshot store (FR-016, NFR-006). A session row is written only
 * when the scan completes, so a cancelled or failed scan cannot overwrite the
 * last completed snapshot. Entries of a canceled session are discarded.
 */
class StorageRepository(private val db: AppDatabase) : ScanSink {
    private val scanDao = db.scanDao()
    private val treeDao = db.grantedTreeDao()

    override suspend fun appendEntries(entries: List<StorageEntry>) {
        if (entries.isNotEmpty()) scanDao.insertEntries(entries.map { it.toEntity() })
    }

    override suspend fun appendIssues(issues: List<ScanIssueRecord>) {
        if (issues.isEmpty()) return
        scanDao.insertIssues(
            issues.map {
                ScanIssueEntity(
                    sessionId = it.sessionId,
                    entryHandle = it.issue.entryHandle,
                    category = it.issue.category,
                    message = it.issue.message
                )
            }
        )
    }

    override suspend fun finalizeSession(session: ScanSession) {
        db.withTransaction {
            scanDao.upsertSession(session.toEntity())
            // Keep only the newest snapshot for this exact location.
            scanDao.sessionsForLocation(session.sourceType.name, session.locationKey)
                .filter { it.id != session.id }
                .forEach { scanDao.deleteSessionCompletely(it.id) }
            // Bound total stored snapshots (retention policy: newest MAX_SESSIONS).
            scanDao.allSessions().drop(MAX_SESSIONS).forEach { scanDao.deleteSessionCompletely(it.id) }
        }
    }

    override suspend fun discardSession(sessionId: String) {
        db.withTransaction { scanDao.deleteSessionCompletely(sessionId) }
    }

    suspend fun cleanupOrphans() {
        db.withTransaction {
            scanDao.deleteOrphanEntries()
            scanDao.deleteOrphanIssues()
        }
    }

    suspend fun latestSession(): ScanSession? = scanDao.latestSession()?.toModel()

    suspend fun latestSessionForLocation(sourceType: String, locationKey: String): ScanSession? =
        scanDao.sessionsForLocation(sourceType, locationKey).firstOrNull()?.toModel()

    suspend fun session(sessionId: String): ScanSession? = scanDao.session(sessionId)?.toModel()

    suspend fun rootEntry(sessionId: String): StorageEntry? = scanDao.rootEntry(sessionId)?.toModel()

    suspend fun entry(sessionId: String, entryId: String): StorageEntry? = scanDao.entry(sessionId, entryId)?.toModel()

    suspend fun children(sessionId: String, parentId: String): List<StorageEntry> =
        scanDao.children(sessionId, parentId).map { it.toModel() }

    suspend fun issues(sessionId: String): List<ScanIssue> = scanDao.issues(sessionId).map { it.toModel() }

    suspend fun issueCount(sessionId: String): Int = scanDao.issueCount(sessionId)

    /**
     * Removes deleted files from the snapshot, adjusts ancestor totals and the
     * session total, and marks the session stale so the user is invited to rescan
     * (FR-014). Folders are never removed here.
     */
    suspend fun markEntriesDeleted(sessionId: String, entryIds: Collection<String>): Set<String> =
        db.withTransaction {
            val session = scanDao.session(sessionId) ?: return@withTransaction emptySet()
            val deleted = mutableSetOf<String>()
            var removedBytes = 0L
            var removedFiles = 0L
            for (entryId in entryIds) {
                val node = scanDao.entry(sessionId, entryId) ?: continue
                if (node.kind != EntryKind.FILE.name) continue
                scanDao.deleteEntry(sessionId, entryId)
                deleted += entryId
                val nodeBytes = node.sizeBytes
                if (nodeBytes != null) removedBytes += nodeBytes
                removedFiles += 1
                var parentId = node.parentId
                while (parentId != null) {
                    val parent = scanDao.entry(sessionId, parentId) ?: break
                    val updated = parent.copy(
                        sizeBytes = if (nodeBytes != null) {
                            maxOf(0L, (parent.sizeBytes ?: 0L) - nodeBytes)
                        } else {
                            parent.sizeBytes
                        },
                        fileCount = maxOf(0L, parent.fileCount - 1)
                    )
                    scanDao.updateEntry(updated)
                    parentId = parent.parentId
                }
            }
            if (deleted.isNotEmpty()) {
                scanDao.updateSession(
                    session.copy(
                        totalBytes = maxOf(0L, session.totalBytes - removedBytes),
                        fileCount = maxOf(0L, session.fileCount - removedFiles),
                        stale = true
                    )
                )
            }
            deleted
        }

    suspend fun trees(): List<GrantedTree> = treeDao.all().map {
        GrantedTree(uri = it.uri, displayName = it.displayName, addedAt = it.addedAt, lastScannedAt = it.lastScannedAt)
    }

    suspend fun upsertTree(tree: GrantedTree) {
        treeDao.upsert(
            GrantedTreeEntity(
                uri = tree.uri,
                displayName = tree.displayName,
                addedAt = tree.addedAt,
                lastScannedAt = tree.lastScannedAt
            )
        )
    }

    suspend fun removeTree(uri: String) = treeDao.delete(uri)

    suspend fun markTreeScanned(uri: String, timestamp: Long) = treeDao.markScanned(uri, timestamp)

    private companion object {
        const val MAX_SESSIONS = 8
    }
}
