package io.github.cng605568art.dgrloader.domain.model

enum class CheckStatus { OK, WARNING, ERROR }

data class ValidationCheck(
    val id: String,
    val title: String,
    val status: CheckStatus,
    val detail: String,
)

/** A game folder that passed validation and can be handed to a runtime backend. */
data class ValidatedGame(
    val treeUri: String,
    val displayPath: String,
    /** Real filesystem path (e.g. /storage/emulated/0/Games/DGR), null for non-local providers. */
    val posixRoot: String?,
    /** True when this process can list [posixRoot] directly (All files access granted). */
    val posixReadable: Boolean,
    /** Executable path relative to the selected folder, using forward slashes. */
    val exeRelativePath: String,
    val isShippingExe: Boolean,
    /** UE project name, used for the %LOCALAPPDATA%\<Project>\Saved\Config path. */
    val projectName: String,
    val pakCount: Int,
    val canWrite: Boolean,
) {
    val exeFileName: String get() = exeRelativePath.substringAfterLast('/')
    val exeWindowsPath: String get() = "D:\\" + exeRelativePath.replace('/', '\\')
    val exeWindowsDir: String get() = exeWindowsPath.substringBeforeLast('\\')
    val exePosixPath: String? get() = posixRoot?.let { "$it/$exeRelativePath" }
}

data class ValidationReport(
    val treeUri: String,
    val checks: List<ValidationCheck>,
    val game: ValidatedGame?,
)
