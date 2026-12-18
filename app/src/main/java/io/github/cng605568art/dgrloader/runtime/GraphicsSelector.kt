package io.github.cng605568art.dgrloader.runtime

import io.github.cng605568art.dgrloader.data.AppSettings
import io.github.cng605568art.dgrloader.domain.model.GraphicsApi

/** Vulkan driver the runtime should use on this device. */
enum class VulkanDriver(val id: String, val label: String) {
    /** Mesa Turnip: open-source Vulkan driver for Qualcomm Adreno GPUs. */
    TURNIP("turnip", "Mesa Turnip"),

    /** Vortek: Winlator's Vulkan wrapper over the phone's own driver, used for Mali/Xclipse/PowerVR. */
    VORTEK("vortek", "Vortek"),
}

data class GraphicsPlan(
    val driver: VulkanDriver,
    val api: GraphicsApi,
    /** True when the user picked DX12/Vulkan but the device needs DirectX 11. */
    val apiForced: Boolean,
    val reason: String,
)

/**
 * Picks the Vulkan driver and the UE5 rendering API for the detected GPU:
 *  - Qualcomm Adreno → Mesa Turnip, user's API choice kept.
 *  - Mali / Xclipse / PowerVR / other → Vortek, and DirectX 11 (DXVK) is forced, because the
 *    DX12 (VKD3D-Proton) and native Vulkan paths need GPU features these drivers do not expose.
 */
object GraphicsSelector {

    fun plan(settings: AppSettings, gpu: GpuInfo?): GraphicsPlan {
        if (gpu == null || gpu.family == GpuFamily.UNKNOWN) {
            return GraphicsPlan(
                driver = VulkanDriver.TURNIP,
                api = settings.graphicsApi,
                apiForced = false,
                reason = "GPU not detected yet",
            )
        }
        if (gpu.family == GpuFamily.ADRENO) {
            return GraphicsPlan(
                driver = VulkanDriver.TURNIP,
                api = settings.graphicsApi,
                apiForced = false,
                reason = "${gpu.renderer} is an Adreno GPU, so Mesa Turnip is used",
            )
        }
        return GraphicsPlan(
            driver = VulkanDriver.VORTEK,
            api = GraphicsApi.DX11,
            apiForced = settings.graphicsApi != GraphicsApi.DX11,
            reason = "${gpu.renderer} (${gpu.family.label}) is not supported by Turnip, so Vortek and DirectX 11 are used",
        )
    }
}
