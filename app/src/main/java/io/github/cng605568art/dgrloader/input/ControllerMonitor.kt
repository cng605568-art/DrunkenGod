package io.github.cng605568art.dgrloader.input

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ControllerInfo(val id: Int, val name: String)

/**
 * Tracks connected physical game controllers (Bluetooth/USB: Xbox, PlayStation, Backbone…).
 * The touch HUD hides itself automatically while one is connected.
 */
class ControllerMonitor(context: Context) : InputManager.InputDeviceListener {
    private val inputManager = context.getSystemService(InputManager::class.java)
    private val _controllers = MutableStateFlow(scan())
    val controllers: StateFlow<List<ControllerInfo>> = _controllers.asStateFlow()

    init {
        inputManager?.registerInputDeviceListener(this, Handler(Looper.getMainLooper()))
    }

    override fun onInputDeviceAdded(deviceId: Int) {
        _controllers.value = scan()
    }

    override fun onInputDeviceRemoved(deviceId: Int) {
        _controllers.value = scan()
    }

    override fun onInputDeviceChanged(deviceId: Int) {
        _controllers.value = scan()
    }

    private fun scan(): List<ControllerInfo> =
        InputDevice.getDeviceIds().toList()
            .mapNotNull { InputDevice.getDevice(it) }
            .filter { isGameController(it) }
            .map { ControllerInfo(it.id, it.name) }

    companion object {
        fun isGameController(device: InputDevice): Boolean {
            if (device.isVirtual) return false
            val sources = device.sources
            return (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
        }
    }
}
