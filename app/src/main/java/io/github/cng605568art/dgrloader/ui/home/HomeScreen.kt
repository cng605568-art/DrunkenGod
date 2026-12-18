package io.github.cng605568art.dgrloader.ui.home

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cng605568art.dgrloader.appContainer
import io.github.cng605568art.dgrloader.data.AppSettings
import io.github.cng605568art.dgrloader.domain.model.CheckStatus
import io.github.cng605568art.dgrloader.domain.model.GraphicsApi
import io.github.cng605568art.dgrloader.domain.model.PerformancePreset
import io.github.cng605568art.dgrloader.domain.model.RuntimeBackendType
import io.github.cng605568art.dgrloader.runtime.ExternalLauncherBackend
import io.github.cng605568art.dgrloader.runtime.FixAction
import io.github.cng605568art.dgrloader.runtime.GpuFamily
import io.github.cng605568art.dgrloader.runtime.GpuInfo
import io.github.cng605568art.dgrloader.runtime.GraphicsSelector
import io.github.cng605568art.dgrloader.runtime.VulkanDriver
import io.github.cng605568art.dgrloader.runtime.InstallState
import io.github.cng605568art.dgrloader.runtime.SessionState
import io.github.cng605568art.dgrloader.runtime.TermuxX11Display
import io.github.cng605568art.dgrloader.ui.components.AppLogo
import io.github.cng605568art.dgrloader.ui.components.CheckRow
import io.github.cng605568art.dgrloader.ui.components.ChoiceChips
import io.github.cng605568art.dgrloader.ui.components.DisclaimerCard
import io.github.cng605568art.dgrloader.ui.components.FirstLaunchDisclaimerDialog
import io.github.cng605568art.dgrloader.ui.components.SectionCard
import io.github.cng605568art.dgrloader.ui.components.SmallActionButton
import io.github.cng605568art.dgrloader.ui.components.StatusIcon
import io.github.cng605568art.dgrloader.ui.components.composableBlock
import io.github.cng605568art.dgrloader.ui.icons.DgrIcons
import io.github.cng605568art.dgrloader.ui.theme.DgrColors
import io.github.cng605568art.dgrloader.ui.theme.MonoStyle

