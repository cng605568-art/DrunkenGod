package io.github.cng605568art.dgrloader.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedWriter
import java.io.File
import kotlin.concurrent.thread

/**
 * Session log: every line goes to files/logs/session.log, and the newest lines are published
 * (at most 4×/s) to the in-app log viewer.
 */
class SessionLog(val file: File, private val scope: CoroutineScope) {
    private val buffer = ArrayDeque<String>()
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    private var writer: BufferedWriter? = null
    private var publisher: Job? = null

    @Volatile
    private var dirty = false

    @Synchronized
    fun start(header: String) {
        closeInternal()
        file.parentFile?.mkdirs()
        writer = runCatching { file.bufferedWriter() }.getOrNull()
        buffer.clear()
        publisher = scope.launch {
            while (isActive) {
                delay(250)
                publish()
            }
        }
        append(header)
    }

    @Synchronized
    fun append(line: String) {
        writer?.let {
            runCatching {
                it.write(line)
                it.newLine()
                it.flush()
            }
        }
        buffer.addLast(line)
        while (buffer.size > MAX_LINES) buffer.removeFirst()
        dirty = true
    }

    /** Streams a process's merged stdout/stderr into the log on a background thread. */
    fun pump(process: Process, tag: String) {
        thread(isDaemon = true, name = "dgr-log-$tag") {
            runCatching {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { append("[$tag] $it") }
                }
            }
        }
    }

    @Synchronized
    fun close() {
        closeInternal()
        _lines.value = buffer.toList()
    }

    private fun closeInternal() {
        publisher?.cancel()
        publisher = null
        writer?.let { runCatching { it.flush(); it.close() } }
        writer = null
    }

    private fun publish() {
        val snapshot = synchronized(this) {
            if (!dirty) return
            dirty = false
            buffer.toList()
        }
        _lines.value = snapshot
    }

    private companion object {
        const val MAX_LINES = 500
    }
}
