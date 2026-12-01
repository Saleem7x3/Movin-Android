package com.example.backend

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Persistent foreground daemon supervising the Movin-main Python/Flask `server.py` backend
 * inside the Termux Linux environment, holding CPU WakeLock and Wi-Fi Lock, advertising
 * `_http._tcp` (`movin`) over NsdManager mDNS, and orchestrating graceful SQLite-safe shutdown
 * of Jellyfin, Copyparty, and OpenSSH before stopping `server.py`.
 */
class MovinServerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private lateinit var preferences: MovinPreferences
    private lateinit var configStore: MovinConfigStore
    private lateinit var logStore: MovinLogStore
    private lateinit var controlPlane: MovinControlPlaneServer
    private lateinit var mdnsManager: MdnsDiscoveryManager

    @Volatile
    private var serverProcess: Process? = null
    private var processWatchJob: Job? = null

    @Volatile
    private var isStopping: Boolean = false

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        preferences = MovinPreferences(applicationContext)
        configStore = MovinConfigStore(applicationContext)
        logStore = MovinLogStore(applicationContext)
        mdnsManager = MdnsDiscoveryManager(applicationContext, logStore)

        controlPlane = MovinControlPlaneServer(
            context = applicationContext,
            scope = serviceScope,
            configStore = configStore,
            logStore = logStore,
            wakeLockActiveProvider = { wakeLock?.isHeld == true },
            onConfigChanged = { updated ->
                serviceScope.launch {
                    if (serverProcess?.isAlive != true && controlPlane.boundPort != updated.httpPort) {
                        controlPlane.start(updated.httpPort)
                    }
                    val prefs = preferences.getSnapshot()
                    syncMdns(prefs.mdnsEnabled, updated.httpPort)
                    updateNotification(updated)
                }
            },
        )

        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP, ACTION_STOP_ALL -> {
                serviceScope.launch {
                    gracefulShutdownAndStopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_UPDATE_LOCKS -> {
                val keepWifi = intent.getBooleanExtra(EXTRA_KEEP_WIFI_AWAKE, true)
                val mdnsEnabled = intent.getBooleanExtra(EXTRA_MDNS_ENABLED, true)
                serviceScope.launch {
                    syncWifiLock(keepWifi)
                    syncMdns(mdnsEnabled, configStore.readConfig().httpPort)
                }
                return START_STICKY
            }
        }

        isStopping = false
        val initialNotification = buildNotification("Starting Movin Server…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        serviceScope.launch {
            val prefs = preferences.ensureGeneratedCredentials()
            val cfg = configStore.writeConfig(
                configStore.readConfig(prefs).copy(
                    rootPath = prefs.rootStoragePath,
                    httpPort = prefs.httpPort,
                    sshPort = prefs.sshPort,
                    webdavUsername = prefs.webDavUsername,
                    webdavPassword = prefs.webDavPassword,
                    apiToken = prefs.apiToken,
                ),
            )
            acquireWakeLock()
            syncWifiLock(prefs.keepWifiAwake)

            val pythonStarted = startPythonServer(cfg)
            if (!pythonStarted) {
                // Keep localhost status API responsive when Termux python3 isn't installed yet
                controlPlane.start(cfg.httpPort)
            }

            syncMdns(prefs.mdnsEnabled, cfg.httpPort)
            _isRunningFlow.value = true
            updateNotification(cfg)
        }

        return START_STICKY
    }

    /**
     * Builds the exact Linux and .NET environment required so Jellyfin, FFmpeg, Copyparty,
     * OpenSSH, and Movin's Flask `server.py` run reliably on Android.
     */
    private fun configureLinuxAndDotnetEnvironment(pb: ProcessBuilder) {
        val prefixDir = MovinPaths.prefixDir(applicationContext)
        val prefix = prefixDir.absolutePath
        val home = MovinPaths.linuxHomeDir(applicationContext).absolutePath
        val tmpDir = File(prefixDir, "tmp").apply { mkdirs() }.absolutePath
        val dotnetRootDir = File(prefixDir, "lib/dotnet")

        val pathEntries = buildList {
            add("$prefix/bin")
            if (dotnetRootDir.exists() && dotnetRootDir.isDirectory) {
                add(dotnetRootDir.absolutePath)
            }
            add("/system/bin")
            add("/system/xbin")
        }

        val env = pb.environment()
        env["PREFIX"] = prefix
        env["HOME"] = home
        env["TMPDIR"] = tmpDir
        env["PATH"] = pathEntries.joinToString(":")
        env["LD_LIBRARY_PATH"] = "$prefix/lib"
        if (dotnetRootDir.exists() && dotnetRootDir.isDirectory) {
            env["DOTNET_ROOT"] = dotnetRootDir.absolutePath
        }
        env["DOTNET_GCHeapHardLimit"] = "500000000"
        // Explicitly remove globalization invariant flag so real Jellyfin runs with full ICU
        env.remove("DOTNET_SYSTEM_GLOBALIZATION_INVARIANT")
    }

    private fun startPythonServer(cfg: ConfigDto): Boolean {
        if (serverProcess?.isAlive == true) return true

        val prefixDir = MovinPaths.prefixDir(applicationContext)
        val pythonBin = File(prefixDir, "bin/python3")
        val movinHome = MovinPaths.homeDir(applicationContext)
        val serverScript = File(movinHome, "server.py")
        val portalLogFile = File(MovinPaths.logsDir(applicationContext), "portal.log")
        portalLogFile.parentFile?.mkdirs()

        if (!pythonBin.exists() || !pythonBin.canExecute() || !serverScript.exists()) {
            logStore.append(
                "bridge",
                "INFO",
                "Termux python3 or server.py not ready at ${pythonBin.absolutePath}; monitoring external/fallback control plane on :${cfg.httpPort}.",
            )
            return false
        }

        // Release fallback socket so python3 server.py can bind 0.0.0.0:<httpPort>
        controlPlane.stop()

        return runCatching {
            val pb = ProcessBuilder(pythonBin.absolutePath, serverScript.absolutePath).apply {
                directory(movinHome)
                redirectErrorStream(true)
                redirectOutput(ProcessBuilder.Redirect.appendTo(portalLogFile))
            }
            configureLinuxAndDotnetEnvironment(pb)

            val proc = pb.start()
            serverProcess = proc
            logStore.append(
                "bridge",
                "OK",
                "Started python3 ${serverScript.absolutePath} (logs -> ${portalLogFile.absolutePath}, portal :${cfg.httpPort}).",
            )

            processWatchJob?.cancel()
            processWatchJob = serviceScope.launch {
                val exitCode = runCatching { proc.waitFor() }.getOrDefault(-1)
                if (!isStopping) {
                    logStore.append(
                        "bridge",
                        "WARN",
                        "server.py exited with code $exitCode — enabling fallback control plane.",
                    )
                    if (serverProcess === proc) {
                        serverProcess = null
                    }
                    controlPlane.start(configStore.readConfig().httpPort)
                }
            }
            true
        }.getOrElse { exc ->
            logStore.append("bridge", "ERR", "Failed to start python3 server.py: ${exc.message}")
            serverProcess = null
            false
        }
    }

    /**
     * Gracefully halts Jellyfin, Copyparty, and OpenSSH via `/api/service/<id>/toggle`
     * (`{"enabled": false}`) and `server.sh stop` before terminating `server.py` so Jellyfin's
     * SQLite database closes cleanly without corruption.
     */
    private suspend fun gracefullyStopManagedServices(cfg: ConfigDto) = withContext(Dispatchers.IO) {
        val apiClient = MovinApiClient(
            portProvider = { cfg.httpPort },
            tokenProvider = { cfg.apiToken },
        )

        // 1. Request graceful stop via Flask control plane API (Jellyfin first for SQLite flush)
        listOf("jellyfin", "copyparty", "ssh").forEach { serviceId ->
            runCatching {
                apiClient.toggleService(serviceId, enabled = false)
            }
        }

        // 2. Also invoke server CLI / server.sh stop as a belt-and-suspenders graceful stop
        val serverBin = MovinPaths.serverBinFile(applicationContext)
        val serverSh = File(MovinPaths.homeDir(applicationContext), "server.sh")
        val stopScript = when {
            serverBin.exists() && serverBin.canExecute() -> serverBin
            serverSh.exists() && serverSh.canExecute() -> serverSh
            else -> null
        }
        if (stopScript != null) {
            runCatching {
                val pb = ProcessBuilder(stopScript.absolutePath, "stop", "all").apply {
                    directory(MovinPaths.homeDir(applicationContext))
                    redirectErrorStream(true)
                }
                configureLinuxAndDotnetEnvironment(pb)
                val stopProc = pb.start()
                stopProc.waitFor(4, TimeUnit.SECONDS)
                if (stopProc.isAlive) stopProc.destroy()
            }
        }

        delay(400L)
    }

    private fun stopPythonServerProcess() {
        processWatchJob?.cancel()
        processWatchJob = null
        val proc = serverProcess ?: return
        serverProcess = null
        runCatching {
            if (proc.isAlive) {
                proc.destroy() // SIGTERM
                if (!proc.waitFor(3, TimeUnit.SECONDS)) {
                    proc.destroyForcibly()
                }
            }
        }
    }

    private suspend fun gracefulShutdownAndStopSelf() {
        if (isStopping) return
        isStopping = true
        logStore.append("bridge", "WARN", "Stop All requested — gracefully stopping Jellyfin, Copyparty, OpenSSH, and server.py.")
        _isRunningFlow.value = false

        val cfg = configStore.readConfig()
        gracefullyStopManagedServices(cfg)
        stopPythonServerProcess()
        mdnsManager.unregister()
        controlPlane.stop()
        releaseLocks()

        withContext(Dispatchers.Main) {
            ServiceCompat.stopForeground(this@MovinServerService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        if (!isStopping) {
            isStopping = true
            _isRunningFlow.value = false
            runCatching {
                runBlocking(Dispatchers.IO) {
                    gracefullyStopManagedServices(configStore.readConfig())
                }
            }
            stopPythonServerProcess()
            mdnsManager.unregister()
            controlPlane.stop()
            releaseLocks()
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MovinServer::DaemonWakeLock").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    private fun syncWifiLock(enabled: Boolean) {
        if (enabled) {
            if (wifiLock?.isHeld == true) return
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            @Suppress("DEPRECATION")
            val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm.createWifiLock(lockMode, "MovinServer::WifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
            logStore.append("bridge", "INFO", "Wi-Fi Wake-Lock acquired.")
        } else {
            runCatching {
                if (wifiLock?.isHeld == true) {
                    wifiLock?.release()
                    logStore.append("bridge", "INFO", "Wi-Fi Wake-Lock released.")
                }
            }
            wifiLock = null
        }
    }

    private fun syncMdns(enabled: Boolean, port: Int) {
        if (enabled) {
            mdnsManager.register(port)
        } else {
            mdnsManager.unregister()
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Movin Server Daemon",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Persistent status notification for Movin home-server services"
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(cfg: ConfigDto) {
        val lanIp = TelemetryCollector.getLanIpAddress()
        val text = "Portal http://$lanIp:${cfg.httpPort} • Media :${cfg.jellyfinPort} • Files :${cfg.copypartyPort}"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, MovinServerService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Movin Server Running")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop All", stopPending)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "movin_server_channel"
        const val NOTIFICATION_ID = 2401
        const val ACTION_START = "com.example.movin.ACTION_START"
        const val ACTION_STOP = "com.example.movin.ACTION_STOP"
        const val ACTION_STOP_ALL = "com.example.movin.ACTION_STOP_ALL"
        const val ACTION_UPDATE_LOCKS = "com.example.movin.ACTION_UPDATE_LOCKS"
        const val EXTRA_KEEP_WIFI_AWAKE = "extra_keep_wifi_awake"
        const val EXTRA_MDNS_ENABLED = "extra_mdns_enabled"

        private val _isRunningFlow = MutableStateFlow(false)
        val isRunningFlow: StateFlow<Boolean> = _isRunningFlow.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, MovinServerService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopAll(context: Context) {
            if (!_isRunningFlow.value) return
            val intent = Intent(context, MovinServerService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }

        fun updateRuntimeFlags(context: Context, keepWifiAwake: Boolean, mdnsEnabled: Boolean) {
            if (!_isRunningFlow.value) return
            val intent = Intent(context, MovinServerService::class.java).apply {
                action = ACTION_UPDATE_LOCKS
                putExtra(EXTRA_KEEP_WIFI_AWAKE, keepWifiAwake)
                putExtra(EXTRA_MDNS_ENABLED, mdnsEnabled)
            }
            runCatching { context.startService(intent) }
        }
    }
}
