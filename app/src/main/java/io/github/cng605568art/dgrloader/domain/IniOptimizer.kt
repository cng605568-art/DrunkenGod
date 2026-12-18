package io.github.cng605568art.dgrloader.domain

import io.github.cng605568art.dgrloader.domain.model.PerformancePreset
import java.io.File

/**
 * Generates mobile-friendly Unreal Engine 5 configuration for the three presets and merges it
 * into Engine.ini, Scalability.ini and GameUserSettings.ini under
 * %LOCALAPPDATA%\<Project>\Saved\Config\Windows (inside the Wine prefix).
 *
 * The heavy UE5 PC features — Lumen GI/reflections and Virtual Shadow Maps — are always
 * disabled, the frame rate is capped to avoid thermal throttling, and render scale follows
 * the preset.
 */
class IniOptimizer {

    data class Cvar(
        val key: String,
        val battery: String,
        val balanced: String,
        val high: String,
        /** Scalability group this cvar belongs to (used to write Scalability.ini), if any. */
        val group: String? = null,
    ) {
        fun valueFor(preset: PerformancePreset): String = when (preset) {
            PerformancePreset.BATTERY_SAVER -> battery
            PerformancePreset.BALANCED -> balanced
            PerformancePreset.HIGH_QUALITY -> high
        }
    }

    data class IniBundle(val engine: String, val scalability: String, val gameUserSettings: String)

    /** Every console variable written to [SystemSettings] for [preset], in a stable order. */
    fun cvars(preset: PerformancePreset): List<Pair<String, String>> =
        listOf(
            "r.ScreenPercentage" to preset.screenPercentage.toString(),
            "t.MaxFPS" to preset.maxFps.toString(),
        ) + CVARS.map { it.key to it.valueFor(preset) }

    fun generate(
        preset: PerformancePreset,
        fullscreen: Boolean,
        existingEngine: String? = null,
        existingScalability: String? = null,
        existingGameUserSettings: String? = null,
    ): IniBundle = IniBundle(
        engine = mergeEngine(existingEngine, preset),
        scalability = mergeScalability(existingScalability, preset),
        gameUserSettings = mergeGameUserSettings(existingGameUserSettings, preset, fullscreen),
    )

    fun mergeEngine(existing: String?, preset: PerformancePreset): String {
        val doc = IniDocument.parse(existing.ifBlankHeader(preset, ENGINE))
        cvars(preset).forEach { (k, v) -> doc.set(SYSTEM_SETTINGS, k, v) }
        RENDERER_SETTINGS_KEYS.forEach { key ->
            val value = cvars(preset).first { it.first == key }.second
            doc.set(RENDERER_SETTINGS, key, value)
        }
        return doc.render()
    }

    fun mergeScalability(existing: String?, preset: PerformancePreset): String {
        val doc = IniDocument.parse(existing.ifBlankHeader(preset, SCALABILITY))
        val level = preset.scalabilityLevel
        CVARS.filter { it.group != null }.forEach { cvar ->
            doc.set("${cvar.group}@$level", cvar.key, cvar.valueFor(preset))
        }
        doc.set("ResolutionQuality@$level", "r.ScreenPercentage", preset.screenPercentage.toString())
        return doc.render()
    }

    fun mergeGameUserSettings(existing: String?, preset: PerformancePreset, fullscreen: Boolean): String {
        val doc = IniDocument.parse(existing.ifBlankHeader(preset, GAME_USER_SETTINGS))
        val level = preset.scalabilityLevel.toString()
        doc.set(SCALABILITY_GROUPS, "sg.ResolutionQuality", preset.screenPercentage.toString())
        SG_GROUPS.forEach { doc.set(SCALABILITY_GROUPS, "sg.$it", level) }
        // 1 = windowed fullscreen (best behaved under Wine/X11), 2 = windowed.
        val mode = if (fullscreen) "1" else "2"
        val section = GAME_USER_SETTINGS_SECTION
        doc.set(section, "bUseVSync", "False")
        doc.set(section, "bUseDynamicResolution", "False")
        doc.set(section, "ResolutionSizeX", preset.resX.toString())
        doc.set(section, "ResolutionSizeY", preset.resY.toString())
        doc.set(section, "LastUserConfirmedResolutionSizeX", preset.resX.toString())
        doc.set(section, "LastUserConfirmedResolutionSizeY", preset.resY.toString())
        doc.set(section, "FullscreenMode", mode)
        doc.set(section, "LastConfirmedFullscreenMode", mode)
        doc.set(section, "PreferredFullscreenMode", mode)
        doc.set(section, "FrameRateLimit", "%d.000000".format(preset.maxFps))
        return doc.render()
    }

    /**
     * The essential overrides as a UE command-line argument (-ini:Engine:[Section]:Key=Value,...),
     * so they apply even when the config files live somewhere this app cannot write.
     */
    fun cliOverrides(preset: PerformancePreset): String {
        val values = cvars(preset).toMap()
        return "-ini:Engine:" + CLI_KEYS.joinToString(",") { key -> "[$SYSTEM_SETTINGS]:$key=${values.getValue(key)}" }
    }

