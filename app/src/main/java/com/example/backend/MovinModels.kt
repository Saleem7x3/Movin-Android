package com.example.backend

import com.example.ui.state.BootstrapStep
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Matches Movin-main's exact `GET /api/status` JSON schema:
 * {
 *   "system": { cpu_percent, mem_used_mb, mem_total_mb, mem_percent, disk_free_gb, disk_total_gb, uptime_str },
 *   "media": { base_dir, jellyfin, shares, downloads },
 *   "services": {
 *     "jellyfin": { running, ready, installed, port, url },
 *     "copyparty": { running, installed, port, user, share_path, url },
 *     "ssh": { running, installed, port, command }
 *   }
 * }
 */
@Serializable
data class StatusResponse(
    val system: SystemStatusDto = SystemStatusDto(),
    val media: MediaPathsDto = MediaPathsDto(),
    val services: ServicesStatusDto = ServicesStatusDto(),
    val online: Boolean = true,
    @SerialName("wake_lock") val wakeLock: Boolean = true,
    @SerialName("lan_ip") val lanIp: String? = null,
)

@Serializable
data class SystemStatusDto(
    @SerialName("cpu_percent") val cpuPercent: Double = 0.0,
    @SerialName("mem_used_mb") val memUsedMb: Double = 0.0,
    @SerialName("mem_total_mb") val memTotalMb: Double = 1.0,
    @SerialName("mem_percent") val memPercent: Double = 0.0,
    @SerialName("disk_free_gb") val diskFreeGb: Double = 0.0,
    @SerialName("disk_total_gb") val diskTotalGb: Double = 0.0,
    @SerialName("uptime_str") val uptimeStr: String = "0m",
)

@Serializable
data class MediaPathsDto(
    @SerialName("base_dir") val baseDir: String = "/sdcard/moving/media",
    val jellyfin: String = "/sdcard/moving/media/jellyfin",
    val shares: String = "/sdcard/moving/media/shares",
    val downloads: String = "/sdcard/moving/media/downloads",
)

@Serializable
data class ServicesStatusDto(
    val jellyfin: JellyfinServiceDto = JellyfinServiceDto(),
    val copyparty: CopypartyServiceDto = CopypartyServiceDto(),
    val ssh: SshServiceDto = SshServiceDto(),
)

@Serializable
data class JellyfinServiceDto(
    val running: Boolean = false,
    val ready: Boolean = false,
    val installed: Boolean = false,
    val port: Int = 8096,
    val url: String = "",
)

@Serializable
data class CopypartyServiceDto(
    val running: Boolean = false,
    val installed: Boolean = false,
    val port: Int = 3923,
    val user: String = "movin_admin",
    @SerialName("share_path") val sharePath: String = "/sdcard/moving/media",
    val url: String = "",
)

@Serializable
data class SshServiceDto(
    val running: Boolean = false,
    val installed: Boolean = false,
    val port: Int = 8022,
    val command: String = "",
)

@Serializable
data class ToggleServiceRequest(
    val enabled: Boolean,
)

@Serializable
data class StorageBreakdownDto(
    @SerialName("root_path") val rootPath: String = "/sdcard/moving/media",
    @SerialName("total_bytes") val totalBytes: Long = 0L,
    @SerialName("free_bytes") val freeBytes: Long = 0L,
    @SerialName("movies_bytes") val moviesBytes: Long = 0L,
    @SerialName("tv_shows_bytes") val tvShowsBytes: Long = 0L,
    @SerialName("music_bytes") val musicBytes: Long = 0L,
    @SerialName("backups_bytes") val backupsBytes: Long = 0L,
    val libraries: List<LibraryInfoDto> = emptyList(),
)

@Serializable
data class LibraryInfoDto(
    val id: String,
    val name: String,
    @SerialName("size_bytes") val sizeBytes: Long = 0L,
    @SerialName("file_count") val fileCount: Int = 0,
    @SerialName("is_tv") val isTv: Boolean = false,
)

@Serializable
data class LogsResponse(
    val logs: List<LogLineDto> = emptyList(),
)

@Serializable
data class LogLineDto(
    val timestamp: String,
    val level: String,
    @SerialName("service_key") val serviceKey: String,
    @SerialName("service_label") val serviceLabel: String,
    val message: String,
)

@Serializable
data class ConfigDto(
    @SerialName("root_path") val rootPath: String = "/sdcard/moving/media",
    @SerialName("http_port") val httpPort: Int = 8080,
    @SerialName("jellyfin_port") val jellyfinPort: Int = 8096,
    @SerialName("copyparty_port") val copypartyPort: Int = 3923,
    @SerialName("ssh_port") val sshPort: Int = 8022,
    @SerialName("webdav_username") val webdavUsername: String = "movin_admin",
    @SerialName("webdav_password") val webdavPassword: String = "",
    @SerialName("api_token") val apiToken: String = "",
    @SerialName("mdns_hostname") val mdnsHostname: String = "movin.local",
)

@Serializable
data class ActionResponse(
    val ok: Boolean = false,
    val service: String = "",
    val enabled: Boolean? = null,
    val status: String = "",
    val error: String? = null,
)

data class SetupProgress(
    val percent: Int,
    val isRunning: Boolean,
    val isComplete: Boolean,
    val steps: List<BootstrapStep>,
    val statusMessage: String,
)
