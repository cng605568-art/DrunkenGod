package io.github.cng605568art.dgrloader.domain.model

/** The three mobile performance presets written into the UE5 config files. */
enum class PerformancePreset(
    val title: String,
    val subtitle: String,
    val resX: Int,
    val resY: Int,
    val screenPercentage: Int,
    val maxFps: Int,
    /** The UE scalability level (sg.*) this preset maps to: 0 = Low … 3 = Epic. */
    val scalabilityLevel: Int,
) {
    BATTERY_SAVER(
        title = "Battery Saver 540p",
        subtitle = "960×540 · 30 FPS cap · 65% render scale",
        resX = 960, resY = 540, screenPercentage = 65, maxFps = 30, scalabilityLevel = 0,
    ),
    BALANCED(
        title = "Balanced 720p 60FPS",
        subtitle = "1280×720 · 60 FPS cap · 80% render scale",
        resX = 1280, resY = 720, screenPercentage = 80, maxFps = 60, scalabilityLevel = 1,
    ),
    HIGH_QUALITY(
        title = "High Quality 900p",
        subtitle = "1600×900 · 60 FPS cap · 100% render scale",
        resX = 1600, resY = 900, screenPercentage = 100, maxFps = 60, scalabilityLevel = 2,
    );

    companion object {
        fun fromName(name: String?): PerformancePreset = entries.firstOrNull { it.name == name } ?: BALANCED
    }
}

/** Which rendering API Unreal Engine is asked to use on the command line. */
enum class GraphicsApi(val label: String, val cliFlag: String, val runtimeId: String, val note: String) {
    DX11(
        label = "DirectX 11",
        cliFlag = "-dx11",
        runtimeId = "dx11",
        note = "Translated by DXVK. The most compatible choice on mobile Vulkan drivers.",
    ),
    DX12(
        label = "DirectX 12",
        cliFlag = "-dx12",
        runtimeId = "dx12",
        note = "Translated by VKD3D-Proton. Needs a driver with full Vulkan 1.3 features.",
    ),
    VULKAN(
        label = "Vulkan",
        cliFlag = "-vulkan",
        runtimeId = "vulkan",
        note = "Native UE5 Vulkan RHI. Only works if the Windows build shipped Vulkan shaders.",
    );

    companion object {
        fun fromName(name: String?): GraphicsApi = entries.firstOrNull { it.name == name } ?: DX11
    }
}

/** How the game is started. */
enum class RuntimeBackendType(val label: String) {
    /** Box64 + Wine package downloaded into this app, launched directly. */
    EMBEDDED("Built-in Box64 + Wine"),

    /** Hand-off to an installed Winlator-style app with config and launch script prepared. */
    EXTERNAL("External app (Winlator)");

    companion object {
        fun fromName(name: String?): RuntimeBackendType = entries.firstOrNull { it.name == name } ?: EMBEDDED
    }
}

/** Where the X11 display for Wine comes from when using the built-in runtime. */
enum class DisplayMode(val label: String) {
    TERMUX_X11("Termux:X11 app"),
    PACKAGE("Provided by runtime package");

    companion object {
        fun fromName(name: String?): DisplayMode = entries.firstOrNull { it.name == name } ?: TERMUX_X11
    }
}
