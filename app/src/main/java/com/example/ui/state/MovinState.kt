package com.example.ui.state

import java.util.Locale

enum class AppThemeMode {
    SYSTEM,
    APPLE_LIGHT,
    OLED_DARK,
}

enum class MainTab {
    DASHBOARD,
    STORAGE,
    TERMINAL,
    SETTINGS,
}

enum class BootstrapStepStatus {
    DONE,
    PENDING_ACTION,
    QUEUED,
}

enum class BootstrapStepIcon {
    CHECK,
    STORAGE,
    BATTERY,
}

data class BootstrapStep(
    val id: String,
    val title: String,
    val subtitle: String,
    val status: BootstrapStepStatus,
    val icon: BootstrapStepIcon,
)

enum class ServiceStatus {
    RUNNING,
    INITIALIZING,
    STOPPED,
    RESTARTING,
}

enum class ServiceKind {
    JELLYFIN,
    COPYPARTY,
    OPENSSH,
}

data class ServerService(
    val id: String,
    val kind: ServiceKind,
    val name: String,
    val port: Int,
    val status: ServiceStatus,
    val primaryActionLabel: String? = null,
    val sshCommand: String? = null,
)

enum class StorageCategory {
    MOVIES,
    TV_SHOWS,
    MUSIC,
    BACKUPS,
    FREE,
}

data class StorageSegment(
    val category: StorageCategory,
    val label: String,
    val sizeBytes: Long,
) {
    val formattedSize: String
        get() = formatBytesShort(sizeBytes)
}

data class MediaLibrary(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val fileCount: Int,
    val isTv: Boolean,
    val lastScanned: String = "Synced",
) {
    val formattedSize: String
        get() = formatBytesShort(sizeBytes)
}

enum class TerminalMode {
    LOGS,
    SHELL,
}

enum class LogFilter(val label: String, val serviceKey: String?) {
    ALL("All", null),
    JELLYFIN("Jellyfin", "jellyfin"),
    COPYPARTY("Copyparty", "copyparty"),
    SSH("SSH", "ssh"),
    DASHBOARD("Dashboard", "dashboard"),
}

enum class LogLevel(val tag: String) {
    INFO("[INFO]"),
    OK("[OK]"),
    WARN("[WARN]"),
    ERR("[ERR]"),
}

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val level: LogLevel,
    val serviceKey: String,
    val serviceLabel: String,
    val message: String,
)

data class ShellEntry(
    val id: Long,
    val command: String,
    val outputLines: List<String>,
    val isError: Boolean = false,
    val isAccent: Boolean = false,
)

data class ToastBanner(
    val id: Long,
    val message: String,
    val isError: Boolean = false,
)

data class MovinUiState(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val activeTab: MainTab = MainTab.DASHBOARD,
    val isServerInitialized: Boolean = false,
    val isServerOnline: Boolean = false,
    val isWakeLockActive: Boolean = false,
    val isBootstrapRunning: Boolean = false,
    val bootstrapProgressOverride: Int? = null,
    val bootstrapStatusMessage: String? = null,
    val lanIp: String = "127.0.0.1",
    val sshUser: String = "u0_a123",
    val serverVersion: String = "v2.4.1",
    val runtimeVersion: String = "Movin runtime v2.4.0-stable",
    val cpuLoadPercent: Int = 0,
    val ramLoadPercent: Int = 0,
    val ramLabel: String = "0 / 0 GB",
    val uptimeStr: String = "0m",
    val freeSpaceBytes: Long = 0L,
    val totalSpaceBytes: Long = 1L,
    val bootstrapSteps: List<BootstrapStep> = defaultBootstrapSteps(),
    val services: List<ServerService> = defaultServices(),
    val rootStoragePath: String = "/sdcard/moving/media",
    val storageSegments: List<StorageSegment> = defaultStorageSegments(),
    val webDavUrl: String = "http://127.0.0.1:3923/dav",
    val webDavUsername: String = "movin_admin",
    val webDavPassword: String = "",
    val isWebDavPasswordVisible: Boolean = false,
    val libraries: List<MediaLibrary> = defaultLibraries(),
    val terminalMode: TerminalMode = TerminalMode.LOGS,
    val selectedLogFilter: LogFilter = LogFilter.ALL,
    val autoScrollLogs: Boolean = true,
    val logs: List<LogEntry> = emptyList(),
    val shellHistory: List<ShellEntry> = emptyList(),
    val commandHistory: List<String> = listOf("server status", "server info", "ps aux", "df -h"),
    val commandHistoryIndex: Int = -1,
    val shellInput: String = "",
    val isShellRunning: Boolean = false,
    val autoStartOnBoot: Boolean = true,
    val keepWifiAwake: Boolean = true,
    val batteryExempted: Boolean = false,
    val mdnsDiscoveryEnabled: Boolean = true,
    val mdnsHostname: String = "movin.local",
    val customHttpPort: Int = 8080,
    val customSshPort: Int = 8022,
    val showQrModal: Boolean = false,
    val showProfileSheet: Boolean = false,
    val toast: ToastBanner? = null,
) {
    val completedBootstrapCount: Int
        get() = bootstrapSteps.count { it.status == BootstrapStepStatus.DONE }

    val bootstrapProgressPercent: Int
        get() = bootstrapProgressOverride ?: when {
            completedBootstrapCount >= bootstrapSteps.size -> 100
            completedBootstrapCount == 4 -> 90
            else -> 75
        }

    val runningServicesCount: Int
        get() = services.count { it.status == ServiceStatus.RUNNING || it.status == ServiceStatus.INITIALIZING }

    val usedSpaceBytes: Long
        get() = (totalSpaceBytes - freeSpaceBytes).coerceAtLeast(0L)

    val freeSpaceCompactLabel: String
        get() {
            val gb = freeSpaceBytes / (1024.0 * 1024.0 * 1024.0)
            return if (gb >= 1.0) "${gb.toInt()}G" else "${(freeSpaceBytes / (1024L * 1024L)).toInt()}M"
        }

    val usedSpaceFormatted: String
        get() = formatBytesShort(usedSpaceBytes)

    val totalSpaceFormatted: String
        get() = formatBytesShort(totalSpaceBytes)

    val capacityPercent: Float
        get() = if (totalSpaceBytes <= 0L) 0f else (usedSpaceBytes.toFloat() / totalSpaceBytes.toFloat()) * 100f

    val freeSpaceFraction: Float
        get() = if (totalSpaceBytes <= 0L) 0f else (freeSpaceBytes.toFloat() / totalSpaceBytes.toFloat()).coerceIn(0f, 1f)

    val adminDashboardUrl: String
        get() = "http://$lanIp:$customHttpPort"

    val qrTargetUrl: String
        get() = adminDashboardUrl

    val filteredLogs: List<LogEntry>
        get() = if (selectedLogFilter == LogFilter.ALL) {
            logs
        } else {
            logs.filter { it.serviceKey == selectedLogFilter.serviceKey }
        }
}