@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenHudEditor: () -> Unit,
    onOpenLogs: () -> Unit,
) {
    val context = LocalContext.current
    val container = context.appContainer
    val vm: HomeViewModel = viewModel { HomeViewModel(container.application, container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshEnvironment() }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        vm.onFolderPicked(uri)
    }
    val storagePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.refreshEnvironment()
    }

    val onFix: (FixAction) -> Unit = { fix ->
        when (fix) {
            FixAction.SELECT_FOLDER -> folderPicker.launch(null)
            FixAction.GRANT_ALL_FILES -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    openAllFilesAccess(context)
                } else {
                    storagePermission.launch(
                        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    )
                }
            }
            FixAction.GRANT_OVERLAY -> openSettings(
                context,
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")),
            )
            FixAction.INSTALL_RUNTIME -> vm.installRuntime()
            FixAction.GET_TERMUX_X11 -> uriHandler.openUri(TermuxX11Display.RELEASES_URL)
            FixAction.GET_EXTERNAL_APP -> {
                val pkg = state.settings?.externalPackage
                val url = ExternalLauncherBackend.KNOWN_APPS.firstOrNull { it.packageName == pkg }?.downloadUrl
                    ?: ExternalLauncherBackend.KNOWN_APPS.first().downloadUrl
                uriHandler.openUri(url)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val settings = state.settings
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Header(onOpenLogs = onOpenLogs, onOpenSettings = onOpenSettings) }
            item { DisclaimerCard() }
            item {
                GameFolderCard(
                    state = state,
                    onPick = { folderPicker.launch(null) },
                    onRescan = vm::revalidate,
                    onFix = onFix,
                )
            }
            if (settings != null) {
                item {
                    PerformanceCard(
                        settings = settings,
                        gpu = state.gpu,
                        onPreset = { vm.setPreset(it) },
                        onApi = { vm.setGraphicsApi(it) },
                        onPreview = vm::showIniPreview,
                    )
                }
                item {
                    RuntimeCard(
                        state = state,
                        settings = settings,
                        onBackend = { vm.setBackend(it) },
                        onExternalPackage = { vm.setExternalPackage(it) },
                        onInstall = vm::installRuntime,
                        onCancelInstall = vm::cancelInstall,
                        onGetTermuxX11 = { uriHandler.openUri(TermuxX11Display.RELEASES_URL) },
                    )
                }
                item {
                    LaunchCard(
                        state = state,
                        settings = settings,
                        onLaunch = vm::launch,
                        onStop = vm::stop,
                        onFix = onFix,
                        onOpenLogs = onOpenLogs,
                        onShowGame = { openSettings(context, TermuxX11Display.displayIntent()) },
                    )
                }
                item { HudCard(state = state, onOpenHudEditor = onOpenHudEditor) }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    val settings = state.settings
    if (settings != null && !settings.disclaimerAccepted) {
        FirstLaunchDisclaimerDialog(onAccept = vm::acceptDisclaimer)
    }
    state.handOff?.let { result ->
        AlertDialog(
            onDismissRequest = vm::dismissHandOff,
            icon = { Icon(DgrIcons.OpenExternal, contentDescription = null) },
            title = { Text(if (result.launched) "Opened ${result.appLabel}" else "Could not open ${result.appLabel}") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("The setup below was copied to your clipboard.", style = MaterialTheme.typography.bodySmall)
                    Text(result.exportMessage, style = MaterialTheme.typography.bodySmall, color = DgrColors.Muted)
                    Step(1, "In ${result.appLabel}, open your container settings → Drives and add D: = ${result.gameFolderPath ?: "your game folder"}.")
                    Step(2, "Set Graphics Driver to ${result.graphicsDriver} and DX Wrapper to DXVK (${result.graphicsReason}).")
                    Step(3, "Add these environment variables: ${result.environment}")
                    if (result.batWindowsPath != null) {
                        Step(4, "Create a shortcut to ${result.batWindowsPath} — it applies the mobile .ini preset and starts the game.")
                        Step(5, "Or point a shortcut at ${result.exeWindowsPath} with exec arguments: ${result.launchArguments}")
                    } else {
                        Step(4, "Create a shortcut to ${result.exeWindowsPath} with exec arguments: ${result.launchArguments}")
                    }
                }
            },
            confirmButton = { TextButton(onClick = vm::dismissHandOff) { Text("Done") } },
        )
    }
    state.iniPreview?.let { text ->
        AlertDialog(
            onDismissRequest = vm::dismissIniPreview,
            title = { Text("Generated configuration") },
            text = {
                Box(
                    Modifier
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(text, style = MonoStyle)
                }
            },
            confirmButton = { TextButton(onClick = vm::dismissIniPreview) { Text("Close") } },
        )
    }
}

