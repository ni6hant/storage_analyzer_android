package com.ni6hant.storage_analyzer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ni6hant.storage_analyzer.core.format.SizeFormatter
import com.ni6hant.storage_analyzer.core.model.ScanSession
import com.ni6hant.storage_analyzer.core.model.ScanStatus
import com.ni6hant.storage_analyzer.data.storage.VolumeRoot
import com.ni6hant.storage_analyzer.ui.AccessUiState
import com.ni6hant.storage_analyzer.ui.MainViewModel
import com.ni6hant.storage_analyzer.ui.ScanUiState
import com.ni6hant.storage_analyzer.ui.TreeUi
import com.ni6hant.storage_analyzer.ui.UiState
import com.ni6hant.storage_analyzer.ui.sourceLabel

@Composable
fun OverviewScreen(state: UiState, vm: MainViewModel, onPickFolder: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Storage Analyzer", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "See what uses space. No root. No network.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = { vm.openAccess() }) { Text("Access") }
        }

        if (state.scan.running) {
            ScanProgressCard(state.scan, onCancel = vm::cancelScan)
        }

        state.lastSession?.let { session ->
            LastScanCard(session, state.access.lastSessionAccessOk, vm)
        }

        DeviceStorageCard(state.access)

        SafCard(state.access, scanRunning = state.scan.running, vm = vm, onPickFolder = onPickFolder)

        MediaCard(state.access, scanRunning = state.scan.running, vm = vm)

        AllFilesCard(state.access, scanRunning = state.scan.running, vm = vm)

        Text(
            "Sizes are logical lengths from accessible metadata, not disk block usage. A scan includes only content your access allows. Unknown sizes are shown as unknown, not zero.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ScanProgressCard(scan: ScanUiState, onCancel: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Scanning ${scan.label}...", style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                "Processed ${scan.processedEntries} items • ${SizeFormatter.format(scan.measuredBytes)} measured • ${scan.issues} issue(s)",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "The previous completed result is kept until this scan finishes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = onCancel) { Text("Cancel scan") }
        }
    }
}

