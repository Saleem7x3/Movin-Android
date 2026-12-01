package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.MovinBottomNavBar
import com.example.ui.components.MovinNavigationRail
import com.example.ui.components.MovinToastOverlay
import com.example.ui.components.MovinTopHeader
import com.example.ui.components.ServerProfileDialog
import com.example.ui.components.ServerQrDialog
import com.example.ui.screens.BootstrapScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StorageScreen
import com.example.ui.screens.TerminalScreen
import com.example.ui.state.MainTab
import com.example.ui.state.MovinUiState
import com.example.ui.state.MovinViewModel
import com.example.ui.state.ServerService
import com.example.ui.state.TerminalMode
import com.example.ui.theme.MovinAppTheme
import com.example.ui.theme.MovinTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MovinServerApp()
        }
    }
}

@Composable
fun MovinServerApp(
    viewModel: MovinViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()

    // Re-check All Files Access and Battery Optimization whenever user returns from Settings
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshSystemPermissions()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.initializeServer()
    }

    val systemSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.refreshSystemPermissions()
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.onFolderTreeSelected(uri)
        }
    }

    val exportConfigLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri == null) {
            viewModel.onConfigExported(success = false, errorMessage = null)
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            val result = runCatching {
                val jsonPayload = viewModel.getExportableConfigJson()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(jsonPayload.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: error("Unable to open destination file")
                }
            }
            result.onSuccess {
                viewModel.onConfigExported(success = true)
            }.onFailure { exc ->
                viewModel.onConfigExported(
                    success = false,
                    errorMessage = "Export failed: ${exc.message}",
                )
            }
        }
    }

    val requestStorageAccess: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val specificIntent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            val fallbackIntent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            runCatching {
                systemSettingsLauncher.launch(specificIntent)
            }.recoverCatching {
                systemSettingsLauncher.launch(fallbackIntent)
            }.onFailure {
                viewModel.showToast("Open Android Settings to grant All Files Access", isError = true)
            }
        } else {
            viewModel.refreshSystemPermissions()
            viewModel.showToast("Storage access ready on this Android version")
        }
    }

    val requestBatteryExemption: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        )
        val fallbackIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        runCatching {
            systemSettingsLauncher.launch(intent)
        }.recoverCatching {
            systemSettingsLauncher.launch(fallbackIntent)
        }.onFailure {
            viewModel.showToast("Unable to open Battery Optimization settings", isError = true)
        }
    }

    val triggerInitializeServer: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.initializeServer()
        }
    }

    val launchUrlInBrowser: (String) -> Unit = { targetUrl ->
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(browserIntent)
            viewModel.showToast("Opening $targetUrl")
        }.onFailure {
            clipboardManager.setText(AnnotatedString(targetUrl))
            viewModel.showToast("No browser found — copied $targetUrl")
        }
    }

    val launchServiceInBrowser: (ServerService) -> Unit = { service ->
        launchUrlInBrowser("http://${uiState.lanIp}:${service.port}")
    }

    val launchAdminDashboard: () -> Unit = {
        launchUrlInBrowser(uiState.adminDashboardUrl)
    }

    val copyToClipboard: (text: String, toastMessage: String) -> Unit = { text, toastMessage ->
        clipboardManager.setText(AnnotatedString(text))
        viewModel.showToast(toastMessage)
    }

    // Back navigation returns from Shell -> Logs, or from secondary tabs -> Dashboard
    BackHandler(enabled = uiState.activeTab != MainTab.DASHBOARD || uiState.terminalMode == TerminalMode.SHELL) {
        if (uiState.activeTab == MainTab.TERMINAL && uiState.terminalMode == TerminalMode.SHELL) {
            viewModel.setTerminalMode(TerminalMode.LOGS)
        } else if (uiState.activeTab != MainTab.DASHBOARD) {
            viewModel.selectTab(MainTab.DASHBOARD)
        }
    }

    MovinAppTheme(themeMode = uiState.themeMode) {
        val colors = MovinTheme.colors

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background),
        ) {
            val useNavigationRail = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (useNavigationRail) {
                    MovinNavigationRail(
                        activeTab = uiState.activeTab,
                        onSelectTab = viewModel::selectTab,
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    Scaffold(
                        containerColor = colors.background,
                        topBar = {
                            MovinTopHeader(
                                uiState = uiState,
                                onOpenQr = viewModel::openQrModal,
                                onOpenProfile = viewModel::openProfileSheet,
                                onOpenAdminDashboard = launchAdminDashboard,
                            )
                        },
                        bottomBar = {
                            if (!useNavigationRail) {
                                MovinBottomNavBar(
                                    activeTab = uiState.activeTab,
                                    onSelectTab = viewModel::selectTab,
                                )
                            }
                        },
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 640.dp),
                            ) {
                                MovinTabHost(
                                    uiState = uiState,
                                    viewModel = viewModel,
                                    onRequestStorageAccess = requestStorageAccess,
                                    onRequestBatteryExemption = requestBatteryExemption,
                                    onInitializeServer = triggerInitializeServer,
                                    onLaunchService = launchServiceInBrowser,
                                    onPickRootFolder = { folderPickerLauncher.launch(null) },
                                    onExportConfig = { exportConfigLauncher.launch("config.json") },
                                    onCopyToClipboard = copyToClipboard,
                                )
                            }
                        }
                    }

                    // Floating Toast Pill Overlay
                    MovinToastOverlay(
                        toast = uiState.toast,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = if (useNavigationRail) 24.dp else 84.dp),
                    )
                }
            }

            if (uiState.showQrModal) {
                ServerQrDialog(
                    lanIp = uiState.lanIp,
                    qrUrl = uiState.qrTargetUrl,
                    onCopyIp = { copyToClipboard(uiState.lanIp, "IP Address copied") },
                    onDismiss = viewModel::closeQrModal,
                )
            }

            if (uiState.showProfileSheet) {
                ServerProfileDialog(
                    uiState = uiState,
                    onOpenAdminDashboard = launchAdminDashboard,
                    onOpenSettings = { viewModel.selectTab(MainTab.SETTINGS) },
                    onOpenSetupPreview = viewModel::reinstallLinuxRuntime,
                    onDismiss = viewModel::closeProfileSheet,
                )
            }
        }
    }
}

