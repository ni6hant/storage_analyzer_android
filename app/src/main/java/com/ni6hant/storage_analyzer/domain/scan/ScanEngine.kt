package com.ni6hant.storage_analyzer.domain.scan

import com.ni6hant.storage_analyzer.core.model.ChildListing
import com.ni6hant.storage_analyzer.core.model.EntryKind
import com.ni6hant.storage_analyzer.core.model.RawEntry
import com.ni6hant.storage_analyzer.core.model.ScanIssue
import com.ni6hant.storage_analyzer.core.model.ScanOutcome
import com.ni6hant.storage_analyzer.core.model.ScanProgress
import com.ni6hant.storage_analyzer.core.model.ScanScope
import com.ni6hant.storage_analyzer.core.model.ScanSession
import com.ni6hant.storage_analyzer.core.model.ScanStatus
import com.ni6hant.storage_analyzer.core.model.SourceType
import com.ni6hant.storage_analyzer.core.model.StorageEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Provider boundary used by the scan engine. All I/O stays behind this interface. */
interface StorageTreeReader {
    val sourceType: SourceType

    /** Reads metadata for the scan root. Throws when the root cannot be accessed. */
    suspend fun readRoot(rootHandle: String, displayName: String): RawEntry

    /** Lists the direct children of a directory. Throws only on cancellation. */
    suspend fun listChildren(directory: RawEntry): ChildListing
}

data class ScanIssueRecord(val sessionId: String, val issue: ScanIssue)

/** Persistence boundary for scan batches and finalization (Milestone 4). */
interface ScanSink {
    suspend fun appendEntries(entries: List<StorageEntry>)
    suspend fun appendIssues(issues: List<ScanIssueRecord>)
    suspend fun finalizeSession(session: ScanSession)
    suspend fun discardSession(sessionId: String)
}

class ScanAbortException(message: String) : Exception(message)

/**
 * Bounded, cancellable, provider-independent scan engine (FR-006, FR-010, FR-019,
 * NFR-003/004/005/006, SEC-008).
 *
 * - Walks depth first with an explicit stack (no recursion limit).
 * - Persists entries in batches.
 * - Counts each file once; directory totals are sums of descendants (no double counting).
 * - Unknown file sizes are null and make the parent incomplete.
 * - Inaccessible child directories become issues; the scan continues with siblings.
 * - Cycles or duplicate handles are detected and skipped with an issue.
 */
