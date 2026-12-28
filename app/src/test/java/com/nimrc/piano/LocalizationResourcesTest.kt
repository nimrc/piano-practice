package com.nimrc.piano

import com.nimrc.piano.music.ChordQuality
import com.nimrc.piano.music.Clef
import com.nimrc.piano.music.NoteNaming
import com.nimrc.piano.music.SpelledNote
import com.nimrc.piano.music.StaffLayout
import com.nimrc.piano.music.identifyChord
import com.nimrc.piano.score.MusicXml
import com.nimrc.piano.score.MusicXmlException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class LocalizationResourcesTest {
    private val enFile = File("src/main/res/values/strings.xml")
    private val zhFile = File("src/main/res/values-zh/strings.xml")

    private fun parseStrings(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val out = LinkedHashMap<String, String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as Element
            val name = el.getAttribute("name")
            assertFalse("Duplicate key '$name' in ${file.path}", name in out)
            out[name] = el.textContent
        }
        return out
    }

    private val placeholderRegex = Regex("%(?:(\\d+)\\$)?[sd]")

    private fun placeholders(text: String): List<String> =
        placeholderRegex.findAll(text).map { it.value }.sorted().toList()

    @Test
    fun englishAndChineseStringsHaveMatchingKeysAndFormatArgs() {
        val en = parseStrings(enFile)
        val zh = parseStrings(zhFile)

        assertTrue("Expected string resources in values/strings.xml", en.size > 150)
        assertEquals("Key sets in values/strings.xml and values-zh/strings.xml must match", en.keys, zh.keys)

        val cjk = Regex("[\\u4e00-\\u9fff]")
        for ((key, enVal) in en) {
            val zhVal = zh.getValue(key)
            assertTrue("Empty English string for '$key'", enVal.isNotEmpty())
            assertTrue("Empty Chinese string for '$key'", zhVal.isNotEmpty())
            assertFalse("Unexpected CJK character in English string '$key': $enVal", cjk.containsMatchIn(enVal))
            assertEquals(
                "Format placeholders differ for '$key': en='$enVal', zh='$zhVal'",
                placeholders(enVal),
                placeholders(zhVal),
            )
        }
    }

    @Test
    fun identifyChordReturnsStructuredQualityAndInversion() {
        val cMajor = identifyChord(listOf(60, 64, 67))
        assertNotNull(cMajor)
        assertEquals(0, cMajor!!.rootPitchClass)
        assertEquals(ChordQuality.MAJOR, cMajor.quality)
        assertEquals(0, cMajor.inversion)
        assertEquals("C", cMajor.symbol(NoteNaming.LETTER))

        val cMajorFirstInv = identifyChord(listOf(64, 67, 72))!!
        assertEquals(ChordQuality.MAJOR, cMajorFirstInv.quality)
        assertEquals(1, cMajorFirstInv.inversion)

        val g7 = identifyChord(listOf(55, 59, 62, 65))!!
        assertEquals(ChordQuality.DOMINANT_7, g7.quality)
        assertEquals("G7", g7.symbol(NoteNaming.LETTER))
    }

    @Test
    fun staffPositionReturnsStructuredZoneAndLandmark() {
        val middleC = StaffLayout.position(0, Clef.TREBLE)
        assertEquals(StaffLayout.StaffZone.BELOW, middleC.zone)
        assertEquals(1, middleC.number)
        assertTrue(middleC.isLine)
        assertEquals(StaffLayout.StaffLandmark.MIDDLE_C, middleC.landmark)

        val g4 = StaffLayout.position(SpelledNote.parse("G4").diatonicStep, Clef.TREBLE)
        assertEquals(StaffLayout.StaffZone.ON_STAFF, g4.zone)
        assertEquals(2, g4.number)
        assertTrue(g4.isLine)
        assertEquals(StaffLayout.StaffLandmark.TREBLE_G, g4.landmark)
    }

    @Test
    fun musicXmlThrowsTypedExceptionForInvalidInput() {
        val err = runCatching { MusicXml.decode("hello".toByteArray()) }.exceptionOrNull()
        assertTrue(err is MusicXmlException)
        assertEquals(MusicXmlException.Reason.NOT_MUSICXML, (err as MusicXmlException).reason)
    }
}