@Composable
private fun MovinTabHost(
    uiState: MovinUiState,
    viewModel: MovinViewModel,
    onRequestStorageAccess: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onInitializeServer: () -> Unit,
    onLaunchService: (ServerService) -> Unit,
    onPickRootFolder: () -> Unit,
    onExportConfig: () -> Unit,
    onCopyToClipboard: (text: String, toastMessage: String) -> Unit,
) {
    AnimatedContent(
        targetState = uiState.activeTab to uiState.isServerInitialized,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "mainTabTransition",
    ) { (tab, isInitialized) ->
        when (tab) {
            MainTab.DASHBOARD -> {
                if (!isInitialized) {
                    BootstrapScreen(
                        uiState = uiState,
                        onSelectTheme = { mode -> viewModel.setThemeMode(mode) },
                        onGrantStorage = onRequestStorageAccess,
                        onRequestBatteryExemption = onRequestBatteryExemption,
                        onInitializeServer = onInitializeServer,
                    )
                } else {
                    DashboardScreen(
                        uiState = uiState,
                        onCopyIp = { onCopyToClipboard(uiState.lanIp, "IP Address copied") },
                        onOpenQr = viewModel::openQrModal,
                        onServiceAction = viewModel::controlService,
                        onLaunchService = onLaunchService,
                        onCopySsh = { cmd -> onCopyToClipboard(cmd, "SSH command copied") },
                    )
                }
            }
            MainTab.STORAGE -> {
                StorageScreen(
                    uiState = uiState,
                    onPickRootFolder = onPickRootFolder,
                    onCopyWebDavUrl = { url -> onCopyToClipboard(url, "WebDAV URL copied") },
                    onTogglePasswordVisibility = viewModel::toggleWebDavPasswordVisibility,
                    onScanLibrary = viewModel::triggerLibraryScan,
                    onAddLibrary = viewModel::addLibrary,
                    onRemoveLibrary = viewModel::removeLibrary,
                )
            }
            MainTab.TERMINAL -> {
                TerminalScreen(
                    uiState = uiState,
                    onSelectMode = viewModel::setTerminalMode,
                    onSelectFilter = viewModel::setLogFilter,
                    onToggleAutoScroll = viewModel::toggleAutoScrollLogs,
                    onCopyLogs = { logText -> onCopyToClipboard(logText, "Logs copied to clipboard") },
                    onShellInputChange = viewModel::updateShellInput,
                    onSubmitShellCommand = viewModel::submitShellCommand,
                    onQuickKey = viewModel::insertShellQuickKey,
                )
            }
            MainTab.SETTINGS -> {
                SettingsScreen(
                    uiState = uiState,
                    onSelectTheme = { mode -> viewModel.setThemeMode(mode) },
                    onToggleAutoStart = viewModel::toggleAutoStartOnBoot,
                    onToggleWifiAwake = viewModel::toggleKeepWifiAwake,
                    onConfirmBatteryExemption = onRequestBatteryExemption,
                    onToggleMdns = viewModel::toggleMdnsDiscovery,
                    onUpdatePorts = viewModel::updateCustomPorts,
                    onExportConfig = onExportConfig,
                    onReinstallRuntime = viewModel::reinstallLinuxRuntime,
                    onFactoryReset = viewModel::factoryReset,
                )
            }
        }
    }
}
