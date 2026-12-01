package com.example.ui.state

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.backend.BootstrapManager
import com.example.backend.ConfigDto
import com.example.backend.DeviceShellSession
import com.example.backend.MovinApiClient
import com.example.backend.MovinConfigStore
import com.example.backend.MovinLogStore
import com.example.backend.MovinPaths
import com.example.backend.MovinPreferences
import com.example.backend.MovinServerService
import com.example.backend.StatusResponse
import com.example.backend.TelemetryCollector
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MovinViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferences = MovinPreferences(appContext)
    private val configStore = MovinConfigStore(appContext)
    private val logStore = MovinLogStore(appContext)
    private val bootstrapManager = BootstrapManager(appContext, preferences, configStore, logStore)
    private val shellSession = DeviceShellSession(appContext)

    @Volatile
    private var currentHttpPort: Int = 8080

    @Volatile
    private var currentApiToken: String = ""

    private val apiClient = MovinApiClient(
        portProvider = { currentHttpPort },
        tokenProvider = { currentApiToken },
    )

    private val _uiState = MutableStateFlow(MovinUiState())
    val uiState: StateFlow<MovinUiState> = _uiState.asStateFlow()

    private var toastJob: Job? = null
    private var nextId = 100L

    init {
        initializeBackendObservers()
        startPollingLoop()
    }

    private fun initializeBackendObservers() {
        viewModelScope.launch {
            val initialPrefs = preferences.ensureGeneratedCredentials()
            currentHttpPort = initialPrefs.httpPort
            currentApiToken = initialPrefs.apiToken

            // Ensure daemon starts automatically if user already initialized before
            if (initialPrefs.isInitialized && !MovinServerService.isRunningFlow.value) {
                MovinServerService.start(appContext)
            }

            // Collect DataStore preferences continuously
            launch {
                preferences.prefsFlow.collect { prefs ->
                    currentHttpPort = prefs.httpPort
                    currentApiToken = prefs.apiToken
                    val env = withContext(Dispatchers.IO) { MovinPaths.readServerEnv(appContext) }
                    val envUser = env["SERVER_USER"]?.takeIf { it.isNotBlank() }
                    val envPass = env["SERVER_PASS"]?.takeIf { it.isNotBlank() }
                    _uiState.update { state ->
                        val lan = state.lanIp
                        val copypartyPort = state.services
                            .firstOrNull { it.kind == ServiceKind.COPYPARTY }?.port ?: 3923
                        state.copy(
                            themeMode = prefs.themeMode,
                            isServerInitialized = prefs.isInitialized,
                            rootStoragePath = prefs.rootStoragePath,
                            autoStartOnBoot = prefs.autoStartOnBoot,
                            keepWifiAwake = prefs.keepWifiAwake,
                            mdnsDiscoveryEnabled = prefs.mdnsEnabled,
                            customHttpPort = prefs.httpPort,
                            customSshPort = prefs.sshPort,
                            webDavUsername = envUser ?: prefs.webDavUsername,
                            webDavPassword = envPass ?: prefs.webDavPassword,
                            webDavUrl = "http://$lan:$copypartyPort/dav",
                        )
                    }
                }
            }

            // Collect BootstrapManager progress
            launch {
                bootstrapManager.progress.collect { setup ->
                    _uiState.update { state ->
                        state.copy(
                            bootstrapSteps = setup.steps,
                            isBootstrapRunning = setup.isRunning,
                            bootstrapProgressOverride = if (setup.isRunning || setup.isComplete) setup.percent else null,
                            bootstrapStatusMessage = setup.statusMessage,
                        )
                    }
                }
            }

            // Observe ForegroundService lifecycle (e.g. "Stop All" from notification)
            launch {
                MovinServerService.isRunningFlow.collect { running ->
                    if (!running) {
                        _uiState.update { state ->
                            state.copy(
                                isServerOnline = false,
                                isWakeLockActive = false,
                                services = state.services.map { it.copy(status = ServiceStatus.STOPPED) },
                            )
                        }
                    } else {
                        pollServerNow()
                    }
                }
            }

            refreshSystemPermissions()
            refreshLocalTelemetryFallback()
        }
    }

    private fun startPollingLoop() {
        viewModelScope.launch {
            while (isActive) {
                if (_uiState.value.isServerInitialized) {
                    pollServerNow()
                } else {
                    refreshLocalTelemetryFallback()
                }
                delay(3_000L)
            }
        }
    }

    fun refreshSystemPermissions() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                bootstrapManager.refreshStatus()
            }
            val batteryExempt = bootstrapManager.isIgnoringBatteryOptimizations()
            _uiState.update { it.copy(batteryExempted = batteryExempt) }
        }
    }

    private suspend fun pollServerNow() {
        val statusResult = apiClient.getStatus()
        statusResult.onSuccess { status ->
            applyStatusResponse(status)
        }.onFailure {
            refreshLocalTelemetryFallback()
        }

        val scope = when (_uiState.value.selectedLogFilter) {
            LogFilter.ALL -> "all"
            LogFilter.JELLYFIN -> "jellyfin"
            LogFilter.COPYPARTY -> "copyparty"
            LogFilter.SSH -> "ssh"
            LogFilter.DASHBOARD -> "dashboard"
        }
        val localLogs = withContext(Dispatchers.IO) { logStore.readLogs(scope) }
        val resolvedLogs = if (localLogs.isNotEmpty()) {
            localLogs
        } else {
            apiClient.getLogs(scope).getOrNull()?.logs.orEmpty()
        }
        val mapped = resolvedLogs.mapIndexed { idx, line ->
            LogEntry(
                id = idx.toLong() + 1L,
                timestamp = line.timestamp,
                level = parseLogLevel(line.level),
                serviceKey = line.serviceKey,
                serviceLabel = line.serviceLabel,
                message = line.message,
            )
        }
        _uiState.update { it.copy(logs = mapped) }
    }

    private suspend fun applyStatusResponse(status: StatusResponse) {
        val sys = status.system
        val ramUsedGb = sys.memUsedMb / 1024.0
        val ramTotalGb = sys.memTotalMb / 1024.0
        val ramText = String.format(Locale.US, "%.1f / %.0f GB", ramUsedGb, ramTotalGb.coerceAtLeast(1.0))

        val baseDir = status.media.baseDir.ifBlank { _uiState.value.rootStoragePath }
        val (storage, serverEnv, localLanIp, localSshUser) = withContext(Dispatchers.IO) {
            StatusLocalSnapshot(
                storage = TelemetryCollector.readStorageBreakdown(baseDir),
                serverEnv = MovinPaths.readServerEnv(appContext),
                lanIp = TelemetryCollector.getLanIpAddress(),
                sshUser = TelemetryCollector.getCurrentSystemUser(),
            )
        }

        val resolvedLanIp = status.lanIp?.takeIf { it.isNotBlank() && it != "0.0.0.0" } ?: localLanIp
        val bytesPerGb = 1024.0 * 1024.0 * 1024.0
        val totalBytes = if (storage.totalBytes > 0L) {
            storage.totalBytes
        } else {
            (sys.diskTotalGb * bytesPerGb).toLong().coerceAtLeast(1L)
        }
        val freeBytes = if (storage.freeBytes > 0L) {
            storage.freeBytes
        } else {
            (sys.diskFreeGb * bytesPerGb).toLong().coerceAtLeast(0L)
        }

        val segments = listOf(
            StorageSegment(StorageCategory.MOVIES, "Movies", storage.moviesBytes),
            StorageSegment(StorageCategory.TV_SHOWS, "TV Shows", storage.tvShowsBytes),
            StorageSegment(StorageCategory.MUSIC, "Music", storage.musicBytes),
            StorageSegment(StorageCategory.BACKUPS, "Shares", storage.backupsBytes),
            StorageSegment(StorageCategory.FREE, "Free", freeBytes),
        )
        val libraries = storage.libraries.map { dto ->
            MediaLibrary(
                id = dto.id,
                name = dto.name,
                sizeBytes = dto.sizeBytes,
                fileCount = dto.fileCount,
                isTv = dto.isTv,
            )
        }

        val prevById = _uiState.value.services.associateBy { it.id }

        val jf = status.services.jellyfin
        val jfStatus = when {
            prevById["jellyfin"]?.status == ServiceStatus.RESTARTING -> ServiceStatus.RESTARTING
            jf.running && !jf.ready -> ServiceStatus.INITIALIZING
            jf.running -> ServiceStatus.RUNNING
            else -> ServiceStatus.STOPPED
        }

        val cp = status.services.copyparty
        val cpStatus = when {
            prevById["copyparty"]?.status == ServiceStatus.RESTARTING -> ServiceStatus.RESTARTING
            cp.running -> ServiceStatus.RUNNING
            else -> ServiceStatus.STOPPED
        }

        val ssh = status.services.ssh
        val sshStatus = when {
            prevById["ssh"]?.status == ServiceStatus.RESTARTING -> ServiceStatus.RESTARTING
            ssh.running -> ServiceStatus.RUNNING
            else -> ServiceStatus.STOPPED
        }
        val sshCmd = ssh.command.ifBlank { "ssh $localSshUser@$resolvedLanIp -p ${ssh.port}" }

        val currentServices = listOf(
            ServerService(
                id = "jellyfin",
                kind = ServiceKind.JELLYFIN,
                name = "Jellyfin Media Server",
                port = jf.port,
                status = jfStatus,
                primaryActionLabel = "Open Web UI",
            ),
            ServerService(
                id = "copyparty",
                kind = ServiceKind.COPYPARTY,
                name = "Copyparty File Hub",
                port = cp.port,
                status = cpStatus,
                primaryActionLabel = "Open Files",
            ),
            ServerService(
                id = "ssh",
                kind = ServiceKind.OPENSSH,
                name = "OpenSSH Server",
                port = ssh.port,
                status = sshStatus,
                sshCommand = sshCmd,
            ),
        )

        val envUser = serverEnv["SERVER_USER"]?.takeIf { it.isNotBlank() }
        val envPass = serverEnv["SERVER_PASS"]?.takeIf { it.isNotBlank() }

        _uiState.update { state ->
            state.copy(
                isServerOnline = status.online,
                isWakeLockActive = status.wakeLock,
                lanIp = resolvedLanIp,
                sshUser = localSshUser,
                cpuLoadPercent = sys.cpuPercent.toInt().coerceIn(0, 100),
                ramLoadPercent = sys.memPercent.toInt().coerceIn(0, 100),
                ramLabel = ramText,
                uptimeStr = sys.uptimeStr.ifBlank { state.uptimeStr },
                freeSpaceBytes = freeBytes,
                totalSpaceBytes = totalBytes,
                rootStoragePath = baseDir,
                storageSegments = segments,
                libraries = libraries.ifEmpty { state.libraries },
                services = currentServices,
                webDavUrl = "http://$resolvedLanIp:${cp.port}/dav",
                webDavUsername = envUser ?: cp.user.ifBlank { state.webDavUsername },
                webDavPassword = envPass ?: state.webDavPassword,
            )
        }
    }

    private suspend fun refreshLocalTelemetryFallback() = withContext(Dispatchers.IO) {
        val lanIp = TelemetryCollector.getLanIpAddress()
        val cpu = TelemetryCollector.readCpuPercent()
        val (ramUsed, ramTotal, ramPct) = TelemetryCollector.readRamInfo(appContext)
        val rootPath = _uiState.value.rootStoragePath
        val storage = TelemetryCollector.readStorageBreakdown(rootPath)
        val sshUser = TelemetryCollector.getCurrentSystemUser()
        val uptime = TelemetryCollector.readUptimeString()
        val serverEnv = MovinPaths.readServerEnv(appContext)
        val envUser = serverEnv["SERVER_USER"]?.takeIf { it.isNotBlank() }
        val envPass = serverEnv["SERVER_PASS"]?.takeIf { it.isNotBlank() }
        val ramText = String.format(Locale.US, "%.1f / %.0f GB", ramUsed / 1024.0, (ramTotal / 1024.0).coerceAtLeast(1.0))

        val segments = listOf(
            StorageSegment(StorageCategory.MOVIES, "Movies", storage.moviesBytes),
            StorageSegment(StorageCategory.TV_SHOWS, "TV Shows", storage.tvShowsBytes),
            StorageSegment(StorageCategory.MUSIC, "Music", storage.musicBytes),
            StorageSegment(StorageCategory.BACKUPS, "Shares", storage.backupsBytes),
            StorageSegment(StorageCategory.FREE, "Free", storage.freeBytes),
        )
        val libs = storage.libraries.map {
            MediaLibrary(it.id, it.name, it.sizeBytes, it.fileCount, it.isTv)
        }

        _uiState.update { state ->
            val copypartyPort = state.services.firstOrNull { it.kind == ServiceKind.COPYPARTY }?.port ?: 3923
            state.copy(
                isServerOnline = MovinServerService.isRunningFlow.value,
                lanIp = lanIp,
                sshUser = sshUser,
                cpuLoadPercent = cpu,
                ramLoadPercent = ramPct,
                ramLabel = ramText,
                uptimeStr = uptime,
                freeSpaceBytes = storage.freeBytes,
                totalSpaceBytes = storage.totalBytes.coerceAtLeast(1L),
                storageSegments = segments,
                libraries = libs.ifEmpty { state.libraries },
                webDavUrl = "http://$lanIp:$copypartyPort/dav",
                webDavUsername = envUser ?: state.webDavUsername,
                webDavPassword = envPass ?: state.webDavPassword,
                services = state.services.map { svc ->
                    if (svc.kind == ServiceKind.OPENSSH) {
                        svc.copy(sshCommand = "ssh $sshUser@$lanIp -p ${svc.port}")
                    } else {
                        svc
                    }
                },
            )
        }
    }

    private data class StatusLocalSnapshot(
        val storage: com.example.backend.StorageBreakdownDto,
        val serverEnv: Map<String, String>,
        val lanIp: String,
        val sshUser: String,
    )

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == MainTab.TERMINAL || tab == MainTab.STORAGE || tab == MainTab.DASHBOARD) {
            viewModelScope.launch { pollServerNow() }
        }
    }

    fun setThemeMode(mode: AppThemeMode, showFeedback: Boolean = true) {
        _uiState.update { it.copy(themeMode = mode) }
        viewModelScope.launch {
            preferences.setThemeMode(mode)
        }
        if (showFeedback) {
            val label = when (mode) {
                AppThemeMode.SYSTEM -> "System"
                AppThemeMode.APPLE_LIGHT -> "Apple Light"
                AppThemeMode.OLED_DARK -> "OLED Dark"
            }
            showToast("Theme switched to $label")
        }
    }

    fun initializeServer() {
        if (_uiState.value.isBootstrapRunning) return
        viewModelScope.launch {
            val result = bootstrapManager.runBootstrapPipeline()
            result.onSuccess { cfg ->
                MovinServerService.start(appContext)
                _uiState.update { it.copy(isServerInitialized = true, activeTab = MainTab.DASHBOARD) }
                delay(450L)
                pollServerNow()
                showToast("Movin Server running at ${_uiState.value.lanIp}:${cfg.jellyfinPort}")
            }.onFailure { exc ->
                showToast("Setup failed: ${exc.message}", isError = true)
            }
        }
    }

    fun controlService(serviceId: String, action: String) {
        val normalizedId = if (serviceId == "openssh") "ssh" else serviceId
        viewModelScope.launch {
            if (!MovinServerService.isRunningFlow.value && (action == "start" || action == "restart")) {
                MovinServerService.start(appContext)
                delay(450L)
            }
            if (action == "restart") {
                _uiState.update { state ->
                    state.copy(
                        services = state.services.map {
                            if (it.id == normalizedId) it.copy(status = ServiceStatus.RESTARTING) else it
                        },
                    )
                }
            }
            val resp = apiClient.controlService(normalizedId, action)
            resp.onSuccess { res ->
                if (action == "restart") delay(350L)
                val targetName = _uiState.value.services.firstOrNull { it.id == normalizedId }?.name ?: normalizedId
                val nextStatus = when {
                    res.status == "running" && normalizedId == "jellyfin" -> ServiceStatus.INITIALIZING
                    res.status == "running" || res.enabled == true -> ServiceStatus.RUNNING
                    else -> ServiceStatus.STOPPED
                }
                _uiState.update { state ->
                    state.copy(
                        services = state.services.map { svc ->
                            if (svc.id == normalizedId) svc.copy(status = nextStatus) else svc
                        },
                    )
                }
                if (res.ok) {
                    val label = if (nextStatus == ServiceStatus.INITIALIZING) "initializing" else res.status.ifBlank {
                        if (res.enabled == true) "running" else "stopped"
                    }
                    showToast("$targetName: $label")
                } else {
                    showToast(res.error ?: "Service action failed", isError = true)
                }
                pollServerNow()
            }.onFailure { exc ->
                _uiState.update { state ->
                    state.copy(
                        services = state.services.map {
                            if (it.id == normalizedId && it.status == ServiceStatus.RESTARTING) {
                                it.copy(status = ServiceStatus.STOPPED)
                            } else {
                                it
                            }
                        },
                    )
                }
                showToast("Daemon offline: ${exc.message}", isError = true)
            }
        }
    }

    fun onFolderTreeSelected(treeUri: Uri) {
        val resolvedPath = MovinPaths.resolveTreeUriToPath(treeUri)
        if (resolvedPath != null) {
            changeRootStoragePath(resolvedPath)
        } else {
            showToast("Could not resolve selected folder path", isError = true)
        }
    }

    fun changeRootStoragePath(newPath: String) {
        val sanitized = newPath.trim().ifEmpty { MovinPaths.DEFAULT_MEDIA_ROOT }
        viewModelScope.launch {
            preferences.setRootStoragePath(sanitized)
            val updatedCfg = withContext(Dispatchers.IO) {
                val current = configStore.readConfig(preferences.getSnapshot())
                configStore.writeConfig(current.copy(rootPath = sanitized))
            }
            apiClient.updateConfig(updatedCfg)
            pollServerNow()
            showToast("Root storage set to $sanitized")
        }
    }

    fun toggleWebDavPasswordVisibility() {
        _uiState.update { it.copy(isWebDavPasswordVisible = !it.isWebDavPasswordVisible) }
    }

    fun triggerLibraryScan(library: MediaLibrary) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                logStore.append("jellyfin", "INFO", "Rescanned ${library.name} (${library.fileCount} files).")
            }
            pollServerNow()
            showToast("Rescanned ${library.name}")
        }
    }

    fun addLibrary(name: String, isTv: Boolean) {
        val clean = name.trim().replace(Regex("[/\\\\:*?\"<>|]"), "")
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val created = withContext(Dispatchers.IO) {
                val root = File(_uiState.value.rootStoragePath)
                val target = File(root, clean)
                if (!MovinPaths.isWithinRoot(root, target)) return@withContext false
                root.mkdirs()
                target.mkdirs() || target.exists()
            }
            if (created) {
                pollServerNow()
                showToast("Created library \"$clean\"")
            } else {
                showToast("Grant storage access to create folders in ${_uiState.value.rootStoragePath}", isError = true)
            }
        }
    }

    fun removeLibrary(libraryId: String) {
        val lib = _uiState.value.libraries.firstOrNull { it.id == libraryId } ?: return
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                val root = File(_uiState.value.rootStoragePath)
                val target = File(root, lib.name)
                if (!MovinPaths.isWithinRoot(root, target) || !target.exists()) return@withContext false
                target.deleteRecursively()
            }
            if (deleted) {
                pollServerNow()
                showToast("Removed folder \"${lib.name}\"")
            } else {
                showToast("Folder \"${lib.name}\" not found or protected", isError = true)
            }
        }
    }

    fun setTerminalMode(mode: TerminalMode) {
        _uiState.update { it.copy(terminalMode = mode) }
    }

    fun setLogFilter(filter: LogFilter) {
        _uiState.update { it.copy(selectedLogFilter = filter) }
        viewModelScope.launch { pollServerNow() }
    }

    fun toggleAutoScrollLogs() {
        _uiState.update { it.copy(autoScrollLogs = !it.autoScrollLogs) }
        showToast(if (_uiState.value.autoScrollLogs) "Auto-scroll enabled" else "Auto-scroll paused")
    }

    fun updateShellInput(value: String) {
        _uiState.update { it.copy(shellInput = value) }
    }

    fun insertShellQuickKey(key: String) {
        val current = _uiState.value
        when (key) {
            "ESC" -> _uiState.update { it.copy(shellInput = "", commandHistoryIndex = -1) }
            "TAB" -> {
                viewModelScope.launch {
                    val completed = withContext(Dispatchers.IO) {
                        shellSession.completeToken(_uiState.value.shellInput)
                    }
                    _uiState.update { it.copy(shellInput = completed) }
                }
            }
            "CTRL" -> {
                val interrupted = shellSession.interruptActiveCommand()
                _uiState.update { state ->
                    val updatedHistory = if (interrupted && state.shellHistory.isNotEmpty()) {
                        val last = state.shellHistory.last()
                        state.shellHistory.dropLast(1) + last.copy(outputLines = last.outputLines + "^C")
                    } else {
                        state.shellHistory
                    }
                    state.copy(shellInput = "", isShellRunning = false, shellHistory = updatedHistory)
                }
                showToast(if (interrupted) "^C terminated active command" else "^C sent to shell")
            }
            "/" -> _uiState.update { it.copy(shellInput = it.shellInput + "/") }
            "-" -> _uiState.update { it.copy(shellInput = it.shellInput + "-") }
            "↑" -> {
                if (current.commandHistory.isNotEmpty()) {
                    val nextIdx = if (current.commandHistoryIndex < 0) {
                        current.commandHistory.lastIndex
                    } else {
                        (current.commandHistoryIndex - 1).coerceAtLeast(0)
                    }
                    _uiState.update {
                        it.copy(
                            commandHistoryIndex = nextIdx,
                            shellInput = current.commandHistory[nextIdx],
                        )
                    }
                }
            }
            "↓" -> {
                if (current.commandHistory.isNotEmpty() && current.commandHistoryIndex >= 0) {
                    val nextIdx = current.commandHistoryIndex + 1
                    if (nextIdx >= current.commandHistory.size) {
                        _uiState.update { it.copy(commandHistoryIndex = -1, shellInput = "") }
                    } else {
                        _uiState.update {
                            it.copy(
                                commandHistoryIndex = nextIdx,
                                shellInput = current.commandHistory[nextIdx],
                            )
                        }
                    }
                }
            }
        }
    }

    fun submitShellCommand() {
        val rawInput = _uiState.value.shellInput
        // Forward interactive input (e.g., for `passwd`) to an active shell process
        if (_uiState.value.isShellRunning && shellSession.hasActiveProcess()) {
            _uiState.update { it.copy(shellInput = "") }
            viewModelScope.launch(Dispatchers.IO) {
                shellSession.sendStdinLine(rawInput)
            }
            return
        }

        val raw = rawInput.trim()
        if (raw.isEmpty() || _uiState.value.isShellRunning) return

        if (raw == "clear") {
            _uiState.update {
                it.copy(shellHistory = emptyList(), shellInput = "", commandHistoryIndex = -1)
            }
            return
        }

        val entryId = nextId++
        val placeholderEntry = ShellEntry(
            id = entryId,
            command = raw,
            outputLines = emptyList(),
            isError = false,
            isAccent = false,
        )

        _uiState.update {
            it.copy(
                shellInput = "",
                isShellRunning = true,
                shellHistory = (it.shellHistory + placeholderEntry).takeLast(80),
                commandHistory = (it.commandHistory + raw).takeLast(30),
                commandHistoryIndex = -1,
            )
        }

        viewModelScope.launch {
            val result = shellSession.executeStreaming(
                rawCommand = raw,
                rootStoragePath = _uiState.value.rootStoragePath,
                onOutputLine = { line ->
                    _uiState.update { state ->
                        state.copy(
                            shellHistory = state.shellHistory.map { item ->
                                if (item.id == entryId) {
                                    item.copy(outputLines = (item.outputLines + line).takeLast(400))
                                } else {
                                    item
                                }
                            },
                        )
                    }
                },
            )
            _uiState.update { state ->
                state.copy(
                    shellHistory = state.shellHistory.map { item ->
                        if (item.id == entryId) {
                            item.copy(
                                outputLines = if (item.outputLines.isEmpty() && result.exitCode != 0) {
                                    listOf("Exited with code ${result.exitCode}")
                                } else {
                                    item.outputLines
                                },
                                isError = result.exitCode != 0,
                            )
                        } else {
                            item
                        }
                    },
                    isShellRunning = false,
                )
            }
        }
    }

    fun toggleAutoStartOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setAutoStartOnBoot(enabled)
            showToast(if (enabled) "Auto-start on boot enabled" else "Auto-start on boot disabled")
        }
    }

    fun toggleKeepWifiAwake(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setKeepWifiAwake(enabled)
            MovinServerService.updateRuntimeFlags(
                context = appContext,
                keepWifiAwake = enabled,
                mdnsEnabled = _uiState.value.mdnsDiscoveryEnabled,
            )
            showToast(if (enabled) "Wi-Fi wake-lock enabled" else "Wi-Fi wake-lock released")
        }
    }

    fun toggleMdnsDiscovery(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setMdnsEnabled(enabled)
            MovinServerService.updateRuntimeFlags(
                context = appContext,
                keepWifiAwake = _uiState.value.keepWifiAwake,
                mdnsEnabled = enabled,
            )
            showToast(if (enabled) "Broadcasting ${_uiState.value.mdnsHostname}" else "mDNS discovery stopped")
        }
    }

    fun updateCustomPorts(httpPort: Int, sshPort: Int) {
        viewModelScope.launch {
            val oldPort = currentHttpPort
            preferences.setCustomPorts(httpPort, sshPort)
            val updatedCfg = withContext(Dispatchers.IO) {
                val cfg = configStore.readConfig(preferences.getSnapshot())
                configStore.writeConfig(cfg.copy(httpPort = httpPort, sshPort = sshPort))
            }
            // Inform currently running control plane on old port before updating client port
            currentHttpPort = oldPort
            apiClient.updateConfig(updatedCfg)
            currentHttpPort = httpPort
            delay(300L)
            pollServerNow()
            showToast("Ports saved (HTTP: $httpPort, SSH: $sshPort)")
        }
    }

    suspend fun getExportableConfigJson(): String = withContext(Dispatchers.IO) {
        val diskConfig = MovinPaths.configFile(appContext)
        if (diskConfig.exists() && diskConfig.canRead()) {
            val raw = runCatching { diskConfig.readText(Charsets.UTF_8) }.getOrNull()
            if (!raw.isNullOrBlank()) return@withContext raw
        }
        val prefs = preferences.getSnapshot()
        val cfg = configStore.readConfig(prefs).copy(
            rootPath = prefs.rootStoragePath,
            httpPort = prefs.httpPort,
            sshPort = prefs.sshPort,
            webdavUsername = prefs.webDavUsername,
            webdavPassword = prefs.webDavPassword,
            apiToken = "",
        )
        configStore.serializePretty(cfg)
    }

    fun onConfigExported(success: Boolean, errorMessage: String? = null) {
        if (success) {
            logStore.append("bridge", "OK", "Exported \$HOME/movin/data/config.json via Storage Access Framework.")
            showToast("config.json exported successfully")
        } else {
            showToast(errorMessage ?: "Export cancelled", isError = errorMessage != null)
        }
    }

    private suspend fun stopAllServicesCleanly() {
        shellSession.interruptActiveCommand()
        listOf("jellyfin", "copyparty", "ssh").forEach { svcId ->
            runCatching { apiClient.toggleService(svcId, enabled = false) }
        }
        MovinServerService.stopAll(appContext)
        var waitedMs = 0L
        while (MovinServerService.isRunningFlow.value && waitedMs < 2000L) {
            delay(100L)
            waitedMs += 100L
        }
    }

    fun reinstallLinuxRuntime() {
        viewModelScope.launch {
            stopAllServicesCleanly()
            bootstrapManager.reinstallRuntimeWorkspace()
            shellSession.resetWorkingDir()
            _uiState.update {
                it.copy(
                    isServerInitialized = false,
                    isServerOnline = false,
                    isWakeLockActive = false,
                    logs = emptyList(),
                    shellHistory = emptyList(),
                    services = it.services.map { svc -> svc.copy(status = ServiceStatus.STOPPED) },
                    bootstrapSteps = bootstrapManager.progress.value.steps,
                    activeTab = MainTab.DASHBOARD,
                )
            }
            showToast("Linux runtime cleared — ready to reinstall")
        }
    }

    fun factoryReset() {
        viewModelScope.launch {
            stopAllServicesCleanly()
            bootstrapManager.wipeRuntimeWorkspace()
            preferences.clearAll()
            shellSession.resetWorkingDir()
            _uiState.update {
                MovinUiState(
                    themeMode = AppThemeMode.SYSTEM,
                    bootstrapSteps = bootstrapManager.progress.value.steps,
                    batteryExempted = bootstrapManager.isIgnoringBatteryOptimizations(),
                )
            }
            refreshLocalTelemetryFallback()
            showToast("Factory reset complete — starting fresh")
        }
    }

    fun openQrModal() {
        _uiState.update { it.copy(showQrModal = true) }
    }

    fun closeQrModal() {
        _uiState.update { it.copy(showQrModal = false) }
    }

    fun openProfileSheet() {
        _uiState.update { it.copy(showProfileSheet = true) }
    }

    fun closeProfileSheet() {
        _uiState.update { it.copy(showProfileSheet = false) }
    }

    fun showToast(message: String, isError: Boolean = false) {
        val banner = ToastBanner(id = nextId++, message = message, isError = isError)
        _uiState.update { it.copy(toast = banner) }
        toastJob?.cancel()
        toastJob = viewModelScope.launch {
            delay(2400L)
            _uiState.update { state ->
                if (state.toast?.id == banner.id) state.copy(toast = null) else state
            }
        }
    }

    private fun parseLogLevel(raw: String): LogLevel = when (raw.uppercase(Locale.US)) {
        "OK" -> LogLevel.OK
        "WARN", "WARNING" -> LogLevel.WARN
        "ERR", "ERROR" -> LogLevel.ERR
        else -> LogLevel.INFO
    }
}
