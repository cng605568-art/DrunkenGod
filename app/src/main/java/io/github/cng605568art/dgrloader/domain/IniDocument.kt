package io.github.cng605568art.dgrloader.domain

import java.io.File
import java.nio.charset.Charset

/**
 * Minimal, lossless Unreal-style INI document. Lines the loader does not touch (comments,
 * array operations such as +Paths=..., unknown keys) are preserved exactly as they were,
 * so merging a preset into an existing user config never destroys the player's own tweaks.
 */
class IniDocument private constructor(
    private val header: MutableList<String>,
    private val sections: MutableList<Section>,
) {
    private class Section(val name: String, val lines: MutableList<String>)

    fun set(section: String, key: String, value: String) {
        val target = sections.firstOrNull { it.name.equals(section, ignoreCase = true) }
            ?: Section(section, mutableListOf()).also { sections += it }
        val newLine = "$key=$value"
        val index = target.lines.indexOfFirst { keyOf(it)?.equals(key, ignoreCase = true) == true }
        if (index >= 0) {
            target.lines[index] = newLine
        } else {
            var insertAt = target.lines.size
            while (insertAt > 0 && target.lines[insertAt - 1].isBlank()) insertAt--
            target.lines.add(insertAt, newLine)
        }
    }

    fun get(section: String, key: String): String? {
        val target = sections.firstOrNull { it.name.equals(section, ignoreCase = true) } ?: return null
        val line = target.lines.firstOrNull { keyOf(it)?.equals(key, ignoreCase = true) == true } ?: return null
        return line.substringAfter('=').trim()
    }

    fun render(): String = buildString {
        header.forEach { append(it).append('\n') }
        if (header.isNotEmpty() && header.last().isNotBlank() && sections.isNotEmpty()) append('\n')
        sections.forEachIndexed { index, section ->
            append('[').append(section.name).append("]\n")
            section.lines.forEach { append(it).append('\n') }
            val endsBlank = section.lines.lastOrNull()?.isBlank() ?: false
            if (index != sections.lastIndex && !endsBlank) append('\n')
        }
    }

    companion object {
        fun parse(text: String?): IniDocument {
            val header = mutableListOf<String>()
            val sections = mutableListOf<Section>()
            var current: Section? = null
            val lines = text.orEmpty().replace("\r\n", "\n").replace('\r', '\n').split('\n')
            val trimmedLines = if (lines.isNotEmpty() && lines.last().isEmpty()) lines.dropLast(1) else lines
            for (line in trimmedLines) {
                val trimmed = line.trim()
                if (trimmed.startsWith("[") && trimmed.endsWith("]") && trimmed.length > 2) {
                    current = Section(trimmed.substring(1, trimmed.length - 1), mutableListOf())
                    sections += current
                } else if (current == null) {
                    header += line
                } else {
                    current.lines += line
                }
            }
            return IniDocument(header, sections)
        }

        /** Reads an INI file written by UE (UTF-8, UTF-8 BOM or UTF-16 with BOM). */
        fun readText(file: File): String? {
            if (!file.isFile) return null
            val bytes = file.readBytes()
            return when {
                bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
                    String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
                bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
                    String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
                bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                    String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
                else -> String(bytes, Charset.forName("UTF-8"))
            }
        }

        private fun keyOf(line: String): String? {
            val t = line.trim()
            if (t.isEmpty() || t[0] == ';' || t[0] == '#' || t[0] in "+-.!") return null
            val eq = t.indexOf('=')
            return if (eq > 0) t.substring(0, eq).trim() else null
        }
    }
}
