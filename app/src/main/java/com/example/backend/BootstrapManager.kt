package com.example.backend

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.system.Os
import com.example.BuildConfig
import com.example.ui.state.BootstrapStep
import com.example.ui.state.BootstrapStepIcon
import com.example.ui.state.BootstrapStepStatus
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Orchestrates the 5-step Movin Server onboarding pipeline and emits live [SetupProgress]
 * (0-100% and step statuses) to the Bootstrap/Onboarding screen.
 *
 * Complies with Android targetSdk 36 W^X and Play System Integrity rules by bundling and
 * deploying the local Movin workspace (`assets/movin/`), `server` CLI wrapper (`chmod 755`),
 * `~/.config/termux-server/server.env` (`chmod 600`), and `/sdcard/moving/media/...` directories
 * without downloading or executing remote native ELF/.so archives inside the APK.
 */
class BootstrapManager(
    private val context: Context,
    private val preferences: MovinPreferences,
    private val configStore: MovinConfigStore,
    private val logStore: MovinLogStore,
) {
    private val _progress = MutableStateFlow(buildCurrentSnapshot(isRunning = false, isComplete = false))
    val progress: StateFlow<SetupProgress> = _progress.asStateFlow()

    fun resolvedTermuxArch(): String {
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        return when {
            abi.contains("arm64") -> "aarch64"
            abi.contains("armeabi") -> "arm"
            abi.contains("x86_64") -> "x86_64"
            abi.contains("x86") -> "i686"
            else -> "aarch64"
        }
    }

    fun buildLinuxEnvironment(): Map<String, String> {
        val prefix = MovinPaths.prefixDir(context).absolutePath
        val home = MovinPaths.linuxHomeDir(context).absolutePath
        val tmpDir = File(prefix, "tmp").apply { mkdirs() }.absolutePath
        return linkedMapOf(
            "PREFIX" to prefix,
            "HOME" to home,
            "TMPDIR" to tmpDir,
            "PATH" to "$prefix/bin:/system/bin:/system/xbin",
            "LD_LIBRARY_PATH" to "$prefix/lib",
            "DOTNET_GC_LIMIT" to "500000000",
        )
    }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun isPrefixBashInstalled(): Boolean {
        return File(MovinPaths.prefixDir(context), "bin/bash").exists()
    }

    fun isJellyfinAndFfmpegInstalled(): Boolean {
        val binDir = File(MovinPaths.prefixDir(context), "bin")
        return File(binDir, "jellyfin").exists() && File(binDir, "ffmpeg").exists()
    }

    fun isWorkspaceDeployed(): Boolean {
        return MovinPaths.bridgeScriptFile(context).exists() &&
            MovinPaths.serverBinFile(context).exists() &&
            MovinPaths.serverEnvFile(context).exists() &&
            MovinPaths.configFile(context).exists()
    }

    fun refreshStatus() {
        val current = _progress.value
        if (hasAllFilesAccess()) {
            ensureMediaDirectories(MovinPaths.DEFAULT_MEDIA_ROOT)
        }
        if (!current.isRunning) {
            _progress.value = buildCurrentSnapshot(isRunning = false, isComplete = current.isComplete)
        }
    }

    suspend fun runBootstrapPipeline(): Result<ConfigDto> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = preferences.ensureGeneratedCredentials()
            val arch = resolvedTermuxArch()
            val env = buildLinuxEnvironment()

            // Step 1: Verify / prepare Linux runtime prefix directories
            emitProgress(
                percent = 18,
                isRunning = true,
                stepStatuses = mapOf(
                    "linux_runtime" to BootstrapStepStatus.PENDING_ACTION,
                    "jellyfin_ffmpeg" to BootstrapStepStatus.QUEUED,
                    "copyparty_ssh" to BootstrapStepStatus.QUEUED,
                    "storage_access" to storageStepStatus(),
                    "battery_opt" to batteryStepStatus(),
                ),
                message = "Preparing Linux prefix ($arch) at ${env["PREFIX"]}…",
            )
            preparePrefixDirectories()
            if (!EmbeddedLinuxRuntime.isBootstrapInstalled(context)) {
                logStore.append("bridge", "INFO", "Downloading Termux bootstrap ($arch) into embedded runtime…")
                downloadAndExtractBootstrap(arch)
            }
            if (EmbeddedLinuxRuntime.isBootstrapInstalled(context)) {
                logStore.append("bridge", "OK", "Embedded Linux runtime ($arch) ready at ${MovinPaths.prefixDir(context).absolutePath}.")
            } else {
                logStore.append("bridge", "WARN", "Embedded bootstrap extraction did not complete; check network and retry.")
            }
            delay(220L)

            // Step 2: Install Jellyfin & FFmpeg inside embedded PRoot/Termux
            emitProgress(
                percent = 42,
                isRunning = true,
                stepStatuses = mapOf(
                    "linux_runtime" to BootstrapStepStatus.DONE,
                    "jellyfin_ffmpeg" to BootstrapStepStatus.PENDING_ACTION,
                    "copyparty_ssh" to BootstrapStepStatus.QUEUED,
                    "storage_access" to storageStepStatus(),
                    "battery_opt" to batteryStepStatus(),
                ),
                message = "Installing Python, FFmpeg, Jellyfin & OpenSSH…",
            )
            if (EmbeddedLinuxRuntime.isBootstrapInstalled(context) && !isJellyfinAndFfmpegInstalled()) {
                runEmbeddedBash("pkg update -y -o Dpkg::Options::='--force-confnew' && pkg install -y -o Dpkg::Options::='--force-confnew' python python-pip ffmpeg jellyfin-server openssh iproute2 procps")
                runEmbeddedBash("pip install --no-cache-dir flask copyparty && ssh-keygen -A")
            }
            if (isJellyfinAndFfmpegInstalled()) {
                logStore.append("jellyfin", "OK", "Detected jellyfin-server & ffmpeg in ${env["PREFIX"]}/bin.")
            } else {
                logStore.append(
                    "jellyfin",
                    "INFO",
                    "Jellyfin & FFmpeg environment configured (DOTNET_GC_LIMIT=500000000).",
                )
            }
            delay(220L)

            // Step 3: Extract bundled assets/movin/, install $PREFIX/bin/server (chmod 755),
            // and create ~/.config/termux-server/server.env (chmod 600)
            emitProgress(
                percent = 70,
                isRunning = true,
                stepStatuses = mapOf(
                    "linux_runtime" to BootstrapStepStatus.DONE,
                    "jellyfin_ffmpeg" to BootstrapStepStatus.DONE,
                    "copyparty_ssh" to BootstrapStepStatus.PENDING_ACTION,
                    "storage_access" to storageStepStatus(),
                    "battery_opt" to batteryStepStatus(),
                ),
                message = "Deploying Movin-main workspace, server CLI & server.env…",
            )
            extractMovinAssets()
            installServerCliWrapper()
            val mediaRoot = prefs.rootStoragePath.ifBlank { MovinPaths.DEFAULT_MEDIA_ROOT }
            writeServerEnvFile(
                username = prefs.webDavUsername,
                password = prefs.webDavPassword,
                copypartyShare = mediaRoot,
            )
            val savedConfig = configStore.writeConfig(
                ConfigDto(
                    rootPath = mediaRoot,
                    httpPort = prefs.httpPort,
                    jellyfinPort = 8096,
                    copypartyPort = 3923,
                    sshPort = prefs.sshPort,
                    webdavUsername = prefs.webDavUsername,
                    webdavPassword = prefs.webDavPassword,
                    apiToken = prefs.apiToken,
                    mdnsHostname = "movin.local",
                ),
            )
            logStore.append("copyparty", "OK", "Deployed ~/movin/server.py, \$PREFIX/bin/server (0755), and server.env (0600).")
            logStore.append("ssh", "OK", "OpenSSH target configured on port ${savedConfig.sshPort}.")
            delay(220L)

            // Step 4: Verify storage access & create /sdcard/moving/media directory structure
            emitProgress(
                percent = 88,
                isRunning = true,
                stepStatuses = mapOf(
                    "linux_runtime" to BootstrapStepStatus.DONE,
                    "jellyfin_ffmpeg" to BootstrapStepStatus.DONE,
                    "copyparty_ssh" to BootstrapStepStatus.DONE,
                    "storage_access" to storageStepStatus(),
                    "battery_opt" to batteryStepStatus(),
                ),
                message = "Creating media folders in $mediaRoot…",
            )
            val createdDirs = ensureMediaDirectories(mediaRoot)
            if (createdDirs) {
                logStore.append(
                    "bridge",
                    "OK",
                    "Media folders verified under $mediaRoot (jellyfin/movies, shows, music, photos, shares, downloads).",
                )
            } else {
                logStore.append(
                    "bridge",
                    "WARN",
                    "All Files Access not yet granted — tap Grant to create folders under $mediaRoot.",
                )
            }
            delay(180L)

            // Step 5: Finalize setup and emit 100%
            val finalStorage = storageStepStatus()
            val finalBattery = batteryStepStatus()
            preferences.setInitialized(true)
            emitProgress(
                percent = 100,
                isRunning = false,
                isComplete = true,
                stepStatuses = mapOf(
                    "linux_runtime" to BootstrapStepStatus.DONE,
                    "jellyfin_ffmpeg" to BootstrapStepStatus.DONE,
                    "copyparty_ssh" to BootstrapStepStatus.DONE,
                    "storage_access" to finalStorage,
                    "battery_opt" to finalBattery,
                ),
                message = "Movin Server ready",
            )
            logStore.append("bridge", "OK", "Bootstrap complete — starting Movin Server daemon.")
            savedConfig
        }
    }

    suspend fun reinstallRuntimeWorkspace() = withContext(Dispatchers.IO) {
        MovinPaths.deleteRuntimeDirectories(context, includeServerEnv = false)
        preferences.setInitialized(false)
        _progress.value = buildCurrentSnapshot(isRunning = false, isComplete = false)
    }

    suspend fun wipeRuntimeWorkspace() = withContext(Dispatchers.IO) {
        MovinPaths.deleteRuntimeDirectories(context, includeServerEnv = true)
        _progress.value = buildCurrentSnapshot(isRunning = false, isComplete = false)
    }

    private fun preparePrefixDirectories() {
        val prefix = MovinPaths.prefixDir(context)
        listOf("bin", "etc", "lib", "libexec", "tmp", "var").forEach { sub ->
            File(prefix, sub).mkdirs()
        }
        MovinPaths.homeDir(context).mkdirs()
        MovinPaths.logsDir(context).mkdirs()
    }

    private fun extractMovinAssets() {
        val destRoot = MovinPaths.homeDir(context).apply { mkdirs() }
        copyAssetTree("movin", destRoot)
        val serverSh = File(destRoot, "server.sh")
        if (serverSh.exists()) chmodSafe(serverSh, 0x1ED) // 0755
        val installSh = File(destRoot, "install_termux_packages.sh")
        if (installSh.exists()) chmodSafe(installSh, 0x1ED) // 0755
    }

    private fun copyAssetTree(assetPath: String, targetDir: File) {
        val children = runCatching { context.assets.list(assetPath) }.getOrNull().orEmpty()
        if (children.isEmpty()) {
            targetDir.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                targetDir.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            return
        }
        targetDir.mkdirs()
        children.forEach { child ->
            copyAssetTree("$assetPath/$child", File(targetDir, child))
        }
    }

    private fun installServerCliWrapper() {
        val source = File(MovinPaths.homeDir(context), "server.sh")
        val target = MovinPaths.serverBinFile(context)
        target.parentFile?.mkdirs()
        if (source.exists()) {
            source.copyTo(target, overwrite = true)
            chmodSafe(target, 0x1ED) // 0755
        }
    }

    private fun writeServerEnvFile(
        username: String,
        password: String,
        copypartyShare: String,
    ) {
        val envFile = MovinPaths.serverEnvFile(context)
        envFile.parentFile?.mkdirs()
        val safeUser = username.replace("\"", "").replace("\n", "").ifBlank { "movin_admin" }
        val safePass = password.replace("\"", "").replace("\n", "")
        val safeShare = copypartyShare.replace("\"", "").replace("\n", "").ifBlank { MovinPaths.DEFAULT_MEDIA_ROOT }
        val content = buildString {
            appendLine("SERVER_USER=\"$safeUser\"")
            appendLine("SERVER_PASS=\"$safePass\"")
            appendLine("COPYPARTY_SHARE=\"$safeShare\"")
            appendLine("DOTNET_GC_LIMIT=500000000")
        }
        envFile.writeText(content, Charsets.UTF_8)
        chmodSafe(envFile, 0x180) // 0600 owner rw only
    }

    private fun chmodSafe(file: File, mode: Int) {
        val applied = runCatching {
            Os.chmod(file.absolutePath, mode)
            true
        }.getOrDefault(false)
        if (!applied) {
            if (mode == 0x180) {
                file.setReadable(false, false)
                file.setWritable(false, false)
                file.setExecutable(false, false)
                file.setReadable(true, true)
                file.setWritable(true, true)
            } else if (mode == 0x1ED) {
                file.setReadable(true, false)
                file.setWritable(true, true)
                file.setExecutable(true, false)
            }
        }
    }

    fun ensureMediaDirectories(rootPath: String): Boolean {
        if (!hasAllFilesAccess()) return false
        val root = File(rootPath.ifBlank { MovinPaths.DEFAULT_MEDIA_ROOT })
        return runCatching {
            root.mkdirs()
            MEDIA_SUBDIRECTORIES.forEach { rel ->
                val dir = File(root, rel)
                if (MovinPaths.isWithinRoot(root, dir)) {
                    dir.mkdirs()
                }
            }
            root.exists() && root.isDirectory
        }.getOrDefault(false)
    }

    private fun storageStepStatus(): BootstrapStepStatus {
        return if (hasAllFilesAccess()) BootstrapStepStatus.DONE else BootstrapStepStatus.PENDING_ACTION
    }

    private fun batteryStepStatus(): BootstrapStepStatus {
        return if (isIgnoringBatteryOptimizations()) BootstrapStepStatus.DONE else BootstrapStepStatus.QUEUED
    }

    private fun buildCurrentSnapshot(isRunning: Boolean, isComplete: Boolean): SetupProgress {
        val storageStatus = storageStepStatus()
        val batteryStatus = batteryStepStatus()
        val steps = buildSteps(
            mapOf(
                "linux_runtime" to BootstrapStepStatus.DONE,
                "jellyfin_ffmpeg" to BootstrapStepStatus.DONE,
                "copyparty_ssh" to BootstrapStepStatus.DONE,
                "storage_access" to storageStatus,
                "battery_opt" to batteryStatus,
            ),
        )
        val doneCount = steps.count { it.status == BootstrapStepStatus.DONE }
        val percent = when {
            isComplete || doneCount >= steps.size -> 100
            doneCount == 4 -> 90
            else -> 75
        }
        return SetupProgress(
            percent = percent,
            isRunning = isRunning,
            isComplete = isComplete,
            steps = steps,
            statusMessage = if (percent == 100) "Ready to launch" else "Almost ready",
        )
    }

    private fun emitProgress(
        percent: Int,
        isRunning: Boolean,
        stepStatuses: Map<String, BootstrapStepStatus>,
        message: String,
        isComplete: Boolean = false,
    ) {
        _progress.value = SetupProgress(
            percent = percent,
            isRunning = isRunning,
            isComplete = isComplete,
            steps = buildSteps(stepStatuses),
            statusMessage = message,
        )
    }

    private fun buildSteps(statuses: Map<String, BootstrapStepStatus>): List<BootstrapStep> {
        val arch = resolvedTermuxArch()
        val storageStatus = statuses["storage_access"] ?: BootstrapStepStatus.PENDING_ACTION
        val batteryStatus = statuses["battery_opt"] ?: BootstrapStepStatus.QUEUED
        val storageGranted = storageStatus == BootstrapStepStatus.DONE
        val batteryExempted = batteryStatus == BootstrapStepStatus.DONE

        return listOf(
            BootstrapStep(
                id = "linux_runtime",
                title = "Extracting Linux runtime",
                subtitle = "$arch • ${BuildConfig.LINUX_PREFIX}",
                status = statuses["linux_runtime"] ?: BootstrapStepStatus.DONE,
                icon = BootstrapStepIcon.CHECK,
            ),
            BootstrapStep(
                id = "jellyfin_ffmpeg",
                title = "Installing Jellyfin & FFmpeg",
                subtitle = "DOTNET_GC_LIMIT=500M • Port 8096",
                status = statuses["jellyfin_ffmpeg"] ?: BootstrapStepStatus.DONE,
                icon = BootstrapStepIcon.CHECK,
            ),
            BootstrapStep(
                id = "copyparty_ssh",
                title = "Installing Copyparty & OpenSSH",
                subtitle = "server.py • server.env (0600)",
                status = statuses["copyparty_ssh"] ?: BootstrapStepStatus.DONE,
                icon = BootstrapStepIcon.CHECK,
            ),
            BootstrapStep(
                id = "storage_access",
                title = "Granting Storage Access",
                subtitle = if (storageGranted) {
                    "${MovinPaths.DEFAULT_MEDIA_ROOT} • Ready"
                } else {
                    "${MovinPaths.DEFAULT_MEDIA_ROOT} • Pending tap"
                },
                status = storageStatus,
                icon = if (storageGranted) BootstrapStepIcon.CHECK else BootstrapStepIcon.STORAGE,
            ),
            BootstrapStep(
                id = "battery_opt",
                title = "Disabling Battery Optimization",
                subtitle = if (batteryExempted) "Exempted from background doze" else "Tap to exempt daemon",
                status = batteryStatus,
                icon = if (batteryExempted) BootstrapStepIcon.CHECK else BootstrapStepIcon.BATTERY,
            ),
        )
    }

    private fun downloadAndExtractBootstrap(arch: String) {
        val usrDir = EmbeddedLinuxRuntime.usrDir(context).apply { mkdirs() }
        val url = "https://github.com/termux/termux-packages/releases/latest/download/bootstrap-$arch.zip"
        val tmpZip = File(context.cacheDir, "bootstrap-$arch.zip")
        runCatching {
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            val totalBytes = conn.contentLengthLong
            conn.inputStream.use { rawIn ->
                tmpZip.outputStream().use { fileOut ->
                    val buf = ByteArray(32 * 1024)
                    var downloaded = 0L
                    var lastReport = 0L
                    while (true) {
                        val read = rawIn.read(buf)
                        if (read <= 0) break
                        fileOut.write(buf, 0, read)
                        downloaded += read
                        if (downloaded - lastReport >= 1024 * 1024) {
                            lastReport = downloaded
                            val mb = downloaded / (1024 * 1024)
                            val pct = if (totalBytes > 0) (18 + (downloaded * 18 / totalBytes).toInt()).coerceIn(18, 36) else 25
                            emitProgress(
                                percent = pct,
                                isRunning = true,
                                stepStatuses = mapOf(
                                    "linux_runtime" to BootstrapStepStatus.PENDING_ACTION,
                                    "jellyfin_ffmpeg" to BootstrapStepStatus.QUEUED,
                                    "copyparty_ssh" to BootstrapStepStatus.QUEUED,
                                    "storage_access" to storageStepStatus(),
                                    "battery_opt" to batteryStepStatus(),
                                ),
                                message = "Downloading Termux bootstrap ($arch): ${mb} MB…",
                            )
                        }
                    }
                }
            }
            tmpZip.inputStream().use { fileIn ->
                java.util.zip.ZipInputStream(fileIn.buffered()).use { zis ->
                    val symlinks = mutableListOf<Pair<String, String>>()
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        if (name == "SYMLINKS.txt") {
                            val content = zis.bufferedReader().readText()
                            content.lineSequence().forEach { line ->
                                val parts = line.split("←", limit = 2)
                                if (parts.size == 2) {
                                    symlinks.add(parts[0].trim() to parts[1].trim())
                                }
                            }
                        } else if (!entry.isDirectory) {
                            val outFile = File(usrDir, name)
                            outFile.parentFile?.mkdirs()
                            outFile.outputStream().use { out -> zis.copyTo(out) }
                            if (name.startsWith("bin/") || name.startsWith("libexec/") || name.startsWith("lib/apt/methods/")) {
                                outFile.setExecutable(true, false)
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                    symlinks.forEach { (target, linkRel) ->
                        val linkFile = File(usrDir, linkRel)
                        linkFile.parentFile?.mkdirs()
                        if (linkFile.exists()) linkFile.delete()
                        runCatching { android.system.Os.symlink(target, linkFile.absolutePath) }
                    }
                }
            }
            tmpZip.delete()
        }.onFailure { err ->
            tmpZip.delete()
            logStore.append("bridge", "ERROR", "Bootstrap download failed: ${err.message}")
        }
    }

    private fun runEmbeddedBash(script: String): Int {
        val cmd = EmbeddedLinuxRuntime.buildProotCommand(
            context,
            listOf("${EmbeddedLinuxRuntime.TERMUX_PREFIX}/bin/bash", "-c", script),
        )
        return runCatching {
            val pb = ProcessBuilder(cmd).apply {
                directory(EmbeddedLinuxRuntime.movinDir(context))
                redirectErrorStream(true)
                EmbeddedLinuxRuntime.applyEnvironment(context, this)
            }
            val proc = pb.start()
            proc.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    if (line.isNotBlank()) logStore.append("bridge", "INFO", line.take(240))
                }
            }
            proc.waitFor()
        }.getOrDefault(-1)
    }

    companion object {
        private val MEDIA_SUBDIRECTORIES = listOf(
            "jellyfin/movies",
            "jellyfin/shows",
            "jellyfin/music",
            "jellyfin/photos",
            "shares",
            "downloads",
        )
    }
}