@Composable
private fun LastScanCard(session: ScanSession, accessOk: Boolean, vm: MainViewModel) {
    val statusText = when {
        session.stale -> "Stale: rescan recommended"
        session.status == ScanStatus.PARTIAL -> "Partial: some items could not be read (${session.issueCount} issue(s))"
        else -> "Complete"
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Last scan", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(session.rootName, style = MaterialTheme.typography.titleMedium)
            Text("${sourceLabel(session.sourceType)} • ${SizeFormatter.formatTimestamp(session.completedAt)}", style = MaterialTheme.typography.bodySmall)
            Text(session.scopeDescription, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Measured: ${SizeFormatter.format(session.totalBytes)} in ${session.fileCount} files and ${session.dirCount} folders",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                statusText,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = if (session.stale || session.status == ScanStatus.PARTIAL) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
            if (!accessOk) {
                Text(
                    "Access for this source is not currently granted. These cached results may be stale.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.openLatestSession() }) { Text("Open results") }
                OutlinedButton(onClick = { vm.rescanCurrentLocation() }) { Text("Rescan") }
            }
        }
    }
}

@Composable
private fun DeviceStorageCard(access: AccessUiState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Device storage", style = MaterialTheme.typography.titleMedium)
            val total = access.deviceStorage.totalBytes
            val free = access.deviceStorage.freeBytes
            if (total != null && free != null && total > 0L) {
                Text("${SizeFormatter.format(free)} free of ${SizeFormatter.format(total)} shared storage", style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(
                    progress = { ((total - free).toDouble() / total.toDouble()).coerceIn(0.0, 1.0).toFloat() },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                Text("Capacity is not available on this device.", style = MaterialTheme.typography.bodySmall)
            }
            Text(
                "Device capacity is separate from scanned bytes. Scanned totals only count folders and media you allowed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SafCard(access: AccessUiState, scanRunning: Boolean, vm: MainViewModel, onPickFolder: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Folder access (no extra permission)", style = MaterialTheme.typography.titleMedium)
            Text(
                "Pick a folder with Android's folder picker. The app can read and scan only the folders you select. Protected system folders cannot be selected.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onPickFolder) { Text("Add folder") }
            if (access.trees.isEmpty()) {
                Text("No folders added yet.", style = MaterialTheme.typography.bodySmall)
            } else {
                access.trees.forEachIndexed { index, tree ->
                    if (index > 0) HorizontalDivider()
                    TreeRow(tree, scanRunning, vm)
                }
            }
        }
    }
}

@Composable
private fun TreeRow(tree: TreeUi, scanRunning: Boolean, vm: MainViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(tree.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        val status = when {
            !tree.readable -> "Access revoked. Remove it and add the folder again."
            tree.deletable -> "Read and delete access"
            else -> "Read-only access. Deletion is not available for this folder."
        }
        Text(
            status,
            style = MaterialTheme.typography.bodySmall,
            color = if (tree.readable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
        )
        Text(
            "Last scanned: ${SizeFormatter.formatTimestamp(tree.lastScannedAt)}",
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.startSafScan(tree) }, enabled = tree.readable && !scanRunning) { Text("Scan") }
            TextButton(onClick = { vm.removeSafTree(tree.uri) }) { Text("Remove") }
        }
    }
}

@Composable
private fun MediaCard(access: AccessUiState, scanRunning: Boolean, vm: MainViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Indexed media", style = MaterialTheme.typography.titleMedium)
            Text(
                "Scan indexed images, video and audio through Android's media index. This is not a full folder scan: other files and folders are not included.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val media = access.media
            if (media.anyGranted) {
                val partial = if (media.allGranted) "Granted" else "Partially granted (${media.granted.size} of ${media.permissions.size})"
                Text("Media read permission: $partial", style = MaterialTheme.typography.bodySmall)
                Button(onClick = { vm.onMediaScanClicked() }, enabled = !scanRunning) { Text("Scan indexed media") }
            } else {
                Text("Media read permission: not granted", style = MaterialTheme.typography.bodySmall)
                Button(onClick = { vm.onMediaScanClicked() }, enabled = !scanRunning) { Text("Grant media access and scan") }
            }
        }
    }
}

@Composable
private fun AllFilesCard(access: AccessUiState, scanRunning: Boolean, vm: MainViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("All files access", style = MaterialTheme.typography.titleMedium)
            Text(
                "Needed for full storage analysis. It lets the app scan shared storage by folder without picking each folder. It is special system access, not root. Protected system and app folders may stay inaccessible. Google Play may not approve this permission.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val capability = access.allFilesCapability
            if (access.sdkInt < 30) {
                Text("Not available on this Android version. Use folder access or indexed media.", style = MaterialTheme.typography.bodySmall)
            } else if (capability?.granted == true) {
                Text("Status: granted", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                if (access.volumes.isEmpty()) {
                    Text("No readable storage volumes found.", style = MaterialTheme.typography.bodySmall)
                } else {
                    access.volumes.forEach { volume ->
                        VolumeRow(volume, scanRunning, vm)
                    }
                }
                TextButton(onClick = { vm.openAllFilesSettings() }) { Text("Open system settings") }
            } else {
                Text("Status: not granted", style = MaterialTheme.typography.bodySmall)
                if (access.allFilesDeclined) {
                    Text(
                        "You chose not to enable this. Folder access and indexed media still work. You can enable it later.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Button(onClick = { vm.onAllFilesEnableClicked() }) { Text("Set up all files access") }
            }
        }
    }
}

@Composable
private fun VolumeRow(volume: VolumeRoot, scanRunning: Boolean, vm: MainViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val label = if (volume.removable) "${volume.name} (removable)" else volume.name
        Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        val total = volume.totalBytes
        val free = volume.freeBytes
        if (total != null && free != null) {
            Text("${SizeFormatter.format(free)} free of ${SizeFormatter.format(total)}", style = MaterialTheme.typography.bodySmall)
        }
        Button(onClick = { vm.startAllFilesScan(volume) }, enabled = !scanRunning) { Text("Scan this volume") }
    }
}