    /** Merges the preset into the three files inside [dir], creating it if needed. */
    fun writeToDirectory(dir: File, preset: PerformancePreset, fullscreen: Boolean): List<File> {
        dir.mkdirs()
        val engine = File(dir, ENGINE)
        val scalability = File(dir, SCALABILITY)
        val gus = File(dir, GAME_USER_SETTINGS)
        val bundle = generate(
            preset = preset,
            fullscreen = fullscreen,
            existingEngine = IniDocument.readText(engine),
            existingScalability = IniDocument.readText(scalability),
            existingGameUserSettings = IniDocument.readText(gus),
        )
        engine.writeText(bundle.engine)
        scalability.writeText(bundle.scalability)
        gus.writeText(bundle.gameUserSettings)
        return listOf(engine, scalability, gus)
    }

    private fun String?.ifBlankHeader(preset: PerformancePreset, file: String): String =
        if (this.isNullOrBlank()) {
            "; $file generated by DGR Mobile Loader (unofficial) — preset: ${preset.title}\n" +
                "; Values merged by the loader are overwritten on every launch; other lines are kept.\n"
        } else {
            this
        }

    companion object {
        const val ENGINE = "Engine.ini"
        const val SCALABILITY = "Scalability.ini"
        const val GAME_USER_SETTINGS = "GameUserSettings.ini"
        const val SYSTEM_SETTINGS = "SystemSettings"
        const val RENDERER_SETTINGS = "/Script/Engine.RendererSettings"
        const val SCALABILITY_GROUPS = "ScalabilityGroups"
        const val GAME_USER_SETTINGS_SECTION = "/Script/Engine.GameUserSettings"

        val CVARS = listOf(
            // Lumen off: the single biggest GPU cost in UE5 and unusable on mobile GPUs.
            Cvar("r.DynamicGlobalIlluminationMethod", "0", "0", "0", "GlobalIlluminationQuality"),
            Cvar("r.Lumen.DiffuseIndirect.Allow", "0", "0", "0", "GlobalIlluminationQuality"),
            Cvar("r.ReflectionMethod", "0", "0", "2", "ReflectionQuality"),
            Cvar("r.Lumen.Reflections.Allow", "0", "0", "0", "ReflectionQuality"),
            Cvar("r.SSR.Quality", "0", "0", "2", "ReflectionQuality"),
            // Virtual Shadow Maps off: fall back to cheap cascaded shadow maps.
            Cvar("r.Shadow.Virtual.Enable", "0", "0", "0", "ShadowQuality"),
            Cvar("r.Shadow.MaxResolution", "512", "1024", "2048", "ShadowQuality"),
            Cvar("r.Shadow.CSM.MaxCascades", "1", "2", "3", "ShadowQuality"),
            Cvar("r.Shadow.DistanceScale", "0.6", "0.8", "1.0", "ShadowQuality"),
            Cvar("r.ContactShadows", "0", "0", "1", "ShadowQuality"),
            Cvar("r.ViewDistanceScale", "0.6", "0.8", "1.0", "ViewDistanceQuality"),
            Cvar("r.SkeletalMeshLODBias", "1", "0", "0", "ViewDistanceQuality"),
            Cvar("r.AntiAliasingMethod", "1", "2", "2", "AntiAliasingQuality"),
            Cvar("r.PostProcessAAQuality", "2", "3", "4", "AntiAliasingQuality"),
            Cvar("r.MotionBlurQuality", "0", "0", "0", "PostProcessQuality"),
            Cvar("r.DepthOfFieldQuality", "0", "1", "2", "PostProcessQuality"),
            Cvar("r.BloomQuality", "1", "2", "4", "PostProcessQuality"),
            Cvar("r.LensFlareQuality", "0", "0", "1", "PostProcessQuality"),
            Cvar("r.SceneColorFringeQuality", "0", "0", "0", "PostProcessQuality"),
            Cvar("r.AmbientOcclusionLevels", "0", "0", "1", "PostProcessQuality"),
            Cvar("r.VolumetricFog", "0", "0", "1", "EffectsQuality"),
            Cvar("r.RefractionQuality", "0", "1", "2", "EffectsQuality"),
            Cvar("r.MaxAnisotropy", "2", "4", "8", "TextureQuality"),
            Cvar("r.Streaming.PoolSize", "800", "1200", "1800", "TextureQuality"),
            Cvar("foliage.DensityScale", "0.4", "0.7", "1.0", "FoliageQuality"),
            Cvar("grass.DensityScale", "0.4", "0.7", "1.0", "FoliageQuality"),
            Cvar("r.Nanite.MaxPixelsPerEdge", "4", "2", "1"),
            Cvar("r.VSync", "0", "0", "0"),
            Cvar("r.OneFrameThreadLag", "1", "1", "1"),
            Cvar("r.ShaderPipelineCache.Enabled", "1", "1", "1"),
            Cvar("r.Streaming.LimitPoolSizeToVRAM", "1", "1", "1"),
        )

        private val RENDERER_SETTINGS_KEYS = listOf(
            "r.DynamicGlobalIlluminationMethod",
            "r.ReflectionMethod",
            "r.Shadow.Virtual.Enable",
        )

        private val CLI_KEYS = listOf(
            "r.DynamicGlobalIlluminationMethod",
            "r.ReflectionMethod",
            "r.Shadow.Virtual.Enable",
            "r.ScreenPercentage",
            "t.MaxFPS",
        )

        private val SG_GROUPS = listOf(
            "ViewDistanceQuality",
            "AntiAliasingQuality",
            "ShadowQuality",
            "GlobalIlluminationQuality",
            "ReflectionQuality",
            "PostProcessQuality",
            "TextureQuality",
            "EffectsQuality",
            "FoliageQuality",
            "ShadingQuality",
        )
    }
}
