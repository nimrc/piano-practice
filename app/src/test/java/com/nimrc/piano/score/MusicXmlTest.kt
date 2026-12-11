package com.nimrc.piano.score

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MusicXmlTest {
    private val xml = "<?xml version=\"1.0\"?><score-partwise version=\"3.1\"></score-partwise>"

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((name, text) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(text.toByteArray())
                z.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    @Test
    fun plainXml() {
        assertEquals(xml, MusicXml.decode(("﻿" + xml).toByteArray()))
    }

    @Test
    fun mxlFollowsContainer() {
        val container = "<container><rootfiles><rootfile full-path=\"score/piece.xml\"/></rootfiles></container>"
        val bytes = zip("mimetype" to "application/vnd.recordare.musicxml", "META-INF/container.xml" to container, "other.xml" to "<x/>", "score/piece.xml" to xml)
        assertEquals(xml, MusicXml.decode(bytes))
    }

    @Test
    fun mxlWithoutContainer() {
        assertEquals(xml, MusicXml.decode(zip("piece.musicxml" to xml)))
    }

    @Test
    fun rejectsOtherFiles() {
        assertThrows(IllegalArgumentException::class.java) { MusicXml.decode("hello".toByteArray()) }
    }
}
