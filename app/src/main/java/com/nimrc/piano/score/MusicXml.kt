package com.nimrc.piano.score

import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class MusicXmlException(val reason: Reason, message: String) : IllegalArgumentException(message) {
    enum class Reason { NOT_MUSICXML, NO_MUSICXML_IN_ARCHIVE }
}

/** Reads .musicxml/.xml text or a compressed .mxl into MusicXML text. */
object MusicXml {
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) return unzip(bytes)
        val text = bytes.toString(Charsets.UTF_8).removePrefix("﻿")
        if (!text.contains("<score-partwise") && !text.contains("<score-timewise")) {
            throw MusicXmlException(MusicXmlException.Reason.NOT_MUSICXML, "Not a MusicXML file")
        }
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
            ?: throw MusicXmlException(MusicXmlException.Reason.NO_MUSICXML_IN_ARCHIVE, "No MusicXML file in archive")
        return decode(data)
    }
}