class ScanEngine(
    private val sink: ScanSink,
    private val batchSize: Int = 200
) {
    var entriesSeen: Int = 0
        private set

    private val entryBatch = ArrayList<StorageEntry>(batchSize)
    private val issueBatch = ArrayList<ScanIssueRecord>(batchSize)
    private var totalIssues = 0
    private var measuredBytes = 0L
    private var idCounter = 0

    suspend fun scan(
        reader: StorageTreeReader,
        scope: ScanScope,
        sessionId: String,
        startedAt: Long,
        onProgress: suspend (ScanProgress) -> Unit = {},
        clock: () -> Long = { System.currentTimeMillis() }
    ): ScanOutcome {
        val rootRaw: RawEntry = try {
            reader.readRoot(scope.rootHandle, scope.displayName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ScanAbortException("Cannot read the selected location. Access may have been revoked or the location was removed.")
        }

        val visited = HashSet<String>()
        visited.add(rootRaw.handle)
        val stack = ArrayDeque<Frame>()
        val rootFrame = Frame(rootRaw, id = ROOT_ID, parentId = null, depth = 0)
        stack.addLast(rootFrame)

        while (stack.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val frame = stack.last()

            if (!frame.listed) {
                frame.listed = true
                val listing: ChildListing = try {
                    reader.listChildren(frame.raw)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ChildListing(
                        entries = emptyList(),
                        issues = listOf(ScanIssue(frame.raw.handle, "LIST_FAILED", "Could not read the contents of \"${frame.raw.name}\".")),
                        accessLost = true
                    )
                }
                if (frame.depth == 0 && listing.accessLost && listing.entries.isEmpty()) {
                    // Root itself is unreadable: fail the scan instead of saving a misleading empty result.
                    listing.issues.forEach { addIssue(sessionId, it) }
                    flushIssues()
                    throw ScanAbortException("Cannot read the selected folder. Access may have been revoked or the folder was removed.")
                }
                if (listing.accessLost) frame.incomplete = true
                if (listing.issues.isNotEmpty()) {
                    frame.incomplete = true
                    listing.issues.forEach { addIssue(sessionId, it) }
                }
                frame.children = listing.entries
                onProgress(ScanProgress(entriesSeen, measuredBytes, totalIssues, frame.depth))
                continue
            }

            if (frame.childIndex < frame.children.size) {
                val child = frame.children[frame.childIndex++]
                if (child.kind == EntryKind.DIRECTORY) {
                    if (!visited.add(child.handle)) {
                        frame.incomplete = true
                        addIssue(sessionId, ScanIssue(child.handle, "DUPLICATE_OR_CYCLE", "Skipped a repeated folder reference to avoid a loop."))
                        continue
                    }
                    if (child.name.isBlank() || child.handle.isBlank()) {
                        frame.incomplete = true
                        addIssue(sessionId, ScanIssue(child.handle, "INVALID_ENTRY", "Skipped a folder with invalid metadata."))
                        continue
                    }
                    stack.addLast(Frame(child, id = "e${++idCounter}", parentId = frame.id, depth = frame.depth + 1))
                } else {
                    if (!visited.add(child.handle)) {
                        frame.incomplete = true
                        addIssue(sessionId, ScanIssue(child.handle, "DUPLICATE_ENTRY", "Skipped a repeated file reference to avoid double counting."))
                        continue
                    }
                    val known = child.sizeBytes != null && child.sizeBytes >= 0L
                    if (!known) {
                        frame.incomplete = true
                        addIssue(sessionId, ScanIssue(child.handle, "UNKNOWN_SIZE", "Size of \"${child.name}\" is unknown."))
                    }
                    val size = if (known) child.sizeBytes else null
                    val entry = StorageEntry(
                        id = "e${++idCounter}",
                        sessionId = sessionId,
                        parentId = frame.id,
                        name = child.name.ifBlank { "Unnamed file" },
                        kind = EntryKind.FILE,
                        sizeBytes = size,
                        isIncomplete = !known,
                        fileCount = 0,
                        dirCount = 0,
                        handle = child.handle,
                        mimeType = child.mimeType,
                        lastModified = child.lastModified,
                        depth = frame.depth + 1
                    )
                    emitEntry(entry)
                    frame.bytes += size ?: 0L
                    frame.fileCount += 1
                    entriesSeen++
                    measuredBytes = stack.sumOf { it.bytes }
                    if (entriesSeen % 25 == 0) {
                        onProgress(ScanProgress(entriesSeen, rootFrame.bytes, totalIssues, frame.depth))
                    }
                }
            } else {
                stack.removeLast()
                val directoryEntry = StorageEntry(
                    id = frame.id,
                    sessionId = sessionId,
                    parentId = frame.parentId,
                    name = frame.raw.name.ifBlank { "Unnamed folder" },
                    kind = EntryKind.DIRECTORY,
                    sizeBytes = frame.bytes,
                    isIncomplete = frame.incomplete,
                    fileCount = frame.fileCount,
                    dirCount = frame.dirCount,
                    handle = frame.raw.handle,
                    mimeType = frame.raw.mimeType,
                    lastModified = frame.raw.lastModified,
                    depth = frame.depth
                )
                emitEntry(directoryEntry)
                entriesSeen++
                if (stack.isNotEmpty()) {
                    val parent = stack.last()
                    parent.bytes += frame.bytes
                    parent.fileCount += frame.fileCount
                    parent.dirCount += frame.dirCount + 1
                    if (frame.incomplete) parent.incomplete = true
                }
                onProgress(ScanProgress(entriesSeen, rootFrame.bytes, totalIssues, frame.depth))
            }
        }

        flushEntries()
        flushIssues()
        val status = if (rootFrame.incomplete || totalIssues > 0) ScanStatus.PARTIAL else ScanStatus.COMPLETE
        val session = ScanSession(
            id = sessionId,
            sourceType = scope.sourceType,
            locationKey = scope.locationKey,
            scopeDescription = scope.scopeDescription,
            rootName = rootRaw.name.ifBlank { scope.displayName },
            rootHandle = rootRaw.handle,
            startedAt = startedAt,
            completedAt = clock(),
            status = status,
            stale = false,
            totalBytes = rootFrame.bytes,
            fileCount = rootFrame.fileCount,
            dirCount = rootFrame.dirCount,
            issueCount = totalIssues
        )
        sink.finalizeSession(session)
        return ScanOutcome.Completed(session)
    }

    private suspend fun emitEntry(entry: StorageEntry) {
        entryBatch += entry
        if (entryBatch.size >= batchSize) flushEntries()
    }

    private suspend fun flushEntries() {
        if (entryBatch.isEmpty()) return
        val copy = entryBatch.toList()
        entryBatch.clear()
        sink.appendEntries(copy)
    }

    private suspend fun addIssue(sessionId: String, issue: ScanIssue) {
        totalIssues++
        issueBatch += ScanIssueRecord(sessionId, issue)
        if (issueBatch.size >= batchSize) flushIssues()
    }

    private suspend fun flushIssues() {
        if (issueBatch.isEmpty()) return
        val copy = issueBatch.toList()
        issueBatch.clear()
        sink.appendIssues(copy)
    }

    private class Frame(
        val raw: RawEntry,
        val id: String,
        val parentId: String?,
        val depth: Int
    ) {
        var listed: Boolean = false
        var children: List<RawEntry> = emptyList()
        var childIndex: Int = 0
        var fileCount: Long = 0L
        var dirCount: Long = 0L
        var bytes: Long = 0L
        var incomplete: Boolean = false
    }

    companion object {
        const val ROOT_ID = "root"
    }
}

/**
 * Runs a scan and guarantees that a cancelled or failed scan never replaces a
 * previous completed snapshot (FR-006, FR-019, NFR-006).
 */
class RunScanUseCase(
    private val sink: ScanSink,
    private val batchSize: Int = 200
) {
    suspend fun run(
        reader: StorageTreeReader,
        scope: ScanScope,
        sessionId: String,
        startedAt: Long,
        onProgress: suspend (ScanProgress) -> Unit = {},
        clock: () -> Long = { System.currentTimeMillis() }
    ): ScanOutcome {
        val engine = ScanEngine(sink, batchSize)
        return try {
            engine.scan(reader, scope, sessionId, startedAt, onProgress, clock)
        } catch (e: CancellationException) {
            withContext(NonCancellable) { sink.discardSession(sessionId) }
            throw e
        } catch (e: ScanAbortException) {
            withContext(NonCancellable) { sink.discardSession(sessionId) }
            ScanOutcome.Failed(e.message ?: "Scan failed.", engine.entriesSeen)
        } catch (e: Exception) {
            withContext(NonCancellable) { sink.discardSession(sessionId) }
            ScanOutcome.Failed("Scan failed. The location may be unavailable.", engine.entriesSeen)
        }
    }
}
