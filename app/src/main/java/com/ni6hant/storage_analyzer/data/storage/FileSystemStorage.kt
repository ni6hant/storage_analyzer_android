package com.ni6hant.storage_analyzer.data.storage

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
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
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.SimpleFileVisitor

data class VolumeRoot(
    val name: String,
    val path: String,
    val removable: Boolean,
    val totalBytes: Long?,
    val freeBytes: Long?
)

/** Gives stable, short labels for storage options: Internal Storage, SD Card, USB, or the system description. */
fun volumeDisplayName(isPrimary: Boolean, description: String?, removable: Boolean): String {
    if (isPrimary) return "Internal Storage"
    val raw = description?.trim().orEmpty()
    if (raw.isNotEmpty()) {
        val lower = raw.lowercase()
        return when {
            "usb" in lower -> "USB"
            "sd" in lower || "memory card" in lower || "microsd" in lower -> "SD Card"
            else -> raw
        }
    }
    return if (removable) "Removable Storage" else "Storage"
}

/** Discovers mounted storage volumes for the All files access mode (FR-015). */
class FileSystemVolumes(private val context: Context) {
    fun mountedVolumes(): List<VolumeRoot> {
        val result = mutableListOf<VolumeRoot>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val manager = context.getSystemService(StorageManager::class.java)
                manager?.storageVolumes?.forEach { volume ->
                    val dir = runCatching { volume.directory }.getOrNull() ?: return@forEach
                    if (volume.state != Environment.MEDIA_MOUNTED || !dir.isDirectory) return@forEach
                    val stat = runCatching { StatFs(dir.absolutePath) }.getOrNull()
                    val description = runCatching { volume.getDescription(context) }.getOrNull()
                    val name = volumeDisplayName(volume.isPrimary, description, volume.isRemovable)
                    result += VolumeRoot(
                        name = name,
                        path = dir.absolutePath,
                        removable = volume.isRemovable,
                        totalBytes = stat?.totalBytes,
                        freeBytes = stat?.availableBytes
                    )
                }
            } catch (_: Exception) {
            }
        }
        if (result.isEmpty()) {
            val fallback = Environment.getExternalStorageDirectory()
            if (fallback != null && fallback.isDirectory && fallback.canRead()) {
                val stat = runCatching { StatFs(fallback.absolutePath) }.getOrNull()
                result += VolumeRoot(
                    name = volumeDisplayName(isPrimary = true, description = null, removable = false),
                    path = fallback.absolutePath,
                    removable = false,
                    totalBytes = stat?.totalBytes,
                    freeBytes = stat?.availableBytes
                )
            }
        }
        return result
    }

    fun volumeForPath(path: String): VolumeRoot? = mountedVolumes().firstOrNull { volume ->
        val root = volume.path.trimEnd('/')
        path == root || path.startsWith("$root/")
    }
}

/**
 * Broad filesystem provider. Used only when MANAGE_EXTERNAL_STORAGE is currently
 * granted (ARCHITECTURE.md 3.3, FR-009, SEC-002/010). Protected system and app
 * folders can still fail to list; those failures are reported as issues.
 */
