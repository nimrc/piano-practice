package com.nimrc.piano.score

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/** Reads .musicxml/.xml text or a compressed .mxl into MusicXML text. */
object MusicXml {
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) return unzip(bytes)
        val text = bytes.toString(Charsets.UTF_8).removePrefix("﻿")
        require(text.contains("<score-partwise") || text.contains("<score-timewise")) { "不是 MusicXML 文件" }
        return text
    }

    private fun unzip(bytes: ByteArray): String {
        val entries = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (!e.isDirectory) entries[e.name] = zip.readBytes()
            }
        }
        // META-INF/container.xml names the root score; fall back to the first score-looking file.
        val container = entries["META-INF/container.xml"]?.toString(Charsets.UTF_8)
        val root = container?.let { Regex("full-path=\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
        val data = root?.let(entries::get)
            ?: entries.entries.firstOrNull { (name, _) ->
                !name.startsWith("META-INF/") && (name.endsWith(".xml") || name.endsWith(".musicxml"))
            }?.value
            ?: throw IllegalArgumentException("压缩包里没有 MusicXML")
        return decode(data)
    }
}
