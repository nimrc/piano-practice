package com.nimrc.piano.score

import com.nimrc.piano.practice.HandSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Pins the shape of the generated arrangement (tools/entertainer/convert.py). */
class EntertainerTest {
    private val xml = MusicXml.decode(File("src/main/assets/scores/the-entertainer.musicxml").readBytes())

    @Test
    fun oneTwoStaffPianoPartInTwoFourCMajor() {
        assertEquals(1, Regex("<score-part ").findAll(xml).count())
        assertTrue(xml.contains("<part-name>Piano</part-name>"))
        assertTrue(xml.contains("<staves>2</staves>"))
        assertTrue(xml.contains("<beats>2</beats>") && xml.contains("<beat-type>4</beat-type>"))
        assertTrue(xml.contains("<fifths>0</fifths>"))
        assertTrue(xml.contains("<per-minute>100</per-minute>"))
        assertEquals(40, Regex("<measure ").findAll(xml).count())
    }

    @Test
    fun readsCleanlyForABeginner() {
        assertFalse(xml.contains("<time-modification>"))
        assertFalse(xml.contains("<type>16th</type>"))
    }

    @Test
    fun endsOnE5AndC6OverC2() {
        val score = ScoreWeb.parse(CourseScoresTest.extractJson(xml)).score
        val last = score.steps.last()
        assertEquals(39, last.measure)
        assertEquals(setOf(76, 84), score.expected(last, HandSelection.RIGHT))
        assertEquals(setOf(36), score.expected(last, HandSelection.LEFT))
    }
}
