package com.ni6hant.storage_analyzer.data.storage

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.ni6hant.storage_analyzer.core.model.ChildListing
import com.ni6hant.storage_analyzer.core.model.DeleteStatus
import com.ni6hant.storage_analyzer.core.model.DeletionOutcome
import com.ni6hant.storage_analyzer.core.model.DeletionTarget
import com.ni6hant.storage_analyzer.core.model.EntryKind
import com.ni6hant.storage_analyzer.core.model.RawEntry
import com.ni6hant.storage_analyzer.core.model.ScanIssue
import com.ni6hant.storage_analyzer.core.model.SourceType
import com.ni6hant.storage_analyzer.domain.deletion.HandleValidation
import com.ni6hant.storage_analyzer.domain.scan.StorageTreeReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * MediaStore provider for indexed media (ARCHITECTURE.md 3.1, FR-015).
 * It builds a virtual folder tree from MediaStore metadata. It is not a
 * general-purpose filesystem walker and says so in its scope description.
 */
class MediaStoreStorage(private val context: Context) : StorageTreeReader {
    override val sourceType: SourceType = SourceType.MEDIA_STORE
    private val resolver = context.contentResolver
    private val filesUri: Uri = MediaStore.Files.getContentUri(VOLUME_EXTERNAL)

    override suspend fun readRoot(rootHandle: String, displayName: String): RawEntry = RawEntry(
        handle = DIR_PREFIX,
        parentHandle = null,
        name = displayName.ifBlank { "Indexed media" },
        kind = EntryKind.DIRECTORY,
        sizeBytes = null,
        mimeType = DocumentsContract.Document.MIME_TYPE_DIR
    )

