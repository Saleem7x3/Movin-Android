package com.example.backend

import android.content.Context
import java.io.BufferedInputStream
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * Fallback localhost-only JSON control plane on 127.0.0.1:<httpPort>.
 * Yields automatically when Movin-main's Python/Flask `server.py` is running on that port.
 * Emits the exact same JSON schema as Movin-main's `server.py` and probes real service ports
 * (including Jellyfin `/System/Info/Public` readiness).
 */
class MovinControlPlaneServer(
    private val context: Context,
    private val scope: CoroutineScope,
    private val configStore: MovinConfigStore,
    private val logStore: MovinLogStore,
    private val wakeLockActiveProvider: () -> Boolean,
    private val onConfigChanged: (ConfigDto) -> Unit,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var boundPort: Int = 8080
        private set

    @Volatile
    var isRunning: Boolean = false
        private set

    fun start(port: Int): Boolean {
        if (isRunning && boundPort == port) return true
        stop()
        if (isLocalPortListening(port)) {
            boundPort = port
            isRunning = false
            logStore.append("bridge", "OK", "Detected Movin-main server.py on 127.0.0.1:$port.")
            return true
        }
        return runCatching {
            val sock = ServerSocket(port, 32, InetAddress.getByName("127.0.0.1")).apply {
                reuseAddress = true
            }
            serverSocket = sock
            boundPort = port
            isRunning = true
            logStore.append("bridge", "OK", "Movin status control plane listening on 127.0.0.1:$port.")
            acceptJob = scope.launch(Dispatchers.IO) {
                while (isActive && isRunning && !sock.isClosed) {
                    val client = runCatching { sock.accept() }.getOrNull() ?: break
                    launch(Dispatchers.IO) { handleClient(client) }
                }
            }
            true
        }.getOrElse { exc ->
            isRunning = false
            logStore.append("bridge", "ERR", "Control plane failed to bind port $port: ${exc.message}")
            false
        }
    }

    fun stop() {
        isRunning = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            sock.soTimeout = 10_000
            val input = BufferedInputStream(sock.getInputStream())
            val req = parseHttpRequest(input) ?: return
            val out = sock.getOutputStream()
            val cfg = configStore.readConfig()

            if (cfg.apiToken.isNotEmpty()) {
                val provided = req.headers["x-movin-token"].orEmpty()
                if (!MessageDigest.isEqual(provided.toByteArray(), cfg.apiToken.toByteArray())) {
                    writeJson(out, 401, """{"ok":false,"error":"Unauthorized"}""")
                    return
                }
            }

            val path = req.path.substringBefore("?").trimEnd('/')
            when {
                req.method.equals("GET", ignoreCase = true) && path == "/api/status" -> {
                    val status = buildStatusPayload(cfg)
                    writeJson(out, 200, json.encodeToString(StatusResponse.serializer(), status))
                }
                req.method.equals("GET", ignoreCase = true) && path.startsWith("/api/logs/") -> {
                    val filter = path.substringAfterLast('/')
                    val logs = LogsResponse(logs = logStore.readLogs(filter))
                    writeJson(out, 200, json.encodeToString(LogsResponse.serializer(), logs))
                }
                req.method.equals("GET", ignoreCase = true) && path == "/api/config" -> {
                    writeJson(out, 200, json.encodeToString(ConfigDto.serializer(), cfg))
                }
                req.method.equals("POST", ignoreCase = true) && path == "/api/config" -> {
                    val bodyBytes = readBodyBytes(input, req.headers["content-length"]?.toIntOrNull() ?: 0)
                    runCatching {
                        val incoming = json.decodeFromString<ConfigDto>(String(bodyBytes))
                        val merged = incoming.copy(
                            apiToken = incoming.apiToken.ifEmpty { cfg.apiToken },
                            webdavPassword = incoming.webdavPassword.ifEmpty { cfg.webdavPassword },
                        )
                        val saved = configStore.writeConfig(merged)
                        onConfigChanged(saved)
                        logStore.append("bridge", "INFO", "Configuration updated (HTTP:${saved.httpPort} SSH:${saved.sshPort}).")
                        writeJson(out, 200, json.encodeToString(ConfigDto.serializer(), saved))
                    }.onFailure { exc ->
                        writeJson(out, 400, json.encodeToString(ActionResponse.serializer(), ActionResponse(ok = false, error = exc.message)))
                    }
                }
                req.method.equals("POST", ignoreCase = true) &&
                    path.startsWith("/api/service/") &&
                    path.endsWith("/toggle") -> {
                    val serviceName = path.removePrefix("/api/service/").removeSuffix("/toggle")
                    val port = when (serviceName) {
                        "jellyfin" -> cfg.jellyfinPort
                        "copyparty" -> cfg.copypartyPort
                        "ssh", "openssh" -> cfg.sshPort
                        else -> -1
                    }
                    val running = port > 0 && isLocalPortListening(port)
                    val resp = ActionResponse(
                        ok = false,
                        service = serviceName,
                        enabled = running,
                        status = if (running) "running" else "stopped",
                        error = "Embedded Movin server.py is starting; retry in a moment",
                    )
                    writeJson(out, 503, json.encodeToString(ActionResponse.serializer(), resp))
                }
                else -> {
                    writeJson(out, 404, """{"ok":false,"error":"Not found"}""")
                }
            }
        }
    }

    private fun buildStatusPayload(cfg: ConfigDto): StatusResponse {
        val lanIp = TelemetryCollector.getLanIpAddress()
        val sshUser = TelemetryCollector.getCurrentSystemUser()
        val (ramUsed, ramTotal, ramPct) = TelemetryCollector.readRamInfo(context)
        val storage = TelemetryCollector.readStorageBreakdown(cfg.rootPath)
        val prefixBin = File(MovinPaths.prefixDir(context), "bin")
        val envMap = MovinPaths.readServerEnv(context)

        val jellyfinRunning = isLocalPortListening(cfg.jellyfinPort)
        val jellyfinReady = jellyfinRunning && TelemetryCollector.checkJellyfinReady(cfg.jellyfinPort)
        val copypartyRunning = isLocalPortListening(cfg.copypartyPort)
        val sshRunning = isLocalPortListening(cfg.sshPort)

        val baseDir = cfg.rootPath.ifBlank { MovinPaths.DEFAULT_MEDIA_ROOT }
        val sharePath = envMap["COPYPARTY_SHARE"]?.ifBlank { baseDir } ?: baseDir
        val copypartyUser = envMap["SERVER_USER"]?.ifBlank { cfg.webdavUsername } ?: cfg.webdavUsername

        return StatusResponse(
            system = SystemStatusDto(
                cpuPercent = TelemetryCollector.readCpuPercent().toDouble(),
                memUsedMb = ramUsed.toDouble(),
                memTotalMb = ramTotal.toDouble(),
                memPercent = ramPct.toDouble(),
                diskFreeGb = storage.freeBytes / (1024.0 * 1024.0 * 1024.0),
                diskTotalGb = storage.totalBytes / (1024.0 * 1024.0 * 1024.0),
                uptimeStr = TelemetryCollector.readUptimeString(),
            ),
            media = MediaPathsDto(
                baseDir = baseDir,
                jellyfin = "$baseDir/jellyfin",
                shares = "$baseDir/shares",
                downloads = "$baseDir/downloads",
            ),
            services = ServicesStatusDto(
                jellyfin = JellyfinServiceDto(
                    running = jellyfinRunning,
                    ready = jellyfinReady,
                    installed = File(prefixBin, "jellyfin").exists(),
                    port = cfg.jellyfinPort,
                    url = "http://$lanIp:${cfg.jellyfinPort}",
                ),
                copyparty = CopypartyServiceDto(
                    running = copypartyRunning,
                    installed = File(prefixBin, "python3").exists(),
                    port = cfg.copypartyPort,
                    user = copypartyUser,
                    sharePath = sharePath,
                    url = "http://$lanIp:${cfg.copypartyPort}",
                ),
                ssh = SshServiceDto(
                    running = sshRunning,
                    installed = File(prefixBin, "sshd").exists(),
                    port = cfg.sshPort,
                    command = "ssh $sshUser@$lanIp -p ${cfg.sshPort}",
                ),
            ),
            online = true,
            wakeLock = wakeLockActiveProvider(),
            lanIp = lanIp,
        )
    }

    private fun isLocalPortListening(port: Int): Boolean {
        if (port !in 1..65535) return false
        return runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", port), 150)
            }
            true
        }.getOrDefault(false)
    }

    private fun readBodyBytes(input: BufferedInputStream, length: Int): ByteArray {
        val capped = length.coerceIn(0, 64 * 1024)
        if (capped == 0) return ByteArray(0)
        val out = ByteArray(capped)
        var offset = 0
        while (offset < capped) {
            val read = input.read(out, offset, capped - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == capped) out else out.copyOf(offset)
    }

    private fun writeJson(out: java.io.OutputStream, code: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val reason = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            503 -> "Service Unavailable"
            else -> "Not Found"
        }
        val header = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }
}

