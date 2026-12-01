package com.example.backend

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import com.example.BuildConfig
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.serialization.json.Json

object MovinPaths {
    const val DEFAULT_MEDIA_ROOT = "/sdcard/moving/media"

    fun prefixDir(context: Context): File {
        val preferred = File(BuildConfig.LINUX_PREFIX)
        if (preferred.exists() || preferred.mkdirs()) return preferred
        return File(context.filesDir, "usr").apply { mkdirs() }
    }

    fun linuxHomeDir(context: Context): File {
        val preferred = File(BuildConfig.LINUX_HOME)
        if (preferred.exists() || preferred.mkdirs()) return preferred
        return File(context.filesDir, "home").apply { mkdirs() }
    }

    fun homeDir(context: Context): File = File(linuxHomeDir(context), "movin").apply { mkdirs() }
    fun dataDir(context: Context): File = File(homeDir(context), "data").apply { mkdirs() }
    fun logsDir(context: Context): File = File(homeDir(context), "logs").apply { mkdirs() }
    fun configFile(context: Context): File = File(dataDir(context), "config.json")
    fun bridgeScriptFile(context: Context): File = File(homeDir(context), "server.py")
    fun serverBinFile(context: Context): File = File(File(prefixDir(context), "bin").apply { mkdirs() }, "server")
    fun serverEnvFile(context: Context): File =
        File(File(linuxHomeDir(context), ".config/termux-server").apply { mkdirs() }, "server.env")

    /**
     * Parses `~/.config/termux-server/server.env` key=value pairs without mutating or logging secrets.
     */
    fun readServerEnv(context: Context): Map<String, String> {
        val file = serverEnvFile(context)
        if (!file.exists() || !file.canRead()) return emptyMap()
        val result = linkedMapOf<String, String>()
        runCatching {
            file.readLines(Charsets.UTF_8).forEach { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEach
                val idx = line.indexOf('=')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim()
                    val value = line.substring(idx + 1).trim().trim('"', '\'')
                    if (key.isNotEmpty()) result[key] = value
                }
            }
        }
        return result
    }

    fun resolveTreeUriToPath(uri: Uri): String? {
        val docId = runCatching {
            val segments = uri.pathSegments
            val treeIdx = segments.indexOf("tree")
            if (treeIdx >= 0 && treeIdx + 1 < segments.size) {
                Uri.decode(segments[treeIdx + 1])
            } else {
                uri.lastPathSegment?.let { Uri.decode(it) }
            }
        }.getOrNull() ?: return null

        val parts = docId.split(":", limit = 2)
        val volume = parts.firstOrNull().orEmpty()
        val relPath = parts.getOrNull(1)?.trimStart('/').orEmpty()
        return when {
            volume.equals("primary", ignoreCase = true) -> {
                val base = Environment.getExternalStorageDirectory().absolutePath
                if (relPath.isEmpty()) base else "$base/$relPath"
            }
            volume.isNotEmpty() -> {
                if (relPath.isEmpty()) "/storage/$volume" else "/storage/$volume/$relPath"
            }
            else -> null
        }
    }

    fun isWithinRoot(rootDir: File, targetFile: File): Boolean {
        return runCatching {
            val rootCanonical = rootDir.canonicalFile.path
            val targetCanonical = targetFile.canonicalFile.path
            targetCanonical == rootCanonical || targetCanonical.startsWith("$rootCanonical${File.separator}")
        }.getOrDefault(false)
    }

    /**
     * Deletes `$PREFIX` and `$HOME/movin` cleanly without immediately recreating empty directories.
     */
    fun deleteRuntimeDirectories(context: Context, includeServerEnv: Boolean) {
        val prefixTargets = listOf(
            File(BuildConfig.LINUX_PREFIX),
            File(context.filesDir, "usr"),
        ).distinctBy { it.absolutePath }
        val movinHomeTargets = listOf(
            File(File(BuildConfig.LINUX_HOME), "movin"),
            File(context.filesDir, "home/movin"),
        ).distinctBy { it.absolutePath }

        movinHomeTargets.forEach { dir ->
            if (dir.exists()) runCatching { dir.deleteRecursively() }
        }
        prefixTargets.forEach { dir ->
            if (dir.exists()) runCatching { dir.deleteRecursively() }
        }
        if (includeServerEnv) {
            listOf(
                File(File(BuildConfig.LINUX_HOME), ".config/termux-server/server.env"),
                File(context.filesDir, "home/.config/termux-server/server.env"),
            ).distinctBy { it.absolutePath }.forEach { envFile ->
                if (envFile.exists()) runCatching { envFile.delete() }
            }
        }
    }
}

