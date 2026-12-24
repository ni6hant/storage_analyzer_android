package com.ni6hant.storage_analyzer.data.storage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.core.content.ContextCompat
import com.ni6hant.storage_analyzer.core.model.AccessCapability
import com.ni6hant.storage_analyzer.core.model.SourceType
import com.ni6hant.storage_analyzer.domain.access.CapabilityMapper
import com.ni6hant.storage_analyzer.domain.access.PlatformAccessState

data class MediaPermissionState(
    val permissions: List<String>,
    val granted: List<String>,
    val missing: List<String>
) {
    val anyGranted: Boolean get() = granted.isNotEmpty()
    val allGranted: Boolean get() = permissions.isNotEmpty() && missing.isEmpty()
}

data class DeviceStorageInfo(
    val totalBytes: Long?,
    val freeBytes: Long?
)

/**
 * Single place that reads live platform access state (FR-020, SEC-002/008).
 * Callers re-check after returning from Settings or the picker; cached UI flags
 * are never trusted.
 */
class AccessManager(private val context: Context) {
    private val resolver = context.contentResolver
    private val sdkInt: Int get() = Build.VERSION.SDK_INT

    fun safCapability(treeUri: Uri): AccessCapability {
        val perms = resolver.persistedUriPermissions
        val read = perms.any { it.uri == treeUri && it.isReadPermission }
        val write = perms.any { it.uri == treeUri && it.isWritePermission }
        return CapabilityMapper.safCapabilityForTree(read, write, sdkInt)
    }

    fun hasSafReadGrant(treeUri: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == treeUri && it.isReadPermission }

    fun takePersistablePermission(treeUri: Uri): Boolean {
        val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        return try {
            resolver.takePersistableUriPermission(treeUri, both)
            true
        } catch (e: SecurityException) {
            try {
                resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                true
            } catch (e2: SecurityException) {
                false
            }
        }
    }

    fun releasePersistablePermission(treeUri: Uri) {
        val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            resolver.releasePersistableUriPermission(treeUri, both)
            return
        } catch (_: SecurityException) {
        }
        try {
            resolver.releasePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
        }
    }

    fun mediaPermissions(): List<String> =
        if (sdkInt >= 33) {
            listOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
        } else {
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    fun mediaPermissionState(): MediaPermissionState {
        val required = mediaPermissions()
        val granted = required.filter {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        return MediaPermissionState(required, granted, required - granted.toSet())
    }

    fun mediaCapability(): AccessCapability =
        CapabilityMapper.map(
            SourceType.MEDIA_STORE,
            PlatformAccessState(
                sdkInt = sdkInt,
                safRead = false,
                safWrite = false,
                mediaRead = mediaPermissionState().anyGranted,
                allFiles = false
            )
        )

    fun allFilesGranted(): Boolean =
        sdkInt >= 30 && Environment.isExternalStorageManager()

    fun allFilesCapability(): AccessCapability =
        CapabilityMapper.map(
            SourceType.ALL_FILES,
            PlatformAccessState(
                sdkInt = sdkInt,
                safRead = false,
                safWrite = false,
                mediaRead = false,
                allFiles = allFilesGranted()
            )
        )

    /** Capacity of shared storage, which is separate from scanned bytes (SRS section 9). */
    fun deviceStorageInfo(): DeviceStorageInfo {
        return try {
            val path = Environment.getExternalStorageDirectory()?.absolutePath
                ?: Environment.getDataDirectory().absolutePath
            val stat = StatFs(path)
            DeviceStorageInfo(totalBytes = stat.totalBytes, freeBytes = stat.availableBytes)
        } catch (e: Exception) {
            DeviceStorageInfo(totalBytes = null, freeBytes = null)
        }
    }
}
