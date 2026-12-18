package io.github.cng605568art.dgrloader.domain

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract

/**
 * Converts Storage Access Framework tree URIs into real filesystem paths. Wine cannot read
 * content:// URIs, so the runtime mounts the matching POSIX path as drive D:.
 */
object StoragePaths {
    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    @Suppress("DEPRECATION")
    val primaryStorageRoot: String
        get() = Environment.getExternalStorageDirectory().absolutePath

    fun treeUriToPosix(uri: Uri): String? {
        if (uri.authority != EXTERNAL_STORAGE_AUTHORITY) return null
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        val volume = docId.substringBefore(':')
        val relative = docId.substringAfter(':', "").trim('/')
        val base = when {
            volume.equals("primary", ignoreCase = true) -> primaryStorageRoot
            volume.equals("home", ignoreCase = true) -> "$primaryStorageRoot/Documents"
            volume.isBlank() -> return null
            else -> "/storage/$volume"
        }
        return if (relative.isEmpty()) base else "$base/$relative"
    }

    fun displayPath(uri: Uri): String {
        val posix = treeUriToPosix(uri) ?: return uri.lastPathSegment ?: uri.toString()
        return posix.replaceFirst(primaryStorageRoot, "Internal storage")
    }
}
