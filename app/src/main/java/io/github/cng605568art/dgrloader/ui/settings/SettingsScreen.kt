package io.github.cng605568art.dgrloader.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cng605568art.dgrloader.AppContainer
import io.github.cng605568art.dgrloader.BuildConfig
import io.github.cng605568art.dgrloader.appContainer
import io.github.cng605568art.dgrloader.data.AppSettings
import io.github.cng605568art.dgrloader.data.SettingsRepository
import io.github.cng605568art.dgrloader.domain.model.DisplayMode
import io.github.cng605568art.dgrloader.runtime.ExternalLauncherBackend
import io.github.cng605568art.dgrloader.runtime.GpuInfo
import io.github.cng605568art.dgrloader.runtime.LaunchRequest
import io.github.cng605568art.dgrloader.ui.components.ChoiceChips
import io.github.cng605568art.dgrloader.ui.components.DisclaimerCard
import io.github.cng605568art.dgrloader.ui.components.LabeledSwitch
import io.github.cng605568art.dgrloader.ui.components.SectionCard
import io.github.cng605568art.dgrloader.ui.components.SmallActionButton
import io.github.cng605568art.dgrloader.ui.icons.DgrIcons
import io.github.cng605568art.dgrloader.ui.theme.DgrColors
import io.github.cng605568art.dgrloader.ui.theme.MonoStyle
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private val repo: SettingsRepository = container.settings

    val settings: StateFlow<AppSettings?> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _gpu = MutableStateFlow<GpuInfo?>(null)
    val gpu: StateFlow<GpuInfo?> = _gpu.asStateFlow()

    init {
        viewModelScope.launch { _gpu.value = container.gpuProbe.probe() }
    }

    fun update(block: suspend SettingsRepository.() -> Unit) {
        viewModelScope.launch { repo.block() }
    }

    fun environmentPreview(settings: AppSettings, gpu: GpuInfo?): String =
        container.runtimeBridge.environmentPreview(LaunchRequest(settings, null, gpu))
            .entries.joinToString("\n") { "${it.key}=${it.value}" }

    fun launchArguments(settings: AppSettings, gpu: GpuInfo?): String =
        container.runtimeBridge.launchArguments(settings, gpu).joinToString(" ")

    fun uninstallRuntime() = viewModelScope.launch {
        container.runtimeBridge.uninstallRuntime()
        _messages.emit("Runtime package removed")
    }

    fun deletePrefix() = viewModelScope.launch {
        container.runtimeBridge.deletePrefix()
        _messages.emit("Wine prefix deleted — it will be recreated on next launch")
    }

    fun exportConfig() = viewModelScope.launch {
        val current = repo.current()
        val uri = current.gameTreeUri
        if (uri == null) {
            _messages.emit("Select a game folder first")
            return@launch
        }
        val report = container.validator.validate(uri)
        val gpu = container.gpuProbe.probe()
        val result = container.runtimeBridge.exportConfigToGameFolder(LaunchRequest(current, report.game, gpu))
        _messages.emit(result.message)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onOpenHudEditor: () -> Unit) {
    val container = LocalContext.current.appContainer
    val vm: SettingsViewModel = viewModel { SettingsViewModel(container) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val gpu by vm.gpu.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current
    var confirm by remember { mutableStateOf<ConfirmAction?>(null) }

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(DgrIcons.Back, contentDescription = "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        val s = settings ?: return@Scaffold
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                SectionCard(title = "Runtime package", icon = DgrIcons.Download) {
                    SettingField(
                        label = "Runtime package URL (.tar.xz / .tar.gz)",
                        initial = s.runtimeUrl,
                        onCommit = { value -> vm.update { setRuntimeUrl(value) } },
                    )
                    SettingField(
                        label = "Expected SHA-256 (optional)",
                        initial = s.runtimeSha256,
                        onCommit = { value -> vm.update { setRuntimeSha256(value) } },
                    )
                    Text(
                        "Packages must contain manifest.json and an entrypoint script — see docs/RUNTIME_PACKAGE.md. " +
                            "Publish one to this repository's Releases with the \"Publish runtime package\" workflow.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("Display server", style = MaterialTheme.typography.labelLarge)
                    ChoiceChips(
                        options = DisplayMode.entries,
                        selected = s.displayMode,
                        label = { it.label },
                        onSelect = { mode -> vm.update { setDisplayMode(mode) } },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SmallActionButton("Remove runtime", DgrIcons.Delete, onClick = { confirm = ConfirmAction.UNINSTALL })
                        SmallActionButton("Delete Wine prefix", DgrIcons.Delete, onClick = { confirm = ConfirmAction.PREFIX })
                    }
                }
            }
            item {
                SectionCard(title = "Launch options", icon = DgrIcons.Tune, accent = DgrColors.Primary) {
                    LabeledSwitch("Skip splash (-nosplash)", null, s.noSplash) { v -> vm.update { setNoSplash(v) } }
                    LabeledSwitch("Use all CPU cores (-USEALLAVAILABLECORES)", null, s.useAllCores) { v -> vm.update { setUseAllCores(v) } }
                    LabeledSwitch("Fullscreen (-fullscreen)", "Off = -windowed", s.fullscreen) { v -> vm.update { setFullscreen(v) } }
                    LabeledSwitch(
                        "Pass .ini overrides on the command line",
                        "Adds -ini:Engine:[SystemSettings]:… so the preset applies even if the config files are replaced",
                        s.iniCliOverrides,
                    ) { v -> vm.update { setIniCliOverrides(v) } }
                    LabeledSwitch("DXVK FPS counter", "Sets DXVK_HUD=fps,frametimes", s.showFps) { v -> vm.update { setShowFps(v) } }
                    SettingField(
                        label = "Extra UE5 arguments",
                        initial = s.extraArgs,
                        onCommit = { value -> vm.update { setExtraArgs(value) } },
                    )
                    SettingField(
                        label = "Custom environment variables (KEY=VALUE per line)",
                        initial = s.customEnv,
                        singleLine = false,
                        onCommit = { value -> vm.update { setCustomEnv(value) } },
                    )
                    Text("Command line", style = MaterialTheme.typography.labelLarge)
                    Text(vm.launchArguments(s, gpu), style = MonoStyle)
                    Text("Environment passed to the runtime", style = MaterialTheme.typography.labelLarge)
                    Text(vm.environmentPreview(s, gpu), style = MonoStyle)
                }
            }
            item {
                SectionCard(title = "External app hand-off", icon = DgrIcons.OpenExternal) {
                    ChoiceChips(
                        options = ExternalLauncherBackend.KNOWN_APPS,
                        selected = ExternalLauncherBackend.KNOWN_APPS.firstOrNull { it.packageName == s.externalPackage },
                        label = { it?.label ?: "" },
                        onSelect = { app -> if (app != null) vm.update { setExternalPackage(app.packageName) } },
                    )
                    SettingField(
                        label = "Package name",
                        initial = s.externalPackage,
                        onCommit = { value -> vm.update { setExternalPackage(value) } },
                    )
                    SmallActionButton(
                        "Write .ini preset + DGR-Launch.bat to game folder",
                        DgrIcons.Export,
                        onClick = { vm.exportConfig() },
                    )
                }
            }
            item {
                SectionCard(title = "Touch HUD", icon = DgrIcons.Gamepad, accent = DgrColors.Warning) {
                    LabeledSwitch("Show touch controls in game", "Needs \"Display over other apps\"", s.hudEnabled) { v ->
                        vm.update { setHudEnabled(v) }
                    }
                    LabeledSwitch(
                        "Auto-hide when a controller is connected",
                        "Bluetooth/USB Xbox, PlayStation, Backbone…",
                        s.hudAutoHide,
                    ) { v -> vm.update { setHudAutoHide(v) } }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SmallActionButton("Edit layout", DgrIcons.Edit, onClick = onOpenHudEditor)
                        SmallActionButton("Reset layout", DgrIcons.Refresh, onClick = { vm.update { resetHudLayout() } })
                    }
                }
            }
            item {
                SectionCard(title = "About", icon = DgrIcons.Info) {
                    DisclaimerCard()
                    Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { uriHandler.openUri("https://github.com/cng605568-art/DrunkenGod") }) {
                        Text("Source code & documentation")
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    confirm?.let { action ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(action.title) },
            text = { Text(action.message) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    when (action) {
                        ConfirmAction.UNINSTALL -> vm.uninstallRuntime()
                        ConfirmAction.PREFIX -> vm.deletePrefix()
                    }
                }) { Text("Delete", color = DgrColors.Error) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

private enum class ConfirmAction(val title: String, val message: String) {
    UNINSTALL(
        "Remove runtime package?",
        "The downloaded Box64 + Wine files are deleted from this app. You can download them again later.",
    ),
    PREFIX(
        "Delete Wine prefix?",
        "Deletes the virtual C: drive inside this app, including the game's saves and settings stored in " +
            "%LOCALAPPDATA%. Your Steam game folder is not touched. This cannot be undone.",
    ),
}

/** Text field that keeps its own editing state and saves every change. */
@Composable
private fun SettingField(label: String, initial: String, onCommit: (String) -> Unit, singleLine: Boolean = true) {
    var text by rememberSaveable { mutableStateOf(initial) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            onCommit(it)
        },
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 3,
        textStyle = if (singleLine) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    )
}