    override suspend fun listChildren(directory: RawEntry): ChildListing = withContext(Dispatchers.IO) {
        if (!directory.handle.startsWith(DIR_PREFIX)) {
            return@withContext ChildListing(
                emptyList(),
                listOf(ScanIssue(directory.handle, "INVALID_HANDLE", "Invalid media folder reference.")),
                accessLost = true
            )
        }
        val dirPath = directory.handle.removePrefix(DIR_PREFIX)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                listFromRelativePath(directory, dirPath)
            } else {
                listFromDataPaths(directory, dirPath)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            ChildListing(
                emptyList(),
                listOf(ScanIssue(directory.handle, "ACCESS_DENIED", "Media access was denied. Grant media permission and scan again.")),
                accessLost = true
            )
        } catch (_: Exception) {
            ChildListing(
                emptyList(),
                listOf(ScanIssue(directory.handle, "PROVIDER_IO", "Could not read indexed media.")),
                accessLost = true
            )
        }
    }

    private fun listFromRelativePath(directory: RawEntry, dirPath: String): ChildListing {
        val escaped = escapeLike(dirPath) + "%"
        val selection = "${MediaStore.Files.FileColumns.RELATIVE_PATH} LIKE ? ESCAPE '\\'"
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.RELATIVE_PATH
        )
        val subdirs = LinkedHashSet<String>()
        val entries = ArrayList<RawEntry>()
        val issues = mutableListOf<ScanIssue>()
        resolver.query(filesUri, projection, selection, arrayOf(escaped), null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val relRaw = cursor.getString(4) ?: ""
                val rel = if (relRaw.endsWith("/")) relRaw else "$relRaw/"
                if (!rel.startsWith(dirPath)) continue
                val rest = rel.removePrefix(dirPath)
                if (rest.isEmpty()) {
                    addFileRow(directory, cursor, entries, issues)
                } else if (rest.contains('/')) {
                    subdirs += rest.substringBefore('/')
                } else {
                    addFileRow(directory, cursor, entries, issues)
                }
            }
        } ?: return ChildListing(
            emptyList(),
            listOf(ScanIssue(directory.handle, "PROVIDER_IO", "Could not read indexed media.")),
            accessLost = true
        )
        return buildListing(directory, dirPath, subdirs, entries, issues)
    }

    private fun listFromDataPaths(directory: RawEntry, dirPath: String): ChildListing {
        val base = Environment.getExternalStorageDirectory()?.absolutePath?.trimEnd('/') ?: ""
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.DATA
        )
        val subdirs = LinkedHashSet<String>()
        val entries = ArrayList<RawEntry>()
        val issues = mutableListOf<ScanIssue>()
        resolver.query(filesUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val data = cursor.getString(4) ?: continue
                val relPath = if (base.isNotEmpty() && data.startsWith(base)) {
                    data.removePrefix(base).trimStart('/')
                } else {
                    data.trimStart('/')
                }
                val parent = relPath.substringBeforeLast('/', "")
                val parentDir = if (parent.isEmpty()) "" else "$parent/"
                if (parentDir == dirPath) {
                    addFileRow(directory, cursor, entries, issues)
                } else if (parentDir.startsWith(dirPath)) {
                    val segment = parentDir.removePrefix(dirPath).substringBefore('/')
                    if (segment.isNotEmpty()) subdirs += segment
                }
            }
        } ?: return ChildListing(
            emptyList(),
            listOf(ScanIssue(directory.handle, "PROVIDER_IO", "Could not read indexed media.")),
            accessLost = true
        )
        return buildListing(directory, dirPath, subdirs, entries, issues)
    }

    private fun addFileRow(
        directory: RawEntry,
        cursor: android.database.Cursor,
        entries: MutableList<RawEntry>,
        issues: MutableList<ScanIssue>
    ) {
        try {
            val id = cursor.getLong(0)
            val name = cursor.getString(1)?.takeIf { it.isNotBlank() } ?: "item_$id"
            val size: Long? = if (cursor.isNull(2) || cursor.getLong(2) < 0L) null else cursor.getLong(2)
            val modified: Long? = if (cursor.isNull(3)) null else cursor.getLong(3) * 1000L
            val uri = ContentUris.withAppendedId(filesUri, id)
            entries += RawEntry(
                handle = uri.toString(),
                parentHandle = directory.handle,
                name = name,
                kind = EntryKind.FILE,
                sizeBytes = size,
                mimeType = null,
                lastModified = modified
            )
        } catch (_: Exception) {
            issues += ScanIssue(directory.handle, "PROVIDER_ROW", "Could not read one media item.")
        }
    }

    private fun buildListing(
        directory: RawEntry,
        dirPath: String,
        subdirs: Set<String>,
        files: List<RawEntry>,
        issues: List<ScanIssue>
    ): ChildListing {
        val entries = ArrayList<RawEntry>(subdirs.size + files.size)
        for (segment in subdirs) {
            entries += RawEntry(
                handle = DIR_PREFIX + dirPath + segment + "/",
                parentHandle = directory.handle,
                name = segment,
                kind = EntryKind.DIRECTORY,
                sizeBytes = null,
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR
            )
        }
        entries += files
        return ChildListing(entries, issues)
    }

    suspend fun validateFile(handle: String, expectedName: String): HandleValidation = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(handle) }.getOrNull() ?: return@withContext HandleValidation.UNSUPPORTED
        if (uri.scheme != "content" || uri.authority != MediaStore.AUTHORITY) return@withContext HandleValidation.UNSUPPORTED
        try {
            resolver.query(
                uri,
                arrayOf(MediaStore.Files.FileColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@withContext HandleValidation.MISSING
                val name = cursor.getString(0)
                if (!name.isNullOrBlank() && name != expectedName) return@withContext HandleValidation.MISSING
                return@withContext HandleValidation.VALID
            }
            return@withContext HandleValidation.MISSING
        } catch (_: SecurityException) {
            HandleValidation.UNSUPPORTED
        } catch (_: Exception) {
            HandleValidation.MISSING
        }
    }

    /**
     * Deletes one selected media item. On Android 11+ the caller must first get
     * user approval with [createDeleteRequest] (FR-013).
     */
    suspend fun deleteFile(target: DeletionTarget): DeletionOutcome = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(target.handle) }.getOrNull()
            ?: return@withContext DeletionOutcome(target, DeleteStatus.FAILED, "Invalid item reference.")
        if (uri.scheme != "content" || uri.authority != MediaStore.AUTHORITY) {
            return@withContext DeletionOutcome(target, DeleteStatus.FAILED, "Item is not a MediaStore item.")
        }
        try {
            val rows = resolver.delete(uri, null, null)
            if (rows > 0) {
                DeletionOutcome(target, DeleteStatus.DELETED, "Deleted.")
            } else {
                DeletionOutcome(target, DeleteStatus.FAILED, "The system did not delete this item.")
            }
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                DeletionOutcome(target, DeleteStatus.DENIED, "The system requires your approval to delete this item.")
            } else {
                DeletionOutcome(target, DeleteStatus.DENIED, "The system denied deletion.")
            }
        } catch (_: Exception) {
            DeletionOutcome(target, DeleteStatus.FAILED, "The system could not delete this item.")
        }
    }

    companion object {
        const val DIR_PREFIX = "mediastore://dir/"
        private const val VOLUME_EXTERNAL = "external"

        /** User-consent request for deleting selected media (Android 11+, FR-013). */
        fun createDeleteRequest(context: Context, uris: List<Uri>): IntentSender? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || uris.isEmpty()) return null
            return try {
                MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
            } catch (_: Exception) {
                null
            }
        }

        private fun escapeLike(value: String): String = buildString {
            for (ch in value) {
                if (ch == '\\' || ch == '%' || ch == '_') append('\\')
                append(ch)
            }
        }
    }
}
