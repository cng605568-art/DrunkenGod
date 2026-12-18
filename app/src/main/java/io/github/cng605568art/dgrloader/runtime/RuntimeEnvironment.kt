package io.github.cng605568art.dgrloader.runtime

import io.github.cng605568art.dgrloader.data.AppSettings
import io.github.cng605568art.dgrloader.domain.LaunchArgsBuilder
import io.github.cng605568art.dgrloader.domain.model.DisplayMode
import io.github.cng605568art.dgrloader.domain.model.ValidatedGame
import java.io.File

/**
 * Builds the environment for the runtime entrypoint. Order of precedence (last wins):
 * loader defaults → manifest.json "env" → the user's custom variables from Settings.
 */
object RuntimeEnvironment {

    /** Tuning variables recommended for UE5 under Box64 + Wine + DXVK/VKD3D. */
    val PERFORMANCE_DEFAULTS: Map<String, String> = linkedMapOf(
        "DXVK_ASYNC" to "1",
        "MESA_SHADER_CACHE_DISABLE" to "false",
        "BOX64_DYNAREC_STRONGMEM" to "1",
    )

    fun build(
        paths: RuntimePaths,
        manifest: RuntimeManifest?,
        settings: AppSettings,
        game: ValidatedGame?,
        gpu: GpuInfo?,
        displayMode: DisplayMode,
    ): LinkedHashMap<String, String> {
        val env = linkedMapOf<String, String>()
        val runtimeDir = paths.runtime.absolutePath
        val wineUser = PrefixLayout.DEFAULT_WINE_USER

        env["HOME"] = paths.home.absolutePath
        env["TMPDIR"] = paths.tmp.absolutePath
        env["XDG_RUNTIME_DIR"] = paths.tmp.absolutePath
        env["USER"] = wineUser
        env["LOGNAME"] = wineUser
        env["LANG"] = "en_US.UTF-8"
        env["PATH"] = "$runtimeDir/bin:/system/bin:/system/xbin"
        env["DISPLAY"] = TermuxX11Display.DISPLAY

        env["WINEPREFIX"] = paths.prefix.absolutePath
        env["WINEARCH"] = "win64"
        env["WINEDEBUG"] = "-all"

        env.putAll(PERFORMANCE_DEFAULTS)
        env["MESA_SHADER_CACHE_DIR"] = File(paths.shaderCache, "mesa").absolutePath
        env["DXVK_STATE_CACHE_PATH"] = File(paths.shaderCache, "dxvk").absolutePath
        env["VKD3D_SHADER_CACHE_PATH"] = File(paths.shaderCache, "vkd3d").absolutePath
        if (settings.showFps) env["DXVK_HUD"] = "fps,frametimes"

        // DGR_* variables describe the session to the package's entrypoint script.
        env["DGR_RUNTIME_DIR"] = runtimeDir
        env["DGR_PREFIX"] = paths.prefix.absolutePath
        env["DGR_LOG_DIR"] = paths.logs.absolutePath
        env["DGR_DISPLAY_MODE"] = if (displayMode == DisplayMode.TERMUX_X11) "termux-x11" else "package"
        env["DGR_X11_SOCKET_DIR"] = paths.x11SocketDir.absolutePath
        val plan = GraphicsSelector.plan(settings, gpu)
        env["DGR_GRAPHICS_API"] = plan.api.runtimeId
        env["DGR_VULKAN_DRIVER"] = plan.driver.id
        manifest?.vulkanIcds?.get(plan.driver.id)?.let { icd ->
            env["VK_ICD_FILENAMES"] = File(paths.runtime, icd).absolutePath
        }
        env["DGR_PRESET"] = settings.preset.name.lowercase()
        if (gpu != null) {
            env["DGR_GPU_FAMILY"] = gpu.family.name.lowercase()
            env["DGR_GPU_RENDERER"] = gpu.renderer
        }
        if (game != null) {
            env["DGR_GAME_DIR"] = game.posixRoot.orEmpty()
            env["DGR_GAME_EXE"] = game.exeWindowsPath
            env["DGR_GAME_EXE_UNIX"] = game.exePosixPath.orEmpty()
            env["DGR_UE_PROJECT"] = game.projectName
        }

        manifest?.env?.forEach { (key, value) -> env[key] = expand(value, env) }
        LaunchArgsBuilder.parseEnv(settings.customEnv).forEach { (key, value) -> env[key] = expand(value, env) }
        return env
    }

    /** Expands ${NAME} references against variables defined so far. */
    private fun expand(value: String, env: Map<String, String>): String =
        VARIABLE.replace(value) { match -> env[match.groupValues[1]] ?: System.getenv(match.groupValues[1]) ?: "" }

    private val VARIABLE = Regex("\\$\\{([A-Za-z_][A-Za-z0-9_]*)\\}")
}