@Composable
private fun Step(number: Int, text: String) {
    Row {
        Text("$number.", fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Header(onOpenLogs: () -> Unit, onOpenSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppLogo(size = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("DGR Mobile Loader", style = MaterialTheme.typography.titleLarge)
            Text(
                "Bring-your-own-files UE5 compatibility launcher",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onOpenLogs) { Icon(DgrIcons.Terminal, contentDescription = "Session log") }
        IconButton(onClick = onOpenSettings) { Icon(DgrIcons.Tune, contentDescription = "Settings") }
    }
}

@Composable
private fun GameFolderCard(
    state: HomeUiState,
    onPick: () -> Unit,
    onRescan: () -> Unit,
    onFix: (FixAction) -> Unit,
) {
    val report = state.report
    val game = report?.game
    SectionCard(
        title = "Steam game folder",
        icon = DgrIcons.Folder,
        trailing = {
            if (report != null) {
                val status = when {
                    game != null && report.checks.none { it.status != CheckStatus.OK } -> CheckStatus.OK
                    game != null -> CheckStatus.WARNING
                    else -> CheckStatus.ERROR
                }
                StatusIcon(status)
            }
        },
    ) {
        val treeUri = state.settings?.gameTreeUri
        if (treeUri == null) {
            Text(
                "Copy your complete Steam installation of the game (Steam → Manage → Browse local files) to " +
                    "your phone's storage, then select that folder. Nothing is uploaded or modified.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onPick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Icon(DgrIcons.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Select Steam Game Folder")
            }
        } else {
            Text(
                game?.displayPath ?: Uri.decode(treeUri).substringAfterLast(':'),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            AnimatedVisibility(state.validating) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            report?.checks?.forEach { check ->
                val action: (@Composable () -> Unit)? = when {
                    check.id == "posix_permission" -> composableBlock {
                        SmallActionButton("Grant all files access", DgrIcons.Shield, onClick = { onFix(FixAction.GRANT_ALL_FILES) })
                    }
                    check.id == "access" && check.status == CheckStatus.ERROR -> composableBlock {
                        SmallActionButton("Select again", DgrIcons.Folder, onClick = onPick)
                    }
                    else -> null
                }
                CheckRow(title = check.title, detail = check.detail, status = check.status, action = action)
            }
            if (game != null) {
                Text(
                    "Project ${game.projectName} · ${game.pakCount} archives · launches ${game.exeWindowsPath}",
                    style = MaterialTheme.typography.bodySmall,
                    color = DgrColors.Secondary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallActionButton("Change folder", DgrIcons.Folder, onClick = onPick)
                SmallActionButton("Re-scan", DgrIcons.Refresh, onClick = onRescan)
            }
        }
    }
}

@Composable
private fun PerformanceCard(
    settings: AppSettings,
    gpu: GpuInfo?,
    onPreset: (PerformancePreset) -> Unit,
    onApi: (GraphicsApi) -> Unit,
    onPreview: () -> Unit,
) {
    SectionCard(title = "UE5 mobile optimizer", icon = DgrIcons.Speed, accent = DgrColors.Primary) {
        PerformancePreset.entries.forEach { preset ->
            val selected = preset == settings.preset
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) DgrColors.Primary.copy(alpha = 0.12f) else Color.Transparent)
                    .border(
                        1.dp,
                        if (selected) DgrColors.Primary.copy(alpha = 0.7f) else DgrColors.Outline,
                        RoundedCornerShape(14.dp),
                    )
                    .clickable { onPreset(preset) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selected, onClick = { onPreset(preset) })
                Column {
                    Text(preset.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(preset.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text(
            "Always applied: Lumen GI & reflections off · Virtual Shadow Maps off · VSync off · frame-rate cap",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Graphics API", style = MaterialTheme.typography.labelLarge)
        ChoiceChips(
            options = GraphicsApi.entries,
            selected = settings.graphicsApi,
            label = { "${it.label} (${it.cliFlag})" },
            onSelect = onApi,
        )
        Text(settings.graphicsApi.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val plan = remember(settings, gpu) { GraphicsSelector.plan(settings, gpu) }
        if (gpu != null) {
            CheckRow(
                title = "Vulkan driver: ${plan.driver.label} · ${plan.api.label} (${plan.api.cliFlag})",
                detail = if (plan.apiForced) "${plan.reason}. Your ${settings.graphicsApi.label} choice is ignored on this phone." else plan.reason,
                status = if (plan.apiForced) CheckStatus.WARNING else CheckStatus.OK,
            )
        }
        TextButton(onClick = onPreview) { Text("Preview generated Engine.ini / Scalability.ini") }
    }
}

@Composable
private fun RuntimeCard(
    state: HomeUiState,
    settings: AppSettings,
    onBackend: (RuntimeBackendType) -> Unit,
    onExternalPackage: (String) -> Unit,
    onInstall: () -> Unit,
    onCancelInstall: () -> Unit,
    onGetTermuxX11: () -> Unit,
) {
    SectionCard(title = "Runtime bridge", icon = DgrIcons.Chip) {
        ChoiceChips(
            options = RuntimeBackendType.entries,
            selected = settings.backend,
            label = { it.label },
            onSelect = onBackend,
        )
        val needsVortek = state.gpu?.let { GraphicsSelector.plan(settings, it).driver == VulkanDriver.VORTEK } == true
        if (needsVortek && settings.backend == RuntimeBackendType.EMBEDDED) {
            CheckRow(
                title = "Your GPU needs Vortek",
                detail = "Vortek's renderer runs inside the Winlator app, so on this phone the game can only start through Winlator.",
                status = CheckStatus.WARNING,
                action = composableBlock {
                    SmallActionButton(
                        "Use Winlator with Vortek",
                        DgrIcons.OpenExternal,
                        onClick = { onBackend(RuntimeBackendType.EXTERNAL) },
                    )
                },
            )
        }
        when (settings.backend) {
            RuntimeBackendType.EMBEDDED -> EmbeddedRuntimeSection(state, settings, onInstall, onCancelInstall, onGetTermuxX11)
            RuntimeBackendType.EXTERNAL -> ExternalRuntimeSection(settings, onExternalPackage)
        }
    }
}

@Composable
private fun EmbeddedRuntimeSection(
    state: HomeUiState,
    settings: AppSettings,
    onInstall: () -> Unit,
    onCancelInstall: () -> Unit,
    onGetTermuxX11: () -> Unit,
) {
    Text(
        "Box64 + Wine + DXVK/VKD3D on Mesa Turnip, downloaded on first run from your configured URL (no large files in this APK).",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    when (val install = state.install) {
        InstallState.NotInstalled -> {
            CheckRow("Runtime package", "Not installed · ${settings.runtimeUrl.substringAfterLast('/')}", CheckStatus.WARNING)
            Button(onClick = onInstall, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Icon(DgrIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Download runtime")
            }
        }
        is InstallState.Downloading -> {
            val total = if (install.totalBytes > 0) " of ${formatBytes(install.totalBytes)}" else ""
            Text("Downloading ${formatBytes(install.downloadedBytes)}$total", style = MaterialTheme.typography.bodySmall)
            val fraction = install.fraction
            if (fraction != null) {
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            OutlinedButton(onClick = onCancelInstall) { Text("Cancel") }
        }
        InstallState.Verifying -> {
            Text("Verifying SHA-256…", style = MaterialTheme.typography.bodySmall)
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        is InstallState.Extracting -> {
            Text("Extracting… ${install.entry.takeLast(48)}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
            LinearProgressIndicator(progress = { install.fraction }, modifier = Modifier.fillMaxWidth())
            OutlinedButton(onClick = onCancelInstall) { Text("Cancel") }
        }
        is InstallState.Installed -> {
            CheckRow(
                "Runtime package",
                "${install.runtime.manifest.name} ${install.runtime.manifest.version}",
                CheckStatus.OK,
            )
            TextButton(onClick = onInstall) { Text("Re-download / update") }
        }
        is InstallState.Failed -> {
            CheckRow("Runtime download failed", install.message, CheckStatus.ERROR)
            Button(onClick = onInstall, shape = RoundedCornerShape(14.dp)) { Text("Retry") }
        }
    }
    val gpu = state.gpu
    if (gpu != null) {
        CheckRow(
            title = "GPU: ${gpu.renderer}",
            detail = buildString {
                append(gpu.soc.ifBlank { gpu.vendor })
                append(" · ")
                append("%.1f GB RAM".format(gpu.totalRamGb))
                append(" · ")
                append(
                    when (gpu.family) {
                        GpuFamily.ADRENO -> "Mesa Turnip supported"
                        else -> "Turnip is Adreno-only — the package must provide another Vulkan path"
                    },
                )
            },
            status = if (gpu.turnipCapable) CheckStatus.OK else CheckStatus.WARNING,
        )
    }
    CheckRow(
        title = "Display server: Termux:X11",
        detail = if (state.termuxX11Installed) "Installed — the game window opens in Termux:X11" else "Not installed (free, open source)",
        status = if (state.termuxX11Installed) CheckStatus.OK else CheckStatus.WARNING,
        action = if (state.termuxX11Installed) {
            null
        } else {
            composableBlock { SmallActionButton("Get Termux:X11", DgrIcons.OpenExternal, onClick = onGetTermuxX11) }
        },
    )
}

@Composable
private fun ExternalRuntimeSection(settings: AppSettings, onExternalPackage: (String) -> Unit) {
    val context = LocalContext.current
    val installed = remember(settings.externalPackage) {
        runCatching { context.packageManager.getApplicationInfo(settings.externalPackage, 0) }.isSuccess
    }
    Text(
        "Hands the game to an app you already use. The loader writes the mobile .ini preset and a DGR-Launch.bat " +
            "into your game folder, copies the launch settings to the clipboard and opens the app.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val known = ExternalLauncherBackend.KNOWN_APPS.map { it.packageName }
    val options = if (settings.externalPackage in known) known else known + settings.externalPackage
    ChoiceChips(
        options = options,
        selected = settings.externalPackage,
        label = { pkg -> ExternalLauncherBackend.KNOWN_APPS.firstOrNull { it.packageName == pkg }?.label ?: pkg },
        onSelect = onExternalPackage,
    )
    CheckRow(
        title = settings.externalPackage,
        detail = if (installed) "Installed" else "Not installed on this device",
        status = if (installed) CheckStatus.OK else CheckStatus.ERROR,
    )
}

@Composable
private fun LaunchCard(
    state: HomeUiState,
    settings: AppSettings,
    onLaunch: () -> Unit,
    onStop: () -> Unit,
    onFix: (FixAction) -> Unit,
    onOpenLogs: () -> Unit,
    onShowGame: () -> Unit,
) {
    val blocking = state.preflight.any { it.status == CheckStatus.ERROR }
    SectionCard(title = "Launch", icon = DgrIcons.Play, accent = DgrColors.Success) {
        state.preflight.forEach { issue ->
            val fix = issue.fix
            val action: (@Composable () -> Unit)? = if (fix == null) {
                null
            } else {
                composableBlock { SmallActionButton(fixLabel(fix), null, onClick = { onFix(fix) }) }
            }
            CheckRow(title = issue.title, detail = issue.detail, status = issue.status, action = action)
        }
        if (state.preflight.isEmpty()) {
            CheckRow("Ready", "All checks passed.", CheckStatus.OK)
        }

        val session = state.session
        if (session.isActive) {
            Text(
                when (session) {
                    is SessionState.Preparing -> session.step
                    is SessionState.Running -> if (session.inputConnected) "Game running · touch controls connected" else "Game running"
                    else -> ""
                },
                style = MaterialTheme.typography.bodyMedium,
                color = DgrColors.Secondary,
            )
            if (session is SessionState.Preparing) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(containerColor = DgrColors.Error),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(DgrIcons.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Stop")
                }
                if (state.termuxX11Installed) SmallActionButton("Show game", DgrIcons.Monitor, onClick = onShowGame)
                SmallActionButton("Log", DgrIcons.Terminal, onClick = onOpenLogs)
            }
        } else {
            when (session) {
                is SessionState.Exited -> Text(
                    "Last session ended (exit code ${session.exitCode}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                is SessionState.Failed -> Text(
                    "Last session failed: ${session.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = DgrColors.Error,
                )
                else -> Unit
            }
            LaunchButton(
                text = if (settings.backend == RuntimeBackendType.EXTERNAL) "Open in external app" else "Launch Game",
                enabled = !blocking && !state.launching,
                onClick = onLaunch,
            )
        }
    }
}

@Composable
private fun LaunchButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(shape)
            .background(
                if (enabled) {
                    Brush.horizontalGradient(listOf(DgrColors.Primary, DgrColors.PrimaryDeep))
                } else {
                    Brush.horizontalGradient(listOf(DgrColors.SurfaceHighest, DgrColors.SurfaceHigh))
                },
            )
            .border(BorderStroke(1.dp, if (enabled) DgrColors.Primary else DgrColors.Outline), shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(DgrIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                text,
                color = if (enabled) Color.White else DgrColors.Muted,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun HudCard(state: HomeUiState, onOpenHudEditor: () -> Unit) {
    SectionCard(title = "Touch HUD & controllers", icon = DgrIcons.Gamepad, accent = DgrColors.Warning) {
        Text(
            "Floating stick (W/A/S/D), Space, Shift, E, left/right click and Esc, plus touchpad mouse look. " +
                "Drag buttons, resize them (50–150%) and set opacity (20–100%) in the editor.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val controllers = state.controllers
        CheckRow(
            title = if (controllers.isEmpty()) "No controller connected" else "Controller connected",
            detail = if (controllers.isEmpty()) {
                "Connect an Xbox, PlayStation or Backbone controller and the touch HUD hides automatically."
            } else {
                controllers.joinToString { it.name } + " — touch HUD hidden while connected"
            },
            status = if (controllers.isEmpty()) null else CheckStatus.OK,
        )
        Button(onClick = onOpenHudEditor, shape = RoundedCornerShape(14.dp)) {
            Icon(DgrIcons.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Edit HUD layout")
        }
    }
}

private fun fixLabel(fix: FixAction): String = when (fix) {
    FixAction.SELECT_FOLDER -> "Select folder"
    FixAction.GRANT_ALL_FILES -> "Grant all files access"
    FixAction.GRANT_OVERLAY -> "Allow overlay"
    FixAction.INSTALL_RUNTIME -> "Download runtime"
    FixAction.GET_TERMUX_X11 -> "Get Termux:X11"
    FixAction.GET_EXTERNAL_APP -> "Get the app"
}

internal fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.2f GB".format(bytes / 1_073_741_824.0)
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

private fun openAllFilesAccess(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val specific = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, packageUri)
    if (!openSettings(context, specific)) {
        openSettings(context, Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
    }
}

private fun openSettings(context: Context, intent: Intent): Boolean =
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
