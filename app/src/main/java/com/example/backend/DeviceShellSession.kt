package com.example.backend

import android.content.Context
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ShellCommandResult(
    val outputLines: List<String>,
    val exitCode: Int,
    val workingDir: String,
)

/**
 * Executes real Linux commands inside `$PREFIX/bin/bash` (falling back to `/system/bin/sh` only
 * if bash is not yet installed) rooted in `$HOME/movin` with the full Termux & .NET environment.
 * Streams stdout/stderr live and forwards interactive stdin (e.g., for `passwd`) while running.
 */
class DeviceShellSession(private val context: Context) {
    private var currentDir: File = MovinPaths.homeDir(context)

    @Volatile
    private var activeProcess: Process? = null

    @Volatile
    private var activeStdin: BufferedWriter? = null

    fun currentWorkingDir(): String = currentDir.absolutePath

    fun resetWorkingDir() {
        currentDir = MovinPaths.homeDir(context)
    }

    fun hasActiveProcess(): Boolean = activeProcess?.isAlive == true

    fun sendStdinLine(input: String): Boolean {
        val writer = activeStdin ?: return false
        return runCatching {
            writer.write(input)
            writer.newLine()
            writer.flush()
            true
        }.getOrDefault(false)
    }

    fun interruptActiveCommand(): Boolean {
        val proc = activeProcess ?: return false
        return runCatching {
            runCatching { activeStdin?.close() }
            activeStdin = null
            proc.destroy()
            if (proc.isAlive) {
                proc.destroyForcibly()
            }
            activeProcess = null
            true
        }.getOrDefault(false)
    }

    /**
     * Completes the last whitespace-delimited path or command token in [currentInput] using
     * real entries in [currentDir] or `$PREFIX/bin`.
     */
    fun completeToken(currentInput: String): String {
        val prefix = currentInput.substringBeforeLast(" ", missingDelimiterValue = "")
        val token = currentInput.substringAfterLast(" ")
        if (token.isEmpty()) return "$currentInput    "

        val searchDir: File
        val filePrefix: String
        val pathBase: String
        if (token.contains('/')) {
            val dirPart = token.substringBeforeLast('/')
            filePrefix = token.substringAfterLast('/')
            pathBase = "$dirPart/"
            searchDir = when {
                dirPart.isEmpty() -> File("/")
                dirPart.startsWith("/") -> File(dirPart)
                else -> File(currentDir, dirPart)
            }
        } else {
            filePrefix = token
            pathBase = ""
            searchDir = currentDir
        }

        val candidates = mutableListOf<String>()
        searchDir.listFiles()
            ?.filter { it.name.startsWith(filePrefix) }
            ?.sortedBy { it.name }
            ?.forEach { f ->
                candidates += pathBase + f.name + if (f.isDirectory) "/" else ""
            }

        if (candidates.isEmpty() && !token.contains('/') && prefix.isEmpty()) {
            val binDir = File(MovinPaths.prefixDir(context), "bin")
            binDir.listFiles()
                ?.filter { it.name.startsWith(filePrefix) }
                ?.sortedBy { it.name }
                ?.forEach { candidates += it.name }
        }

        val match = candidates.firstOrNull() ?: return "$currentInput    "
        return if (prefix.isEmpty() && !currentInput.contains(' ')) {
            match
        } else {
            "$prefix $match"
        }
    }

    suspend fun executeStreaming(
        rawCommand: String,
        rootStoragePath: String,
        onOutputLine: (String) -> Unit,
    ): ShellCommandResult = withContext(Dispatchers.IO) {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) {
            return@withContext ShellCommandResult(emptyList(), 0, currentDir.absolutePath)
        }

        // Persist working directory changes cleanly across sequential commands
        if (trimmed == "cd" || trimmed.startsWith("cd ")) {
            val targetArg = trimmed.removePrefix("cd").trim()
            val nextDir = when {
                targetArg.isEmpty() || targetArg == "~" -> MovinPaths.linuxHomeDir(context)
                targetArg.startsWith("~/") -> File(MovinPaths.linuxHomeDir(context), targetArg.removePrefix("~/"))
                targetArg.startsWith("/") -> File(targetArg)
                else -> File(currentDir, targetArg).canonicalFile
            }
            return@withContext if (nextDir.exists() && nextDir.isDirectory) {
                currentDir = nextDir
                ShellCommandResult(emptyList(), 0, currentDir.absolutePath)
            } else {
                val err = "bash: cd: $targetArg: No such file or directory"
                onOutputLine(err)
                ShellCommandResult(listOf(err), 1, currentDir.absolutePath)
            }
        }