class MovinConfigStore(private val context: Context) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Synchronized
    fun readConfig(fallbackPrefs: MovinStoredPrefs? = null): ConfigDto {
        val file = MovinPaths.configFile(context)
        if (file.exists()) {
            runCatching {
                return json.decodeFromString<ConfigDto>(file.readText())
            }
        }
        return ConfigDto(
            rootPath = fallbackPrefs?.rootStoragePath ?: MovinPaths.DEFAULT_MEDIA_ROOT,
            httpPort = fallbackPrefs?.httpPort ?: 8080,
            jellyfinPort = 8096,
            copypartyPort = 3923,
            sshPort = fallbackPrefs?.sshPort ?: 8022,
            webdavUsername = fallbackPrefs?.webDavUsername ?: "movin_admin",
            webdavPassword = fallbackPrefs?.webDavPassword.orEmpty(),
            apiToken = fallbackPrefs?.apiToken.orEmpty(),
            mdnsHostname = "movin.local",
        )
    }

    @Synchronized
    fun writeConfig(config: ConfigDto): ConfigDto {
        require(config.httpPort in 1..65535) { "Invalid HTTP port" }
        require(config.jellyfinPort in 1..65535) { "Invalid Jellyfin port" }
        require(config.copypartyPort in 1..65535) { "Invalid Copyparty port" }
        require(config.sshPort in 1..65535) { "Invalid SSH port" }
        val normalized = config.copy(
            rootPath = File(config.rootPath.trim().ifEmpty { MovinPaths.DEFAULT_MEDIA_ROOT }).path,
        )
        val file = MovinPaths.configFile(context)
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(ConfigDto.serializer(), normalized))
        return normalized
    }

    fun serializePretty(config: ConfigDto): String =
        json.encodeToString(ConfigDto.serializer(), config)
}

class MovinLogStore(private val context: Context) {
    private val lock = Any()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun append(serviceKey: String, level: String, message: String) {
        val normalizedKey = when (serviceKey) {
            "openssh", "ssh" -> "ssh"
            "jellyfin" -> "jellyfin"
            "copyparty" -> "copyparty"
            else -> "bridge"
        }
        val label = when (normalizedKey) {
            "jellyfin" -> "[Jellyfin]"
            "copyparty" -> "[Copyparty]"
            "ssh" -> "[SSH]"
            else -> "[Dashboard]"
        }
        val ts = synchronized(timeFormat) { timeFormat.format(Date()) }
        val line = "$ts [$level] $label ${message.replace("\n", " ").trim()}\n"
        synchronized(lock) {
            val file = File(MovinPaths.logsDir(context), "$normalizedKey.log")
            file.parentFile?.mkdirs()
            file.appendText(line)
            // Keep files bounded to avoid unbounded disk growth
            if (file.length() > 128 * 1024) {
                val tail = file.readLines().takeLast(200).joinToString("\n") + "\n"
                file.writeText(tail)
            }
        }
    }

    fun readLogs(scope: String): List<LogLineDto> {
        val files = when (scope.lowercase(Locale.US)) {
            "jellyfin" -> listOf(Triple("jellyfin.log", "jellyfin", "[Jellyfin]"))
            "copyparty" -> listOf(Triple("copyparty.log", "copyparty", "[Copyparty]"))
            "ssh", "openssh" -> listOf(Triple("ssh.log", "ssh", "[SSH]"))
            "bridge", "dashboard", "portal" -> listOf(
                Triple("portal.log", "dashboard", "[Dashboard]"),
                Triple("bridge.log", "dashboard", "[Dashboard]"),
            )
            else -> listOf(
                Triple("portal.log", "dashboard", "[Dashboard]"),
                Triple("bridge.log", "dashboard", "[Dashboard]"),
                Triple("jellyfin.log", "jellyfin", "[Jellyfin]"),
                Triple("copyparty.log", "copyparty", "[Copyparty]"),
                Triple("ssh.log", "ssh", "[SSH]"),
            )
        }
        val result = mutableListOf<LogLineDto>()
        val timePattern = Regex("""\b(\d{2}:\d{2}:\d{2})\b""")
        synchronized(lock) {
            files.forEach { (fileName, svcKey, defaultLabel) ->
                val file = File(MovinPaths.logsDir(context), fileName)
                if (!file.exists() || !file.canRead()) return@forEach
                val fallbackTs = synchronized(timeFormat) { timeFormat.format(Date(file.lastModified())) }
                runCatching {
                    file.readLines(Charsets.UTF_8)
                        .asSequence()
                        .map { it.trimEnd() }
                        .filter { it.isNotBlank() }
                        .toList()
                        .takeLast(80)
                        .forEach { raw ->
                            val structured = raw.split(" ", limit = 4)
                            if (structured.size >= 4 &&
                                structured[0].matches(Regex("""\d{2}:\d{2}:\d{2}""")) &&
                                structured[1].startsWith("[") &&
                                structured[1].endsWith("]")
                            ) {
                                result += LogLineDto(
                                    timestamp = structured[0],
                                    level = structured[1].trim('[', ']'),
                                    serviceKey = svcKey,
                                    serviceLabel = structured[2],
                                    message = structured[3],
                                )
                            } else {
                                val tsMatch = timePattern.find(raw)
                                val ts = tsMatch?.groupValues?.get(1) ?: fallbackTs
                                val inferredLevel = inferLogLevel(raw)
                                result += LogLineDto(
                                    timestamp = ts,
                                    level = inferredLevel,
                                    serviceKey = svcKey,
                                    serviceLabel = defaultLabel,
                                    message = raw.trim(),
                                )
                            }
                        }
                }
            }
        }
        return result.takeLast(160)
    }

