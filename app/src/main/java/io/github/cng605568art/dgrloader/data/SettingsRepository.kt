package io.github.cng605568art.dgrloader.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.cng605568art.dgrloader.domain.model.DisplayMode
import io.github.cng605568art.dgrloader.domain.model.GraphicsApi
import io.github.cng605568art.dgrloader.domain.model.HudLayout
import io.github.cng605568art.dgrloader.domain.model.PerformancePreset
import io.github.cng605568art.dgrloader.domain.model.RuntimeBackendType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dgrDataStore: DataStore<Preferences> by preferencesDataStore(name = "dgr_settings")

data class AppSettings(
    val disclaimerAccepted: Boolean,
    val gameTreeUri: String?,
    val preset: PerformancePreset,
    val graphicsApi: GraphicsApi,
    val extraArgs: String,
    val iniCliOverrides: Boolean,
    val noSplash: Boolean,
    val useAllCores: Boolean,
    val fullscreen: Boolean,
    val showFps: Boolean,
    val backend: RuntimeBackendType,
    val displayMode: DisplayMode,
    val runtimeUrl: String,
    val runtimeSha256: String,
    val customEnv: String,
    val externalPackage: String,
    val hudEnabled: Boolean,
    val hudAutoHide: Boolean,
    val hudLayout: HudLayout,
)

/** All user settings, persisted with Jetpack DataStore so they survive app restarts and reboots. */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val DISCLAIMER = booleanPreferencesKey("disclaimer_accepted")
        val TREE_URI = stringPreferencesKey("game_tree_uri")
        val PRESET = stringPreferencesKey("preset")
        val GRAPHICS_API = stringPreferencesKey("graphics_api")
        val EXTRA_ARGS = stringPreferencesKey("extra_args")
        val INI_CLI = booleanPreferencesKey("ini_cli_overrides")
        val NO_SPLASH = booleanPreferencesKey("no_splash")
        val ALL_CORES = booleanPreferencesKey("use_all_cores")
        val FULLSCREEN = booleanPreferencesKey("fullscreen")
        val SHOW_FPS = booleanPreferencesKey("show_fps")
        val BACKEND = stringPreferencesKey("backend")
        val DISPLAY_MODE = stringPreferencesKey("display_mode")
        val RUNTIME_URL = stringPreferencesKey("runtime_url")
        val RUNTIME_SHA = stringPreferencesKey("runtime_sha256")
        val CUSTOM_ENV = stringPreferencesKey("custom_env")
        val EXTERNAL_PACKAGE = stringPreferencesKey("external_package")
        val HUD_ENABLED = booleanPreferencesKey("hud_enabled")
        val HUD_AUTO_HIDE = booleanPreferencesKey("hud_auto_hide")
        val HUD_LAYOUT = stringPreferencesKey("hud_layout_json")
    }

    val settings: Flow<AppSettings> = context.dgrDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            AppSettings(
                disclaimerAccepted = p[Keys.DISCLAIMER] ?: false,
                gameTreeUri = p[Keys.TREE_URI]?.takeIf { it.isNotBlank() },
                preset = PerformancePreset.fromName(p[Keys.PRESET]),
                graphicsApi = GraphicsApi.fromName(p[Keys.GRAPHICS_API]),
                extraArgs = p[Keys.EXTRA_ARGS] ?: "",
                iniCliOverrides = p[Keys.INI_CLI] ?: true,
                noSplash = p[Keys.NO_SPLASH] ?: true,
                useAllCores = p[Keys.ALL_CORES] ?: true,
                fullscreen = p[Keys.FULLSCREEN] ?: true,
                showFps = p[Keys.SHOW_FPS] ?: false,
                backend = RuntimeBackendType.fromName(p[Keys.BACKEND]),
                displayMode = DisplayMode.fromName(p[Keys.DISPLAY_MODE]),
                runtimeUrl = p[Keys.RUNTIME_URL]?.takeIf { it.isNotBlank() } ?: DEFAULT_RUNTIME_URL,
                runtimeSha256 = p[Keys.RUNTIME_SHA] ?: "",
                customEnv = p[Keys.CUSTOM_ENV] ?: "",
                externalPackage = p[Keys.EXTERNAL_PACKAGE]?.takeIf { it.isNotBlank() } ?: DEFAULT_EXTERNAL_PACKAGE,
                hudEnabled = p[Keys.HUD_ENABLED] ?: true,
                hudAutoHide = p[Keys.HUD_AUTO_HIDE] ?: true,
                hudLayout = HudLayout.fromJson(p[Keys.HUD_LAYOUT]),
            )
        }
        .distinctUntilChanged()

    suspend fun current(): AppSettings = settings.first()

    suspend fun setDisclaimerAccepted() = put(Keys.DISCLAIMER, true)
    suspend fun setGameTreeUri(uri: String?) = put(Keys.TREE_URI, uri ?: "")
    suspend fun setPreset(preset: PerformancePreset) = put(Keys.PRESET, preset.name)
    suspend fun setGraphicsApi(api: GraphicsApi) = put(Keys.GRAPHICS_API, api.name)
    suspend fun setExtraArgs(value: String) = put(Keys.EXTRA_ARGS, value)
    suspend fun setIniCliOverrides(value: Boolean) = put(Keys.INI_CLI, value)
    suspend fun setNoSplash(value: Boolean) = put(Keys.NO_SPLASH, value)
    suspend fun setUseAllCores(value: Boolean) = put(Keys.ALL_CORES, value)
    suspend fun setFullscreen(value: Boolean) = put(Keys.FULLSCREEN, value)
    suspend fun setShowFps(value: Boolean) = put(Keys.SHOW_FPS, value)
    suspend fun setBackend(value: RuntimeBackendType) = put(Keys.BACKEND, value.name)
    suspend fun setDisplayMode(value: DisplayMode) = put(Keys.DISPLAY_MODE, value.name)
    suspend fun setRuntimeUrl(value: String) = put(Keys.RUNTIME_URL, value.trim())
    suspend fun setRuntimeSha256(value: String) = put(Keys.RUNTIME_SHA, value.trim())
    suspend fun setCustomEnv(value: String) = put(Keys.CUSTOM_ENV, value)
    suspend fun setExternalPackage(value: String) = put(Keys.EXTERNAL_PACKAGE, value.trim())
    suspend fun setHudEnabled(value: Boolean) = put(Keys.HUD_ENABLED, value)
    suspend fun setHudAutoHide(value: Boolean) = put(Keys.HUD_AUTO_HIDE, value)
    suspend fun saveHudLayout(layout: HudLayout) = put(Keys.HUD_LAYOUT, layout.toJson())
    suspend fun resetHudLayout() = put(Keys.HUD_LAYOUT, HudLayout.DEFAULT.toJson())

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        context.dgrDataStore.edit { it[key] = value }
    }

    companion object {
        /**
         * Default runtime location: a release asset of this repository. Publish one with the
         * "Publish runtime package" workflow, or paste any other package URL in Settings.
         */
        const val DEFAULT_RUNTIME_URL =
            "https://github.com/cng605568-art/DrunkenGod/releases/latest/download/dgr-runtime-arm64.tar.xz"
        const val DEFAULT_EXTERNAL_PACKAGE = "com.winlator"
    }
}
