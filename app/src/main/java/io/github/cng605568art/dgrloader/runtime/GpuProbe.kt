package io.github.cng605568art.dgrloader.runtime

import android.app.ActivityManager
import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class GpuFamily(val label: String) {
    ADRENO("Qualcomm Adreno"),
    MALI("Arm Mali"),
    POWERVR("Imagination PowerVR"),
    XCLIPSE("Samsung Xclipse"),
    OTHER("Other"),
    UNKNOWN("Unknown"),
}

data class GpuInfo(
    val renderer: String,
    val vendor: String,
    val family: GpuFamily,
    val soc: String,
    val totalRamBytes: Long,
) {
    /** Mesa Turnip (the fast open-source Vulkan driver used by Box64/Wine stacks) is Adreno-only. */
    val turnipCapable: Boolean get() = family == GpuFamily.ADRENO
    val totalRamGb: Double get() = totalRamBytes / 1_073_741_824.0
}

/** Reads the GPU renderer string through a throwaway 1×1 EGL pbuffer context. */
class GpuProbe(private val context: Context) {
    private val mutex = Mutex()
    private var cached: GpuInfo? = null

    suspend fun probe(): GpuInfo = mutex.withLock {
        cached ?: withContext(Dispatchers.IO) { query() }.also { cached = it }
    }

    private fun query(): GpuInfo {
        val (renderer, vendor) = runCatching { eglStrings() }.getOrDefault("Unknown" to "Unknown")
        val text = "$renderer $vendor".lowercase()
        val family = when {
            "adreno" in text || "qualcomm" in text -> GpuFamily.ADRENO
            "mali" in text || text.startsWith("arm ") -> GpuFamily.MALI
            "powervr" in text || "imagination" in text -> GpuFamily.POWERVR
            "xclipse" in text || "samsung" in text -> GpuFamily.XCLIPSE
            renderer == "Unknown" -> GpuFamily.UNKNOWN
            else -> GpuFamily.OTHER
        }
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}".trim()
        } else {
            Build.HARDWARE
        }
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory)
        return GpuInfo(renderer, vendor, family, soc, memory.totalMem)
    }

    private fun eglStrings(): Pair<String, String> {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize failed" }
        try {
            val attributes = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) { "No EGL config" }
            val config = configs[0]
            val eglContext = EGL14.eglCreateContext(
                display, config, EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
            )
            val surface = EGL14.eglCreatePbufferSurface(
                display, config,
                intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0,
            )
            try {
                EGL14.eglMakeCurrent(display, surface, surface, eglContext)
                val renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "Unknown"
                val vendor = GLES20.glGetString(GLES20.GL_VENDOR) ?: "Unknown"
                return renderer to vendor
            } finally {
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(display, surface)
                EGL14.eglDestroyContext(display, eglContext)
            }
        } finally {
            EGL14.eglTerminate(display)
        }
    }
}
