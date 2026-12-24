package com.ni6hant.storage_analyzer.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ni6hant.storage_analyzer.ui.screens.AccessScreen
import com.ni6hant.storage_analyzer.ui.screens.AllFilesExplanationDialog
import com.ni6hant.storage_analyzer.ui.screens.BrowserScreen
import com.ni6hant.storage_analyzer.ui.screens.DeleteReviewDialog
import com.ni6hant.storage_analyzer.ui.screens.DeletionResultDialog
import com.ni6hant.storage_analyzer.ui.screens.MediaExplanationDialog
import com.ni6hant.storage_analyzer.ui.screens.OverviewScreen
import com.ni6hant.storage_analyzer.ui.theme.StorageAnalyzerTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StorageAnalyzerTheme {
                StorageAnalyzerApp(viewModel)
            }
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                // Re-check live access state after returning from Settings or the picker (FR-020).
                viewModel.refreshAccess()
            }
        })
    }
}

@Composable
fun StorageAnalyzerApp(vm: MainViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val safPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        vm.onSafTreePicked(uri)
    }
    val mediaPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        vm.onMediaPermissionResult(result.values.any { it })
    }
    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        vm.onConsentResult(result.resultCode == Activity.RESULT_OK)
    }
    val allFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        vm.onAllFilesSettingsReturned()
    }

    LaunchedEffect(state.pendingMediaPermissionRequest) {
        if (state.pendingMediaPermissionRequest) {
            vm.onMediaPermissionLaunched()
            mediaPermissionLauncher.launch(vm.mediaPermissions())
        }
    }
    LaunchedEffect(state.delete.consent) {
        val consent = state.delete.consent
        if (consent != null) {
            vm.onConsentLaunched()
            consentLauncher.launch(IntentSenderRequest.Builder(consent.sender).build())
        }
    }
    LaunchedEffect(state.pendingAllFilesSettings) {
        if (state.pendingAllFilesSettings) {
            vm.onAllFilesSettingsLaunched()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
                val launched = runCatching { allFilesLauncher.launch(intent) }.isSuccess
                if (!launched) vm.onAllFilesSettingsReturned()
            } else {
                vm.onAllFilesSettingsReturned()
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            vm.dismissMessage(message)
        }
    }

    val dialogOpen = state.delete.review != null || state.delete.result != null ||
        state.showMediaExplanation || state.showAllFilesExplanation
    BackHandler(enabled = state.screen != Screen.Overview && !dialogOpen) {
        when (state.screen) {
            Screen.Browser -> vm.navigateUp()
            Screen.Access -> vm.closeAccess()
            Screen.Overview -> Unit
        }
    }

    val startPicker = { safPicker.launch(null) }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        Box(Modifier.padding(padding)) {
            when (state.screen) {
                Screen.Overview -> OverviewScreen(state, vm, onPickFolder = startPicker)
                Screen.Access -> AccessScreen(state, vm, onPickFolder = startPicker)
                Screen.Browser -> BrowserScreen(state, vm)
            }
        }
    }

    DeleteReviewDialog(state, vm)
    DeletionResultDialog(state, vm)
    MediaExplanationDialog(state, vm)
    AllFilesExplanationDialog(state, vm)
}