        runCatching {
            val prefixDir = MovinPaths.prefixDir(context)
            val linuxHome = MovinPaths.linuxHomeDir(context)
            val movinHome = MovinPaths.homeDir(context)
            val tmpDir = File(prefixDir, "tmp").apply { mkdirs() }
            val dotnetDir = File(prefixDir, "lib/dotnet")
            val termuxBash = File(prefixDir, "bin/bash")
            val shellBinary = if (termuxBash.exists() && termuxBash.canExecute()) {
                termuxBash.absolutePath
            } else {
                "/system/bin/sh"
            }

            val workDir = if (currentDir.exists() && currentDir.isDirectory) currentDir else movinHome
            val useEmbeddedBash = termuxBash.exists() && termuxBash.canExecute()
            val command = if (useEmbeddedBash) {
                EmbeddedLinuxRuntime.buildProotCommand(
                    context,
                    listOf("${EmbeddedLinuxRuntime.TERMUX_PREFIX}/bin/bash", "--login", "-c", trimmed),
                    workDir = EmbeddedLinuxRuntime.TERMUX_HOME + "/movin",
                )
            } else {
                listOf("/system/bin/sh", "-c", trimmed)
            }
            val pb = ProcessBuilder(command).apply {
                directory(workDir)
                redirectErrorStream(true)
                EmbeddedLinuxRuntime.applyEnvironment(context, this)
                environment()["MOVIN_HOME"] = movinHome.absolutePath
                environment()["MOVIN_ROOT"] = rootStoragePath
            }

            val proc = pb.start()
            activeProcess = proc
            activeStdin = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))

            val outputLines = mutableListOf<String>()
            val lineBuf = StringBuilder()
            val reader = InputStreamReader(proc.inputStream, Charsets.UTF_8)
            val charBuf = CharArray(512)

            fun emitBufferedLine() {
                if (lineBuf.isNotEmpty()) {
                    val line = lineBuf.toString()
                    lineBuf.setLength(0)
                    outputLines += line
                    onOutputLine(line)
                }
            }

            runCatching {
                while (true) {
                    val read = reader.read(charBuf)
                    if (read == -1) break
                    for (i in 0 until read) {
                        val ch = charBuf[i]
                        if (ch == '\n') {
                            emitBufferedLine()
                        } else if (ch != '\r') {
                            lineBuf.append(ch)
                        }
                    }
                    // Flush interactive prompts (e.g., "New password: ") immediately without waiting for newline
                    if (lineBuf.isNotEmpty() && !reader.ready()) {
                        val pending = lineBuf.toString()
                        if (pending.endsWith(":") || pending.endsWith(": ") ||
                            pending.endsWith("? ") || pending.endsWith("> ")
                        ) {
                            emitBufferedLine()
                        }
                    }
                    if (outputLines.size >= 400) break
                }
                emitBufferedLine()
            }

            val finished = proc.waitFor(60, TimeUnit.SECONDS)
            val code = if (finished) {
                proc.exitValue()
            } else {
                proc.destroyForcibly()
                val timeoutMsg = "[Command timed out after 60s — terminated]"
                outputLines += timeoutMsg
                onOutputLine(timeoutMsg)
                124
            }
            runCatching { activeStdin?.close() }
            activeStdin = null
            activeProcess = null

            ShellCommandResult(
                outputLines = outputLines,
                exitCode = code,
                workingDir = currentDir.absolutePath,
            )
        }.getOrElse { exc ->
            runCatching { activeStdin?.close() }
            activeStdin = null
            activeProcess = null
            val err = "shell error: ${exc.message ?: "Unable to execute command"}"
            onOutputLine(err)
            ShellCommandResult(
                outputLines = listOf(err),
                exitCode = 1,
                workingDir = currentDir.absolutePath,
            )
        }
    }
}
