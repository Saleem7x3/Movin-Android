package com.example.backend

import android.content.Context
import java.io.File

/**
 * Centralizes paths, PRoot bind-mounting, and Termux environment variables
 * for Movin's embedded self-contained Linux runtime inside [Context.getFilesDir].
 */
object EmbeddedLinuxRuntime {

    const val TERMUX_PREFIX = "/data/data/com.termux/files/usr"
    const val TERMUX_HOME = "/data/data/com.termux/files/home"

    fun usrDir(context: Context): File = File(context.filesDir, "usr")

    fun homeDir(context: Context): File = File(context.filesDir, "home")

    fun movinDir(context: Context): File = File(homeDir(context), "movin")

    fun tmpDir(context: Context): File = File(usrDir(context), "tmp").apply { mkdirs() }

    fun prootBinary(context: Context): File =
        File(context.applicationInfo.nativeLibraryDir, "libproot.so")

    fun isBootstrapInstalled(context: Context): Boolean {
        val bash = File(usrDir(context), "bin/bash")
        return bash.exists() && bash.canExecute()
    }

    /**
     * Wraps [commandArgs] in `libproot.so` so standard Termux aarch64 binaries
     * (with hardcoded `/data/data/com.termux/files/...` paths) execute natively
     * inside `com.movin.android`'s private `filesDir`.
     */
    fun buildProotCommand(
        context: Context,
        commandArgs: List<String>,
        workDir: String = "$TERMUX_HOME/movin"
    ): List<String> {
        val proot = prootBinary(context)
        val usr = usrDir(context).apply { mkdirs() }
        val home = homeDir(context).apply { mkdirs() }
        movinDir(context).mkdirs()
        tmpDir(context)

        if (!proot.exists()) {
            return commandArgs
        }

        return buildList {
            add(proot.absolutePath)
            add("--link2symlink")
            add("-0")
            add("-r")
            add("/")
            add("-b")
            add("${usr.absolutePath}:$TERMUX_PREFIX")
            add("-b")
            add("${home.absolutePath}:$TERMUX_HOME")
            add("-b")
            add("/sdcard:/sdcard")
            add("-b")
            add("/storage:/storage")
            add("-w")
            add(workDir)
            addAll(commandArgs)
        }
    }

    fun ensureProotLibs(context: Context): File {
        val libDir = File(context.filesDir, "proot_lib").apply { mkdirs() }
        val talloc = File(libDir, "libtalloc.so.2")
        if (!talloc.exists()) {
            runCatching {
                context.assets.open("proot/libtalloc.so.2").use { input ->
                    talloc.outputStream().use { output -> input.copyTo(output) }
                }
                talloc.setExecutable(true, false)
            }
        }
        return libDir
    }

    /**
     * Applies the standard Termux + .NET environment variables to [pb].
     */
    fun applyEnvironment(context: Context, pb: ProcessBuilder) {
        val env = pb.environment()
        val tmp = tmpDir(context)
        val prootLibDir = ensureProotLibs(context)
        val nativeLibDir = context.applicationInfo.nativeLibraryDir
        val hostUsrLib = File(usrDir(context), "lib").absolutePath
        env["PREFIX"] = TERMUX_PREFIX
        env["HOME"] = TERMUX_HOME
        env["TMPDIR"] = "$TERMUX_PREFIX/tmp"
        env["PROOT_TMP_DIR"] = tmp.absolutePath
        env["PATH"] = "$TERMUX_PREFIX/bin:$TERMUX_PREFIX/lib/dotnet:/system/bin:/system/xbin"
        env["LD_LIBRARY_PATH"] = "${prootLibDir.absolutePath}:$nativeLibDir:$hostUsrLib:$TERMUX_PREFIX/lib"
        env["DEBIAN_FRONTEND"] = "noninteractive"
        env["TERM"] = "xterm-256color"
        env["LANG"] = "en_US.UTF-8"

        val dotnetDir = File(usrDir(context), "lib/dotnet")
        if (dotnetDir.exists()) {
            env["DOTNET_ROOT"] = "$TERMUX_PREFIX/lib/dotnet"
        }
        env["DOTNET_GCHeapHardLimit"] = "500000000"
        env.remove("DOTNET_SYSTEM_GLOBALIZATION_INVARIANT")
    }
}
