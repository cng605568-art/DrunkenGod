package io.github.cng605568art.dgrloader

import android.app.Application
import io.github.cng605568art.dgrloader.data.SettingsRepository
import io.github.cng605568art.dgrloader.domain.GameFolderValidator
import io.github.cng605568art.dgrloader.domain.IniOptimizer
import io.github.cng605568art.dgrloader.input.ControllerMonitor
import io.github.cng605568art.dgrloader.runtime.DefaultRuntimeBridgeManager
import io.github.cng605568art.dgrloader.runtime.ExternalLauncherBackend
import io.github.cng605568art.dgrloader.runtime.GpuProbe
import io.github.cng605568art.dgrloader.runtime.RuntimeBridgeManager
import io.github.cng605568art.dgrloader.runtime.RuntimePaths
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Manual dependency container (one per process). */
class AppContainer(val application: Application) {
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsRepository(application)
    val paths = RuntimePaths(application)
    val validator = GameFolderValidator(application)
    val iniOptimizer = IniOptimizer()
    val gpuProbe = GpuProbe(application)
    val controllerMonitor = ControllerMonitor(application)
    val externalApps = ExternalLauncherBackend(application, iniOptimizer)
    val runtimeBridge: RuntimeBridgeManager = DefaultRuntimeBridgeManager(application, paths, iniOptimizer, appScope)
}
