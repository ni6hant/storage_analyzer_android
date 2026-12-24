package com.ni6hant.storage_analyzer.data.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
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

object SafUris {
    fun documentUriForTree(treeUri: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))

    /** Checks that a document URI belongs to the granted tree (SEC-008). */
    fun belongsToTree(documentUri: Uri, treeUri: Uri): Boolean {
        if (documentUri.authority != treeUri.authority) return false
        return try {
            DocumentsContract.getTreeDocumentId(documentUri) == DocumentsContract.getTreeDocumentId(treeUri)
        } catch (e: Exception) {
            false
        }
    }

    fun treeDisplayName(context: Context, treeUri: Uri): String {
        val docUri = runCatching { documentUriForTree(treeUri) }.getOrNull()
        if (docUri != null) {
            try {
                context.contentResolver.query(
                    docUri,
                    arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val name = cursor.getString(0)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            } catch (_: Exception) {
            }
        }
        return treeUri.lastPathSegment?.substringAfterLast(':')?.takeIf { it.isNotBlank() } ?: "Selected folder"
    }
}

/**
 * SAF provider (ARCHITECTURE.md 3.2, FR-008). Handles are opaque document URIs;
 * no SAF URI is ever converted into a filesystem path.
 */
class SafStorage(
    private val context: Context,
    private val treeUri: Uri
) : StorageTreeReader {
    override val sourceType: SourceType = SourceType.SAF
    private val resolver = context.contentResolver

    private fun hasReadGrant(): Boolean =
        resolver.persistedUriPermissions.any { it.uri == treeUri && it.isReadPermission }

    override suspend fun readRoot(rootHandle: String, displayName: String): RawEntry = withContext(Dispatchers.IO) {
        if (!hasReadGrant()) throw SecurityException("Folder grant is missing.")
        val docUri = Uri.parse(rootHandle)
        if (!SafUris.belongsToTree(docUri, treeUri)) throw SecurityException("Folder URI is outside the granted tree.")
        var name = displayName
        var modified: Long? = null
        try {
            resolver.query(
                docUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val queried = cursor.getString(0)
                    if (!queried.isNullOrBlank()) name = queried
                    if (!cursor.isNull(1)) modified = cursor.getLong(1)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Fall back to the display name supplied by the caller.
        }
        RawEntry(
            handle = docUri.toString(),
            parentHandle = null,
            name = name,
            kind = EntryKind.DIRECTORY,
            sizeBytes = null,
            mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
            lastModified = modified
        )
    }

    override suspend fun listChildren(directory: RawEntry): ChildListing = withContext(Dispatchers.IO) {
        if (!hasReadGrant()) {
            return@withContext ChildListing(
                entries = emptyList(),
                issues = listOf(ScanIssue(directory.handle, "ACCESS_DENIED", "Folder access was revoked.")),
                accessLost = true
            )
        }
        val entries = ArrayList<RawEntry>()
        val issues = mutableListOf<ScanIssue>()
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        try {
            val parentUri = Uri.parse(directory.handle)
            if (!SafUris.belongsToTree(parentUri, treeUri)) {
                return@withContext ChildListing(
                    emptyList(),
                    listOf(ScanIssue(directory.handle, "ACCESS_DENIED", "Folder is outside the granted tree.")),
                    accessLost = true
                )
            }
            val parentDocId = DocumentsContract.getDocumentId(parentUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    try {
                        val docId = cursor.getString(0)
                        if (docId.isNullOrBlank()) {
                            issues += ScanIssue(directory.handle, "INVALID_ENTRY", "Skipped an item with invalid metadata.")
                            continue
                        }
                        val name = cursor.getString(1)?.takeIf { it.isNotBlank() } ?: docId.substringAfterLast('/')
                        val mime = cursor.getString(2)
                        val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                        val size: Long? = if (isDir) {
                            null
                        } else if (cursor.isNull(3) || cursor.getLong(3) < 0L) {
                            null
                        } else {
                            cursor.getLong(3)
                        }
                        val modified: Long? = if (cursor.isNull(4)) null else cursor.getLong(4)
                        val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        entries += RawEntry(
                            handle = childUri.toString(),
                            parentHandle = directory.handle,
                            name = name,
                            kind = if (isDir) EntryKind.DIRECTORY else EntryKind.FILE,
                            sizeBytes = size,
                            mimeType = mime,
                            lastModified = modified
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        issues += ScanIssue(directory.handle, "PROVIDER_ROW", "Could not read one item in this folder.")
                    }
                }
            } ?: return@withContext ChildListing(
                emptyList(),
                listOf(ScanIssue(directory.handle, "PROVIDER_IO", "The provider could not list this folder.")),
                accessLost = true
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            return@withContext ChildListing(
                emptyList(),
                listOf(ScanIssue(directory.handle, "ACCESS_DENIED", "Access was denied for this folder.")),
                accessLost = true
            )
        } catch (_: Exception) {
            return@withContext ChildListing(
                emptyList(),
                listOf(ScanIssue(directory.handle, "PROVIDER_IO", "The provider could not list this folder.")),
                accessLost = true
            )
        }
        ChildListing(entries, issues)
    }

    suspend fun validateFile(handle: String, expectedName: String): HandleValidation = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(handle) }.getOrNull() ?: return@withContext HandleValidation.UNSUPPORTED
        if (!SafUris.belongsToTree(uri, treeUri)) return@withContext HandleValidation.UNSUPPORTED
        if (!hasReadGrant()) return@withContext HandleValidation.UNSUPPORTED
        try {
            resolver.query(
                uri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@withContext HandleValidation.MISSING
                val mime = cursor.getString(1)
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) return@withContext HandleValidation.NOT_A_FILE
                val name = cursor.getString(0)
                if (!name.isNullOrBlank() && name != expectedName) return@withContext HandleValidation.MISSING
                return@withContext HandleValidation.VALID
            }
            return@withContext HandleValidation.MISSING
        } catch (e: SecurityException) {
            HandleValidation.UNSUPPORTED
        } catch (_: Exception) {
            HandleValidation.MISSING
        }
    }

    suspend fun deleteFile(target: DeletionTarget): DeletionOutcome = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(target.handle) }.getOrNull()
            ?: return@withContext DeletionOutcome(target, DeleteStatus.FAILED, "Invalid item reference.")
        if (!SafUris.belongsToTree(uri, treeUri)) {
            return@withContext DeletionOutcome(target, DeleteStatus.FAILED, "Item is outside the granted folder.")
        }
        val perms = resolver.persistedUriPermissions
        val read = perms.any { it.uri == treeUri && it.isReadPermission }
        val write = perms.any { it.uri == treeUri && it.isWritePermission }
        if (!read || !write) {
            return@withContext DeletionOutcome(target, DeleteStatus.DENIED, "This folder grant is read-only or was revoked.")
        }
        try {
            // Only the exact document handle is passed. DocumentsContract never deletes recursively.
            val deleted = DocumentsContract.deleteDocument(resolver, uri)
            if (deleted) {
                DeletionOutcome(target, DeleteStatus.DELETED, "Deleted.")
            } else {
                DeletionOutcome(target, DeleteStatus.FAILED, "The provider did not delete this file.")
            }
        } catch (e: SecurityException) {
            DeletionOutcome(target, DeleteStatus.DENIED, "The system denied deletion.")
        } catch (_: java.io.FileNotFoundException) {
            DeletionOutcome(target, DeleteStatus.FAILED, "The file no longer exists.")
        } catch (_: Exception) {
            DeletionOutcome(target, DeleteStatus.FAILED, "The provider could not delete this file.")
        }
    }

    companion object {
        fun sameTree(treeA: String, treeB: String): Boolean = treeA == treeB

        @Suppress("unused")
        private fun readFlags(): Int = Intent.FLAG_GRANT_READ_URI_PERMISSION
    }
}
