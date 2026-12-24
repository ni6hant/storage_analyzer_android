package com.ni6hant.storage_analyzer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ni6hant.storage_analyzer.core.model.EntryKind
import com.ni6hant.storage_analyzer.core.model.ScanIssue
import com.ni6hant.storage_analyzer.core.model.ScanSession
import com.ni6hant.storage_analyzer.core.model.ScanStatus
import com.ni6hant.storage_analyzer.core.model.SourceType
import com.ni6hant.storage_analyzer.core.model.StorageEntry
import com.ni6hant.storage_analyzer.data.database.AppDatabase
import com.ni6hant.storage_analyzer.data.database.GrantedTree
import com.ni6hant.storage_analyzer.data.database.StorageRepository
import com.ni6hant.storage_analyzer.domain.scan.ScanIssueRecord
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** FR-016, FR-014, NFR-006: Room snapshot persistence and deletion updates. */
@RunWith(AndroidJUnit4::class)
class StorageRepositoryInstrumentedTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: StorageRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = StorageRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entry(
        id: String,
        parentId: String?,
        name: String,
        kind: EntryKind,
        size: Long?,
        fileCount: Long = 0,
        dirCount: Long = 0,
        sessionId: String = "s1"
    ) = StorageEntry(
        id = id,
        sessionId = sessionId,
        parentId = parentId,
        name = name,
        kind = kind,
        sizeBytes = size,
        isIncomplete = false,
        fileCount = fileCount,
        dirCount = dirCount,
        handle = "handle-$id",
        mimeType = null,
        lastModified = null,
        depth = if (parentId == null) 0 else 1
    )

    private fun session(
        id: String,
        totalBytes: Long,
        fileCount: Long,
        dirCount: Long,
        locationKey: String = "tree-uri",
        status: ScanStatus = ScanStatus.COMPLETE,
        issueCount: Int = 0,
        completedAt: Long = 2000L
    ) = ScanSession(
        id = id,
        sourceType = SourceType.SAF,
        locationKey = locationKey,
        scopeDescription = "scope",
        rootName = "Root",
        rootHandle = "root-handle",
        startedAt = 1000L,
        completedAt = completedAt,
        status = status,
        stale = false,
        totalBytes = totalBytes,
        fileCount = fileCount,
        dirCount = dirCount,
        issueCount = issueCount
    )

    private suspend fun saveBasicSnapshot(sessionId: String = "s1"): ScanSession {
        val session = session(sessionId, totalBytes = 300L, fileCount = 2L, dirCount = 1L)
        repository.appendEntries(
            listOf(
                entry("d1", "root", "sub", EntryKind.DIRECTORY, 100L, fileCount = 1, dirCount = 0, sessionId = sessionId),
                entry("f2", "d1", "inside.txt", EntryKind.FILE, 100L, sessionId = sessionId),
                entry("f1", "root", "top.jpg", EntryKind.FILE, 200L, sessionId = sessionId),
                entry("root", null, "Root", EntryKind.DIRECTORY, 300L, fileCount = 2, dirCount = 1, sessionId = sessionId)
            )
        )
        repository.appendIssues(listOf(ScanIssueRecord(sessionId, ScanIssue("h", "TEST", "issue"))))
        repository.finalizeSession(session)
        return session
    }

    @Test
    fun completedSnapshotIsRecoverableAndChildrenAreOrdered() = runBlocking {
        saveBasicSnapshot()
        val latest = repository.latestSession()
        assertNotNull(latest)
        assertEquals("s1", latest!!.id)
        assertEquals(300L, latest.totalBytes)
        val root = repository.rootEntry("s1")
        assertNotNull(root)
        assertEquals("Root", root!!.name)
        val children = repository.children("s1", "root")
        // Directories first, then size descending.
        assertEquals(listOf("sub", "top.jpg"), children.map { it.name })
        assertEquals(1, repository.issueCount("s1"))
        assertEquals("issue", repository.issues("s1").single().message)
    }

    @Test
    fun discardedScanDoesNotReplacePreviousSnapshot() = runBlocking {
        saveBasicSnapshot("s1")
        repository.appendEntries(listOf(entry("partial", "root", "partial.bin", EntryKind.FILE, 5L, sessionId = "s2")))
        repository.discardSession("s2")
        val latest = repository.latestSession()
        assertEquals("s1", latest?.id)
        assertNull(repository.session("s2"))
        assertTrue(repository.children("s2", "root").isEmpty())
        assertNull(repository.entry("s2", "partial"))
    }

    @Test
    fun markEntriesDeletedUpdatesAncestorsAndMarksSessionStale() = runBlocking {
        saveBasicSnapshot()
        val deleted = repository.markEntriesDeleted("s1", listOf("f2", "root", "missing"))
        assertEquals(setOf("f2"), deleted)

        val d1 = repository.entry("s1", "d1")!!
        assertEquals(0L, d1.sizeBytes)
        assertEquals(0L, d1.fileCount)
        val root = repository.entry("s1", "root")!!
        assertEquals(200L, root.sizeBytes)
        assertEquals(1L, root.fileCount)
        assertEquals(1L, root.dirCount)
        val session = repository.session("s1")!!
        assertEquals(200L, session.totalBytes)
        assertEquals(1L, session.fileCount)
        assertTrue(session.stale)
        assertNull(repository.entry("s1", "f2"))
        assertNotNull(repository.entry("s1", "f1"))
    }

    @Test
    fun newSnapshotForSameLocationSupersedesOldOne() = runBlocking {
        saveBasicSnapshot("s1")
        val second = session("s2", totalBytes = 50L, fileCount = 1L, dirCount = 0L, completedAt = 3000L)
        repository.appendEntries(
            listOf(
                entry("root", null, "Root", EntryKind.DIRECTORY, 50L, fileCount = 1, sessionId = "s2"),
                entry("f1", "root", "new.bin", EntryKind.FILE, 50L, sessionId = "s2")
            )
        )
        repository.finalizeSession(second)
        assertEquals("s2", repository.latestSession()?.id)
        assertNull(repository.session("s1"))
        assertNull(repository.entry("s1", "f1"))
        assertEquals("new.bin", repository.children("s2", "root").single().name)
    }

    @Test
    fun orphanEntriesAreCleanedUp() = runBlocking {
        repository.appendEntries(listOf(entry("orphan", "root", "x.bin", EntryKind.FILE, 1L, sessionId = "ghost")))
        repository.cleanupOrphans()
        assertNull(repository.entry("ghost", "orphan"))
        assertFalse(repository.latestSession() != null)
    }

    @Test
    fun grantedTreesAreStoredAndUpdated() = runBlocking {
        repository.upsertTree(GrantedTree("content://tree/a", "Folder A", 100L, null))
        repository.upsertTree(GrantedTree("content://tree/a", "Folder A renamed", 100L, null))
        repository.markTreeScanned("content://tree/a", 500L)
        val trees = repository.trees()
        assertEquals(1, trees.size)
        assertEquals("Folder A renamed", trees.single().displayName)
        assertEquals(500L, trees.single().lastScannedAt)
        repository.removeTree("content://tree/a")
        assertTrue(repository.trees().isEmpty())
    }
}