internal data class ParsedHttpRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
)

internal fun parseHttpRequest(input: BufferedInputStream): ParsedHttpRequest? {
    val lines = mutableListOf<String>()
    val lineBuf = StringBuilder()
    var prev = -1
    while (true) {
        val b = input.read()
        if (b == -1) return null
        if (prev == '\r'.code && b == '\n'.code) {
            if (lineBuf.isNotEmpty() && lineBuf.last() == '\r') {
                lineBuf.deleteCharAt(lineBuf.lastIndex)
            }
            val line = lineBuf.toString()
            lineBuf.setLength(0)
            if (line.isEmpty()) break
            lines += line
            if (lines.size > 64) break
        } else {
            lineBuf.append(b.toChar())
            if (lineBuf.length > 8192) return null
        }
        prev = b
    }
    val reqLine = lines.firstOrNull() ?: return null
    val parts = reqLine.split(" ")
    if (parts.size < 2) return null
    val headers = mutableMapOf<String, String>()
    for (i in 1 until lines.size) {
        val idx = lines[i].indexOf(':')
        if (idx > 0) {
            headers[lines[i].substring(0, idx).trim().lowercase(Locale.US)] =
                lines[i].substring(idx + 1).trim()
        }
    }
    return ParsedHttpRequest(method = parts[0], path = parts[1], headers = headers)
}
