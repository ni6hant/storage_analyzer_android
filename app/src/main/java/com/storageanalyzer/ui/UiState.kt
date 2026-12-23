package com.storageanalyzer.ui

import android.content.IntentSender
import com.storageanalyzer.core.model.AccessCapability
import com.storageanalyzer.core.model.DeletionOutcome
import com.storageanalyzer.core.model.DeletionSummary
import com.storageanalyzer.core.model.DeletionTarget
import com.storageanalyzer.core.model.ScanIssue
import com.storageanalyzer.core.model.ScanSession
import com.storageanalyzer.core.model.SortMode
import com.storageanalyzer.core.model.StorageEntry
import com.storageanalyzer.core.model.ViewMode
import com.storageanalyzer.data.storage.DeviceStorageInfo
import com.storageanalyzer.data.storage.MediaPermissionState
import com.storageanalyzer.data.storage.VolumeRoot

sealed interface Screen {
    data object Overview : Screen
    data object Access : Screen
    data object Browser : Screen
}

data class TreeUi(
    val uri: String,
    val name: String,
    val readable: Boolean,
    val deletable: Boolean,
    val lastScannedAt: Long?
)

data class AccessUiState(
    val sdkInt: Int = 26,
    val trees: List<TreeUi> = emptyList(),
    val media: MediaPermissionState = MediaPermissionState(emptyList(), emptyList(), emptyList()),
    val mediaCapability: AccessCapability? = null,
    val allFilesCapability: AccessCapability? = null,
    val allFilesDeclined: Boolean = false,
    val volumes: List<VolumeRoot> = emptyList(),
    val deviceStorage: DeviceStorageInfo = DeviceStorageInfo(null, null),
    val lastSessionAccessOk: Boolean = true
)

data class ScanUiState(
    val running: Boolean = false,
    val label: String = "",
    val processedEntries: Int = 0,
    val measuredBytes: Long = 0L,
    val issues: Int = 0,
    val lastStatusNote: String? = null
)

data class BrowserUiState(
    val sessionId: String? = null,
    val session: ScanSession? = null,
    val currentEntry: StorageEntry? = null,
    val ancestors: List<StorageEntry> = emptyList(),
    val allChildren: List<StorageEntry> = emptyList(),
    val children: List<StorageEntry> = emptyList(),
    val sortMode: SortMode = SortMode.SIZE_DESC,
    val viewMode: ViewMode = ViewMode.LIST,
    val filter: String = "",
    val selectedIds: Set<String> = emptySet(),
    val loading: Boolean = true,
    val issues: List<ScanIssue> = emptyList(),
    val showIssues: Boolean = false,
    val error: String? = null
)

data class DeletionReview(
    val accepted: List<DeletionTarget>,
    val rejected: List<DeletionOutcome>
)

data class ConsentRequest(val sender: IntentSender)

data class DeleteUiState(
    val review: DeletionReview? = null,
    val consent: ConsentRequest? = null,
    val deleting: Boolean = false,
    val result: DeletionSummary? = null
)

data class UiState(
    val screen: Screen = Screen.Overview,
    val loading: Boolean = true,
    val access: AccessUiState = AccessUiState(),
    val lastSession: ScanSession? = null,
    val scan: ScanUiState = ScanUiState(),
    val browser: BrowserUiState = BrowserUiState(),
    val delete: DeleteUiState = DeleteUiState(),
    val message: String? = null,
    val showMediaExplanation: Boolean = false,
    val pendingMediaPermissionRequest: Boolean = false,
    val showAllFilesExplanation: Boolean = false,
    val pendingAllFilesSettings: Boolean = false
)
