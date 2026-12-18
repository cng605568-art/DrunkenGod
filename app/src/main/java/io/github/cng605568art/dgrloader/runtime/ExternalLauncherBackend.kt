package io.github.cng605568art.dgrloader.runtime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import io.github.cng605568art.dgrloader.domain.IniOptimizer
import io.github.cng605568art.dgrloader.domain.LaunchArgsBuilder
import io.github.cng605568art.dgrloader.domain.model.CheckStatus
import io.github.cng605568art.dgrloader.domain.model.ValidatedGame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

data class ExternalApp(val packageName: String, val label: String, val downloadUrl: String)

/**
 * Hand-off mode for people who already use a Winlator-style app. The loader still validates the
 * folder and generates the optimised .ini files, then writes them plus a one-tap DGR-Launch.bat
 * into the game folder (which the external app sees as a drive), copies the recommended launch
 * settings to the clipboard and opens the app.
 */
class ExternalLauncherBackend(
    private val context: Context,
    private val ini: IniOptimizer,
) {
    fun isInstalled(packageName: String): Boolean =
        runCatching { context.packageManager.getApplicationInfo(packageName, 0) }.isSuccess

    fun appLabel(packageName: String): String = runCatching {
        val info = context.packageManager.getApplicationInfo(packageName, 0)
        context.packageManager.getApplicationLabel(info).toString()
    }.getOrElse { KNOWN_APPS.firstOrNull { it.packageName == packageName }?.label ?: packageName }

    fun preflight(request: LaunchRequest): List<PreflightIssue> {
        val issues = mutableListOf<PreflightIssue>()
        val game = request.game
        if (game == null) {
            issues += PreflightIssue(CheckStatus.ERROR, "No valid game folder", "Select your Steam installation folder of the game.", FixAction.SELECT_FOLDER)
        } else {
            if (game.posixRoot == null) {
                issues += PreflightIssue(CheckStatus.WARNING, "Folder is not on device storage", "External apps can only mount folders on internal storage or an SD card.")
            }
            if (!game.canWrite) {
                issues += PreflightIssue(CheckStatus.WARNING, "Folder is read-only", "The .ini preset and DGR-Launch.bat cannot be written. Select the folder again and allow access.", FixAction.SELECT_FOLDER)
            }
        }
        val pkg = request.settings.externalPackage
        if (!isInstalled(pkg)) {
            issues += PreflightIssue(CheckStatus.ERROR, "${appLabel(pkg)} is not installed", "Install it (package $pkg) or pick another app in Settings.", FixAction.GET_EXTERNAL_APP)
        }
        return issues
    }

    suspend fun exportConfig(request: LaunchRequest): ExportResult = withContext(Dispatchers.IO) {
        val game = request.game ?: return@withContext ExportResult(false, "No valid game folder selected.", null)
        try {
            val root = DocumentFile.fromTreeUri(context, Uri.parse(game.treeUri))
                ?: throw IOException("Cannot open the game folder.")
            val configDir = root.findFile(CONFIG_DIR)?.takeIf { it.isDirectory }
                ?: root.createDirectory(CONFIG_DIR)
                ?: throw IOException("Cannot create $CONFIG_DIR in the game folder.")
            val bundle = ini.generate(request.settings.preset, request.settings.fullscreen)
            writeDocument(configDir, IniOptimizer.ENGINE, bundle.engine)
            writeDocument(configDir, IniOptimizer.SCALABILITY, bundle.scalability)
            writeDocument(configDir, IniOptimizer.GAME_USER_SETTINGS, bundle.gameUserSettings)
            val plan = GraphicsSelector.plan(request.settings, request.gpu)
            val args = LaunchArgsBuilder.build(request.settings, ini, plan.api)
            writeDocument(root, BAT_NAME, buildBatch(game, args, request.settings.preset.title))
            ExportResult(true, "Wrote $CONFIG_DIR\\*.ini and $BAT_NAME to the game folder.", "D:\\$BAT_NAME")
        } catch (e: Exception) {
            ExportResult(false, "Could not write to the game folder: ${e.message}", null)
        }
    }

    suspend fun handOff(request: LaunchRequest): HandOffResult {
        val game = request.game
        val export = exportConfig(request)
        val plan = GraphicsSelector.plan(request.settings, request.gpu)
        val args = LaunchArgsBuilder.render(LaunchArgsBuilder.build(request.settings, ini, plan.api))
        val env = RuntimeEnvironment.PERFORMANCE_DEFAULTS.entries.joinToString(" ") { "${it.key}=${it.value}" }
        val pkg = request.settings.externalPackage
        val label = appLabel(pkg)
        val exe = game?.exeWindowsPath ?: "D:\\<game>.exe"

        val clipboardText = buildString {
            appendLine("DGR Mobile Loader setup for $label")
            appendLine("Drive D: → ${game?.posixRoot ?: "(game folder)"}")
            appendLine("Graphics driver: ${plan.driver.label} · DX wrapper: DXVK")
            if (export.batWindowsPath != null) appendLine("One-tap launcher: ${export.batWindowsPath}")
            appendLine("Executable: $exe")
            appendLine("Exec arguments: $args")
            appendLine("Environment variables: $env")
        }

        val launched = withContext(Dispatchers.Main) {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("DGR launch setup", clipboardText))
            val intent = context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            intent != null && runCatching { context.startActivity(intent) }.isSuccess
        }

        return HandOffResult(
            appLabel = label,
            graphicsDriver = plan.driver.label,
            graphicsReason = plan.reason,
            launched = launched,
            gameFolderPath = game?.posixRoot,
            exeWindowsPath = exe,
            launchArguments = args,
            environment = env,
            batWindowsPath = export.batWindowsPath,
            exportMessage = export.message,
        )
    }

    /** Windows batch file: applies the .ini preset to %LOCALAPPDATA% and starts the game. */
    fun buildBatch(game: ValidatedGame, args: List<String>, presetTitle: String): String {
        val exeRelative = game.exeRelativePath.replace('/', '\\')
        val exeDir = exeRelative.substringBeforeLast('\\', "")
        val batchArgs = args.joinToString(" ") { arg ->
            if (arg.any { it in ",;=[] " } && !arg.startsWith("-Res")) "\"$arg\"" else arg
        }
        val lines = listOf(
            "@echo off",
            "rem DGR Mobile Loader - unofficial fan-made compatibility launcher. No game files included.",
            "rem Applies the \"$presetTitle\" mobile .ini preset, then starts the game.",
            "setlocal",
            "set \"DGR_CFG=%LOCALAPPDATA%\\${game.projectName}\\Saved\\Config\\Windows\"",
            "if not exist \"%DGR_CFG%\" mkdir \"%DGR_CFG%\"",
            "copy /Y \"%~dp0$CONFIG_DIR\\${IniOptimizer.ENGINE}\" \"%DGR_CFG%\\${IniOptimizer.ENGINE}\" >nul",
            "copy /Y \"%~dp0$CONFIG_DIR\\${IniOptimizer.SCALABILITY}\" \"%DGR_CFG%\\${IniOptimizer.SCALABILITY}\" >nul",
            "if not exist \"%DGR_CFG%\\${IniOptimizer.GAME_USER_SETTINGS}\" copy /Y \"%~dp0$CONFIG_DIR\\${IniOptimizer.GAME_USER_SETTINGS}\" \"%DGR_CFG%\\${IniOptimizer.GAME_USER_SETTINGS}\" >nul",
            "start \"\" /D \"%~dp0$exeDir\" \"%~dp0$exeRelative\" $batchArgs",
            "endlocal",
        )
        return lines.joinToString("\r\n", postfix = "\r\n")
    }

    private fun writeDocument(dir: DocumentFile, name: String, content: String) {
        val file = dir.findFile(name)
            ?: dir.createFile("application/octet-stream", name)
            ?: throw IOException("Cannot create $name")
        context.contentResolver.openOutputStream(file.uri, "wt")?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
            ?: throw IOException("Cannot write $name")
    }

    companion object {
        const val CONFIG_DIR = "DGR-Mobile-Config"
        const val BAT_NAME = "DGR-Launch.bat"

        val KNOWN_APPS = listOf(
            ExternalApp("com.winlator", "Winlator", "https://github.com/brunodev85/winlator/releases"),
            ExternalApp("com.winlator.cmod", "Winlator Cmod", "https://github.com/coffincolors/winlator/releases"),
        )
    }
}
