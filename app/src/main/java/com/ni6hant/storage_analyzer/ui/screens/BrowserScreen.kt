package com.ni6hant.storage_analyzer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ni6hant.storage_analyzer.core.format.SizeFormatter
import com.ni6hant.storage_analyzer.core.model.SortMode
import com.ni6hant.storage_analyzer.core.model.StorageEntry
import com.ni6hant.storage_analyzer.core.model.ViewMode
import com.ni6hant.storage_analyzer.ui.BrowserUiState
import com.ni6hant.storage_analyzer.ui.MainViewModel
import com.ni6hant.storage_analyzer.ui.UiState
import com.ni6hant.storage_analyzer.ui.sourceLabel

@Composable
fun BrowserScreen(state: UiState, vm: MainViewModel) {
    val browser = state.browser
    val session = browser.session
    val current = browser.currentEntry

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { vm.navigateUp() }) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back"
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    current?.name ?: session?.rootName ?: "Results",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (session != null) {
                    Text(
                        sourceLabel(session.sourceType),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (session != null && session.issueCount > 0) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(
                            onClickLabel = "Open issues",
                            role = Role.Button,
                            onClick = { vm.setIssuesDialogVisible(true) }
                        )
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = "Issues (${session.issueCount})"
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        "${session.issueCount}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            IconButton(onClick = { vm.openSettings() }) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings"
                )
            }
        }

        // Storage volume options at the top: Internal Storage, SD Card, USB, and other volumes.
        val volumes = state.access.volumes
        if (volumes.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                volumes.forEachIndexed { index, volume ->
                    if (index > 0) Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = session?.locationKey == volume.path,
                        onClick = { vm.selectVolume(volume) },
                        enabled = !state.scan.running,
                        label = { Text(volume.name) }
                    )
                }
            }
        }

        // Breadcrumb / current path (FR-004)
        if (browser.ancestors.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                browser.ancestors.forEachIndexed { index, ancestor ->
                    if (index > 0) {
                        Text(">", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 2.dp))
                    }
                    if (index == browser.ancestors.lastIndex) {
                        Text(
                            ancestor.name,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )

                    } else {
                        TextButton(
                            onClick = { vm.navigateTo(ancestor.id) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text(ancestor.name, maxLines = 1)
                        }
                    }
                }
            }
        }

        // Summary and coverage labels (FR-001, FR-005, FR-010)
        if (current != null && session != null) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val lowerBound = if (current.isIncomplete) " (lower bound)" else ""
                Text(
                    "${SizeFormatter.format(current.sizeBytes)}$lowerBound • ${current.fileCount} files, ${current.dirCount} folders",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                if (session.stale) {
                    Text(
                        "Stale: files changed after this scan. Rescan to confirm totals.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        if (state.scan.running) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Scanning ${state.scan.label}... ${state.scan.processedEntries} items",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { vm.cancelScan() }) { Text("Cancel") }
                }
            }
        }

        // View, filter and sort controls (FR-017, FR-018)
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 0.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = browser.viewMode == ViewMode.LIST,
                onClick = { vm.setViewMode(ViewMode.LIST) },
                label = { Text("List") }
            )
            Spacer(Modifier.width(4.dp))
            FilledTonalIconButton(
                onClick = { vm.navigateUpOneFolder() },
                enabled = browser.ancestors.size > 1
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowUpward,
                    contentDescription = "Up one folder"
                )
            }
            Spacer(Modifier.width(4.dp))
            FilterChip(
                selected = browser.viewMode == ViewMode.TREEMAP,
                onClick = { vm.setViewMode(ViewMode.TREEMAP) },
                label = { Text("Treemap") }
            )
            Spacer(Modifier.width(4.dp))
            FilterField(
                value = browser.filter,
                onValueChange = { vm.setFilter(it) },
                modifier = Modifier.weight(1f)
            )
            SortMenu(browser, vm)
        }
        HorizontalDivider()

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                browser.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                browser.error != null -> Text(
                    browser.error,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    color = MaterialTheme.colorScheme.error
                )
                browser.children.isEmpty() -> Text(
                    when {
                        browser.filter.isNotBlank() -> "No items match your filter."
                        browser.allChildren.isEmpty() -> "This folder is empty."
                        else -> "No items to show."
                    },
                    modifier = Modifier.align(Alignment.Center).padding(24.dp)
                )
                browser.viewMode == ViewMode.LIST -> ChildrenList(browser, vm)
                else -> Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                ) {
                    TreemapView(treemap = browser.treemap)
                }
            }
        }

        if (browser.selectedIds.isNotEmpty()) {
            val selected = browser.allChildren.filter { it.id in browser.selectedIds }
            val known = selected.sumOf { it.sizeBytes ?: 0L }
            val unknown = selected.count { it.sizeBytes == null }
            Surface(tonalElevation = 3.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val selectedFiles = selected.count { !it.isDirectory }
                    val selectedFolders = selected.count { it.isDirectory }
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (selectedFolders > 0) "$selectedFiles file(s), $selectedFolders folder(s) selected"
                            else "${selected.size} file(s) selected",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "${SizeFormatter.format(known)} known size" + if (unknown > 0) " + $unknown of unknown size" else "",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    TextButton(onClick = { vm.clearSelection() }) { Text("Clear") }
                    Spacer(Modifier.width(4.dp))
                    Button(onClick = { vm.reviewDeletion() }, enabled = !state.delete.deleting) { Text("Review deletion") }
                }
            }
        }
    }

    IssuesDialog(state, vm)
}

