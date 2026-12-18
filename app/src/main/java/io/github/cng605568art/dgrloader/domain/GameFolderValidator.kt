package io.github.cng605568art.dgrloader.domain

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.documentfile.provider.DocumentFile
import io.github.cng605568art.dgrloader.domain.model.CheckStatus
import io.github.cng605568art.dgrloader.domain.model.ValidatedGame
import io.github.cng605568art.dgrloader.domain.model.ValidationCheck
import io.github.cng605568art.dgrloader.domain.model.ValidationReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Inspects a user-selected Steam game folder through the Storage Access Framework and checks
 * that it looks like a packaged Unreal Engine 5 Windows build:
 *  - a Windows executable (DrunkenGoddessReflux.exe or <Project>/Binaries/Win64/<Project>-Win64-Shipping.exe)
 *  - <Project>/Content/Paks containing .pak / .utoc / .ucas archives
 *
 * Nothing is copied or modified; only directory listings are read.
 */
class GameFolderValidator(private val context: Context) {

    private data class Entry(val docId: String, val name: String, val isDir: Boolean)

    private data class Node(val docId: String, val path: String, val depth: Int)

    private class ScanResult {
        var rootExe: String? = null
        val shippingExes = mutableListOf<String>()
        val pakDirs = linkedMapOf<String, Int>()
        var dirsVisited = 0
    }

    suspend fun validate(treeUriString: String): ValidationReport = withContext(Dispatchers.IO) {
        val treeUri = Uri.parse(treeUriString)
        val resolver = context.contentResolver
        val checks = mutableListOf<ValidationCheck>()

        val permission = resolver.persistedUriPermissions.firstOrNull { it.uri == treeUri }
        val root = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
        val rootIsDirectory = runCatching { root?.isDirectory == true }.getOrDefault(false)
        if (permission == null || !permission.isReadPermission || !rootIsDirectory) {
            checks += ValidationCheck(
                id = "access",
                title = "Folder access",
                status = CheckStatus.ERROR,
                detail = "Access to this folder was lost or it no longer exists. Select it again.",
            )
            return@withContext ValidationReport(treeUriString, checks, null)
        }
        val canWrite = permission.isWritePermission
        checks += ValidationCheck(
            id = "access",
            title = "Folder access",
            status = CheckStatus.OK,
            detail = if (canWrite) "Read/write access saved — survives reboots" else "Read-only access saved — survives reboots",
        )

        val scan = runCatching { scanTree(treeUri) }.getOrElse { ScanResult() }
        val rootName = runCatching { root?.name }.getOrNull() ?: "Game"

        // Pick the executable: prefer a Shipping binary whose project also has Content/Paks.
        val shipping = scan.shippingExes.sortedWith(
            compareByDescending<String> { exe -> scan.pakDirs[pakDirFor(exe)]?.let { it > 0 } == true }
                .thenBy { it.length },
        ).firstOrNull()
        val exePath = shipping ?: scan.rootExe
        val projectName = when {
            shipping != null -> shipping.substringAfterLast('/').removeSuffix(".exe").substringBefore("-Win64-")
            scan.rootExe != null -> scan.rootExe!!.removeSuffix(".exe").removeSuffix(".EXE")
            else -> rootName
        }

        checks += if (exePath != null) {
            ValidationCheck(
                id = "exe",
                title = "Windows executable",
                status = CheckStatus.OK,
                detail = if (shipping != null) "$exePath (UE5 shipping binary)" else "$exePath (launcher stub)",
            )
        } else {
            ValidationCheck(
                id = "exe",
                title = "Windows executable",
                status = CheckStatus.ERROR,
                detail = "No $TARGET_EXE or Binaries/Win64/*-Win64-Shipping.exe found. Pick the game's root folder (the one that contains the .exe).",
            )
        }

        val totalPaks = scan.pakDirs.values.sum()
        val preferredPakDir = shipping?.let { pakDirFor(it) }?.takeIf { scan.pakDirs.containsKey(it) }
            ?: scan.pakDirs.entries.maxByOrNull { it.value }?.key
        checks += when {
            totalPaks > 0 -> ValidationCheck(
                id = "paks",
                title = "Content/Paks archives",
                status = CheckStatus.OK,
                detail = "$totalPaks archive file(s) (.pak/.utoc/.ucas) in $preferredPakDir",
            )
            scan.pakDirs.isNotEmpty() -> ValidationCheck(
                id = "paks",
                title = "Content/Paks archives",
                status = CheckStatus.ERROR,
                detail = "Content/Paks exists but has no .pak or .utoc files. The copy is incomplete — copy the whole Steam folder again.",
            )
            else -> ValidationCheck(
                id = "paks",
                title = "Content/Paks archives",
                status = CheckStatus.ERROR,
                detail = "Content/Paks folder not found. Make sure you copied the complete Steam installation folder.",
            )
        }

        val posix = StoragePaths.treeUriToPosix(treeUri)
        val posixReadable = posix != null && File(posix).let { it.isDirectory && it.list() != null }
        checks += when {
            posix == null -> ValidationCheck(
                id = "posix_location",
                title = "Direct file access for the runtime",
                status = CheckStatus.WARNING,
                detail = "This folder is not on device storage (e.g. a cloud provider). Wine needs a real folder on internal storage or an SD card.",
            )
            posixReadable -> ValidationCheck(
                id = "posix",
                title = "Direct file access for the runtime",
                status = CheckStatus.OK,
                detail = "Mounted as D: from $posix",
            )
            else -> ValidationCheck(
                id = "posix_permission",
                title = "Direct file access for the runtime",
                status = CheckStatus.WARNING,
                detail = "Grant \"All files access\" so Wine can read $posix directly.",
            )
        }

        val game = if (exePath != null && totalPaks > 0) {
            ValidatedGame(
                treeUri = treeUriString,
                displayPath = StoragePaths.displayPath(treeUri),
                posixRoot = posix,
                posixReadable = posixReadable,
                exeRelativePath = exePath,
                isShippingExe = shipping != null,
                projectName = projectName,
                pakCount = totalPaks,
                canWrite = canWrite,
            )
        } else {
            null
        }
        ValidationReport(treeUriString, checks, game)
    }

