package io.github.cng605568art.dgrloader.input

/** Destination for virtual keyboard/mouse events produced by the touch HUD and controllers. */
interface VirtualInputSink {
    /** [keysym] is an X11 keysym (see Keysyms). */
    fun key(keysym: Int, pressed: Boolean)

    /** [button]: 1 = left, 2 = middle, 3 = right. */
    fun mouseButton(button: Int, pressed: Boolean)

    /** Relative pointer motion in screen pixels (camera look). */
    fun mouseMove(dx: Int, dy: Int)

    /** Releases everything still held (on HUD hide, disconnect or session end). */
    fun releaseAll()
}

object NoOpInputSink : VirtualInputSink {
    override fun key(keysym: Int, pressed: Boolean) = Unit
    override fun mouseButton(button: Int, pressed: Boolean) = Unit
    override fun mouseMove(dx: Int, dy: Int) = Unit
    override fun releaseAll() = Unit
}

/** Resolves the current sink on every event, so the HUD keeps working if the connection is replaced. */
class ForwardingInputSink(private val provider: () -> VirtualInputSink) : VirtualInputSink {
    override fun key(keysym: Int, pressed: Boolean) = provider().key(keysym, pressed)
    override fun mouseButton(button: Int, pressed: Boolean) = provider().mouseButton(button, pressed)
    override fun mouseMove(dx: Int, dy: Int) = provider().mouseMove(dx, dy)
    override fun releaseAll() = provider().releaseAll()
}
