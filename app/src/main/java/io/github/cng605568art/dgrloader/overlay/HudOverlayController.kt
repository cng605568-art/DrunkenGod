package io.github.cng605568art.dgrloader.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.cng605568art.dgrloader.domain.model.HudLayout
import io.github.cng605568art.dgrloader.input.GamepadMapper
import io.github.cng605568art.dgrloader.input.VirtualInputSink
import io.github.cng605568art.dgrloader.ui.hud.TouchHud
import io.github.cng605568art.dgrloader.ui.theme.DgrTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow

/**
 * Hosts the translucent touch HUD (a Compose view in a TYPE_APPLICATION_OVERLAY window above the
 * display server) and the invisible controller bridge window.
 */
class HudOverlayController(
    private val context: Context,
    scope: CoroutineScope,
    private val sink: VirtualInputSink,
    private val layoutFlow: Flow<HudLayout>,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val owner = OverlayLifecycleOwner().also { it.start() }
    private val gamepad = GamepadMapper(sink, scope)
    private val density = context.resources.displayMetrics.density

    private var hudView: ComposeView? = null
    private var hudParams: WindowManager.LayoutParams? = null
    private var bridgeView: View? = null

    /** Shows/hides the touch HUD and the controller bridge depending on connected controllers. */
    fun applyControllerState(controllerConnected: Boolean, autoHide: Boolean) {
        if (controllerConnected) showBridge() else hideBridge()
        if (controllerConnected && autoHide) hideHud() else showHud()
    }

    private fun showHud() {
        if (hudView != null) return
        val params = baseParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            focusable = false,
        )
        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                DgrTheme {
                    val layout by layoutFlow.collectAsState(initial = null)
                    var collapsed by remember { mutableStateOf(false) }
                    layout?.let { current ->
                        TouchHud(
                            layout = current,
                            sink = sink,
                            collapsed = collapsed,
                            onToggleCollapsed = {
                                collapsed = !collapsed
                                if (collapsed) sink.releaseAll()
                                setCollapsed(collapsed)
                            },
                        )
                    }
                }
            }
        }
        runCatching { windowManager.addView(view, params) }.onSuccess {
            hudView = view
            hudParams = params
        }
    }

    private fun setCollapsed(collapsed: Boolean) {
        val view = hudView ?: return
        val params = hudParams ?: return
        if (collapsed) {
            val size = (56 * density).toInt()
            params.width = size
            params.height = size
            params.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        } else {
            params.width = WindowManager.LayoutParams.MATCH_PARENT
            params.height = WindowManager.LayoutParams.MATCH_PARENT
            params.gravity = Gravity.TOP or Gravity.START
        }
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun hideHud() {
        val view = hudView ?: return
        sink.releaseAll()
        runCatching { windowManager.removeView(view) }
        hudView = null
        hudParams = null
    }

    private fun showBridge() {
        if (bridgeView != null) return
        val view = ControllerBridgeView(context, gamepad)
        val params = baseParams(1, 1, focusable = true)
        runCatching { windowManager.addView(view, params) }.onSuccess { bridgeView = view }
    }

    private fun hideBridge() {
        val view = bridgeView ?: return
        gamepad.releaseAll()
        runCatching { windowManager.removeView(view) }
        bridgeView = null
    }

    fun dismiss() {
        hideHud()
        hideBridge()
        gamepad.releaseAll()
        sink.releaseAll()
        owner.destroy()
    }

    private fun baseParams(width: Int, height: Int, focusable: Boolean): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        if (!focusable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        return WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }
}
