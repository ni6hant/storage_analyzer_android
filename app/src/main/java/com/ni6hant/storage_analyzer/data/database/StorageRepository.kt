package com.ni6hant.storage_analyzer.data.database

import androidx.room.withTransaction
import com.ni6hant.storage_analyzer.core.model.EntryKind
import com.ni6hant.storage_analyzer.core.model.ScanIssue
import com.ni6hant.storage_analyzer.core.model.ScanSession
import com.ni6hant.storage_analyzer.core.model.StorageEntry
import com.ni6hant.storage_analyzer.domain.scan.ScanIssueRecord
import com.ni6hant.storage_analyzer.domain.scan.ScanSink
import com.ni6hant.storage_analyzer.domain.treemap.ExtensionFile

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

    /**
     * All files inside the subtree of [rootId] (folders skipped). Used by the
     * treemap extension breakdown. Reads the whole session once, so call it on
     * the IO dispatcher and only when the treemap is requested.
     */
    suspend fun filesUnder(sessionId: String, rootId: String): List<ExtensionFile> {
        val rows = scanDao.sessionTreeRows(sessionId)
        val byId = rows.associateBy { it.id }
        val childrenByParent = rows.groupBy { it.parentId }
        val files = ArrayList<ExtensionFile>()
        val stack = ArrayDeque<String>()
        stack.addLast(rootId)
        while (stack.isNotEmpty()) {
            val id = stack.removeLast()
            val row = byId[id]
            if (row != null && row.kind == EntryKind.FILE.name) {
                files += ExtensionFile(row.name, row.sizeBytes)
            }
            childrenByParent[id]?.forEach { stack.addLast(it.id) }
        }
        return files
    }

    suspend fun issueCount(sessionId: String): Int = scanDao.issueCount(sessionId)

    /**
     * Removes deleted files and folders from the snapshot, adjusts ancestor
     * totals and the session total, and marks the session stale so the user is
     * invited to rescan (FR-014). A deleted folder removes its whole subtree.
     * The scan root is never removed here.
     */
    suspend fun markEntriesDeleted(sessionId: String, entryIds: Collection<String>): Set<String> =
        db.withTransaction {
            val session = scanDao.session(sessionId) ?: return@withTransaction emptySet()
            val deleted = mutableSetOf<String>()
            var removedBytes = 0L
            var removedFiles = 0L
            var removedDirs = 0L

            var treeRows: List<EntryTreeRow>? = null
            for (entryId in entryIds) {
                val node = scanDao.entry(sessionId, entryId) ?: continue
                if (node.parentId == null) continue
                when (node.kind) {
                    EntryKind.FILE.name -> {
                        scanDao.deleteEntry(sessionId, entryId)
                        deleted += entryId
                        val nodeBytes = node.sizeBytes
                        if (nodeBytes != null) removedBytes += nodeBytes
                        removedFiles += 1
                        adjustAncestors(sessionId, node.parentId, nodeBytes, 1, 0)
                    }
                    EntryKind.DIRECTORY.name -> {
                        val rows = treeRows ?: scanDao.sessionTreeRows(sessionId).also { treeRows = it }
                        val childrenByParent = rows.groupBy { it.parentId }
                        val stack = ArrayDeque<String>()
                        val subtree = ArrayList<EntryTreeRow>()
                        stack.addLast(node.id)
                        while (stack.isNotEmpty()) {
                            val id = stack.removeLast()
                            val row = rows.firstOrNull { it.id == id } ?: continue
                            subtree += row
                            childrenByParent[id]?.forEach { stack.addLast(it.id) }
                        }
                        var bytes = 0L
                        var files = 0L
                        var dirs = 0L
                        for (row in subtree) {
                            if (row.kind == EntryKind.FILE.name) {
                                files += 1
                                row.sizeBytes?.let { bytes += it }
                            } else {
                                dirs += 1
                            }
                            scanDao.deleteEntry(sessionId, row.id)
                        }
                        deleted += entryId
                        removedBytes += bytes
                        removedFiles += files
                        removedDirs += dirs
                        adjustAncestors(sessionId, node.parentId, bytes, files, dirs)
                    }
                }
            }
            if (deleted.isNotEmpty()) {
                scanDao.updateSession(
                    session.copy(
                        totalBytes = maxOf(0L, session.totalBytes - removedBytes),
                        fileCount = maxOf(0L, session.fileCount - removedFiles),
                        dirCount = maxOf(0L, session.dirCount - removedDirs),
                        stale = true
                    )
                )
            }
            deleted
        }

    private suspend fun adjustAncestors(
        sessionId: String,
        startParentId: String?,
        nodeBytes: Long?,
        files: Long,
        dirs: Long
    ) {
        var parentId = startParentId
        while (parentId != null) {
            val parent = scanDao.entry(sessionId, parentId) ?: break
            val updated = parent.copy(
                sizeBytes = if (nodeBytes != null) {
                    maxOf(0L, (parent.sizeBytes ?: 0L) - nodeBytes)
                } else {
                    parent.sizeBytes
                },
                fileCount = maxOf(0L, parent.fileCount - files),
                dirCount = maxOf(0L, parent.dirCount - dirs)
            )
            scanDao.updateEntry(updated)
            parentId = parent.parentId
        }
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
