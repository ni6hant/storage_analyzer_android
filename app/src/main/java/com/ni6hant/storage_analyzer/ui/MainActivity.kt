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
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.ni6hant.storage_analyzer.ui.screens.BrowserScreen
import com.ni6hant.storage_analyzer.ui.screens.DeleteReviewDialog
import com.ni6hant.storage_analyzer.ui.screens.DeletionResultDialog
import com.ni6hant.storage_analyzer.ui.screens.OverviewScreen
import com.ni6hant.storage_analyzer.ui.screens.SettingsScreen
import com.ni6hant.storage_analyzer.ui.theme.StorageAnalyzerTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var openingSystemSettings = false
    private var inForeground = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            StorageAnalyzerTheme(themeMode = state.themeMode) {
                StorageAnalyzerApp(viewModel, state, onSystemSettingsLaunch = { openingSystemSettings = true })
            }
        }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                inForeground = true
            }

            override fun onResume(owner: LifecycleOwner) {
                // Re-check live access state after returning from Settings (FR-020).
                viewModel.refreshAccess()
            }

            override fun onStop(owner: LifecycleOwner) {
                inForeground = false
                // Close the app completely when the user leaves it, unless a long
                // deletion is running or the All files settings screen was opened.
                val openingSettings = openingSystemSettings
                openingSystemSettings = false
                if (isFinishing || isChangingConfigurations || openingSettings) return
                if (viewModel.state.value.delete.longDeletion) {
                    // Stay open until the long deletion ends, then close from the background.
                    lifecycleScope.launch {
                        viewModel.state.first { !it.delete.longDeletion }
                        if (!inForeground && !isFinishing && !isChangingConfigurations) {
                            finishAndRemoveTask()
                        }
                    }
                } else {
                    finishAndRemoveTask()
                }
            }
        })
    }
}

@Composable
fun StorageAnalyzerApp(vm: MainViewModel, state: UiState, onSystemSettingsLaunch: () -> Unit = {}) {
    val context = LocalContext.current

    val allFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        vm.onAllFilesSettingsReturned()
    }

    LaunchedEffect(state.pendingAllFilesSettings) {
        if (state.pendingAllFilesSettings) {
            vm.onAllFilesSettingsLaunched()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                )
                onSystemSettingsLaunch()
                onSystemSettingsLaunch()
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

    val dialogOpen = state.delete.review != null || state.delete.result != null
    BackHandler(enabled = state.screen != Screen.Overview && !dialogOpen) {
        when (state.screen) {
            Screen.Browser -> vm.navigateUp()
            Screen.Settings -> vm.closeSettings()
            Screen.Overview -> Unit
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        Box(Modifier.padding(padding)) {
            when (state.screen) {
                Screen.Overview -> OverviewScreen(state, vm)
                Screen.Settings -> SettingsScreen(state, vm)
                Screen.Browser -> BrowserScreen(state, vm)
            }
        }
    }

    DeleteReviewDialog(state, vm)
    DeletionResultDialog(state, vm)
}
