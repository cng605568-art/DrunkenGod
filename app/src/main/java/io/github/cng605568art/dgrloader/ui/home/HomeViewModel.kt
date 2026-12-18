package io.github.cng605568art.dgrloader.ui.home

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.cng605568art.dgrloader.AppContainer
import io.github.cng605568art.dgrloader.data.AppSettings
import io.github.cng605568art.dgrloader.domain.IniOptimizer
import io.github.cng605568art.dgrloader.domain.model.GraphicsApi
import io.github.cng605568art.dgrloader.domain.model.PerformancePreset
import io.github.cng605568art.dgrloader.domain.model.RuntimeBackendType
import io.github.cng605568art.dgrloader.domain.model.ValidationReport
import io.github.cng605568art.dgrloader.input.ControllerInfo
import io.github.cng605568art.dgrloader.runtime.GameSessionService
import io.github.cng605568art.dgrloader.runtime.GpuInfo
import io.github.cng605568art.dgrloader.runtime.HandOffResult
import io.github.cng605568art.dgrloader.runtime.InstallState
import io.github.cng605568art.dgrloader.runtime.LaunchRequest
import io.github.cng605568art.dgrloader.runtime.PreflightIssue
import io.github.cng605568art.dgrloader.runtime.RuntimeInstallService
import io.github.cng605568art.dgrloader.runtime.SessionState
import io.github.cng605568art.dgrloader.runtime.TermuxX11Display
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PermissionState(
    val allFilesAccess: Boolean = false,
    val overlay: Boolean = false,
    val notifications: Boolean = true,
)

data class HomeUiState(
    val settings: AppSettings? = null,
    val report: ValidationReport? = null,
    val validating: Boolean = false,
    val install: InstallState = InstallState.NotInstalled,
    val session: SessionState = SessionState.Idle,
    val gpu: GpuInfo? = null,
    val preflight: List<PreflightIssue> = emptyList(),
    val permissions: PermissionState = PermissionState(),
    val termuxX11Installed: Boolean = false,
    val controllers: List<ControllerInfo> = emptyList(),
    val handOff: HandOffResult? = null,
    val iniPreview: String? = null,
    val launching: Boolean = false,
)

