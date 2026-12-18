package io.github.cng605568art.dgrloader.runtime

import java.io.File

/** Helpers for the Wine prefix layout (dosdevices, users, AppData). */
object PrefixLayout {
    const val DEFAULT_WINE_USER = "dgr"

    fun isInitialized(prefix: File): Boolean = File(prefix, "system.reg").isFile

    /** Maps a Windows drive letter to a host directory: <prefix>/dosdevices/d: -> /storage/... */
    fun mapDrive(prefix: File, letter: Char, hostPath: String) {
        val dosdevices = File(prefix, "dosdevices")
        dosdevices.mkdirs()
        FileOps.symlink(hostPath, File(dosdevices, "${letter.lowercaseChar()}:"))
    }

    /** Wine profile folders (drive_c/users/<name>), excluding the shared Public profile. */
    fun userDirs(prefix: File): List<File> =
        File(prefix, "drive_c/users").listFiles()
            .orEmpty()
            .filter { it.isDirectory && !it.name.equals("Public", ignoreCase = true) && !it.name.equals("Default", ignoreCase = true) }

    /** %LOCALAPPDATA%\<Project>\Saved\Config\Windows for every Wine user (or the default one). */
    fun unrealConfigDirs(prefix: File, projectName: String, fallbackUser: String): List<File> {
        val users = userDirs(prefix).ifEmpty { listOf(File(prefix, "drive_c/users/$fallbackUser")) }
        return users.map { File(it, "AppData/Local/$projectName/Saved/Config/Windows") }
    }
}