class FileSystemStorage(
    private val context: Context,
    private val rootPath: String
) : StorageTreeReader {
    override val sourceType: SourceType = SourceType.ALL_FILES

    private fun hasAccess(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

    override suspend fun readRoot(rootHandle: String, displayName: String): RawEntry {
        if (!hasAccess()) throw SecurityException("All files access is not granted.")
        val root = File(rootHandle)
        if (!root.isDirectory || !root.canRead()) throw IOException("Location is not available.")
        return RawEntry(
            handle = root.absolutePath,
            parentHandle = null,
            name = displayName.ifBlank { root.name.ifBlank { root.absolutePath } },
            kind = EntryKind.DIRECTORY,
            sizeBytes = null,
            mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
            lastModified = root.lastModified().takeIf { it > 0L }
        )
    }

    override suspend fun listChildren(directory: RawEntry): ChildListing = withContext(Dispatchers.IO) {
        if (!hasAccess()) {
            return@withContext ChildListing(
                emptyList(),
                listOf(ScanIssue(directory.handle, "ACCESS_DENIED", "All files access is not granted.")),
                accessLost = true
            )
        }
        val dir = File(directory.handle)
        if (dir.isDirectory && isSymlink(dir)) {
            return@withContext ChildListing(
                emptyList(),
                listOf(ScanIssue(directory.handle, "SYMLINK_SKIPPED", "Skipped a symbolic link.")),
                accessLost = true
            )
        }
        val files = try {
            dir.listFiles()
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
        if (files == null) {
            return@withContext ChildListing(
                emptyList(),
                listOf(ScanIssue(directory.handle, "ACCESS_DENIED", "This folder cannot be read.")),
                accessLost = true
            )
        }
        val entries = ArrayList<RawEntry>(files.size)
        val issues = mutableListOf<ScanIssue>()
        for (file in files) {
            try {
                if (isSymlink(file)) {
                    issues += ScanIssue(file.absolutePath, "SYMLINK_SKIPPED", "Skipped a symbolic link.")
                    continue
                }
                if (!file.exists()) {
                    issues += ScanIssue(file.absolutePath, "DISAPPEARED", "An item disappeared during the scan.")
                    continue
                }
                val isDir = file.isDirectory
                val size: Long? = if (isDir) {
                    null
                } else if (file.isFile) {
                    file.length().takeIf { it >= 0L }
                } else {
                    null
                }
                entries += RawEntry(
                    handle = file.absolutePath,
                    parentHandle = directory.handle,
                    name = file.name,
                    kind = if (isDir) EntryKind.DIRECTORY else EntryKind.FILE,
                    sizeBytes = size,
                    mimeType = null,
                    lastModified = file.lastModified().takeIf { it > 0L }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                issues += ScanIssue(file.absolutePath, "ACCESS_DENIED", "Could not read an item.")
            } catch (_: Exception) {
                issues += ScanIssue(file.absolutePath, "PROVIDER_ROW", "Could not read an item.")
            }
        }
        ChildListing(entries, issues)
    }

    companion object {
        fun validation(rootPath: String, handle: String, expectedName: String, isDirectory: Boolean = false): HandleValidation {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !Environment.isExternalStorageManager()) {
                return HandleValidation.UNSUPPORTED
            }
            val root = runCatching { File(rootPath).canonicalFile }.getOrNull() ?: return HandleValidation.UNSUPPORTED
            val target = File(handle)
            val canonical = runCatching { target.canonicalFile }.getOrNull() ?: return HandleValidation.MISSING
            if (!isInside(root, canonical)) return HandleValidation.UNSUPPORTED
            if (canonical == root) return HandleValidation.UNSUPPORTED
            if (target.name != expectedName) return HandleValidation.MISSING
            if (!target.exists()) return HandleValidation.MISSING
            if (isSymlink(target)) return HandleValidation.UNSUPPORTED
            if (isDirectory) {
                return if (target.isDirectory) HandleValidation.VALID else HandleValidation.MISSING
            }
            if (target.isDirectory) return HandleValidation.NOT_A_FILE
            if (!target.isFile) return HandleValidation.UNSUPPORTED
            return HandleValidation.VALID
        }

        /** Deletes a folder and all of its contents. Symbolic links are removed as links, never followed. */
        fun deleteDirectory(rootPath: String, handle: String, expectedName: String, target: DeletionTarget): DeletionOutcome {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !Environment.isExternalStorageManager()) {
                return DeletionOutcome(target, DeleteStatus.DENIED, "All files access is not granted.")
            }
            val root = runCatching { File(rootPath).canonicalFile }.getOrNull()
                ?: return DeletionOutcome(target, DeleteStatus.FAILED, "Scan location is invalid.")
            val dir = File(handle)
            val canonical = runCatching { dir.canonicalFile }.getOrNull()
                ?: return DeletionOutcome(target, DeleteStatus.FAILED, "Folder path is invalid.")
            if (!isInside(root, canonical) || canonical == root) {
                return DeletionOutcome(target, DeleteStatus.FAILED, "Folder is outside the scanned location.")
            }
            if (dir.name != expectedName) {
                return DeletionOutcome(target, DeleteStatus.FAILED, "The folder changed since the scan. Rescan first.")
            }
            if (isSymlink(dir)) {
                return DeletionOutcome(target, DeleteStatus.FAILED, "Symbolic links are not deleted.")
            }
            if (!dir.exists()) {
                return DeletionOutcome(target, DeleteStatus.FAILED, "The folder no longer exists.")
            }
            if (!dir.isDirectory) {
                return DeletionOutcome(target, DeleteStatus.FAILED, "The folder changed since the scan. Rescan first.")
            }
            return try {
                Files.walkFileTree(canonical.toPath(), object : SimpleFileVisitor<java.nio.file.Path>() {
                    override fun visitFile(file: java.nio.file.Path, attrs: java.nio.file.attribute.BasicFileAttributes): FileVisitResult {
                        Files.delete(file)
                        return FileVisitResult.CONTINUE
                    }

                    override fun postVisitDirectory(directory: java.nio.file.Path, exc: IOException?): FileVisitResult {
                        if (exc != null) throw exc
                        Files.delete(directory)
                        return FileVisitResult.CONTINUE
                    }
                })
                if (dir.exists()) {
                    DeletionOutcome(target, DeleteStatus.FAILED, "The folder could not be fully deleted.")
                } else {
                    DeletionOutcome(target, DeleteStatus.DELETED, "Deleted folder and its contents.")
                }
            } catch (_: SecurityException) {
                DeletionOutcome(target, DeleteStatus.DENIED, "The system denied deletion.")
            } catch (_: Exception) {
                DeletionOutcome(target, DeleteStatus.FAILED, "The folder could not be fully deleted.")
            }
        }

        fun deleteFile(rootPath: String, handle: String, expectedName: String, target: DeletionTarget): DeletionOutcome {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !Environment.isExternalStorageManager()) {
                return DeletionOutcome(target, DeleteStatus.DENIED, "All files access is not granted.")
            }
            val root = runCatching { File(rootPath).canonicalFile }.getOrNull()
                ?: return DeletionOutcome(target, DeleteStatus.FAILED, "Scan location is invalid.")
            val file = File(handle)
            val canonical = runCatching { file.canonicalFile }.getOrNull()
                ?: return DeletionOutcome(target, DeleteStatus.FAILED, "Item path is invalid.")
            if (!isInside(root, canonical)) {
                return DeletionOutcome(target, DeleteStatus.FAILED, "Item is outside the scanned location.")
            }
            if (file.name != expectedName) {
                return DeletionOutcome(target, DeleteStatus.FAILED, "The file changed since the scan. Rescan first.")
            }
            if (file.isDirectory) {
                return DeletionOutcome(target, DeleteStatus.SKIPPED, "Folders are not deleted.")
            }
            if (isSymlink(file)) {
                return DeletionOutcome(target, DeleteStatus.FAILED, "Symbolic links are not deleted.")
            }
            if (!file.exists()) {
                return DeletionOutcome(target, DeleteStatus.FAILED, "The file no longer exists.")
            }
            return try {
                if (file.delete()) {
                    DeletionOutcome(target, DeleteStatus.DELETED, "Deleted.")
                } else {
                    DeletionOutcome(target, DeleteStatus.FAILED, "The file could not be deleted.")
                }
            } catch (_: SecurityException) {
                DeletionOutcome(target, DeleteStatus.DENIED, "The system denied deletion.")
            } catch (_: Exception) {
                DeletionOutcome(target, DeleteStatus.FAILED, "The file could not be deleted.")
            }
        }

        private fun isInside(root: File, target: File): Boolean {
            val rootPrefix = root.path.trimEnd(File.separatorChar) + File.separator
            return target.path.startsWith(rootPrefix)
        }

        private fun isSymlink(file: File): Boolean =
            runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(false)
    }
}

private fun isSymlink(file: File): Boolean =
    runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(false)
