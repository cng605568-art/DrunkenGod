package io.github.cng605568art.dgrloader.runtime

import android.content.Context
import android.content.Intent
import io.github.cng605568art.dgrloader.data.AppSettings
import io.github.cng605568art.dgrloader.domain.IniOptimizer
import io.github.cng605568art.dgrloader.domain.LaunchArgsBuilder
import io.github.cng605568art.dgrloader.domain.model.CheckStatus
import io.github.cng605568art.dgrloader.domain.model.RuntimeBackendType
import io.github.cng605568art.dgrloader.domain.model.ValidatedGame
import io.github.cng605568art.dgrloader.input.VirtualInputSink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** Everything a backend needs to start the game. */
data class LaunchRequest(
    val settings: AppSettings,
    val game: ValidatedGame?,
    val gpu: GpuInfo?,
)

enum class FixAction {
    SELECT_FOLDER,
    GRANT_ALL_FILES,
    GRANT_OVERLAY,
    INSTALL_RUNTIME,
    GET_TERMUX_X11,
    GET_EXTERNAL_APP,
}

data class PreflightIssue(
    val status: CheckStatus,
    val title: String,
    val detail: String,
    val fix: FixAction? = null,
)

sealed interface SessionState {
    data object Idle : SessionState
    data class Preparing(val step: String) : SessionState
    data class Running(val since: Long, val inputConnected: Boolean) : SessionState
    data class Exited(val exitCode: Int) : SessionState
    data class Failed(val message: String) : SessionState

    val isActive: Boolean get() = this is Preparing || this is Running
}

/** Callbacks from the embedded backend to the foreground service hosting the session. */
interface SessionHooks {
    fun onDisplayReady(displayIntent: Intent)
    fun onGameStarted(x11Socket: File?)
}

data class HandOffResult(
    val appLabel: String,
    val graphicsDriver: String,
    val graphicsReason: String,
    val launched: Boolean,
    val gameFolderPath: String?,
    val exeWindowsPath: String,
    val launchArguments: String,
    val environment: String,
    val batWindowsPath: String?,
    val exportMessage: String,
)

data class ExportResult(
    val success: Boolean,
    val message: String,
    val batWindowsPath: String?,
)

/**
 * Bridge between the UI and the ARM64 translation runtime. Owns installation of the
 * Box64 + Wine package, the embedded game session, and the hand-off to external launchers.
 */
interface RuntimeBridgeManager {
    val installState: StateFlow<InstallState>
    val sessionState: StateFlow<SessionState>
    val sessionLog: StateFlow<List<String>>
    val sessionLogFile: File
    val inputSink: StateFlow<VirtualInputSink?>
    val displayRequests: SharedFlow<Intent>

    fun installedRuntime(): InstalledRuntime?
    suspend fun installRuntime(url: String, sha256: String?)
    suspend fun uninstallRuntime()
    suspend fun deletePrefix()

    fun launchArguments(settings: AppSettings, gpu: GpuInfo?): List<String>
    fun graphicsPlan(settings: AppSettings, gpu: GpuInfo?): GraphicsPlan
    fun environmentPreview(request: LaunchRequest): Map<String, String>
    suspend fun preflight(request: LaunchRequest): List<PreflightIssue>

    suspend fun runEmbeddedSession(request: LaunchRequest, hooks: SessionHooks): Int
    suspend fun stopEmbeddedSession()
    fun setInputSink(sink: VirtualInputSink?)
    fun requestDisplay(intent: Intent)

    suspend fun handOffToExternal(request: LaunchRequest): HandOffResult
    suspend fun exportConfigToGameFolder(request: LaunchRequest): ExportResult
}

class DefaultRuntimeBridgeManager(
    private val context: Context,
    private val paths: RuntimePaths,
    private val ini: IniOptimizer,
    scope: CoroutineScope,
) : RuntimeBridgeManager {

    private val installer = RuntimeInstaller(paths)
    private val log = SessionLog(paths.sessionLog, scope)
    private val _sessionState = MutableStateFlow<SessionState>(SessionState.Idle)
    private val _inputSink = MutableStateFlow<VirtualInputSink?>(null)
    private val _displayRequests = MutableSharedFlow<Intent>(extraBufferCapacity = 4)

    private val embedded = EmbeddedRuntimeBackend(context, paths, installer, ini, log) { state ->
        _sessionState.value = state
    }
    private val external = ExternalLauncherBackend(context, ini)

    override val installState: StateFlow<InstallState> = installer.state
    override val sessionState: StateFlow<SessionState> = _sessionState.asStateFlow()
    override val sessionLog: StateFlow<List<String>> = log.lines
    override val sessionLogFile: File = paths.sessionLog
    override val inputSink: StateFlow<VirtualInputSink?> = _inputSink.asStateFlow()
    override val displayRequests: SharedFlow<Intent> = _displayRequests.asSharedFlow()

    override fun installedRuntime(): InstalledRuntime? = installer.installed()

    override suspend fun installRuntime(url: String, sha256: String?) = installer.install(url, sha256)

    override suspend fun uninstallRuntime() = installer.uninstall()

    override suspend fun deletePrefix() = withContext(Dispatchers.IO) {
        FileOps.deleteTree(paths.prefix)
        paths.prefix.mkdirs()
        Unit
    }

    override fun launchArguments(settings: AppSettings, gpu: GpuInfo?): List<String> =
        LaunchArgsBuilder.build(settings, ini, GraphicsSelector.plan(settings, gpu).api)

    override fun graphicsPlan(settings: AppSettings, gpu: GpuInfo?): GraphicsPlan = GraphicsSelector.plan(settings, gpu)

    override fun environmentPreview(request: LaunchRequest): Map<String, String> {
        val manifest = installer.installed()?.manifest
        return RuntimeEnvironment.build(
            paths = paths,
            manifest = manifest,
            settings = request.settings,
            game = request.game,
            gpu = request.gpu,
            displayMode = manifest?.display ?: request.settings.displayMode,
        )
    }

    override suspend fun preflight(request: LaunchRequest): List<PreflightIssue> = withContext(Dispatchers.IO) {
        when (request.settings.backend) {
            RuntimeBackendType.EMBEDDED -> embedded.preflight(request)
            RuntimeBackendType.EXTERNAL -> external.preflight(request)
        }
    }

    override suspend fun runEmbeddedSession(request: LaunchRequest, hooks: SessionHooks): Int =
        embedded.run(request, hooks)

    override suspend fun stopEmbeddedSession() = embedded.stop()

    override fun setInputSink(sink: VirtualInputSink?) {
        _inputSink.value = sink
        val current = _sessionState.value
        if (current is SessionState.Running) _sessionState.value = current.copy(inputConnected = sink != null)
    }

    override fun requestDisplay(intent: Intent) {
        _displayRequests.tryEmit(intent)
    }

    override suspend fun handOffToExternal(request: LaunchRequest): HandOffResult = external.handOff(request)

    override suspend fun exportConfigToGameFolder(request: LaunchRequest): ExportResult = external.exportConfig(request)
}
