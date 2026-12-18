package io.github.cng605568art.dgrloader.input

import android.os.SystemClock
import io.github.cng605568art.dgrloader.runtime.FileOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException

/**
 * Sends HUD/controller input to the game's X server through XTEST. All socket writes happen on
 * one dedicated thread so touch handling on the UI thread never blocks.
 */
class X11InputInjector(private val socketFile: File) : VirtualInputSink, Closeable {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "dgr-x11-input").apply { isDaemon = true }
    }

    @Volatile
    private var connection: X11Connection? = null
    private val heldKeys = HashSet<Int>()
    private val heldButtons = HashSet<Int>()

    @Volatile
    var lastError: String? = null
        private set

    val isConnected: Boolean get() = connection?.isOpen == true

    /** Retries until the X server accepts the connection or [timeoutMs] elapses. */
    suspend fun connect(timeoutMs: Long): Boolean = withContext(Dispatchers.IO) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (FileOps.lexists(socketFile)) {
                try {
                    connection = X11Connection.open(socketFile.absolutePath)
                    lastError = null
                    return@withContext true
                } catch (e: Exception) {
                    lastError = e.message ?: e.javaClass.simpleName
                }
            }
            delay(500)
        }
        if (lastError == null) lastError = "X11 socket ${socketFile.absolutePath} never appeared"
        false
    }

    override fun key(keysym: Int, pressed: Boolean) {
        synchronized(heldKeys) { if (pressed) heldKeys.add(keysym) else heldKeys.remove(keysym) }
        submit { it.fakeKey(keysym, pressed) }
    }

    override fun mouseButton(button: Int, pressed: Boolean) {
        synchronized(heldButtons) { if (pressed) heldButtons.add(button) else heldButtons.remove(button) }
        submit { it.fakeButton(button, pressed) }
    }

    override fun mouseMove(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        submit { it.fakeRelativeMotion(dx, dy) }
    }

    override fun releaseAll() {
        val keys = synchronized(heldKeys) { heldKeys.toList().also { heldKeys.clear() } }
        val buttons = synchronized(heldButtons) { heldButtons.toList().also { heldButtons.clear() } }
        keys.forEach { keysym -> submit { it.fakeKey(keysym, false) } }
        buttons.forEach { button -> submit { it.fakeButton(button, false) } }
    }

    private fun submit(action: (X11Connection) -> Unit) {
        val current = connection ?: return
        try {
            executor.execute {
                try {
                    action(current)
                } catch (e: Exception) {
                    lastError = e.message
                    if (connection === current) connection = null
                    current.close()
                }
            }
        } catch (_: RejectedExecutionException) {
        }
    }

    override fun close() {
        releaseAll()
        try {
            executor.execute {
                connection?.close()
                connection = null
            }
        } catch (_: RejectedExecutionException) {
        }
        executor.shutdown()
    }
}