    private fun pakDirFor(shippingExe: String): String {
        val projectDir = shippingExe.substringBefore("/Binaries/", missingDelimiterValue = "")
        return if (shippingExe.startsWith("Binaries/") || projectDir.isEmpty()) "Content/Paks" else "$projectDir/Content/Paks"
    }

    private fun scanTree(treeUri: Uri): ScanResult {
        val result = ScanResult()
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val queue = ArrayDeque<Node>()
        queue.addLast(Node(rootId, "", 0))
        while (queue.isNotEmpty() && result.dirsVisited < MAX_DIRS) {
            val node = queue.removeFirst()
            result.dirsVisited++
            for (child in listChildren(treeUri, node.docId)) {
                val childPath = if (node.path.isEmpty()) child.name else "${node.path}/${child.name}"
                if (!child.isDir) {
                    if (node.depth == 0) considerRootExe(child.name, result)
                    continue
                }
                when {
                    child.name.equals("Binaries", ignoreCase = true) -> inspectBinaries(treeUri, child, childPath, result)
                    child.name.equals("Content", ignoreCase = true) -> inspectContent(treeUri, child, childPath, result)
                    SKIP_DIRS.any { it.equals(child.name, ignoreCase = true) } -> Unit
                    node.depth + 1 < MAX_DEPTH -> queue.addLast(Node(child.docId, childPath, node.depth + 1))
                }
            }
        }
        return result
    }

    private fun considerRootExe(name: String, result: ScanResult) {
        val lower = name.lowercase()
        if (!lower.endsWith(".exe")) return
        if (lower == TARGET_EXE.lowercase()) {
            result.rootExe = name
            return
        }
        if (result.rootExe == null && IGNORED_EXES.none { lower.startsWith(it) }) result.rootExe = name
    }

    private fun inspectBinaries(treeUri: Uri, binaries: Entry, path: String, result: ScanResult) {
        val win64 = listChildren(treeUri, binaries.docId).firstOrNull { it.isDir && it.name.equals("Win64", ignoreCase = true) }
            ?: return
        listChildren(treeUri, win64.docId)
            .filter { !it.isDir && it.name.lowercase().endsWith("-win64-shipping.exe") }
            .forEach { result.shippingExes += "$path/${win64.name}/${it.name}" }
    }

    private fun inspectContent(treeUri: Uri, content: Entry, path: String, result: ScanResult) {
        val paks = listChildren(treeUri, content.docId).firstOrNull { it.isDir && it.name.equals("Paks", ignoreCase = true) }
            ?: return
        val count = listChildren(treeUri, paks.docId).count { entry ->
            !entry.isDir && PAK_EXTENSIONS.any { ext -> entry.name.lowercase().endsWith(ext) }
        }
        result.pakDirs["$path/${paks.name}"] = count
    }

    /** One ContentResolver query per directory — much faster than DocumentFile.listFiles()+getName(). */
    private fun listChildren(treeUri: Uri, parentDocId: String): List<Entry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        return try {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(0) ?: continue
                        add(Entry(id, cursor.getString(1) ?: "", cursor.getString(2) == Document.MIME_TYPE_DIR))
                    }
                }
            } ?: emptyList()
        } catch (e: SecurityException) {
            emptyList()
        } catch (e: IllegalArgumentException) {
            emptyList()
        }
    }

    companion object {
        const val TARGET_EXE = "DrunkenGoddessReflux.exe"
        private const val MAX_DEPTH = 4
        private const val MAX_DIRS = 300
        private val PAK_EXTENSIONS = listOf(".pak", ".utoc", ".ucas")
        private val SKIP_DIRS = listOf("Engine", "Saved", "__MACOSX", ".git", "_CommonRedist", "Redist")
        private val IGNORED_EXES = listOf("unins", "vc_redist", "vcredist", "ueprereqsetup", "crashreportclient", "unrealcefsubprocess", "dxsetup")
    }
}
