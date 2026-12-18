package io.github.cng605568art.dgrloader.input

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import io.github.cng605568art.dgrloader.domain.model.InputBinding
import io.github.cng605568art.dgrloader.domain.model.Keysyms
import io.github.cng605568art.dgrloader.domain.model.MouseButtons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sign

/**
 * Maps a physical controller (and a hardware keyboard) to keyboard/mouse input for the game:
 *
 *  Left stick → W/A/S/D        Right stick → mouse look     D-pad → arrow keys
 *  A → Space   B → Shift       X → E          Y → Q
 *  RB/RT → left click          LB/LT → right click          R3 → middle click
 *  Start → Esc   Select → Tab  L3 → Ctrl
 */
class GamepadMapper(
    private val sink: VirtualInputSink,
    private val scope: CoroutineScope,
) {
    private var stickKeys: Set<Int> = emptySet()
    private var hatKeys: Set<Int> = emptySet()
    private var leftTriggerDown = false
    private var rightTriggerDown = false

    @Volatile
    private var lookX = 0f

    @Volatile
    private var lookY = 0f
    private var lookJob: Job? = null

    fun onKeyEvent(event: KeyEvent): Boolean {
        val binding = buttonBinding(event.keyCode)
            ?: AndroidKeyMap.keysymFor(event.keyCode)?.let { InputBinding.Key(it) }
            ?: return false
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return true
        if (event.repeatCount > 0) return true
        val pressed = event.action == KeyEvent.ACTION_DOWN
        when (binding) {
            is InputBinding.Key -> sink.key(binding.keysym, pressed)
            is InputBinding.Mouse -> sink.mouseButton(binding.button, pressed)
            InputBinding.Wasd -> Unit
        }
        return true
    }

    fun onMotionEvent(event: MotionEvent): Boolean {
        val isJoystick = (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        if (!isJoystick || event.actionMasked != MotionEvent.ACTION_MOVE) return false

        val lx = axis(event, MotionEvent.AXIS_X)
        val ly = axis(event, MotionEvent.AXIS_Y)
        stickKeys = updateDirectional(stickKeys, lx, ly, Keysyms.KEY_W, Keysyms.KEY_S, Keysyms.KEY_A, Keysyms.KEY_D)

        val hx = axis(event, MotionEvent.AXIS_HAT_X)
        val hy = axis(event, MotionEvent.AXIS_HAT_Y)
        hatKeys = updateDirectional(hatKeys, hx, hy, Keysyms.UP, Keysyms.DOWN, Keysyms.LEFT, Keysyms.RIGHT)

        val lt = max(axis(event, MotionEvent.AXIS_LTRIGGER), axis(event, MotionEvent.AXIS_BRAKE))
        val rt = max(axis(event, MotionEvent.AXIS_RTRIGGER), axis(event, MotionEvent.AXIS_GAS))
        leftTriggerDown = updateTrigger(leftTriggerDown, lt, MouseButtons.RIGHT)
        rightTriggerDown = updateTrigger(rightTriggerDown, rt, MouseButtons.LEFT)

        lookX = deadzone(axis(event, MotionEvent.AXIS_Z))
        lookY = deadzone(axis(event, MotionEvent.AXIS_RZ))
        if (lookX != 0f || lookY != 0f) ensureLookLoop()
        return true
    }

    fun releaseAll() {
        lookJob?.cancel()
        lookJob = null
        lookX = 0f
        lookY = 0f
        stickKeys = emptySet()
        hatKeys = emptySet()
        leftTriggerDown = false
        rightTriggerDown = false
        sink.releaseAll()
    }

    private fun updateDirectional(held: Set<Int>, x: Float, y: Float, up: Int, down: Int, left: Int, right: Int): Set<Int> {
        val wanted = buildSet {
            if (y < -THRESHOLD) add(up)
            if (y > THRESHOLD) add(down)
            if (x < -THRESHOLD) add(left)
            if (x > THRESHOLD) add(right)
        }
        (held - wanted).forEach { sink.key(it, false) }
        (wanted - held).forEach { sink.key(it, true) }
        return wanted
    }

    private fun updateTrigger(wasDown: Boolean, value: Float, button: Int): Boolean {
        val isDown = if (wasDown) value > 0.35f else value > 0.55f
        if (isDown != wasDown) sink.mouseButton(button, isDown)
        return isDown
    }

    private fun ensureLookLoop() {
        if (lookJob?.isActive == true) return
        lookJob = scope.launch {
            var accX = 0f
            var accY = 0f
            while (isActive) {
                val x = lookX
                val y = lookY
                if (x == 0f && y == 0f) break
                accX += curve(x) * LOOK_SPEED
                accY += curve(y) * LOOK_SPEED
                val dx = accX.toInt()
                val dy = accY.toInt()
                accX -= dx
                accY -= dy
                sink.mouseMove(dx, dy)
                delay(16)
            }
        }
    }

    private fun axis(event: MotionEvent, axis: Int): Float {
        val value = event.getAxisValue(axis)
        val flat = event.device?.getMotionRange(axis, event.source)?.flat ?: 0f
        return if (abs(value) > flat) value else 0f
    }

    private fun deadzone(v: Float): Float = if (abs(v) < DEADZONE) 0f else v

    private fun curve(v: Float): Float = sign(v) * abs(v).pow(1.6f)

    private fun buttonBinding(keyCode: Int): InputBinding? = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> InputBinding.Key(Keysyms.SPACE)
        KeyEvent.KEYCODE_BUTTON_B -> InputBinding.Key(Keysyms.SHIFT_L)
        KeyEvent.KEYCODE_BUTTON_X -> InputBinding.Key(Keysyms.KEY_E)
        KeyEvent.KEYCODE_BUTTON_Y -> InputBinding.Key(Keysyms.KEY_Q)
        KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_R2 -> InputBinding.Mouse(MouseButtons.LEFT)
        KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_L2 -> InputBinding.Mouse(MouseButtons.RIGHT)
        KeyEvent.KEYCODE_BUTTON_THUMBR -> InputBinding.Mouse(MouseButtons.MIDDLE)
        KeyEvent.KEYCODE_BUTTON_THUMBL -> InputBinding.Key(Keysyms.CONTROL_L)
        KeyEvent.KEYCODE_BUTTON_START -> InputBinding.Key(Keysyms.ESCAPE)
        KeyEvent.KEYCODE_BUTTON_SELECT -> InputBinding.Key(Keysyms.TAB)
        KeyEvent.KEYCODE_DPAD_CENTER -> InputBinding.Key(Keysyms.RETURN)
        else -> null
    }

    private companion object {
        const val THRESHOLD = 0.35f
        const val DEADZONE = 0.12f
        const val LOOK_SPEED = 22f
    }
}

