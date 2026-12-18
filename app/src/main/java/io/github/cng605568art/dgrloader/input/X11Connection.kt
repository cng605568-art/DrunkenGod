package io.github.cng605568art.dgrloader.input

import android.net.LocalSocket
import android.net.LocalSocketAddress
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/**
 * Tiny X11 protocol client: just enough to connect over a Unix socket, find the XTEST extension,
 * read the keyboard map and inject key, button and relative-motion events — the same way
 * xdotool does. Written by hand to avoid shipping native libX11/libXtst.
 */
class X11Connection private constructor(private val socket: LocalSocket) : Closeable {
    private val input = DataInputStream(BufferedInputStream(socket.inputStream))
    private val output = BufferedOutputStream(socket.outputStream)

    var rootWindow: Int = 0
        private set
    var screenWidth: Int = 0
        private set
    var screenHeight: Int = 0
        private set

    private var minKeycode = 8
    private var maxKeycode = 255
    private var xtestOpcode = -1
    private val keycodes = HashMap<Int, Int>()

    @Volatile
    var isOpen: Boolean = true
        private set

    private fun handshake() {
        val request = le(12)
            .put(0x6C.toByte()) // 'l' = little-endian
            .put(0)
            .putShort(11) // protocol major
            .putShort(0) // protocol minor
            .putShort(0) // auth name length
            .putShort(0) // auth data length
            .putShort(0)
        output.write(request.array())
        output.flush()

        val head = ByteArray(8)
        input.readFully(head)
        val headBuf = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
        val additional = (headBuf.getShort(6).toInt() and 0xFFFF) * 4
        val body = ByteArray(additional)
        input.readFully(body)
        when (head[0].toInt()) {
            1 -> Unit
            0 -> {
                val reasonLength = head[1].toInt() and 0xFF
                throw IOException("X server refused the connection: " + String(body, 0, minOf(reasonLength, body.size)))
            }
            else -> throw IOException("X server requires authentication")
        }

        val setup = ByteBuffer.allocate(8 + additional).order(ByteOrder.LITTLE_ENDIAN)
        setup.put(head).put(body)
        val vendorLength = setup.getShort(24).toInt() and 0xFFFF
        val formatCount = setup.get(29).toInt() and 0xFF
        minKeycode = setup.get(34).toInt() and 0xFF
        maxKeycode = setup.get(35).toInt() and 0xFF
        val screenOffset = 40 + pad4(vendorLength) + 8 * formatCount
        rootWindow = setup.getInt(screenOffset)
        screenWidth = setup.getShort(screenOffset + 20).toInt() and 0xFFFF
        screenHeight = setup.getShort(screenOffset + 22).toInt() and 0xFFFF
    }

    private fun queryXTest() {
        val name = "XTEST".toByteArray(Charsets.US_ASCII)
        val padded = pad4(name.size)
        val request = le(8 + padded)
            .put(98.toByte()) // QueryExtension
            .put(0)
            .putShort(((8 + padded) / 4).toShort())
            .putShort(name.size.toShort())
            .putShort(0)
            .put(name)
        output.write(request.array())
        output.flush()
        val reply = readReply()
        if (reply.get(8).toInt() == 0) throw IOException("The X server has no XTEST extension")
        xtestOpcode = reply.get(9).toInt() and 0xFF
    }

    private fun loadKeyboardMapping() {
        val count = maxKeycode - minKeycode + 1
        val request = le(8)
            .put(101.toByte()) // GetKeyboardMapping
            .put(0)
            .putShort(2)
            .put(minKeycode.toByte())
            .put(count.toByte())
            .putShort(0)
        output.write(request.array())
        output.flush()
        val reply = readReply()
        val perKeycode = reply.get(1).toInt() and 0xFF
        for (k in 0 until count) {
            for (j in 0 until perKeycode) {
                val offset = 32 + 4 * (k * perKeycode + j)
                if (offset + 4 > reply.capacity()) break
                val keysym = reply.getInt(offset)
                if (keysym != 0 && !keycodes.containsKey(keysym)) keycodes[keysym] = minKeycode + k
            }
        }
    }

