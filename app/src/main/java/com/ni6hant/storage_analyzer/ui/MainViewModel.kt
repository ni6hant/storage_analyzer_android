package com.ni6hant.storage_analyzer.ui

import android.app.Application
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ni6hant.storage_analyzer.core.format.EntrySorter
import com.ni6hant.storage_analyzer.core.format.SizeFormatter
import com.ni6hant.storage_analyzer.core.model.AccessCapability
import com.ni6hant.storage_analyzer.core.model.DeleteStatus
import com.ni6hant.storage_analyzer.core.model.DeletionOutcome
import com.ni6hant.storage_analyzer.core.model.DeletionSummary
import com.ni6hant.storage_analyzer.core.model.DeletionTarget
import com.ni6hant.storage_analyzer.core.model.EntryKind
import com.ni6hant.storage_analyzer.core.model.ScanOutcome
import com.ni6hant.storage_analyzer.core.model.ScanScope
import com.ni6hant.storage_analyzer.core.model.ScanSession
import com.ni6hant.storage_analyzer.core.model.SortMode
import com.ni6hant.storage_analyzer.core.model.SourceType
import com.ni6hant.storage_analyzer.core.model.StorageEntry
import com.ni6hant.storage_analyzer.core.model.ViewMode
import com.ni6hant.storage_analyzer.data.database.AppDatabase
import com.ni6hant.storage_analyzer.data.database.GrantedTree
import com.ni6hant.storage_analyzer.data.database.StorageRepository
import com.ni6hant.storage_analyzer.data.preferences.UserPreferences
import com.ni6hant.storage_analyzer.data.preferences.UserPrefs
import com.ni6hant.storage_analyzer.data.storage.AccessManager
import com.ni6hant.storage_analyzer.data.storage.AndroidDeletionPort
import com.ni6hant.storage_analyzer.data.storage.FileSystemStorage
import com.ni6hant.storage_analyzer.data.storage.FileSystemVolumes
import com.ni6hant.storage_analyzer.data.storage.MediaStoreStorage
import com.ni6hant.storage_analyzer.data.storage.SafStorage
import com.ni6hant.storage_analyzer.data.storage.SafUris
import com.ni6hant.storage_analyzer.data.storage.VolumeRoot
import com.ni6hant.storage_analyzer.domain.deletion.DeleteSelectedFilesUseCase
import com.ni6hant.storage_analyzer.domain.scan.RunScanUseCase
import com.ni6hant.storage_analyzer.domain.scan.StorageTreeReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app: Application = application
    private val repository = StorageRepository(AppDatabase.getInstance(application))
    private val prefs = UserPreferences(application)
    private val accessManager = AccessManager(application)
    private val fileSystemVolumes = FileSystemVolumes(application)
    private val deletionPort = AndroidDeletionPort(application, accessManager)
    private val runScan = RunScanUseCase(repository)
    private val deleteUseCase = DeleteSelectedFilesUseCase(deletionPort)

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var prefsState = UserPrefs()
    private var scanJob: Job? = null
    private var pendingConsentTargets: List<DeletionTarget> = emptyList()
    private var pendingConsentRejected: List<DeletionOutcome> = emptyList()

    init {
        viewModelScope.launch {
            prefs.preferences.collect { value ->
                prefsState = value
                _state.update { s ->
                    s.copy(
                        access = s.access.copy(allFilesDeclined = value.allFilesDeclined),
                        browser = if (s.browser.sessionId == null) {
                            s.browser.copy(sortMode = value.sortMode, viewMode = value.viewMode)
                        } else {
                            s.browser
                        }
                    )
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            repository.cleanupOrphans()
        }
        viewModelScope.launch {
            val session = withContext(Dispatchers.IO) { repository.latestSession() }
            _state.update { it.copy(lastSession = session) }
            refreshAccessInternal()
            if (shouldRequestAllFilesOnFirstLaunch()) {
                _state.update { it.copy(pendingAllFilesSettings = true) }
            }
            _state.update { it.copy(loading = false) }
        }
    }

    /**
     * On the first launch, send the user straight to the All files access screen
     * (Android 11+). The request is recorded so it is not repeated on later launches.
     */
    private suspend fun shouldRequestAllFilesOnFirstLaunch(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val firstLaunch = prefs.consumeFirstLaunchAccessPrompt()
        return firstLaunch && !accessManager.allFilesGranted()
    }

    // ---------------------------------------------------------------- access

    fun refreshAccess() {
        viewModelScope.launch { refreshAccessInternal() }
    }

    private suspend fun refreshAccessInternal() {
        val sdk = Build.VERSION.SDK_INT
        val savedTrees = withContext(Dispatchers.IO) { repository.trees() }
        val treeUi = savedTrees.map { tree ->
            val uri = runCatching { Uri.parse(tree.uri) }.getOrNull()
            val cap: AccessCapability? = uri?.let { accessManager.safCapability(it) }
            TreeUi(
                uri = tree.uri,
                name = tree.displayName,
                readable = cap?.readable == true,
                deletable = cap?.deletable == true,
                lastScannedAt = tree.lastScannedAt
            )
        }
        val mediaState = accessManager.mediaPermissionState()
        val allFilesCap = accessManager.allFilesCapability()
        val mediaCap = accessManager.mediaCapability()
        val volumes = if (allFilesCap.granted) {
            withContext(Dispatchers.IO) { fileSystemVolumes.mountedVolumes() }
        } else {
            emptyList()
        }
        val last = _state.value.lastSession
        val lastAccessOk = when (last?.sourceType) {
            null -> true
            SourceType.SAF -> treeUi.firstOrNull { it.uri == last.locationKey }?.readable == true
            SourceType.MEDIA_STORE -> mediaState.anyGranted
            SourceType.ALL_FILES -> allFilesCap.granted
        }
        _state.update { s ->
            s.copy(
                access = AccessUiState(
                    sdkInt = sdk,
                    trees = treeUi,
                    media = mediaState,
                    mediaCapability = mediaCap,
                    allFilesCapability = allFilesCap,
                    allFilesDeclined = prefsState.allFilesDeclined,
                    volumes = volumes,
                    deviceStorage = accessManager.deviceStorageInfo(),
                    lastSessionAccessOk = lastAccessOk
                )
            )
        }
    }

    fun onSafTreePicked(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            val taken = withContext(Dispatchers.IO) { accessManager.takePersistablePermission(uri) }
            if (!taken) {
                postMessage("Could not keep access to the selected folder. Try again.")
                return@launch
            }
            val name = withContext(Dispatchers.IO) { SafUris.treeDisplayName(app, uri) }
            val existing = withContext(Dispatchers.IO) { repository.trees() }.firstOrNull { it.uri == uri.toString() }
            withContext(Dispatchers.IO) {
                repository.upsertTree(
                    GrantedTree(
                        uri = uri.toString(),
                        displayName = name,
                        addedAt = existing?.addedAt ?: System.currentTimeMillis(),
                        lastScannedAt = existing?.lastScannedAt
                    )
                )
            }
            refreshAccessInternal()
            postMessage("Folder access added: $name")
        }
    }

    fun removeSafTree(uriString: String) {
        if (_state.value.scan.running) {
            postMessage("Cancel the running scan first.")
            return
        }
        viewModelScope.launch {
            runCatching { Uri.parse(uriString) }.getOrNull()?.let { accessManager.releasePersistablePermission(it) }
            withContext(Dispatchers.IO) { repository.removeTree(uriString) }
            refreshAccessInternal()
            postMessage("Folder access removed.")
        }
    }

    // ------------------------------------------------------------------ scan

    fun startSafScan(tree: TreeUi) {
        if (_state.value.scan.running) {
            postMessage("A scan is already running.")
            return
        }
        val uri = runCatching { Uri.parse(tree.uri) }.getOrNull()
        if (uri == null || !accessManager.safCapability(uri).readable) {
            postMessage("Access to this folder is not granted. Remove it or pick the folder again.")
            return
        }
        val rootHandle = runCatching { SafUris.documentUriForTree(uri).toString() }.getOrNull()
        if (rootHandle == null) {
            postMessage("This folder grant is invalid. Pick the folder again.")
            return
        }
        val scope = ScanScope(
            sourceType = SourceType.SAF,
            locationKey = uri.toString(),
            displayName = tree.name,
            rootHandle = rootHandle,
            scopeDescription = "Selected folder (SAF). Only this folder and its contents are scanned."
        )
        runScanInternal(SafStorage(app, uri), scope) {
            withContext(Dispatchers.IO) { repository.markTreeScanned(tree.uri, System.currentTimeMillis()) }
        }
    }

    fun onMediaScanClicked() {
        if (_state.value.scan.running) {
            postMessage("A scan is already running.")
            return
        }
        if (accessManager.mediaCapability().readable) {
            startMediaScan()
        } else {
            _state.update { it.copy(showMediaExplanation = true) }
        }
    }

    private fun startMediaScan() {
        if (!accessManager.mediaCapability().readable) {
            _state.update { it.copy(showMediaExplanation = true) }
            return
        }
        val mediaState = accessManager.mediaPermissionState()
        val partialNote = if (mediaState.allGranted) "" else " Only some media permissions are granted, so coverage can be smaller."
        val scope = ScanScope(
            sourceType = SourceType.MEDIA_STORE,
            locationKey = MEDIA_LOCATION_KEY,
            displayName = "Indexed media",
            rootHandle = MediaStoreStorage.DIR_PREFIX,
            scopeDescription = "Indexed media only (images, video, audio). This is not a full folder scan.$partialNote"
        )
        runScanInternal(MediaStoreStorage(app), scope)
    }

    fun dismissMediaExplanation() {
        _state.update { it.copy(showMediaExplanation = false) }
    }

    fun confirmMediaExplanation() {
        _state.update { it.copy(showMediaExplanation = false, pendingMediaPermissionRequest = true) }
    }

    fun onMediaPermissionLaunched() {
        _state.update { it.copy(pendingMediaPermissionRequest = false) }
    }

    fun onMediaPermissionResult(anyGranted: Boolean) {
        viewModelScope.launch {
            refreshAccessInternal()
            if (anyGranted) {
                startMediaScan()
            } else {
                postMessage("Media access was not granted. Folder access is still available.")
            }
        }
    }

    fun startAllFilesScan(volume: VolumeRoot) {
        if (_state.value.scan.running) {
            postMessage("A scan is already running.")
            return
        }
        if (!accessManager.allFilesCapability().readable) {
            postMessage("All files access is not granted.")
            return
        }
        val scope = ScanScope(
            sourceType = SourceType.ALL_FILES,
            locationKey = volume.path,
            displayName = volume.name,
            rootHandle = volume.path,
            scopeDescription = "All files access: ${volume.name}. Protected system and app folders may be skipped.",
            isRemovable = volume.removable
        )
        runScanInternal(FileSystemStorage(app, volume.path), scope)
    }

    fun onAllFilesEnableClicked() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            postMessage("All files access needs Android 11 or newer.")
            return
        }
        _state.update { it.copy(showAllFilesExplanation = true) }
    }

    fun dismissAllFilesExplanation() {
        _state.update { it.copy(showAllFilesExplanation = false) }
        viewModelScope.launch {
            prefs.setAllFilesDeclined(true)
        }
    }

    fun confirmAllFilesExplanation() {
        _state.update { it.copy(showAllFilesExplanation = false, pendingAllFilesSettings = true) }
    }

    fun onAllFilesSettingsLaunched() {
        _state.update { it.copy(pendingAllFilesSettings = false) }
    }

    fun onAllFilesSettingsReturned() {
        viewModelScope.launch {
            refreshAccessInternal()
            if (accessManager.allFilesGranted()) {
                postMessage("All files access granted. Full storage analysis is ready.")
            } else {
                prefs.setAllFilesDeclined(true)
                postMessage("All files access is still off. Folder access and indexed media still work.")
            }
        }
    }

    private fun runScanInternal(
        reader: StorageTreeReader,
        scope: ScanScope,
        onCompleted: suspend () -> Unit = {}
    ) {
        if (scanJob?.isActive == true) {
            postMessage("A scan is already running.")
            return
        }
        val sessionId = UUID.randomUUID().toString()
        val startedAt = System.currentTimeMillis()
        _state.update {
            it.copy(
                scan = ScanUiState(running = true, label = scope.displayName),
                delete = it.delete.copy(result = null, review = null)
            )
        }
        scanJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                val outcome = runScan.run(
                    reader = reader,
                    scope = scope,
                    sessionId = sessionId,
                    startedAt = startedAt,
                    onProgress = { progress ->
                        _state.update { s ->
                            s.copy(
                                scan = s.scan.copy(
                                    processedEntries = progress.processedEntries,
                                    measuredBytes = progress.measuredBytes,
                                    issues = progress.issues
                                )
                            )
                        }
                    }
                )
                when (outcome) {
                    is ScanOutcome.Completed -> {
                        onCompleted()
                        val session = outcome.session
                        _state.update { it.copy(lastSession = session, scan = ScanUiState(running = false)) }
                        refreshAccessInternal()
                        openSession(session.id)
                    }
                    is ScanOutcome.Failed -> {
                        _state.update {
                            it.copy(
                                scan = ScanUiState(running = false, lastStatusNote = outcome.message),
                                message = outcome.message
                            )
                        }
                    }
                    is ScanOutcome.Cancelled -> {
                        val note = "Scan cancelled. Previous results are unchanged."
                        _state.update {
                            it.copy(scan = ScanUiState(running = false, lastStatusNote = note), message = note)
                        }
                    }
                }
            } catch (e: CancellationException) {
                val note = "Scan cancelled. Previous results are unchanged."
                _state.update {
                    it.copy(scan = ScanUiState(running = false, lastStatusNote = note), message = note)
                }
                throw e
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
    }

    // --------------------------------------------------------------- browser

    suspend fun openSession(sessionId: String) {
        val session = withContext(Dispatchers.IO) { repository.session(sessionId) }
        val root = withContext(Dispatchers.IO) { repository.rootEntry(sessionId) }
        if (session == null || root == null) {
            postMessage("The scan result is not available.")
            return
        }
        val issues = withContext(Dispatchers.IO) { repository.issues(sessionId) }
        _state.update { s ->
            s.copy(
                screen = Screen.Browser,
                lastSession = s.lastSession ?: session,
                browser = s.browser.copy(
                    sessionId = sessionId,
                    session = session,
                    currentEntry = root,
                    ancestors = listOf(root),
                    allChildren = emptyList(),
                    children = emptyList(),
                    selectedIds = emptySet(),
                    filter = "",
                    loading = true,
                    issues = issues,
                    showIssues = false,
                    error = null
                )
            )
        }
        loadChildren(root)
    }

    fun openLatestSession() {
        viewModelScope.launch {
            val session = withContext(Dispatchers.IO) { repository.latestSession() }
                ?: _state.value.lastSession
            if (session == null) {
                postMessage("No scan result yet. Start a scan first.")
                return@launch
            }
            openSession(session.id)
        }
    }

    private suspend fun loadChildren(entry: StorageEntry) {
        val sessionId = _state.value.browser.sessionId ?: return
        val children = withContext(Dispatchers.IO) { repository.children(sessionId, entry.id) }
        val session = withContext(Dispatchers.IO) { repository.session(sessionId) }
        _state.update { s ->
            s.copy(
                browser = s.browser.copy(
                    session = session ?: s.browser.session,
                    currentEntry = entry,
                    allChildren = children,
                    children = EntrySorter.sortAndFilter(children, s.browser.sortMode, s.browser.filter),
                    loading = false,
                    error = null
                )
            )
        }
    }

    fun navigateTo(entryId: String) {
        viewModelScope.launch {
            val browser = _state.value.browser
            val sessionId = browser.sessionId ?: return@launch
            val entry = withContext(Dispatchers.IO) { repository.entry(sessionId, entryId) } ?: return@launch
            if (!entry.isDirectory) {
                toggleFileSelection(entryId)
                return@launch
            }
            val pathIndex = browser.ancestors.indexOfFirst { it.id == entryId }
            val newAncestors = if (pathIndex >= 0) {
                browser.ancestors.take(pathIndex + 1)
            } else {
                browser.ancestors + entry
            }
            val children = withContext(Dispatchers.IO) { repository.children(sessionId, entry.id) }
            _state.update { s ->
                s.copy(
                    browser = s.browser.copy(
                        currentEntry = entry,
                        ancestors = newAncestors,
                        allChildren = children,
                        children = EntrySorter.sortAndFilter(children, s.browser.sortMode, s.browser.filter),
                        selectedIds = emptySet(),
                        loading = false,
                        showIssues = false
                    )
                )
            }
        }
    }

    fun navigateUp() {
        val browser = _state.value.browser
        if (browser.ancestors.size > 1) {
            navigateTo(browser.ancestors[browser.ancestors.size - 2].id)
        } else {
            closeBrowser()
        }
    }

    fun closeBrowser() {
        _state.update {
            it.copy(
                screen = Screen.Overview,
                browser = BrowserUiState(
                    sortMode = it.browser.sortMode,
                    viewMode = it.browser.viewMode
                )
            )
        }
    }

    fun setSortMode(mode: SortMode) {
        _state.update { s ->
            s.copy(
                browser = s.browser.copy(
                    sortMode = mode,
                    children = EntrySorter.sortAndFilter(s.browser.allChildren, mode, s.browser.filter)
                )
            )
        }
        viewModelScope.launch { prefs.setSortMode(mode) }
    }

    fun setFilter(text: String) {
        _state.update { s ->
            s.copy(
                browser = s.browser.copy(
                    filter = text,
                    children = EntrySorter.sortAndFilter(s.browser.allChildren, s.browser.sortMode, text)
                )
            )
        }
    }

    fun setViewMode(mode: ViewMode) {
        _state.update { it.copy(browser = it.browser.copy(viewMode = mode)) }
        viewModelScope.launch { prefs.setViewMode(mode) }
    }

    fun toggleFileSelection(entryId: String) {
        val browser = _state.value.browser
        val entry = browser.allChildren.firstOrNull { it.id == entryId } ?: return
        if (entry.kind != EntryKind.FILE) return
        _state.update { s ->
            val selected = s.browser.selectedIds
            val next = if (entryId in selected) selected - entryId else selected + entryId
            s.copy(browser = s.browser.copy(selectedIds = next))
        }
    }

    fun clearSelection() {
        _state.update { it.copy(browser = it.browser.copy(selectedIds = emptySet())) }
    }

    fun setIssuesDialogVisible(visible: Boolean) {
        _state.update { it.copy(browser = it.browser.copy(showIssues = visible)) }
    }

    // -------------------------------------------------------------- deletion

    fun reviewDeletion() {
        val browser = _state.value.browser
        val session = browser.session ?: return
        val selected = browser.allChildren.filter { it.id in browser.selectedIds && it.kind == EntryKind.FILE }
        if (selected.isEmpty()) {
            postMessage("Select at least one file.")
            return
        }
        val targets = selected.map { entry ->
            DeletionTarget(
                sessionId = session.id,
                entryId = entry.id,
                name = entry.name,
                handle = entry.handle,
                sizeBytes = entry.sizeBytes,
                sourceType = session.sourceType,
                locationKey = session.locationKey
            )
        }
        viewModelScope.launch {
            val plan = deleteUseCase.prepare(targets)
            _state.update { it.copy(delete = it.delete.copy(review = DeletionReview(plan.accepted, plan.rejected))) }
        }
    }

    fun closeDeletionReview() {
        _state.update { it.copy(delete = it.delete.copy(review = null)) }
    }

    fun confirmDeletion() {
        val review = _state.value.delete.review ?: return
        if (review.accepted.isEmpty() || _state.value.delete.deleting) return
        val sender: IntentSender? = deletionPort.createMediaDeleteRequest(review.accepted)
        if (sender != null) {
            pendingConsentTargets = review.accepted
            pendingConsentRejected = review.rejected
            _state.update { it.copy(delete = it.delete.copy(review = null, consent = ConsentRequest(sender))) }
        } else {
            _state.update { it.copy(delete = it.delete.copy(review = null)) }
            executeDeletion(review.accepted, review.rejected)
        }
    }

    fun onConsentLaunched() {
        _state.update { it.copy(delete = it.delete.copy(consent = null)) }
    }

    fun onConsentResult(approved: Boolean) {
        val targets = pendingConsentTargets
        val rejected = pendingConsentRejected
        pendingConsentTargets = emptyList()
        pendingConsentRejected = emptyList()
        if (targets.isEmpty()) return
        if (approved) {
            executeDeletion(targets, rejected)
        } else {
            val outcomes = targets.map {
                DeletionOutcome(it, DeleteStatus.DENIED, "Deletion was not approved in the system dialog.")
            } + rejected
            viewModelScope.launch(Dispatchers.Default) { finishDeletion(outcomes) }
        }
    }

    private fun executeDeletion(accepted: List<DeletionTarget>, rejected: List<DeletionOutcome>) {
        if (_state.value.delete.deleting) return
        _state.update { it.copy(delete = it.delete.copy(deleting = true)) }
        viewModelScope.launch(Dispatchers.Default) {
            val outcomes = deleteUseCase.execute(accepted) + rejected
            finishDeletion(outcomes)
        }
    }

    private suspend fun finishDeletion(outcomes: List<DeletionOutcome>) {
        val sessionId = _state.value.browser.sessionId ?: _state.value.lastSession?.id
        val deletedIds = outcomes.filter { it.status == DeleteStatus.DELETED }.map { it.target.entryId }
        if (sessionId != null && deletedIds.isNotEmpty()) {
            withContext(Dispatchers.IO) { repository.markEntriesDeleted(sessionId, deletedIds) }
        }
        _state.update {
            it.copy(delete = it.delete.copy(deleting = false, result = DeletionSummary(outcomes)))
        }
        val browser = _state.value.browser
        val sid = browser.sessionId
        if (sid != null) {
            val session = withContext(Dispatchers.IO) { repository.session(sid) }
            val current = browser.currentEntry?.let { withContext(Dispatchers.IO) { repository.entry(sid, it.id) } }
            if (current != null) {
                val children = withContext(Dispatchers.IO) { repository.children(sid, current.id) }
                val ancestors = browser.ancestors.map { a ->
                    withContext(Dispatchers.IO) { repository.entry(sid, a.id) } ?: a
                }
                _state.update { s ->
                    s.copy(
                        lastSession = session ?: s.lastSession,
                        browser = s.browser.copy(
                            session = session ?: s.browser.session,
                            currentEntry = current,
                            ancestors = ancestors,
                            allChildren = children,
                            children = EntrySorter.sortAndFilter(children, s.browser.sortMode, s.browser.filter),
                            selectedIds = s.browser.selectedIds - deletedIds.toSet()
                        )
                    )
                }
            } else {
                openSession(sid)
            }
        } else if (sessionId != null) {
            val session = withContext(Dispatchers.IO) { repository.session(sessionId) }
            _state.update { it.copy(lastSession = session ?: it.lastSession) }
        }
    }

    fun closeDeletionResult() {
        _state.update { it.copy(delete = it.delete.copy(result = null)) }
    }

    fun rescanCurrentLocation() {
        val session: ScanSession? = _state.value.browser.session ?: _state.value.lastSession
        _state.update { it.copy(delete = it.delete.copy(result = null)) }
        if (session == null) return
        when (session.sourceType) {
            SourceType.SAF -> {
                val tree = _state.value.access.trees.firstOrNull { it.uri == session.locationKey }
                if (tree != null) {
                    startSafScan(tree)
                } else {
                    postMessage("The folder grant was removed. Add the folder again.")
                }
            }
            SourceType.MEDIA_STORE -> onMediaScanClicked()
            SourceType.ALL_FILES -> {
                val volume = _state.value.access.volumes.firstOrNull { it.path == session.locationKey }
                    ?: runCatching { fileSystemVolumes.volumeForPath(session.locationKey) }.getOrNull()
                if (volume != null) {
                    startAllFilesScan(volume)
                } else {
                    postMessage("This storage volume is not available.")
                }
            }
        }
    }

    // ------------------------------------------------------------ navigation

    fun openAccess() {
        _state.update { it.copy(screen = Screen.Access) }
        refreshAccess()
    }

    fun closeAccess() {
        _state.update { it.copy(screen = Screen.Overview) }
    }

    fun dismissMessage(expected: String? = null) {
        _state.update { current ->
            if (expected == null || current.message == expected) current.copy(message = null) else current
        }
    }

    fun mediaPermissions(): Array<String> = accessManager.mediaPermissions().toTypedArray()

    fun openAllFilesSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            postMessage("All files access needs Android 11 or newer.")
            return
        }
        _state.update { it.copy(pendingAllFilesSettings = true) }
    }

    private fun postMessage(text: String) {
        _state.update { it.copy(message = text) }
    }

    fun deleteSummaryForReview(review: DeletionReview): String {
        val known = review.accepted.sumOf { it.sizeBytes ?: 0L }
        val unknown = review.accepted.count { it.sizeBytes == null }
        val base = "${review.accepted.size} file(s), ${SizeFormatter.format(known)} total"
        return if (unknown > 0) "$base (plus $unknown file(s) of unknown size)" else base
    }

    private companion object {
        const val MEDIA_LOCATION_KEY = "mediastore"
    }
}