    private fun inferLogLevel(line: String): String {
        val upper = line.uppercase(Locale.US)
        return when {
            upper.contains("[ERR]") || upper.contains("[ERROR]") || upper.contains("ERROR:") ||
                upper.contains("FATAL") || upper.contains("TRACEBACK") || upper.contains("EXCEPTION") -> "ERR"
            upper.contains("[WRN]") || upper.contains("[WARN]") || upper.contains("WARNING") -> "WARN"
            upper.contains("[OK]") || upper.contains("LISTENING") || upper.contains("RUNNING ON") ||
                upper.contains("STARTED") -> "OK"
            else -> "INFO"
        }
    }

    fun clearAll() {
        synchronized(lock) {
            MovinPaths.logsDir(context).listFiles()?.forEach { it.delete() }
        }
    }
}

object TelemetryCollector {
    private var lastCpuTotal: Long = 0L
    private var lastCpuIdle: Long = 0L

    fun getLanIpAddress(): String {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidates = mutableListOf<Pair<Int, String>>()
            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback) continue
                val priority = when {
                    ni.name.startsWith("wlan") -> 0
                    ni.name.startsWith("eth") -> 1
                    ni.name.startsWith("ap") || ni.name.startsWith("swlan") -> 2
                    else -> 3
                }
                for (addr in ni.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (!host.startsWith("127.")) {
                            candidates += priority to host
                        }
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second ?: "127.0.0.1"
        }.getOrDefault("127.0.0.1")
    }

    fun readCpuPercent(): Int {
        // Attempt 1: /proc/loadavg
        runCatching {
            val file = File("/proc/loadavg")
            if (file.canRead()) {
                val load1 = file.readText().trim().split(Regex("\\s+")).firstOrNull()?.toDoubleOrNull()
                if (load1 != null) {
                    val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
                    return ((load1 / cores) * 100.0).toInt().coerceIn(1, 100)
                }
            }
        }
        // Attempt 2: /proc/stat delta
        runCatching {
            val file = File("/proc/stat")
            if (file.canRead()) {
                val firstLine = file.useLines { it.firstOrNull() }.orEmpty()
                if (firstLine.startsWith("cpu ")) {
                    val nums = firstLine.split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
                    if (nums.size >= 4) {
                        val idle = nums[3] + (nums.getOrNull(4) ?: 0L)
                        val total = nums.sum()
                        if (lastCpuTotal > 0L && total > lastCpuTotal) {
                            val totalDiff = total - lastCpuTotal
                            val idleDiff = idle - lastCpuIdle
                            lastCpuTotal = total
                            lastCpuIdle = idle
                            return (((totalDiff - idleDiff).toDouble() / totalDiff.toDouble()) * 100.0)
                                .toInt()
                                .coerceIn(1, 100)
                        }
                        lastCpuTotal = total
                        lastCpuIdle = idle
                    }
                }
            }
        }
        // Fallback: JVM heap pressure heuristic so gauge remains responsive on strict SELinux devices
        val rt = Runtime.getRuntime()
        val used = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(1L)
        val max = rt.maxMemory().coerceAtLeast(1L)
        return ((used.toDouble() / max.toDouble()) * 35.0 + 6.0).toInt().coerceIn(5, 95)
    }

    fun readRamInfo(context: Context): Triple<Int, Int, Int> {
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                val totalMb = (mi.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(1)
                val availMb = (mi.availMem / (1024L * 1024L)).toInt().coerceAtLeast(0)
                val usedMb = (totalMb - availMb).coerceAtLeast(0)
                val pct = ((usedMb.toDouble() / totalMb.toDouble()) * 100.0).toInt().coerceIn(0, 100)
                return Triple(usedMb, totalMb, pct)
            }
        }
        return Triple(1840, 6144, 30)
    }

    fun readStorageBreakdown(rootPath: String): StorageBreakdownDto {
        val rootDir = File(rootPath)
        val statTarget = when {
            rootDir.exists() -> rootDir
            Environment.getExternalStorageDirectory().exists() -> Environment.getExternalStorageDirectory()
            else -> File("/")
        }
        val (totalBytes, freeBytes) = runCatching {
            val stat = StatFs(statTarget.absolutePath)
            stat.totalBytes to stat.availableBytes
        }.getOrDefault(0L to 0L)

        val jellyfinDir = File(rootDir, "jellyfin")
        val moviesDir = when {
            File(jellyfinDir, "movies").exists() -> File(jellyfinDir, "movies")
            File(rootDir, "movies").exists() -> File(rootDir, "movies")
            else -> File(rootDir, "Movies")
        }
        val showsDir = when {
            File(jellyfinDir, "shows").exists() -> File(jellyfinDir, "shows")
            File(rootDir, "shows").exists() -> File(rootDir, "shows")
            else -> File(rootDir, "TV Shows")
        }
        val musicDir = when {
            File(jellyfinDir, "music").exists() -> File(jellyfinDir, "music")
            File(rootDir, "music").exists() -> File(rootDir, "music")
            else -> File(rootDir, "Music")
        }
        val sharesStats = computeDirStats(File(rootDir, "shares"))
        val downloadsStats = computeDirStats(File(rootDir, "downloads"))
        val backupsFallback = computeDirStats(File(rootDir, "Backups"))
        val combinedSharesDownloadsBytes =
            sharesStats.first + downloadsStats.first + if (sharesStats.first == 0L && downloadsStats.first == 0L) backupsFallback.first else 0L

        val moviesStats = computeDirStats(moviesDir)
        val tvStats = computeDirStats(showsDir)
        val musicStats = computeDirStats(musicDir)

        val libraries = mutableListOf(
            LibraryInfoDto(
                id = "movies",
                name = "Movies",
                sizeBytes = moviesStats.first,
                fileCount = moviesStats.second,
                isTv = false,
            ),
            LibraryInfoDto(
                id = "tv_shows",
                name = "TV Shows",
                sizeBytes = tvStats.first,
                fileCount = tvStats.second,
                isTv = true,
            ),
        )

        val reserved = setOf("Movies", "TV Shows", "Music", "Backups", "jellyfin", "movies", "shows", "music")
        if (rootDir.exists() && rootDir.isDirectory) {
            rootDir.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") && it.name !in reserved }
                ?.sortedBy { it.name.lowercase(Locale.US) }
                ?.forEach { extraDir ->
                    val stats = computeDirStats(extraDir)
                    libraries += LibraryInfoDto(
                        id = extraDir.name.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_"),
                        name = extraDir.name.replaceFirstChar { it.uppercaseChar() },
                        sizeBytes = stats.first,
                        fileCount = stats.second,
                        isTv = extraDir.name.contains("tv", ignoreCase = true) ||
                            extraDir.name.contains("series", ignoreCase = true) ||
                            extraDir.name.contains("show", ignoreCase = true),
                    )
                }
        }

        return StorageBreakdownDto(
            rootPath = rootPath,
            totalBytes = totalBytes,
            freeBytes = freeBytes,
            moviesBytes = moviesStats.first,
            tvShowsBytes = tvStats.first,
            musicBytes = musicStats.first,
            backupsBytes = combinedSharesDownloadsBytes,
            libraries = libraries,
        )
    }

    private fun computeDirStats(dir: File): Pair<Long, Int> {
        if (!dir.exists() || !dir.isDirectory) return 0L to 0
        var totalSize = 0L
        var fileCount = 0
        runCatching {
            dir.walkTopDown().maxDepth(6).forEach { f ->
                if (f.isFile) {
                    totalSize += f.length()
                    fileCount++
                }
            }
        }
        return totalSize to fileCount
    }

    fun getCurrentSystemUser(): String {
        val uid = android.os.Process.myUid()
        val appId = uid % 100000
        return if (appId >= 10000) "u0_a${appId - 10000}" else "u0_a123"
    }

    fun readUptimeString(): String {
        val totalSec = android.os.SystemClock.elapsedRealtime() / 1000L
        val days = totalSec / 86400L
        val hours = (totalSec % 86400L) / 3600L
        val mins = (totalSec % 3600L) / 60L
        return when {
            days > 0 -> "${days}d ${hours}h"
            hours > 0 -> "${hours}h ${mins}m"
            else -> "${mins}m"
        }
    }

    fun checkJellyfinReady(port: Int): Boolean {
        if (port !in 1..65535) return false
        return runCatching {
            val conn = java.net.URL("http://127.0.0.1:$port/System/Info/Public").openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 350
            conn.readTimeout = 350
            conn.requestMethod = "GET"
            try {
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }
}