fun formatBytesShort(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    val gb = safe / (1024.0 * 1024.0 * 1024.0)
    val mb = safe / (1024.0 * 1024.0)
    return when {
        gb >= 10.0 -> String.format(Locale.US, "%.0f GB", gb)
        gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.0f MB", mb)
        safe > 0L -> String.format(Locale.US, "%.0f KB", (safe / 1024.0).coerceAtLeast(1.0))
        else -> "0 MB"
    }
}

fun defaultBootstrapSteps(): List<BootstrapStep> = listOf(
    BootstrapStep(
        id = "linux_runtime",
        title = "Extracting Linux runtime",
        subtitle = "arm64-v8a • movin_bridge.py ready",
        status = BootstrapStepStatus.DONE,
        icon = BootstrapStepIcon.CHECK,
    ),
    BootstrapStep(
        id = "jellyfin_ffmpeg",
        title = "Installing Jellyfin & FFmpeg",
        subtitle = "Media Hub :8096 • Stream ready",
        status = BootstrapStepStatus.DONE,
        icon = BootstrapStepIcon.CHECK,
    ),
    BootstrapStep(
        id = "copyparty_ssh",
        title = "Installing Copyparty & OpenSSH",
        subtitle = "Port 3923 / 8022 • Secured",
        status = BootstrapStepStatus.DONE,
        icon = BootstrapStepIcon.CHECK,
    ),
    BootstrapStep(
        id = "storage_access",
        title = "Granting Storage Access",
        subtitle = "/sdcard/moving/media • Pending tap",
        status = BootstrapStepStatus.PENDING_ACTION,
        icon = BootstrapStepIcon.STORAGE,
    ),
    BootstrapStep(
        id = "battery_opt",
        title = "Disabling Battery Optimization",
        subtitle = "Tap to exempt daemon",
        status = BootstrapStepStatus.QUEUED,
        icon = BootstrapStepIcon.BATTERY,
    ),
)

fun defaultServices(
    sshPort: Int = 8022,
    lanIp: String = "127.0.0.1",
    sshUser: String = "u0_a123",
    running: Boolean = false,
): List<ServerService> {
    val st = if (running) ServiceStatus.RUNNING else ServiceStatus.STOPPED
    return listOf(
        ServerService(
            id = "jellyfin",
            kind = ServiceKind.JELLYFIN,
            name = "Jellyfin Media Server",
            port = 8096,
            status = st,
            primaryActionLabel = "Open Web UI",
        ),
        ServerService(
            id = "copyparty",
            kind = ServiceKind.COPYPARTY,
            name = "Copyparty File Hub",
            port = 3923,
            status = st,
            primaryActionLabel = "Open Files",
        ),
        ServerService(
            id = "ssh",
            kind = ServiceKind.OPENSSH,
            name = "OpenSSH Server",
            port = sshPort,
            status = st,
            sshCommand = "ssh $sshUser@$lanIp -p $sshPort",
        ),
    )
}

fun defaultStorageSegments(): List<StorageSegment> = listOf(
    StorageSegment(StorageCategory.MOVIES, "Movies", 0L),
    StorageSegment(StorageCategory.TV_SHOWS, "TV Shows", 0L),
    StorageSegment(StorageCategory.MUSIC, "Music", 0L),
    StorageSegment(StorageCategory.BACKUPS, "Shares", 0L),
    StorageSegment(StorageCategory.FREE, "Free", 0L),
)

fun defaultLibraries(): List<MediaLibrary> = listOf(
    MediaLibrary(id = "movies", name = "Movies", sizeBytes = 0L, fileCount = 0, isTv = false),
    MediaLibrary(id = "tv_shows", name = "TV Shows", sizeBytes = 0L, fileCount = 0, isTv = true),
)
