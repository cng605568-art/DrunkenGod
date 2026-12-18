package io.github.cng605568art.dgrloader.runtime

import android.content.Context
import android.os.Build
import android.provider.Settings
import io.github.cng605568art.dgrloader.domain.IniOptimizer
import io.github.cng605568art.dgrloader.domain.LaunchArgsBuilder
import io.github.cng605568art.dgrloader.domain.model.CheckStatus
import io.github.cng605568art.dgrloader.domain.model.DisplayMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date

/**
 * Runs the game with the downloaded Box64 + Wine package:
 *  1. maps the validated game folder to D: in the Wine prefix,
 *  2. starts the Termux:X11 display server (or lets the package provide one),
 *  3. initialises the prefix on first run (entrypoint "init"),
 *  4. merges the selected .ini preset into %LOCALAPPDATA%\<Project>\Saved\Config\Windows,
 *  5. boots the executable (entrypoint "run") with the UE5 launch arguments,
 *  6. tears every helper process down when the game exits or the user stops it.
 */
class EmbeddedRuntimeBackend(
    private val context: Context,
    private val paths: RuntimePaths,
    private val installer: RuntimeInstaller,
    private val ini: IniOptimizer,
    private val log: SessionLog,
    private val setState: (SessionState) -> Unit,
) {
    @Volatile
    private var lastEnvironment: Map<String, String>? = null

    fun preflight(request: LaunchRequest): List<PreflightIssue> {
        val issues = mutableListOf<PreflightIssue>()
        val game = request.game
        val runtime = installer.installed()

        if (game == null) {
            issues += PreflightIssue(CheckStatus.ERROR, "No valid game folder", "Select your Steam installation folder of the game.", FixAction.SELECT_FOLDER)
        } else if (game.posixRoot == null) {
            issues += PreflightIssue(CheckStatus.ERROR, "Folder is not on device storage", "Copy the game to internal storage or an SD card and select it again.", FixAction.SELECT_FOLDER)
        } else if (!game.posixReadable) {
            issues += PreflightIssue(CheckStatus.ERROR, "Wine cannot read the game folder", "Grant \"All files access\" so the runtime can open ${game.posixRoot}.", FixAction.GRANT_ALL_FILES)
        }

        if (!Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")) {
            issues += PreflightIssue(CheckStatus.ERROR, "Unsupported CPU", "Box64 needs a 64-bit ARM (arm64-v8a) device.")
        }

        if (runtime == null) {
            issues += PreflightIssue(CheckStatus.ERROR, "Runtime not installed", "Download the Box64 + Wine runtime package first.", FixAction.INSTALL_RUNTIME)
        } else if (!File(paths.runtime, runtime.manifest.entrypoint).isFile) {
            issues += PreflightIssue(CheckStatus.ERROR, "Runtime package is damaged", "The entrypoint script is missing. Reinstall the runtime.", FixAction.INSTALL_RUNTIME)
        }

        val displayMode = runtime?.manifest?.display ?: request.settings.displayMode
        if (displayMode == DisplayMode.TERMUX_X11 && !TermuxX11Display.isInstalled(context)) {
            issues += PreflightIssue(CheckStatus.ERROR, "Termux:X11 not installed", "The game window is shown by the free Termux:X11 app. Install it, open it once, then come back.", FixAction.GET_TERMUX_X11)
        }

        if (request.settings.hudEnabled && !Settings.canDrawOverlays(context)) {
            issues += PreflightIssue(CheckStatus.WARNING, "Touch controls need overlay permission", "Allow \"Display over other apps\" to show the touch HUD on top of the game.", FixAction.GRANT_OVERLAY)
        }

        val gpu = request.gpu
        if (gpu != null) {
            if (!gpu.turnipCapable) {
                val hasVortek = runtime?.manifest?.vulkanIcds?.containsKey(VulkanDriver.VORTEK.id) == true
                val severity = when {
                    runtime?.manifest?.requiresAdreno == true -> CheckStatus.ERROR
                    hasVortek -> CheckStatus.OK
                    else -> CheckStatus.WARNING
                }
                if (severity != CheckStatus.OK) {
                    issues += PreflightIssue(
                        severity,
                        "GPU: ${gpu.renderer} needs Vortek",
                        "Mesa Turnip only supports Qualcomm Adreno. Vortek is the driver for ${gpu.family.label} GPUs, and it only runs inside Winlator — switch the runtime to \"External app (Winlator)\" to use it.",
                    )
                }
            }
            if (gpu.totalRamBytes in 1 until 7L * 1024 * 1024 * 1024) {
                issues += PreflightIssue(CheckStatus.WARNING, "Low memory (%.1f GB)".format(gpu.totalRamGb), "UE5 games usually need 8 GB of RAM or more under translation.")
            }
        }
        return issues
    }

    suspend fun run(request: LaunchRequest, hooks: SessionHooks): Int = withContext(Dispatchers.IO) {
        val processes = mutableListOf<Process>()
        try {
            val game = request.game ?: throw IOException("No validated game folder selected.")
            val gameRoot = game.posixRoot ?: throw IOException("The game folder has no direct file path.")
            val runtime = installer.installed() ?: throw IOException("The runtime package is not installed.")
            val manifest = runtime.manifest
            val displayMode = manifest.display ?: request.settings.displayMode
            val preset = request.settings.preset

            paths.ensureDirs()
            log.start("DGR Mobile Loader session — ${DateFormat.getDateTimeInstance().format(Date())}")
            log.append("[dgr] Runtime: ${manifest.name} ${manifest.version} (${runtime.sourceUrl})")
            log.append("[dgr] Game: ${game.exeWindowsPath} (project ${game.projectName}, ${game.pakCount} archives)")
            ProcessReaper.reapAll(context, graceMs = 500)

            setState(SessionState.Preparing("Mapping game folder to D:"))
            PrefixLayout.mapDrive(paths.prefix, 'd', gameRoot)

            val plan = GraphicsSelector.plan(request.settings, request.gpu)
            val args = LaunchArgsBuilder.build(request.settings, ini, plan.api)
            log.append("[dgr] Graphics: ${plan.driver.label} + ${plan.api.label} — ${plan.reason}")
            if (manifest.vulkanIcds[plan.driver.id] == null) {
                log.append("[dgr] Note: this runtime package has no ${plan.driver.label} ICD; the package's default Vulkan setup is used.")
            }
            val env = RuntimeEnvironment.build(paths, manifest, request.settings, game, request.gpu, displayMode)
            lastEnvironment = env
            log.append("[dgr] Arguments: ${LaunchArgsBuilder.render(args)}")
            log.append("[dgr] Environment: " + env.filterKeys { !it.startsWith("PATH") }.entries.joinToString(" ") { "${it.key}=${it.value}" })

            val socket: File? = if (displayMode == DisplayMode.TERMUX_X11) {
                setState(SessionState.Preparing("Starting Termux:X11 display server"))
                val server = TermuxX11Display.start(context, paths)
                processes += server
                log.pump(server, "x11")
                if (!TermuxX11Display.awaitSocket(paths, 20_000)) {
                    throw IOException("Termux:X11 did not open its display. Open the Termux:X11 app once, allow its permissions, then try again.")
                }
                hooks.onDisplayReady(TermuxX11Display.displayIntent())
                TermuxX11Display.socketFile(paths)
            } else {
                manifest.x11Socket?.let { File(paths.runtime, it) }
            }

            if (!PrefixLayout.isInitialized(paths.prefix)) {
                setState(SessionState.Preparing("Creating Wine prefix (first run — this can take a few minutes)"))
                val init = startEntrypoint(manifest, "init", emptyList(), env)
                processes += init
                log.pump(init, "init")
                val code = withTimeoutOrNull(PREFIX_TIMEOUT_MS) { runInterruptible { init.waitFor() } }
                    ?: throw IOException("Creating the Wine prefix timed out.")
                if (code != 0) throw IOException("Creating the Wine prefix failed (exit code $code). Check the session log.")
                PrefixLayout.mapDrive(paths.prefix, 'd', gameRoot)
            }

            setState(SessionState.Preparing("Applying ${preset.title} .ini preset"))
            PrefixLayout.unrealConfigDirs(paths.prefix, game.projectName, PrefixLayout.DEFAULT_WINE_USER).forEach { dir ->
                ini.writeToDirectory(dir, preset, request.settings.fullscreen)
                log.append("[dgr] Wrote Engine.ini, Scalability.ini, GameUserSettings.ini to ${dir.absolutePath}")
            }

            setState(SessionState.Preparing("Booting ${game.exeFileName}"))
            val gameProcess = startEntrypoint(manifest, "run", listOf(game.exeWindowsPath) + args, env)
            processes += gameProcess
            log.pump(gameProcess, "game")
            setState(SessionState.Running(System.currentTimeMillis(), inputConnected = false))
            hooks.onGameStarted(socket)

            val exitCode = runInterruptible { gameProcess.waitFor() }
            log.append("[dgr] Game process exited with code $exitCode")
            setState(SessionState.Exited(exitCode))
            exitCode
        } catch (e: CancellationException) {
            log.append("[dgr] Session stopped")
            setState(SessionState.Idle)
            throw e
        } catch (e: Exception) {
            log.append("[dgr] ERROR: ${e.message ?: e.javaClass.simpleName}")
            setState(SessionState.Failed(e.message ?: e.javaClass.simpleName))
            -1
        } finally {
            withContext(NonCancellable) {
                processes.forEach { runCatching { it.destroy() } }
                ProcessReaper.reapAll(context, graceMs = 1500)
                log.close()
            }
        }
    }

    suspend fun stop() {
        withContext(Dispatchers.IO) {
            val runtime = installer.installed()
            val env = lastEnvironment
            if (runtime != null && env != null) {
                runCatching {
                    val stopper = startEntrypoint(runtime.manifest, "stop", emptyList(), env)
                    withTimeoutOrNull(8_000) { runInterruptible { stopper.waitFor() } }
                    stopper.destroy()
                }
            }
            ProcessReaper.reapAll(context, graceMs = 1500)
        }
    }

    private fun startEntrypoint(manifest: RuntimeManifest, mode: String, args: List<String>, env: Map<String, String>): Process {
        val entry = File(paths.runtime, manifest.entrypoint)
        val builder = ProcessBuilder(listOf("/system/bin/sh", entry.absolutePath, mode) + args)
        builder.directory(paths.runtime)
        builder.redirectErrorStream(true)
        builder.environment().putAll(env)
        return builder.start()
    }

    private companion object {
        const val PREFIX_TIMEOUT_MS = 20L * 60 * 1000
    }
}
