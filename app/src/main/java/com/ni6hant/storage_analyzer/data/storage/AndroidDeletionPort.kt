package com.ni6hant.storage_analyzer.data.storage

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import com.ni6hant.storage_analyzer.core.model.AccessCapability
import com.ni6hant.storage_analyzer.core.model.DeleteStatus
import com.ni6hant.storage_analyzer.core.model.DeletionOutcome
import com.ni6hant.storage_analyzer.core.model.DeletionTarget
import com.ni6hant.storage_analyzer.core.model.SourceType
import com.ni6hant.storage_analyzer.domain.deletion.DeletionPort
import com.ni6hant.storage_analyzer.domain.deletion.HandleValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Routes each validated deletion target to the correct Android API:
 * SAF document delete, MediaStore user-consent delete, or filesystem delete
 * only while All files access is currently granted (FR-013, SEC-010).
 */
class AndroidDeletionPort(
    private val context: Context,
    private val accessManager: AccessManager
) : DeletionPort {

    override fun capability(target: DeletionTarget): AccessCapability = when (target.sourceType) {
        SourceType.SAF -> {
            val uri = runCatching { Uri.parse(target.locationKey) }.getOrNull()
            if (uri == null) {
                AccessCapability(SourceType.SAF, false, false, false, "Invalid folder grant", "The saved folder grant is invalid. Select the folder again.")
            } else {
                accessManager.safCapability(uri)
            }
        }
        SourceType.MEDIA_STORE -> accessManager.mediaCapability()
        SourceType.ALL_FILES -> accessManager.allFilesCapability()
    }

    override suspend fun validate(target: DeletionTarget): HandleValidation = withContext(Dispatchers.IO) {
        if (target.isDirectory && target.sourceType != SourceType.ALL_FILES) {
            return@withContext HandleValidation.UNSUPPORTED
        }
        when (target.sourceType) {
            SourceType.SAF -> {
                val treeUri = runCatching { Uri.parse(target.locationKey) }.getOrNull()
                    ?: return@withContext HandleValidation.UNSUPPORTED
                SafStorage(context, treeUri).validateFile(target.handle, target.name)
            }
            SourceType.MEDIA_STORE -> MediaStoreStorage(context).validateFile(target.handle, target.name)
            SourceType.ALL_FILES -> FileSystemStorage.validation(target.locationKey, target.handle, target.name, target.isDirectory)
        }
    }

    override suspend fun delete(targets: List<DeletionTarget>): List<DeletionOutcome> = withContext(Dispatchers.IO) {
        targets.map { target ->
            val capability = capability(target)
            if (!capability.granted || !capability.readable) {
                DeletionOutcome(target, DeleteStatus.DENIED, "Access is not granted for this location.")
            } else if (!capability.deletable) {
                DeletionOutcome(target, DeleteStatus.UNSUPPORTED, "This source does not allow deletion with the current access.")
            } else {
                when (target.sourceType) {
                    SourceType.SAF -> {
                        val treeUri = runCatching { Uri.parse(target.locationKey) }.getOrNull()
                        if (target.isDirectory) {
                            DeletionOutcome(target, DeleteStatus.UNSUPPORTED, "Folders can be deleted only on All files access storage.")
                        } else if (treeUri == null) {
                            DeletionOutcome(target, DeleteStatus.FAILED, "The saved folder grant is invalid.")
                        } else {
                            SafStorage(context, treeUri).deleteFile(target)
                        }
                    }
                    SourceType.MEDIA_STORE ->
                        if (target.isDirectory) {
                            DeletionOutcome(target, DeleteStatus.UNSUPPORTED, "Folders can be deleted only on All files access storage.")
                        } else {
                            MediaStoreStorage(context).deleteFile(target)
                        }
                    SourceType.ALL_FILES ->
                        if (target.isDirectory) {
                            FileSystemStorage.deleteDirectory(target.locationKey, target.handle, target.name, target)
                        } else {
                            FileSystemStorage.deleteFile(target.locationKey, target.handle, target.name, target)
                        }
                }
            }
        }
    }

    /**
     * Creates the Android 11+ user-consent request for deleting selected media.
     * Returns null when the flow is not needed or not supported.
     */
    fun createMediaDeleteRequest(targets: List<DeletionTarget>): IntentSender? {
        if (targets.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        if (targets.any { it.sourceType != SourceType.MEDIA_STORE }) return null
        val uris = targets.mapNotNull { runCatching { Uri.parse(it.handle) }.getOrNull() }
        if (uris.size != targets.size) return null
        return MediaStoreStorage.createDeleteRequest(context, uris)
    }
}
