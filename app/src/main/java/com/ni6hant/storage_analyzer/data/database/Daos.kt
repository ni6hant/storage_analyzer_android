package com.ni6hant.storage_analyzer.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update

/** Lightweight row used to walk one scan snapshot in memory. */
data class EntryTreeRow(
    val id: String,
    val parentId: String?,
    val kind: String,
    val name: String,
    val sizeBytes: Long?
)

@Dao
interface ScanDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: ScanSessionEntity)

    @Update
    suspend fun updateSession(session: ScanSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<StorageEntryEntity>)

    @Update
    suspend fun updateEntry(entry: StorageEntryEntity)

    @Insert
    suspend fun insertIssues(issues: List<ScanIssueEntity>)

    @Query("SELECT * FROM scan_session WHERE id = :id")
    suspend fun session(id: String): ScanSessionEntity?

    @Query("SELECT * FROM scan_session ORDER BY COALESCE(completedAt, startedAt) DESC, id DESC LIMIT 1")
    suspend fun latestSession(): ScanSessionEntity?

    @Query("SELECT * FROM scan_session WHERE sourceType = :sourceType AND locationKey = :locationKey ORDER BY COALESCE(completedAt, startedAt) DESC, id DESC")
    suspend fun sessionsForLocation(sourceType: String, locationKey: String): List<ScanSessionEntity>

    @Query("SELECT * FROM scan_session ORDER BY COALESCE(completedAt, startedAt) DESC, id DESC")
    suspend fun allSessions(): List<ScanSessionEntity>

    @Query("SELECT * FROM storage_entry WHERE sessionId = :sessionId AND parentId IS NULL LIMIT 1")
    suspend fun rootEntry(sessionId: String): StorageEntryEntity?

    @Query(
        "SELECT * FROM storage_entry WHERE sessionId = :sessionId AND parentId = :parentId " +
            "ORDER BY CASE WHEN kind = 'DIRECTORY' THEN 0 ELSE 1 END, COALESCE(sizeBytes, -1) DESC, name COLLATE NOCASE ASC, id ASC"
    )
    suspend fun children(sessionId: String, parentId: String): List<StorageEntryEntity>

    @Query("SELECT * FROM storage_entry WHERE sessionId = :sessionId AND id = :id")
    suspend fun entry(sessionId: String, id: String): StorageEntryEntity?

    @Query("SELECT id, parentId, kind, name, sizeBytes FROM storage_entry WHERE sessionId = :sessionId")
    suspend fun sessionTreeRows(sessionId: String): List<EntryTreeRow>

    @Query("DELETE FROM storage_entry WHERE sessionId = :sessionId AND id = :id")
    suspend fun deleteEntry(sessionId: String, id: String)

    @Query("DELETE FROM storage_entry WHERE sessionId = :sessionId")
    suspend fun deleteEntriesOfSession(sessionId: String)

    @Query("DELETE FROM scan_issue WHERE sessionId = :sessionId")
    suspend fun deleteIssuesOfSession(sessionId: String)

    @Query("DELETE FROM scan_session WHERE id = :sessionId")
    suspend fun deleteSessionRow(sessionId: String)

    @Query("DELETE FROM storage_entry WHERE sessionId NOT IN (SELECT id FROM scan_session)")
    suspend fun deleteOrphanEntries()

    @Query("DELETE FROM scan_issue WHERE sessionId NOT IN (SELECT id FROM scan_session)")
    suspend fun deleteOrphanIssues()

    @Query("SELECT * FROM scan_issue WHERE sessionId = :sessionId ORDER BY id ASC LIMIT 100")
    suspend fun issues(sessionId: String): List<ScanIssueEntity>

    @Query("SELECT COUNT(*) FROM scan_issue WHERE sessionId = :sessionId")
    suspend fun issueCount(sessionId: String): Int

    @Transaction
    suspend fun deleteSessionCompletely(sessionId: String) {
        deleteEntriesOfSession(sessionId)
        deleteIssuesOfSession(sessionId)
        deleteSessionRow(sessionId)
    }
}

@Dao
interface GrantedTreeDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tree: GrantedTreeEntity)

    @Query("SELECT * FROM granted_tree ORDER BY addedAt ASC")
    suspend fun all(): List<GrantedTreeEntity>

    @Query("DELETE FROM granted_tree WHERE uri = :uri")
    suspend fun delete(uri: String)

    @Query("UPDATE granted_tree SET lastScannedAt = :timestamp WHERE uri = :uri")
    suspend fun markScanned(uri: String, timestamp: Long)
}
