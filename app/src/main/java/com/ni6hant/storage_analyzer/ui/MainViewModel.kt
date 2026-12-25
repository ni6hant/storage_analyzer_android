package com.ni6hant.storage_analyzer.ui

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ni6hant.storage_analyzer.core.format.EntrySorter
import com.ni6hant.storage_analyzer.core.format.SizeFormatter
import com.ni6hant.storage_analyzer.core.model.DeleteStatus
import com.ni6hant.storage_analyzer.core.model.DeletionOutcome
import com.ni6hant.storage_analyzer.core.model.DeletionSummary
import com.ni6hant.storage_analyzer.core.model.DeletionTarget
import com.ni6hant.storage_analyzer.core.model.ScanOutcome
import com.ni6hant.storage_analyzer.core.model.ScanScope
import com.ni6hant.storage_analyzer.core.model.ScanSession
import com.ni6hant.storage_analyzer.core.model.SortMode
import com.ni6hant.storage_analyzer.core.model.SourceType
import com.ni6hant.storage_analyzer.core.model.StorageEntry
import com.ni6hant.storage_analyzer.core.model.ThemeMode
import com.ni6hant.storage_analyzer.core.model.ViewMode
import com.ni6hant.storage_analyzer.data.database.AppDatabase
import com.ni6hant.storage_analyzer.data.database.StorageRepository
import com.ni6hant.storage_analyzer.data.preferences.UserPreferences
import com.ni6hant.storage_analyzer.data.preferences.UserPrefs
import com.ni6hant.storage_analyzer.data.storage.AccessManager
import com.ni6hant.storage_analyzer.data.storage.AndroidDeletionPort
import com.ni6hant.storage_analyzer.data.storage.FileSystemStorage
import com.ni6hant.storage_analyzer.data.storage.FileSystemVolumes
import com.ni6hant.storage_analyzer.data.storage.VolumeRoot
import com.ni6hant.storage_analyzer.domain.deletion.DeleteSelectedFilesUseCase
import com.ni6hant.storage_analyzer.domain.scan.RunScanUseCase
import com.ni6hant.storage_analyzer.domain.scan.StorageTreeReader
import com.ni6hant.storage_analyzer.domain.treemap.ExtensionBreakdown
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
    private var treemapJob: Job? = null
    private var autoOpenHandled = false

    init {
        viewModelScope.launch {
            prefs.preferences.collect { value ->
                prefsState = value
                _state.update { s ->
                    s.copy(
                        themeMode = value.themeMode,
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
            val firstLaunch = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                !accessManager.allFilesGranted() &&
                prefs.consumeFirstLaunchAccessPrompt()
            if (firstLaunch) {
                _state.update { it.copy(pendingAllFilesSettings = true) }
            }
            _state.update { it.copy(loading = false) }
            maybeAutoOpenTree()
        }
    }

    // ---------------------------------------------------------------- access

    fun refreshAccess() {
        viewModelScope.launch {
            refreshAccessInternal()
            maybeAutoOpenTree()
        }
    }

    private suspend fun refreshAccessInternal() {
        val sdk = Build.VERSION.SDK_INT
        val granted = accessManager.allFilesGranted()
        val volumes = if (granted) {
            withContext(Dispatchers.IO) { fileSystemVolumes.mountedVolumes() }
        } else {
            emptyList()
        }
        val last = _state.value.lastSession
        val lastAccessOk = last == null || granted
        _state.update { s ->
            val shouldLeaveBrowser = !granted && s.screen == Screen.Browser
            s.copy(
                screen = if (shouldLeaveBrowser) Screen.Overview else s.screen,
                browser = if (shouldLeaveBrowser) {
                    BrowserUiState(sortMode = s.browser.sortMode, viewMode = s.browser.viewMode)
                } else {
                    s.browser
                },
                access = AccessUiState(
                    sdkInt = sdk,
                    allFilesGranted = granted,
                    allFilesDeclined = prefsState.allFilesDeclined,
                    volumes = volumes,
                    deviceStorage = accessManager.deviceStorageInfo(),
                    lastSessionAccessOk = lastAccessOk
                )
            )
        }
    }

    /**
     * After access is granted, open the last saved tree at once, or scan the
     * primary volume and open the new tree when the scan completes.
     */
    private fun maybeAutoOpenTree() {
        if (autoOpenHandled) return
        val s = _state.value
        if (s.loading || !s.access.allFilesGranted || s.scan.running) return
        autoOpenHandled = true
        val last = s.lastSession
        val availablePaths = s.access.volumes.map { it.path }.toSet()
        if (last != null && last.sourceType == SourceType.ALL_FILES && last.locationKey in availablePaths) {
            viewModelScope.launch { openSession(last.id) }
        } else {
            startPrimaryVolumeScan()
        }
    }

    /** Switches the tree to another connected volume: opens its saved tree, or scans it if none exists. */
    fun selectVolume(volume: VolumeRoot) {
        if (_state.value.scan.running) {
            postMessage("Wait for the current scan to finish.")
            return
        }
        viewModelScope.launch {
            val existing = withContext(Dispatchers.IO) {
                repository.latestSessionForLocation(SourceType.ALL_FILES.name, volume.path)
            }
            if (existing != null) {
                openSession(existing.id)
            } else {
                closeBrowser()
                startAllFilesScan(volume)
            }
        }
    }

    private fun startPrimaryVolumeScan() {
        if (_state.value.scan.running) return
        val volumes = _state.value.access.volumes.ifEmpty { fileSystemVolumes.mountedVolumes() }
        val volume = volumes.firstOrNull { !it.removable } ?: volumes.firstOrNull()
        if (volume == null) {
            postMessage("No readable storage volume found.")
            return
        }
        startAllFilesScan(volume)
    }

    fun onAllFilesSettingsLaunched() {
        _state.update { it.copy(pendingAllFilesSettings = false) }
    }

    fun onAllFilesSettingsReturned() {
        viewModelScope.launch {
            refreshAccessInternal()
            if (accessManager.allFilesGranted()) {
                postMessage("All files access granted. Starting scan...")
                maybeAutoOpenTree()
            } else {
                prefs.setAllFilesDeclined(true)
                postMessage("All files access is needed to analyze storage.")
            }
        }
    }

    fun openAllFilesSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            postMessage("All files access needs Android 11 or newer.")
            return
        }
        _state.update { it.copy(pendingAllFilesSettings = true) }
    }

    // ------------------------------------------------------------------ scan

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

    private fun runScanInternal(
        reader: StorageTreeReader,
        scope: ScanScope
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
                    treemap = TreemapUiState(),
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
                    treemap = TreemapUiState(),
                    loading = false,
                    error = null
                )
            )
        }
        if (_state.value.browser.viewMode == ViewMode.TREEMAP) computeTreemap()
    }

    fun navigateTo(entryId: String) {
        viewModelScope.launch {
            val browser = _state.value.browser
            val sessionId = browser.sessionId ?: return@launch
            val entry = withContext(Dispatchers.IO) { repository.entry(sessionId, entryId) } ?: return@launch
            if (!entry.isDirectory) {
                toggleSelection(entryId)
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
                        treemap = TreemapUiState(),
                        loading = false,
                        showIssues = false
                    )
                )
            }
            if (_state.value.browser.viewMode == ViewMode.TREEMAP) computeTreemap()
        }
    }

    fun navigateUp() {
        if (!navigateUpOneFolder()) closeBrowser()
    }

    /** Moves one folder up in the tree. Returns false when already at the scan root. */
    fun navigateUpOneFolder(): Boolean {
        val browser = _state.value.browser
        if (browser.ancestors.size <= 1) return false
        navigateTo(browser.ancestors[browser.ancestors.size - 2].id)
        return true
    }

    fun closeBrowser() {
        treemapJob?.cancel()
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
        if (mode == ViewMode.TREEMAP) computeTreemap()
    }

    /**
     * Groups all files under the current folder by extension. This walks the
     * whole snapshot subtree, so it runs only when the Treemap view is shown
     * (button press or a saved Treemap preference), never during scan or list
     * browsing.
     */
    private fun computeTreemap() {
        val browser = _state.value.browser
        val sessionId = browser.sessionId ?: return
        val current = browser.currentEntry ?: return
        treemapJob?.cancel()
        _state.update {
            it.copy(browser = it.browser.copy(treemap = TreemapUiState(loading = true, forEntryId = current.id)))
        }
        treemapJob = viewModelScope.launch {
            val files = withContext(Dispatchers.IO) { repository.filesUnder(sessionId, current.id) }
            val groups = withContext(Dispatchers.Default) { ExtensionBreakdown.group(files) }
            val summary = TreemapUiState(
                loading = false,
                groups = groups,
                totalBytes = groups.sumOf { it.bytes },
                fileCount = groups.sumOf { it.fileCount },
                forEntryId = current.id
            )
            _state.update { s ->
                if (s.browser.sessionId != sessionId || s.browser.currentEntry?.id != current.id) s
                else s.copy(browser = s.browser.copy(treemap = summary))
            }
        }
    }

    /** Adds or removes one file or folder from the multi-select set. */
    fun toggleSelection(entryId: String) {
        val browser = _state.value.browser
        if (browser.allChildren.none { it.id == entryId }) return
        _state.update { s ->
            val selected = s.browser.selectedIds
            val next = if (entryId in selected) selected - entryId else selected + entryId
            s.copy(browser = s.browser.copy(selectedIds = next))
        }
    }

    /** Long press on a row: starts multi-select with that item selected, or adds it. */
    fun selectForMultiSelect(entryId: String) {
        val browser = _state.value.browser
        if (browser.allChildren.none { it.id == entryId }) return
        _state.update { s ->
            s.copy(browser = s.browser.copy(selectedIds = s.browser.selectedIds + entryId))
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
        val selected = browser.allChildren.filter { it.id in browser.selectedIds }
        if (selected.isEmpty()) {
            postMessage("Select at least one item.")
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
                locationKey = session.locationKey,
                isDirectory = entry.isDirectory
            )
        }
        viewModelScope.launch {
            val plan = deleteUseCase.prepare(targets)
            _state.update {
                it.copy(delete = it.delete.copy(review = DeletionReview(plan.accepted, plan.rejected), longDeletion = false))
            }
        }
    }

    fun closeDeletionReview() {
        _state.update { it.copy(delete = it.delete.copy(review = null)) }
    }

    fun confirmDeletion() {
        val review = _state.value.delete.review ?: return
        if (review.accepted.isEmpty() || _state.value.delete.deleting) return
        _state.update { it.copy(delete = it.delete.copy(review = null)) }
        executeDeletion(review.accepted, review.rejected)
    }

    private fun executeDeletion(accepted: List<DeletionTarget>, rejected: List<DeletionOutcome>) {
        if (_state.value.delete.deleting) return
        // Count the files that will be removed, including folder contents. A
        // deletion with many files can take a long time, so the app stays open
        // if the user leaves it while this runs.
        val childrenById = _state.value.browser.allChildren.associateBy { it.id }
        val totalFiles = accepted.sumOf { target ->
            if (target.isDirectory) childrenById[target.entryId]?.fileCount ?: 0L else 1L
        }
        val longDeletion = totalFiles >= LONG_DELETION_FILE_THRESHOLD
        _state.update { it.copy(delete = it.delete.copy(deleting = true, longDeletion = longDeletion)) }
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
            it.copy(delete = it.delete.copy(deleting = false, longDeletion = false, result = DeletionSummary(outcomes)))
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
                if (_state.value.browser.viewMode == ViewMode.TREEMAP) computeTreemap()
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
        if (!_state.value.access.allFilesGranted) {
            postMessage("All files access is not granted.")
            return
        }
        if (session != null && session.sourceType == SourceType.ALL_FILES) {
            val volume = _state.value.access.volumes.firstOrNull { it.path == session.locationKey }
                ?: runCatching { fileSystemVolumes.volumeForPath(session.locationKey) }.getOrNull()
            if (volume != null) {
                startAllFilesScan(volume)
            } else {
                postMessage("This storage is not connected. Connect it and try again.")
            }
            return
        }
        startPrimaryVolumeScan()
    }

    // ------------------------------------------------------------ navigation

    fun openSettings() {
        _state.update { it.copy(screen = Screen.Settings) }
    }

    fun closeSettings() {
        _state.update { it.copy(screen = Screen.Overview) }
    }

    fun setThemeMode(mode: ThemeMode) {
        _state.update { it.copy(themeMode = mode) }
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun dismissMessage(expected: String? = null) {
        _state.update { current ->
            if (expected == null || current.message == expected) current.copy(message = null) else current
        }
    }

    private fun postMessage(text: String) {
        _state.update { it.copy(message = text) }
    }

    fun deleteSummaryForReview(review: DeletionReview): String {
        val known = review.accepted.sumOf { it.sizeBytes ?: 0L }
        val unknown = review.accepted.count { it.sizeBytes == null }
        val files = review.accepted.count { !it.isDirectory }
        val folders = review.accepted.count { it.isDirectory }
        val parts = buildList {
            if (folders > 0) add("$folders folder(s)")
            if (files > 0) add("$files file(s)")
            if (isEmpty()) add("${review.accepted.size} item(s)")
        }
        val base = "${parts.joinToString(", ")}, ${SizeFormatter.format(known)} total"
        return if (unknown > 0) "$base (plus $unknown item(s) of unknown size)" else base
    }

    private companion object {
        /** A deletion of at least this many files counts as a long operation. */
        const val LONG_DELETION_FILE_THRESHOLD = 100L
    }
}
