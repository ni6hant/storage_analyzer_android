package com.ni6hant.storage_analyzer

import com.ni6hant.storage_analyzer.core.model.ChildListing
import com.ni6hant.storage_analyzer.core.model.EntryKind
import com.ni6hant.storage_analyzer.core.model.RawEntry
import com.ni6hant.storage_analyzer.core.model.ScanIssue
import com.ni6hant.storage_analyzer.core.model.ScanOutcome
import com.ni6hant.storage_analyzer.core.model.ScanScope
import com.ni6hant.storage_analyzer.core.model.ScanSession
import com.ni6hant.storage_analyzer.core.model.ScanStatus
import com.ni6hant.storage_analyzer.core.model.SourceType
import com.ni6hant.storage_analyzer.core.model.StorageEntry
import com.ni6hant.storage_analyzer.domain.scan.RunScanUseCase
import com.ni6hant.storage_analyzer.domain.scan.ScanIssueRecord
import com.ni6hant.storage_analyzer.domain.scan.ScanSink
import com.ni6hant.storage_analyzer.domain.scan.StorageTreeReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingSink : ScanSink {
    val entries = mutableListOf<StorageEntry>()
    val issues = mutableListOf<ScanIssueRecord>()
    val finalized = mutableListOf<ScanSession>()
    val discarded = mutableListOf<String>()
    val appendCalls = mutableListOf<Int>()

    override suspend fun appendEntries(entries: List<StorageEntry>) {
        appendCalls += entries.size
        this.entries += entries
    }

    override suspend fun appendIssues(issues: List<ScanIssueRecord>) {
        this.issues += issues
    }

    override suspend fun finalizeSession(session: ScanSession) {
        finalized += session
    }

    override suspend fun discardSession(sessionId: String) {
        discarded += sessionId
    }
}

/** FR-002, FR-003, FR-005, FR-006, FR-010, FR-019, NFR-003/004/005/006: scan semantics. */
class ScanEngineTest {

    private fun dir(handle: String, name: String) =
        RawEntry(handle, null, name, EntryKind.DIRECTORY, null)

    private fun file(handle: String, name: String, size: Long?) =
        RawEntry(handle, null, name, EntryKind.FILE, size)

    private fun scope() = ScanScope(
        sourceType = SourceType.SAF,
        locationKey = "tree-uri",
        displayName = "Root",
        rootHandle = "root",
        scopeDescription = "Test scope"
    )

    private class FakeReader(
        override val sourceType: SourceType = SourceType.SAF,
        val rootProvider: () -> RawEntry,
        val listings: Map<String, () -> ChildListing>
    ) : StorageTreeReader {
        override suspend fun readRoot(rootHandle: String, displayName: String): RawEntry = rootProvider()
        override suspend fun listChildren(directory: RawEntry): ChildListing =
            listings[directory.handle]?.invoke() ?: ChildListing(emptyList())
    }

    private fun fakeReader(
        rootProvider: () -> RawEntry,
        listings: () -> Map<String, () -> ChildListing>
    ) = FakeReader(rootProvider = rootProvider, listings = listings())

    private suspend fun runScan(
        reader: StorageTreeReader,
        sink: RecordingSink,
        batchSize: Int = 200,
        sessionId: String = "s1"
    ): ScanOutcome = RunScanUseCase(sink, batchSize).run(
        reader = reader,
        scope = scope(),
        sessionId = sessionId,
        startedAt = 1000L,
        clock = { 5000L }
    )

