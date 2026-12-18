package io.github.cng605568art.dgrloader.domain.model

import org.json.JSONArray
import org.json.JSONObject

/** X11 keysym values used by the touch HUD and the controller mapper. */
object Keysyms {
    const val SPACE = 0x0020
    const val SHIFT_L = 0xffe1
    const val SHIFT_R = 0xffe2
    const val CONTROL_L = 0xffe3
    const val CONTROL_R = 0xffe4
    const val ALT_L = 0xffe9
    const val ALT_R = 0xffea
    const val CAPS_LOCK = 0xffe5
    const val ESCAPE = 0xff1b
    const val TAB = 0xff09
    const val RETURN = 0xff0d
    const val BACKSPACE = 0xff08
    const val DELETE = 0xffff
    const val INSERT = 0xff63
    const val HOME = 0xff50
    const val END = 0xff57
    const val PAGE_UP = 0xff55
    const val PAGE_DOWN = 0xff56
    const val LEFT = 0xff51
    const val UP = 0xff52
    const val RIGHT = 0xff53
    const val DOWN = 0xff54
    const val F1 = 0xffbe
    const val KEY_W = 0x0077
    const val KEY_A = 0x0061
    const val KEY_S = 0x0073
    const val KEY_D = 0x0064
    const val KEY_E = 0x0065
    const val KEY_Q = 0x0071

    /** Printable ASCII characters map 1:1 to their keysym (lower case for letters). */
    fun forChar(c: Char): Int = c.lowercaseChar().code
}

object MouseButtons {
    const val LEFT = 1
    const val MIDDLE = 2
    const val RIGHT = 3
}

/** What a HUD control sends to the game. */
sealed interface InputBinding {
    data class Key(val keysym: Int) : InputBinding
    data class Mouse(val button: Int) : InputBinding
    data object Wasd : InputBinding
}

enum class HudControlKind { STICK, BUTTON }

/**
 * One on-screen control. [x] and [y] are the control centre in normalised screen
 * coordinates (0..1), so layouts survive resolution and orientation changes.
 */
data class HudControl(
    val id: String,
    val kind: HudControlKind,
    val label: String,
    val binding: InputBinding,
    val x: Float,
    val y: Float,
    val scale: Float = 1f,
    val opacity: Float = 0.65f,
) {
    companion object {
        const val MIN_SCALE = 0.5f
        const val MAX_SCALE = 1.5f
        const val MIN_OPACITY = 0.2f
        const val MAX_OPACITY = 1f
    }
}

data class HudLayout(
    val controls: List<HudControl>,
    val lookPadEnabled: Boolean = true,
    val lookSensitivity: Float = 1.6f,
) {
    fun update(id: String, transform: (HudControl) -> HudControl): HudLayout =
        copy(controls = controls.map { if (it.id == id) transform(it) else it })

    fun toJson(): String {
        val array = JSONArray()
        controls.forEach { c ->
            array.put(
                JSONObject()
                    .put("id", c.id)
                    .put("kind", c.kind.name)
                    .put("label", c.label)
                    .put("binding", bindingToJson(c.binding))
                    .put("x", c.x.toDouble())
                    .put("y", c.y.toDouble())
                    .put("scale", c.scale.toDouble())
                    .put("opacity", c.opacity.toDouble()),
            )
        }
        return JSONObject()
            .put("version", 1)
            .put("lookPad", lookPadEnabled)
            .put("lookSensitivity", lookSensitivity.toDouble())
            .put("controls", array)
            .toString()
    }

    companion object {
        val DEFAULT = HudLayout(
            controls = listOf(
                HudControl("move", HudControlKind.STICK, "MOVE", InputBinding.Wasd, 0.17f, 0.68f, 1f, 0.6f),
                HudControl("space", HudControlKind.BUTTON, "SPACE", InputBinding.Key(Keysyms.SPACE), 0.90f, 0.78f),
                HudControl("shift", HudControlKind.BUTTON, "SHIFT", InputBinding.Key(Keysyms.SHIFT_L), 0.80f, 0.89f),
                HudControl("interact", HudControlKind.BUTTON, "E", InputBinding.Key(Keysyms.KEY_E), 0.93f, 0.56f),
                HudControl("lmb", HudControlKind.BUTTON, "LMB", InputBinding.Mouse(MouseButtons.LEFT), 0.80f, 0.66f, 1.15f),
                HudControl("rmb", HudControlKind.BUTTON, "RMB", InputBinding.Mouse(MouseButtons.RIGHT), 0.69f, 0.84f),
                HudControl("esc", HudControlKind.BUTTON, "ESC", InputBinding.Key(Keysyms.ESCAPE), 0.06f, 0.12f, 0.8f),
            ),
        )

        fun fromJson(json: String?): HudLayout {
            if (json.isNullOrBlank()) return DEFAULT
            return runCatching {
                val root = JSONObject(json)
                val array = root.getJSONArray("controls")
                val parsed = (0 until array.length()).map { i ->
                    val o = array.getJSONObject(i)
                    HudControl(
                        id = o.getString("id"),
                        kind = HudControlKind.valueOf(o.getString("kind")),
                        label = o.optString("label", "?"),
                        binding = bindingFromJson(o.getJSONObject("binding")),
                        x = o.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f),
                        y = o.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f),
                        scale = o.optDouble("scale", 1.0).toFloat().coerceIn(HudControl.MIN_SCALE, HudControl.MAX_SCALE),
                        opacity = o.optDouble("opacity", 0.65).toFloat().coerceIn(HudControl.MIN_OPACITY, HudControl.MAX_OPACITY),
                    )
                }
                // Controls added in newer app versions appear automatically in old saved layouts.
                val missing = DEFAULT.controls.filter { d -> parsed.none { it.id == d.id } }
                HudLayout(
                    controls = parsed + missing,
                    lookPadEnabled = root.optBoolean("lookPad", true),
                    lookSensitivity = root.optDouble("lookSensitivity", 1.6).toFloat().coerceIn(0.3f, 4f),
                )
            }.getOrDefault(DEFAULT)
        }

        private fun bindingToJson(binding: InputBinding): JSONObject = when (binding) {
            is InputBinding.Key -> JSONObject().put("type", "key").put("code", binding.keysym)
            is InputBinding.Mouse -> JSONObject().put("type", "mouse").put("code", binding.button)
            InputBinding.Wasd -> JSONObject().put("type", "wasd")
        }

        private fun bindingFromJson(o: JSONObject): InputBinding = when (o.getString("type")) {
            "key" -> InputBinding.Key(o.getInt("code"))
            "mouse" -> InputBinding.Mouse(o.getInt("code"))
            "wasd" -> InputBinding.Wasd
            else -> throw IllegalArgumentException("Unknown binding type")
        }
    }
}
