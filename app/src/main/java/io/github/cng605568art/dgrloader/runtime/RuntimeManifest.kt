package io.github.cng605568art.dgrloader.runtime

import io.github.cng605568art.dgrloader.domain.model.DisplayMode
import org.json.JSONObject

/**
 * manifest.json at the root of a runtime package. See docs/RUNTIME_PACKAGE.md.
 */
data class RuntimeManifest(
    val name: String,
    val version: String,
    /** Shell script run as: /system/bin/sh <entrypoint> <init|run|stop> [args...] */
    val entrypoint: String,
    val arch: String,
    /** Overrides the user's display choice when the package knows what it needs. */
    val display: DisplayMode?,
    /** X11 socket path relative to the package (only for display = "package"), used by the touch HUD. */
    val x11Socket: String?,
    val requiresAdreno: Boolean,
    /** Vulkan ICD JSON per driver id ("turnip", "vortek"), relative to the package root. */
    val vulkanIcds: Map<String, String>,
    val env: Map<String, String>,
    val description: String,
) {
    fun toJson(): JSONObject {
        val envJson = JSONObject()
        env.forEach { (k, v) -> envJson.put(k, v) }
        val icdJson = JSONObject()
        vulkanIcds.forEach { (k, v) -> icdJson.put(k, v) }
        return JSONObject()
            .put("name", name)
            .put("version", version)
            .put("entrypoint", entrypoint)
            .put("arch", arch)
            .put("display", when (display) {
                DisplayMode.PACKAGE -> "package"
                DisplayMode.TERMUX_X11 -> "termux-x11"
                null -> ""
            })
            .put("x11Socket", x11Socket ?: "")
            .put("requiresAdreno", requiresAdreno)
            .put("vulkanIcds", icdJson)
            .put("env", envJson)
            .put("description", description)
    }

    companion object {
        const val FILE_NAME = "manifest.json"

        fun parse(text: String): RuntimeManifest = fromJson(JSONObject(text))

        fun fromJson(o: JSONObject): RuntimeManifest {
            val entry = o.optString("entrypoint").trim()
            require(entry.isNotEmpty()) { "manifest.json is missing \"entrypoint\"" }
            require(!entry.startsWith("/") && entry.split('/').none { it == ".." }) {
                "\"entrypoint\" must be a relative path inside the package"
            }
            val env = linkedMapOf<String, String>()
            o.optJSONObject("env")?.let { envObj ->
                envObj.keys().forEach { key -> env[key] = envObj.optString(key) }
            }
            val icds = linkedMapOf<String, String>()
            o.optJSONObject("vulkanIcds")?.let { icdObj ->
                icdObj.keys().forEach { key ->
                    val path = icdObj.optString(key).trim()
                    require(!path.startsWith("/") && path.split('/').none { it == ".." }) {
                        "\"vulkanIcds.$key\" must be a relative path inside the package"
                    }
                    if (path.isNotEmpty()) icds[key.lowercase()] = path
                }
            }
            return RuntimeManifest(
                name = o.optString("name").ifBlank { "Unnamed runtime" },
                version = o.optString("version").ifBlank { "0" },
                entrypoint = entry,
                arch = o.optString("arch").ifBlank { "arm64-v8a" },
                display = when (o.optString("display")) {
                    "package" -> DisplayMode.PACKAGE
                    "termux-x11" -> DisplayMode.TERMUX_X11
                    else -> null
                },
                x11Socket = o.optString("x11Socket").ifBlank { null },
                requiresAdreno = o.optBoolean("requiresAdreno", false),
                vulkanIcds = icds,
                env = env,
                description = o.optString("description"),
            )
        }
    }
}

data class InstalledRuntime(
    val manifest: RuntimeManifest,
    val sourceUrl: String,
    val installedAt: Long,
) {
    fun toJson(): String = JSONObject()
        .put("manifest", manifest.toJson())
        .put("sourceUrl", sourceUrl)
        .put("installedAt", installedAt)
        .toString(2)

    companion object {
        fun fromJson(text: String): InstalledRuntime {
            val o = JSONObject(text)
            return InstalledRuntime(
                manifest = RuntimeManifest.fromJson(o.getJSONObject("manifest")),
                sourceUrl = o.optString("sourceUrl"),
                installedAt = o.optLong("installedAt"),
            )
        }
    }
}
