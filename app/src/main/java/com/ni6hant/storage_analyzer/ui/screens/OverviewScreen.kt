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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import com.ni6hant.storage_analyzer.ui.UiState

@Composable
fun OverviewScreen(state: UiState, vm: MainViewModel) {
    val access = state.access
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
            FilledTonalIconButton(onClick = { vm.openSettings() }) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings"
                )
            }
        }

        if (state.scan.running) {
            ScanProgressCard(state.scan, onCancel = vm::cancelScan)
        }

        when {
            access.sdkInt < 30 -> UnsupportedCard()
            !access.allFilesGranted -> PermissionGateCard(access, vm)
            else -> {
                state.lastSession?.let { session ->
                    LastScanCard(session, access.lastSessionAccessOk, vm)
                }
                DeviceStorageCard(access)
                access.volumes.forEach { volume ->
                    VolumeCard(volume, state.scan.running, vm)
                }
                if (access.volumes.isEmpty()) {
                    Text("No readable storage volumes found.", style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "Sizes are logical lengths from accessible metadata, not disk block usage. A scan includes only content your access allows. Unknown sizes are shown as unknown, not zero.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PermissionGateCard(access: AccessUiState, vm: MainViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("All files access needed", style = MaterialTheme.typography.titleMedium)
            Text(
                "Storage Analyzer needs All files access to scan shared storage and show what uses space. Turn on \"Allow access to manage all files\" in Android Settings. The app checks the real state when you return.",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                "The app reads file names and sizes only. No root. No network. File contents never leave your device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Status: not granted" + if (access.allFilesDeclined) " (you chose not to enable it)" else "",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
            Button(onClick = { vm.openAllFilesSettings() }) { Text("Allow access to manage all files") }
            Text(
                "Google Play restricts this permission to eligible apps and needs a declaration and review. Approval is not guaranteed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun UnsupportedCard() {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("All files access needs Android 11 or newer", style = MaterialTheme.typography.titleMedium)
            Text(
                "Storage Analyzer analyzes shared storage through Android's All files access. This Android version does not offer it, so the app cannot analyze storage here.",
                style = MaterialTheme.typography.bodyMedium
            )
        }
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
            Text(SizeFormatter.formatTimestamp(session.completedAt), style = MaterialTheme.typography.bodySmall)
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
                    "Access is not currently granted. These cached results may be stale.",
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
private fun VolumeCard(volume: VolumeRoot, scanRunning: Boolean, vm: MainViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("All files access: granted", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            val label = if (volume.removable) "${volume.name} (removable)" else volume.name
            Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            val total = volume.totalBytes
            val free = volume.freeBytes
            if (total != null && free != null) {
                Text("${SizeFormatter.format(free)} free of ${SizeFormatter.format(total)}", style = MaterialTheme.typography.bodySmall)
            }
            Text(
                "Scans this whole volume by folder. Protected system and app folders may stay inaccessible.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = { vm.startAllFilesScan(volume) }, enabled = !scanRunning) { Text("Scan this volume") }
        }
    }
}