    /** Reads until a reply arrives; skips events, throws on errors. Only used during setup. */
    private fun readReply(): ByteBuffer {
        while (true) {
            val packet = ByteArray(32)
            input.readFully(packet)
            val buf = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN)
            when (packet[0].toInt() and 0x7F) {
                0 -> throw IOException("X protocol error ${packet[1].toInt() and 0xFF}")
                1 -> {
                    val extra = buf.getInt(4) * 4
                    val full = ByteBuffer.allocate(32 + extra).order(ByteOrder.LITTLE_ENDIAN)
                    full.put(packet)
                    if (extra > 0) {
                        val rest = ByteArray(extra)
                        input.readFully(rest)
                        full.put(rest)
                    }
                    return full
                }
                GENERIC_EVENT -> {
                    val extra = buf.getInt(4) * 4
                    if (extra > 0) input.readFully(ByteArray(extra))
                }
                else -> Unit
            }
        }
    }

    /** Continuously discards whatever the server sends (errors/events) so its buffers never fill. */
    private fun startDrain() {
        thread(isDaemon = true, name = "dgr-x11-drain") {
            try {
                val packet = ByteArray(32)
                while (true) {
                    input.readFully(packet)
                    val type = packet[0].toInt() and 0x7F
                    if (type == 1 || type == GENERIC_EVENT) {
                        val extra = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN).getInt(4) * 4
                        if (extra > 0) input.readFully(ByteArray(extra))
                    }
                }
            } catch (_: IOException) {
                isOpen = false
            }
        }
    }

    fun hasKeysym(keysym: Int): Boolean = keycodes.containsKey(keysym)

    @Synchronized
    fun fakeKey(keysym: Int, pressed: Boolean): Boolean {
        val upperCaseFallback = if (keysym in 0x61..0x7A) keycodes[keysym - 0x20] else null
        val keycode = keycodes[keysym] ?: upperCaseFallback ?: return false
        fakeInput(if (pressed) KEY_PRESS else KEY_RELEASE, keycode, 0, 0)
        return true
    }

    @Synchronized
    fun fakeButton(button: Int, pressed: Boolean) {
        fakeInput(if (pressed) BUTTON_PRESS else BUTTON_RELEASE, button, 0, 0)
    }

    @Synchronized
    fun fakeRelativeMotion(dx: Int, dy: Int) {
        fakeInput(MOTION_NOTIFY, 1, dx.coerceIn(-32768, 32767), dy.coerceIn(-32768, 32767))
    }

    private fun fakeInput(type: Int, detail: Int, x: Int, y: Int) {
        val request = le(36)
            .put(xtestOpcode.toByte())
            .put(2) // X_XTestFakeInput
            .putShort(9)
            .put(type.toByte())
            .put(detail.toByte())
            .putShort(0)
            .putInt(0) // CurrentTime
            .putInt(if (type == MOTION_NOTIFY) rootWindow else 0)
            .putInt(0)
            .putInt(0)
            .putShort(x.toShort())
            .putShort(y.toShort())
            .putInt(0)
            .putShort(0)
            .put(0)
            .put(0) // device id: core
        output.write(request.array())
        output.flush()
    }

    override fun close() {
        isOpen = false
        runCatching { socket.shutdownInput() }
        runCatching { socket.close() }
    }

    companion object {
        private const val KEY_PRESS = 2
        private const val KEY_RELEASE = 3
        private const val BUTTON_PRESS = 4
        private const val BUTTON_RELEASE = 5
        private const val MOTION_NOTIFY = 6
        private const val GENERIC_EVENT = 35

        fun open(socketPath: String): X11Connection {
            val socket = LocalSocket()
            try {
                socket.connect(LocalSocketAddress(socketPath, LocalSocketAddress.Namespace.FILESYSTEM))
                val connection = X11Connection(socket)
                connection.handshake()
                connection.queryXTest()
                connection.loadKeyboardMapping()
                connection.startDrain()
                return connection
            } catch (e: Exception) {
                runCatching { socket.close() }
                throw e
            }
        }

        private fun pad4(n: Int): Int = (n + 3) and 3.inv()

        private fun le(size: Int): ByteBuffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
    }
}
