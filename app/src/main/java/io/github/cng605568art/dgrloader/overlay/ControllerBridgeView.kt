package io.github.cng605568art.dgrloader.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import io.github.cng605568art.dgrloader.input.GamepadMapper

/**
 * 1×1 px focusable overlay window that receives physical controller / keyboard events while the
 * display server is in front, and forwards them to the game through [GamepadMapper].
 */
@SuppressLint("ViewConstructor")
class ControllerBridgeView(context: Context, private val mapper: GamepadMapper) : View(context) {
    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestFocus()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        mapper.onKeyEvent(event) || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        mapper.onMotionEvent(event) || super.dispatchGenericMotionEvent(event)
}