    @Test
    fun nestedTreeAggregatesWithoutDoubleCounting() = runTest {
        val root = dir("root", "Root")
        val reader = fakeReader({ root }) {
            mapOf(
                "root" to {
                    ChildListing(
                        listOf(
                            file("a", "a.bin", 100L),
                            file("b", "b.bin", 200L),
                            dir("d1", "d1")
                        )
                    )
                },
                "d1" to {
                    ChildListing(
                        listOf(
                            file("c", "c.bin", 300L),
                            dir("d2", "d2")
                        )
                    )
                },
                "d2" to { ChildListing(listOf(file("e", "e.bin", 400L))) }
            )
        }
        val sink = RecordingSink()
        val outcome = runScan(reader, sink)
        assertTrue(outcome is ScanOutcome.Completed)
        val session = (outcome as ScanOutcome.Completed).session
        assertEquals(ScanStatus.COMPLETE, session.status)
        assertEquals(1000L, session.totalBytes)
        assertEquals(4L, session.fileCount)
        assertEquals(2L, session.dirCount)
        assertEquals(0, session.issueCount)
        assertEquals(1000L, session.startedAt)
        assertEquals(5000L, session.completedAt)
        assertFalse(session.stale)
        assertEquals(1, sink.finalized.size)

        val byName = sink.entries.associateBy { it.name }
        assertEquals(7, sink.entries.size)
        assertEquals(7, sink.entries.map { it.id }.toSet().size)
        val rootEntry = byName.getValue("Root")
        assertNull(rootEntry.parentId)
        assertEquals(EntryKind.DIRECTORY, rootEntry.kind)
        assertEquals(1000L, rootEntry.sizeBytes)
        assertEquals(4L, rootEntry.fileCount)
        assertEquals(2L, rootEntry.dirCount)
        assertFalse(rootEntry.isIncomplete)

        val d1 = byName.getValue("d1")
        assertEquals(700L, d1.sizeBytes)
        assertEquals(2L, d1.fileCount)
        assertEquals(1L, d1.dirCount)
        assertEquals(rootEntry.id, d1.parentId)
        val d2 = byName.getValue("d2")
        assertEquals(400L, d2.sizeBytes)
        assertEquals(1L, d2.fileCount)
        assertEquals(0L, d2.dirCount)
        assertEquals(d1.id, d2.parentId)

        assertEquals(100L, byName.getValue("a.bin").sizeBytes)
        assertEquals(400L, byName.getValue("e.bin").sizeBytes)
        // Every non-root entry points to an existing parent.
        val ids = sink.entries.map { it.id }.toSet()
        sink.entries.filter { it.parentId != null }.forEach { assertTrue(it.parentId in ids) }
    }

    @Test
    fun unknownSizeIsNotZeroAndMarksParentsIncomplete() = runTest {
        val reader = fakeReader({ dir("root", "Root") }) {
            mapOf(
                "root" to {
                    ChildListing(
                        listOf(
                            file("u", "unknown.bin", null),
                            file("z", "zero.bin", 0L)
                        )
                    )
                }
            )
        }
        val sink = RecordingSink()
        val outcome = runScan(reader, sink) as ScanOutcome.Completed
        assertEquals(ScanStatus.PARTIAL, outcome.session.status)
        assertEquals(0L, outcome.session.totalBytes)
        assertEquals(1, outcome.session.issueCount)
        assertEquals(1, sink.issues.size)
        assertEquals("UNKNOWN_SIZE", sink.issues.single().issue.category)

        val byName = sink.entries.associateBy { it.name }
        val unknown = byName.getValue("unknown.bin")
        assertNull(unknown.sizeBytes)
        assertTrue(unknown.isIncomplete)
        val zero = byName.getValue("zero.bin")
        assertEquals(0L, zero.sizeBytes)
        assertFalse(zero.isIncomplete)
        val root = byName.getValue("Root")
        assertTrue(root.isIncomplete)
        assertEquals(0L, root.sizeBytes)
        assertEquals(2L, root.fileCount)
    }

    @Test
    fun unreadableChildFolderBecomesIssueAndScanContinues() = runTest {
        val reader = fakeReader({ dir("root", "Root") }) {
            mapOf(
                "root" to {
                    ChildListing(listOf(file("ok", "ok.bin", 50L), dir("bad", "bad")))
                },
                "bad" to { throw SecurityException("denied") }
            )
        }
        val sink = RecordingSink()
        val outcome = runScan(reader, sink) as ScanOutcome.Completed
        assertEquals(ScanStatus.PARTIAL, outcome.session.status)
        assertEquals(50L, outcome.session.totalBytes)
        assertEquals(1L, outcome.session.fileCount)
        assertEquals(1, outcome.session.issueCount)
        assertEquals("LIST_FAILED", sink.issues.single().issue.category)

        val byName = sink.entries.associateBy { it.name }
        val bad = byName.getValue("bad")
        assertEquals(0L, bad.sizeBytes)
        assertTrue(bad.isIncomplete)
        val root = byName.getValue("Root")
        assertEquals(50L, root.sizeBytes)
        assertTrue(root.isIncomplete)
        assertNotNull(byName["ok.bin"])
    }