/** Android hardware-keyboard key codes → X11 keysyms. */
object AndroidKeyMap {
    fun keysymFor(keyCode: Int): Int? {
        if (keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z) return 'a'.code + (keyCode - KeyEvent.KEYCODE_A)
        if (keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) return '0'.code + (keyCode - KeyEvent.KEYCODE_0)
        if (keyCode in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12) return Keysyms.F1 + (keyCode - KeyEvent.KEYCODE_F1)
        return when (keyCode) {
            KeyEvent.KEYCODE_SPACE -> Keysyms.SPACE
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> Keysyms.RETURN
            KeyEvent.KEYCODE_ESCAPE -> Keysyms.ESCAPE
            KeyEvent.KEYCODE_TAB -> Keysyms.TAB
            KeyEvent.KEYCODE_DEL -> Keysyms.BACKSPACE
            KeyEvent.KEYCODE_FORWARD_DEL -> Keysyms.DELETE
            KeyEvent.KEYCODE_INSERT -> Keysyms.INSERT
            KeyEvent.KEYCODE_MOVE_HOME -> Keysyms.HOME
            KeyEvent.KEYCODE_MOVE_END -> Keysyms.END
            KeyEvent.KEYCODE_PAGE_UP -> Keysyms.PAGE_UP
            KeyEvent.KEYCODE_PAGE_DOWN -> Keysyms.PAGE_DOWN
            KeyEvent.KEYCODE_DPAD_UP -> Keysyms.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> Keysyms.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> Keysyms.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> Keysyms.RIGHT
            KeyEvent.KEYCODE_SHIFT_LEFT -> Keysyms.SHIFT_L
            KeyEvent.KEYCODE_SHIFT_RIGHT -> Keysyms.SHIFT_R
            KeyEvent.KEYCODE_CTRL_LEFT -> Keysyms.CONTROL_L
            KeyEvent.KEYCODE_CTRL_RIGHT -> Keysyms.CONTROL_R
            KeyEvent.KEYCODE_ALT_LEFT -> Keysyms.ALT_L
            KeyEvent.KEYCODE_ALT_RIGHT -> Keysyms.ALT_R
            KeyEvent.KEYCODE_CAPS_LOCK -> Keysyms.CAPS_LOCK
            KeyEvent.KEYCODE_MINUS -> '-'.code
            KeyEvent.KEYCODE_EQUALS -> '='.code
            KeyEvent.KEYCODE_LEFT_BRACKET -> '['.code
            KeyEvent.KEYCODE_RIGHT_BRACKET -> ']'.code
            KeyEvent.KEYCODE_BACKSLASH -> '\\'.code
            KeyEvent.KEYCODE_SEMICOLON -> ';'.code
            KeyEvent.KEYCODE_APOSTROPHE -> '\''.code
            KeyEvent.KEYCODE_GRAVE -> '`'.code
            KeyEvent.KEYCODE_COMMA -> ','.code
            KeyEvent.KEYCODE_PERIOD -> '.'.code
            KeyEvent.KEYCODE_SLASH -> '/'.code
            else -> null
        }
    }
}
