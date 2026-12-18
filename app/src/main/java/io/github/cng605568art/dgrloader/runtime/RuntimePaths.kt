package io.github.cng605568art.dgrloader.runtime

import android.content.Context
import java.io.File

/** Private on-device locations used by the built-in runtime. */
class RuntimePaths(context: Context) {
    private val files: File = context.filesDir

    /** Extracted runtime package (Box64, Wine, translation layers, entrypoint). */
    val runtime = File(files, "runtime")
    val staging = File(files, "runtime-staging")
    val downloads = File(files, "downloads")

    /** Wine prefix (C: drive, registry, AppData). */
    val prefix = File(files, "prefix")
    val home = File(files, "home")
    val tmp = File(files, "tmp")
    val logs = File(files, "logs")
    val shaderCache = File(context.cacheDir, "shader-cache")

    val installedInfo = File(runtime, ".dgr-installed.json")
    val sessionLog = File(logs, "session.log")
    val x11SocketDir = File(tmp, ".X11-unix")

    fun ensureDirs() {
        listOf(downloads, prefix, home, tmp, logs, shaderCache, x11SocketDir).forEach { it.mkdirs() }
        listOf("mesa", "dxvk", "vkd3d").forEach { File(shaderCache, it).mkdirs() }
    }
}