@Composable
private fun FilterField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(
                        "Filter by name",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                inner()
            }
        )
    }
}

@Composable
private fun SortMenu(browser: BrowserUiState, vm: MainViewModel) {
    var expanded by remember { mutableStateOf(false) }
    val options = listOf(
        SortMode.SIZE_DESC to "Size high to low",
        SortMode.SIZE_ASC to "Size low to high",
        SortMode.NAME_ASC to "Name A to Z",
        SortMode.NAME_DESC to "Name Z to A",
        SortMode.TYPE to "Type"
    )
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Default.FilterList,
                contentDescription = "Sort options"
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (mode, label) ->
                val isSelected = browser.sortMode == mode
                DropdownMenuItem(
                    text = {
                        Text(
                            label,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    leadingIcon = if (isSelected) {
                        { Icon(Icons.Default.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        vm.setSortMode(mode)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun ChildrenList(browser: BrowserUiState, vm: MainViewModel) {
    val parentBytes = browser.currentEntry?.sizeBytes
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
        items(browser.children, key = { it.id }) { entry ->
            EntryRow(
                entry = entry,
                parentBytes = parentBytes,
                isSelected = entry.id in browser.selectedIds,
                selectionMode = browser.selectedIds.isNotEmpty(),
                onOpen = { vm.navigateTo(entry.id) },
                onToggle = { vm.toggleSelection(entry.id) },
                onLongPress = { vm.selectForMultiSelect(entry.id) }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(
    entry: StorageEntry,
    parentBytes: Long?,
    isSelected: Boolean,
    selectionMode: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onLongPress: () -> Unit
) {
    val proportion = SizeFormatter.proportion(entry.sizeBytes, parentBytes)
    val clickAction = when {
        selectionMode -> onToggle
        entry.isDirectory -> onOpen
        else -> onToggle
    }
    val actionLabel = when {
        selectionMode && isSelected -> "Unselect item"
        selectionMode -> "Select item"
        entry.isDirectory -> "Open folder"
        isSelected -> "Unselect file"
        else -> "Select file"
    }
    val barColor = MaterialTheme.colorScheme.primary
    val barTrack = MaterialTheme.colorScheme.surfaceVariant
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClickLabel = actionLabel,
                role = Role.Button,
                onClick = clickAction,
                onLongClickLabel = "Select for deletion",
                onLongClick = onLongPress
            )
            .semantics(mergeDescendants = false) {
                this.selected = isSelected
                stateDescription = if (isSelected) "Selected for deletion" else "Not selected"
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (entry.isDirectory && !selectionMode) {
                Text(
                    "DIR",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 10.dp)
                )
            } else {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggle() },
                    modifier = Modifier.semantics { contentDescription = "Select ${entry.name} for deletion" }
                )
            }
            Column(Modifier.weight(1f).padding(start = if (entry.isDirectory && !selectionMode) 0.dp else 4.dp)) {
                Text(
                    entry.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (entry.isDirectory) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val details = if (entry.isDirectory) {
                    buildString {
                        append("${entry.itemCount} items (${entry.fileCount} files, ${entry.dirCount} folders)")
                        if (entry.isIncomplete) append(" • Partial")
                    }
                } else {
                    buildString {
                        append(SizeFormatter.typeLabel(entry.name, entry.mimeType))
                        if (entry.lastModified != null) append(" • ${SizeFormatter.formatTimestamp(entry.lastModified)}")
                        if (entry.isIncomplete) append(" • Size unknown")
                    }
                }
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                if (entry.isIncomplete && entry.sizeBytes == null) "Unknown" else SizeFormatter.format(entry.sizeBytes),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(barTrack)
        ) {
            if (proportion > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(proportion)
                        .height(5.dp)
                        .background(barColor)
                )
            }
        }
    }
}
