package io.github.cng605568art.dgrloader.runtime

import android.system.ErrnoException
import android.system.Os
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * Streaming tar reader that preserves what a Linux runtime needs: symlinks, hard links and
 * permission bits (executables!). Supports ustar, GNU long names (L/K) and PAX path headers.
 * Entries that would escape [destination] are skipped.
 */
class TarExtractor(private val destination: File) {

    private val destCanonical: String = destination.canonicalPath

    fun extract(input: InputStream, isCancelled: () -> Boolean, onEntry: (String) -> Unit) {
        val header = ByteArray(BLOCK)
        var longName: String? = null
        var longLink: String? = null
        var paxPath: String? = null
        var paxLink: String? = null
        val hardLinks = mutableListOf<Pair<File, File>>()

        while (true) {
            if (isCancelled()) throw InterruptedIOException("Extraction cancelled")
            if (!readBlock(input, header)) break
            if (header.all { it == 0.toByte() }) break

            val type = header[156].toInt().toChar()
            val size = parseNumeric(header, 124, 12)
            val mode = parseNumeric(header, 100, 8).toInt()

            when (type) {
                'L' -> { longName = readString(input, size); continue }
                'K' -> { longLink = readString(input, size); continue }
                'x' -> {
                    val pax = parsePax(readString(input, size))
                    pax["path"]?.let { paxPath = it }
                    pax["linkpath"]?.let { paxLink = it }
                    continue
                }
                'g' -> { skipData(input, size); continue }
            }

            var name = cString(header, 0, 100)
            if (isPosixUstar(header)) {
                val prefix = cString(header, 345, 155)
                if (prefix.isNotEmpty()) name = "$prefix/$name"
            }
            name = paxPath ?: longName ?: name
            val linkName = paxLink ?: longLink ?: cString(header, 157, 100)
            paxPath = null; paxLink = null; longName = null; longLink = null

            val target = resolve(name)
            if (target == null) {
                skipData(input, size)
                continue
            }
            onEntry(name)

            when (type) {
                '5' -> {
                    ensureParentInside(target)
                    target.mkdirs()
                    FileOps.chmodQuietly(target, (mode and 0x1FF) or 0x1C0)
                    skipData(input, size)
                }
                '2' -> {
                    ensureParentInside(target)
                    FileOps.symlink(linkName, target)
                    skipData(input, size)
                }
                '1' -> {
                    resolve(linkName)?.let { source -> hardLinks += source to target }
                    skipData(input, size)
                }
                '0', '\u0000', '7' -> {
                    ensureParentInside(target)
                    if (FileOps.lexists(target)) FileOps.deleteTree(target)
                    FileOutputStream(target).use { out -> copyExactly(input, out, size) }
                    skipPadding(input, size)
                    FileOps.chmodQuietly(target, (mode and 0xFFF and 0x1FF) or 0x180)
                }
                else -> skipData(input, size) // devices, FIFOs: not needed by Wine runtimes
            }
        }

        for ((source, link) in hardLinks) {
            ensureParentInside(link)
            if (FileOps.lexists(link)) FileOps.deleteTree(link)
            try {
                Os.link(source.path, link.path)
            } catch (e: ErrnoException) {
                source.copyTo(link, overwrite = true)
                if (source.canExecute()) link.setExecutable(true, false)
            }
        }
    }

    /** Normalises an archive path; returns null for absolute-escape or ".." traversal entries. */
    private fun resolve(entryName: String): File? {
        val parts = entryName.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." }) return null
        return File(destination, parts.joinToString("/"))
    }

    /** Refuses to write through a symlinked directory that points outside the destination. */
    private fun ensureParentInside(target: File) {
        val parent = target.parentFile ?: return
        parent.mkdirs()
        val canonicalParent = parent.canonicalPath
        if (canonicalParent != destCanonical && !canonicalParent.startsWith("$destCanonical/")) {
            throw IOException("Archive entry ${target.path} escapes the runtime folder")
        }
    }

    private fun readBlock(input: InputStream, buffer: ByteArray): Boolean {
        var read = 0
        while (read < buffer.size) {
            val n = input.read(buffer, read, buffer.size - read)
            if (n < 0) {
                if (read == 0) return false
                throw EOFException("Truncated tar header")
            }
            read += n
        }
        return true
    }

    private fun copyExactly(input: InputStream, out: FileOutputStream, size: Long) {
        val buffer = ByteArray(64 * 1024)
        var remaining = size
        while (remaining > 0) {
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (n < 0) throw EOFException("Truncated tar entry")
            out.write(buffer, 0, n)
            remaining -= n
        }
    }

    private fun readString(input: InputStream, size: Long): String {
        require(size in 0..MAX_META_SIZE) { "Tar metadata entry too large" }
        val bytes = ByteArray(size.toInt())
        var read = 0
        while (read < bytes.size) {
            val n = input.read(bytes, read, bytes.size - read)
            if (n < 0) throw EOFException("Truncated tar metadata")
            read += n
        }
        skipPadding(input, size)
        return String(bytes, Charsets.UTF_8).trimEnd('\u0000', '\n')
    }

    private fun skipData(input: InputStream, size: Long) {
        if (size <= 0) return
        skipFully(input, size)
        skipPadding(input, size)
    }

    private fun skipPadding(input: InputStream, size: Long) {
        val pad = (BLOCK - (size % BLOCK)) % BLOCK
        if (pad > 0) skipFully(input, pad)
    }

    private fun skipFully(input: InputStream, count: Long) {
        var remaining = count
        val scratch = ByteArray(8192)
        while (remaining > 0) {
            val n = input.read(scratch, 0, minOf(scratch.size.toLong(), remaining).toInt())
            if (n < 0) throw EOFException("Truncated tar data")
            remaining -= n
        }
    }

    private fun parsePax(text: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        // Records look like "<len> <key>=<value>\n"
        text.split('\n').forEach { record ->
            val space = record.indexOf(' ')
            if (space <= 0) return@forEach
            val kv = record.substring(space + 1)
            val eq = kv.indexOf('=')
            if (eq > 0) result[kv.substring(0, eq)] = kv.substring(eq + 1)
        }
        return result
    }

    private fun isPosixUstar(header: ByteArray): Boolean =
        header[257] == 'u'.code.toByte() && header[258] == 's'.code.toByte() &&
            header[259] == 't'.code.toByte() && header[260] == 'a'.code.toByte() &&
            header[261] == 'r'.code.toByte() && header[262] == 0.toByte()

    private fun cString(header: ByteArray, offset: Int, length: Int): String {
        var end = offset
        while (end < offset + length && header[end] != 0.toByte()) end++
        return String(header, offset, end - offset, Charsets.UTF_8)
    }

    /** Octal, or GNU base-256 when the high bit of the first byte is set. */
    private fun parseNumeric(header: ByteArray, offset: Int, length: Int): Long {
        if (header[offset].toInt() and 0x80 != 0) {
            var value = 0L
            for (i in offset + 1 until offset + length) value = (value shl 8) or (header[i].toLong() and 0xFF)
            return value
        }
        var value = 0L
        for (i in offset until offset + length) {
            val c = header[i].toInt().toChar()
            if (c == ' ' || c == '\u0000') {
                if (value != 0L) break else continue
            }
            if (c !in '0'..'7') break
            value = (value shl 3) + (c - '0')
        }
        return value
    }

    class InterruptedIOException(message: String) : IOException(message)

    private companion object {
        const val BLOCK = 512
        const val MAX_META_SIZE = 1L shl 20
    }
}