class HomeViewModel(
    private val app: Application,
    private val container: AppContainer,
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var lastValidatedUri: String? = null
    private var validateJob: Job? = null
    private var preflightJob: Job? = null

    init {
        viewModelScope.launch {
            container.settings.settings.collect { settings ->
                _state.update { it.copy(settings = settings) }
                if (settings.gameTreeUri != lastValidatedUri) {
                    lastValidatedUri = settings.gameTreeUri
                    revalidate()
                } else {
                    recomputePreflight()
                }
            }
        }
        viewModelScope.launch {
            container.runtimeBridge.installState.collect { install ->
                _state.update { it.copy(install = install) }
                if (!install.isBusy) recomputePreflight()
            }
        }
        viewModelScope.launch {
            container.runtimeBridge.sessionState.collect { session -> _state.update { it.copy(session = session) } }
        }
        viewModelScope.launch {
            container.controllerMonitor.controllers.collect { list -> _state.update { it.copy(controllers = list) } }
        }
        viewModelScope.launch {
            val gpu = container.gpuProbe.probe()
            _state.update { it.copy(gpu = gpu) }
            recomputePreflight()
        }
        refreshEnvironment()
    }

    /** Re-checks permissions and helper apps (called on every resume). */
    fun refreshEnvironment() {
        _state.update {
            it.copy(
                permissions = computePermissions(),
                termuxX11Installed = TermuxX11Display.isInstalled(app),
            )
        }
        if (lastValidatedUri != null) revalidate() else recomputePreflight()
    }

    fun acceptDisclaimer() {
        viewModelScope.launch { container.settings.setDisclaimerAccepted() }
    }

    fun onFolderPicked(uri: Uri?) {
        if (uri == null) return
        val resolver = app.contentResolver
        val readWrite = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val granted = runCatching { resolver.takePersistableUriPermission(uri, readWrite) }
            .recoverCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            .isSuccess
        if (!granted) {
            _messages.tryEmit("Android did not allow persistent access to that folder. Try a folder on internal storage.")
            return
        }
        // Release grants for previously selected folders (Android limits how many an app may hold).
        resolver.persistedUriPermissions
            .filter { it.uri != uri }
            .forEach { old ->
                val flags = (if (old.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                    (if (old.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
                runCatching { resolver.releasePersistableUriPermission(old.uri, flags) }
            }
        val uriString = uri.toString()
        lastValidatedUri = uriString
        viewModelScope.launch { container.settings.setGameTreeUri(uriString) }
        revalidate(uriString)
    }

    fun revalidate() = revalidate(null)

    private fun revalidate(explicitUri: String?) {
        val uri = explicitUri ?: _state.value.settings?.gameTreeUri ?: lastValidatedUri
        validateJob?.cancel()
        if (uri == null) {
            _state.update { it.copy(report = null, validating = false) }
            recomputePreflight()
            return
        }
        validateJob = viewModelScope.launch {
            _state.update { it.copy(validating = true) }
            val report = container.validator.validate(uri)
            _state.update { it.copy(report = report, validating = false) }
            recomputePreflight()
        }
    }

    fun setPreset(preset: PerformancePreset) = viewModelScope.launch { container.settings.setPreset(preset) }
    fun setGraphicsApi(api: GraphicsApi) = viewModelScope.launch { container.settings.setGraphicsApi(api) }
    fun setBackend(backend: RuntimeBackendType) = viewModelScope.launch { container.settings.setBackend(backend) }
    fun setExternalPackage(pkg: String) = viewModelScope.launch { container.settings.setExternalPackage(pkg) }

    fun installRuntime() {
        val settings = _state.value.settings ?: return
        RuntimeInstallService.start(app, settings.runtimeUrl, settings.runtimeSha256.ifBlank { null })
    }

    fun cancelInstall() = RuntimeInstallService.cancel(app)

    fun launch() {
        val settings = _state.value.settings ?: return
        when (settings.backend) {
            RuntimeBackendType.EMBEDDED -> GameSessionService.start(app)
            RuntimeBackendType.EXTERNAL -> viewModelScope.launch {
                _state.update { it.copy(launching = true) }
                val result = container.runtimeBridge.handOffToExternal(request(settings))
                _state.update { it.copy(handOff = result, launching = false) }
            }
        }
    }

    fun stop() = GameSessionService.stop(app)

    fun dismissHandOff() = _state.update { it.copy(handOff = null) }

    fun showIniPreview() {
        val settings = _state.value.settings ?: return
        val bundle = container.iniOptimizer.generate(settings.preset, settings.fullscreen)
        val args = container.runtimeBridge.launchArguments(settings, _state.value.gpu).joinToString(" ")
        val text = buildString {
            append("; ===== ").append(IniOptimizer.ENGINE).append(" =====\n").append(bundle.engine).append('\n')
            append("; ===== ").append(IniOptimizer.SCALABILITY).append(" =====\n").append(bundle.scalability).append('\n')
            append("; ===== ").append(IniOptimizer.GAME_USER_SETTINGS).append(" =====\n").append(bundle.gameUserSettings).append('\n')
            append("; ===== Launch arguments =====\n").append(args).append('\n')
        }
        _state.update { it.copy(iniPreview = text) }
    }

    fun dismissIniPreview() = _state.update { it.copy(iniPreview = null) }

    private fun request(settings: AppSettings): LaunchRequest =
        LaunchRequest(settings, _state.value.report?.game, _state.value.gpu)

    private fun recomputePreflight() {
        val settings = _state.value.settings ?: return
        preflightJob?.cancel()
        preflightJob = viewModelScope.launch {
            val issues = container.runtimeBridge.preflight(request(settings))
            _state.update { it.copy(preflight = issues) }
        }
    }

    private fun computePermissions(): PermissionState {
        val legacyGranted = ContextCompat.checkSelfPermission(app, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
        val allFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager() || legacyGranted
        } else {
            legacyGranted
        }
        return PermissionState(
            allFilesAccess = allFiles,
            overlay = Settings.canDrawOverlays(app),
            notifications = NotificationManagerCompat.from(app).areNotificationsEnabled(),
        )
    }
}
