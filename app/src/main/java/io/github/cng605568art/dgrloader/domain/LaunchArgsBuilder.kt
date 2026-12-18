package io.github.cng605568art.dgrloader.domain

import io.github.cng605568art.dgrloader.data.AppSettings
import io.github.cng605568art.dgrloader.domain.model.GraphicsApi

/** Builds the Unreal Engine command line and parses user-supplied argument/env text. */
object LaunchArgsBuilder {

    /** [api] is the rendering API actually used (non-Adreno GPUs are forced to DirectX 11). */
    fun build(settings: AppSettings, ini: IniOptimizer, api: GraphicsApi = settings.graphicsApi): List<String> {
        val preset = settings.preset
        val args = mutableListOf(
            api.cliFlag,
            "-ResX=${preset.resX}",
            "-ResY=${preset.resY}",
            if (settings.fullscreen) "-fullscreen" else "-windowed",
        )
        if (settings.noSplash) args += "-nosplash"
        if (settings.useAllCores) args += "-USEALLAVAILABLECORES"
        if (settings.iniCliOverrides) args += ini.cliOverrides(preset)
        args += splitArgs(settings.extraArgs)
        return args
    }

    fun render(args: List<String>): String = args.joinToString(" ") { quoteIfNeeded(it) }

    fun quoteIfNeeded(arg: String): String =
        if (arg.isEmpty() || arg.any { it.isWhitespace() || it == '"' }) "\"" + arg.replace("\"", "\\\"") + "\"" else arg

    /** Splits a command line, honouring single and double quotes. */
    fun splitArgs(text: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var hasToken = false
        for (c in text) {
            when {
                quote != null && c == quote -> quote = null
                quote == null && (c == '"' || c == '\'') -> {
                    quote = c
                    hasToken = true
                }
                quote == null && c.isWhitespace() -> {
                    if (hasToken) {
                        result += current.toString()
                        current.clear()
                        hasToken = false
                    }
                }
                else -> {
                    current.append(c)
                    hasToken = true
                }
            }
        }
        if (hasToken) result += current.toString()
        return result
    }

    /**
     * Parses environment variables written as KEY=VALUE, one per line or space separated.
     * Lines starting with # are comments. Invalid names are ignored.
     */
    fun parseEnv(text: String): LinkedHashMap<String, String> {
        val env = linkedMapOf<String, String>()
        text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .flatMap { splitArgs(it) }
            .forEach { token ->
                val eq = token.indexOf('=')
                if (eq > 0) {
                    val key = token.substring(0, eq)
                    if (ENV_NAME.matches(key)) env[key] = token.substring(eq + 1)
                }
            }
        return env
    }

    private val ENV_NAME = Regex("[A-Za-z_][A-Za-z0-9_]*")
}
