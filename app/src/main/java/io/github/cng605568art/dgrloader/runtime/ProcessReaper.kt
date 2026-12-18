package io.github.cng605568art.dgrloader.runtime

import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File

/**
 * Finds and terminates every helper process this app started (shell, Box64, Wine, wineserver,
 * the X server). Android only exposes our own UID's processes in /proc, so anything with our
 * UID that is not the app process itself belongs to a game session — including daemons such as
 * wineserver that re-parent themselves to init.
 */
object ProcessReaper {

    fun sessionProcesses(context: Context): List<Int> {
        val myPid = Process.myPid()
        val myUid = Process.myUid()
        val packageName = context.packageName
        return File("/proc").list().orEmpty()
            .mapNotNull { it.toIntOrNull() }
            .filter { pid ->
                pid != myPid &&
                    uidOf(pid) == myUid &&
                    !isZombie(pid) &&
                    !cmdline(pid).startsWith(packageName)
            }
    }

    /** SIGTERM, wait up to [graceMs], then SIGKILL whatever is left. */
    fun reapAll(context: Context, graceMs: Long = 1500) {
        val initial = sessionProcesses(context)
        if (initial.isEmpty()) return
        initial.forEach { signal(it, OsConstants.SIGTERM) }
        val deadline = SystemClock.uptimeMillis() + graceMs
        while (SystemClock.uptimeMillis() < deadline && sessionProcesses(context).isNotEmpty()) {
            Thread.sleep(100)
        }
        sessionProcesses(context).forEach { signal(it, OsConstants.SIGKILL) }
    }

    private fun signal(pid: Int, signal: Int) {
        try {
            Os.kill(pid, signal)
        } catch (_: ErrnoException) {
        }
    }

    private fun uidOf(pid: Int): Int? = runCatching {
        File("/proc/$pid/status").useLines { lines ->
            lines.firstOrNull { it.startsWith("Uid:") }
                ?.split(Regex("\\s+"))
                ?.getOrNull(1)
                ?.toIntOrNull()
        }
    }.getOrNull()

    private fun isZombie(pid: Int): Boolean = runCatching {
        val stat = File("/proc/$pid/stat").readText()
        // Format: pid (comm) state ... — comm may contain spaces, so read after the last ')'.
        stat.substringAfterLast(')').trim().firstOrNull() == 'Z'
    }.getOrDefault(true)

    private fun cmdline(pid: Int): String = runCatching {
        val bytes = File("/proc/$pid/cmdline").readBytes()
        val end = bytes.indexOf(0.toByte()).let { if (it < 0) bytes.size else it }
        String(bytes, 0, end, Charsets.UTF_8)
    }.getOrDefault("")
}
