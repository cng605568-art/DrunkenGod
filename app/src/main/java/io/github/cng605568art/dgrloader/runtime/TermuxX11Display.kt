package io.github.cng605568art.dgrloader.runtime

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import kotlinx.coroutines.delay
import java.io.File

/**
 * Starts the open-source Termux:X11 X server (https://github.com/termux/termux-x11) as a child
 * process of this app, the same way its `termux-x11` command does: app_process with the
 * Termux:X11 APK on the class path. The server listens on $TMPDIR/.X11-unix/X0 inside our
 * private storage, and the Termux:X11 activity shows the picture.
 */
object TermuxX11Display {
    const val PACKAGE = "com.termux.x11"
    const val RELEASES_URL = "https://github.com/termux/termux-x11/releases"
    private const val ENTRY_CLASS = "com.termux.x11.CmdEntryPoint"
    private const val MAIN_ACTIVITY = "com.termux.x11.MainActivity"
    const val DISPLAY = ":0"

    fun isInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getApplicationInfo(PACKAGE, 0) }.isSuccess

    fun socketFile(paths: RuntimePaths): File = File(paths.x11SocketDir, "X0")

    fun start(context: Context, paths: RuntimePaths): Process {
        val apk = context.packageManager.getApplicationInfo(PACKAGE, 0).sourceDir
        paths.ensureDirs()
        // Remove a stale socket/lock left by a crashed session so the server can bind again.
        socketFile(paths).delete()
        File(paths.tmp, ".X0-lock").delete()
        val builder = ProcessBuilder(
            "/system/bin/app_process",
            "-Xnoimage-dex2oat",
            "/",
            ENTRY_CLASS,
            DISPLAY,
        )
        builder.directory(paths.tmp)
        builder.redirectErrorStream(true)
        builder.environment().apply {
            put("CLASSPATH", apk)
            put("TMPDIR", paths.tmp.absolutePath)
            put("HOME", paths.home.absolutePath)
        }
        return builder.start()
    }

    suspend fun awaitSocket(paths: RuntimePaths, timeoutMs: Long): Boolean {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        val socket = socketFile(paths)
        while (SystemClock.uptimeMillis() < deadline) {
            if (FileOps.lexists(socket)) return true
            delay(200)
        }
        return false
    }

    fun displayIntent(): Intent = Intent()
        .setClassName(PACKAGE, MAIN_ACTIVITY)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