    @Test
    fun listingIssuesMarkDirectoryIncomplete() = runTest {
        val reader = fakeReader({ dir("root", "Root") }) {
            mapOf(
                "root" to {
                    ChildListing(
                        entries = listOf(file("a", "a.bin", 10L)),
                        issues = listOf(ScanIssue("root", "PROVIDER_ROW", "Could not read one item."))
                    )
                }
            )
        }
        val sink = RecordingSink()
        val outcome = runScan(reader, sink) as ScanOutcome.Completed
        assertEquals(ScanStatus.PARTIAL, outcome.session.status)
        assertTrue(sink.entries.first { it.name == "Root" }.isIncomplete)
        assertEquals(1, outcome.session.issueCount)
    }

    @Test
    fun duplicateAndCyclicHandlesAreSkippedWithoutDoubleCountingOrLoop() = runTest {
        val reader = fakeReader({ dir("root", "Root") }) {
            mapOf(
                "root" to {
                    ChildListing(
                        listOf(
                            file("f1", "first.bin", 10L),
                            file("f1", "duplicate.bin", 10L),
                            dir("d1", "d1")
                        )
                    )
                },
                "d1" to {
                    ChildListing(
                        listOf(
                            file("f2", "second.bin", 20L),
                            dir("d1", "self-loop"),
                            dir("root", "root-loop")
                        )
                    )
                }
            )
        }
        val sink = RecordingSink()
        val outcome = runScan(reader, sink) as ScanOutcome.Completed
        assertEquals(ScanStatus.PARTIAL, outcome.session.status)
        assertEquals(30L, outcome.session.totalBytes)
        assertEquals(2L, outcome.session.fileCount)
        assertEquals(1L, outcome.session.dirCount)
        assertEquals(3, outcome.session.issueCount)
        assertTrue(sink.issues.all { it.issue.category == "DUPLICATE_OR_CYCLE" || it.issue.category == "DUPLICATE_ENTRY" })
        assertEquals(1, sink.entries.count { it.name == "first.bin" })
        assertEquals(0, sink.entries.count { it.name == "duplicate.bin" })
        assertTrue(sink.entries.first { it.name == "Root" }.isIncomplete)
    }

    @Test
    fun entriesArePersistedInBatches() = runTest {
        val reader = fakeReader({ dir("root", "Root") }) {
            mapOf(
                "root" to {
                    ChildListing(listOf(file("a", "a", 1L), file("b", "b", 2L), file("c", "c", 3L)))
                }
            )
        }
        val sink = RecordingSink()
        val outcome = runScan(reader, sink, batchSize = 2) as ScanOutcome.Completed
        assertEquals(ScanStatus.COMPLETE, outcome.session.status)
        assertEquals(4, sink.entries.size)
        assertTrue(sink.appendCalls.size > 1)
        assertEquals(4, sink.appendCalls.sum())
        assertTrue(sink.appendCalls.all { it <= 2 })
    }

    @Test
    fun unreadableRootFailsAndPreservesPreviousSnapshot() = runTest {
        val sink = RecordingSink()
        val reader = fakeReader({ throw SecurityException("revoked") }) { emptyMap() }
        val outcome = runScan(reader, sink, sessionId = "failed")
        assertTrue(outcome is ScanOutcome.Failed)
        assertTrue(sink.finalized.isEmpty())
        assertEquals(listOf("failed"), sink.discarded)
        assertTrue(sink.entries.isEmpty())
    }

    @Test
    fun accessLostRootListingFailsInsteadOfSavingEmptySnapshot() = runTest {
        val sink = RecordingSink()
        val reader = fakeReader({ dir("root", "Root") }) {
            mapOf(
                "root" to {
                    ChildListing(
                        emptyList(),
                        listOf(ScanIssue("root", "ACCESS_DENIED", "Access was denied.")),
                        accessLost = true
                    )
                }
            )
        }
        val outcome = runScan(reader, sink, sessionId = "lost")
        assertTrue(outcome is ScanOutcome.Failed)
        assertTrue(sink.finalized.isEmpty())
        assertEquals(listOf("lost"), sink.discarded)
    }

    @Test
    fun cancellationDiscardsSessionAndNeverFinalizes() = runTest {
        val sink = RecordingSink()
        val reader = fakeReader({ dir("root", "Root") }) {
            mapOf(
                "root" to { ChildListing(listOf(file("a", "a.bin", 10L), dir("slow", "slow"))) },
                "slow" to { throw CancellationException("cancelled") }
            )
        }
        var threw = false
        try {
            runScan(reader, sink, sessionId = "cancelled")
        } catch (e: CancellationException) {
            threw = true
        }
        assertTrue(threw)
        assertTrue(sink.finalized.isEmpty())
        assertEquals(listOf("cancelled"), sink.discarded)
    }
}
