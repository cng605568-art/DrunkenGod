package io.github.cng605568art.dgrloader.runtime

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File

/**
 * Symlink-aware file helpers. Runtime packages are Linux root filesystems full of symlinks
 * (some absolute, e.g. pointing at /system or /sdcard), so recursive deletes must never follow
 * a link — a naive deleteRecursively() could walk into shared storage and erase user files.
 */
object FileOps {
    fun isSymlink(file: File): Boolean = try {
        OsConstants.S_ISLNK(Os.lstat(file.path).st_mode)
    } catch (e: ErrnoException) {
        false
    }

    /** Like File.exists() but also true for dangling symlinks. */
    fun lexists(file: File): Boolean = try {
        Os.lstat(file.path)
        true
    } catch (e: ErrnoException) {
        false
    }

    fun deleteTree(file: File) {
        if (!lexists(file)) return
        if (isSymlink(file) || !file.isDirectory) {
            file.delete()
            return
        }
        // Read-only directories from extracted packages must become writable before we can empty them.
        chmodQuietly(file, 0x1C0 /* 0700 */)
        file.listFiles()?.forEach { deleteTree(it) }
        file.delete()
    }

    fun chmodQuietly(file: File, mode: Int) {
        try {
            Os.chmod(file.path, mode)
        } catch (_: ErrnoException) {
        }
    }

    fun symlink(target: String, link: File) {
        link.parentFile?.mkdirs()
        if (lexists(link)) {
            if (isSymlink(link) || !link.isDirectory) link.delete() else deleteTree(link)
        }
        Os.symlink(target, link.path)
    }
}
