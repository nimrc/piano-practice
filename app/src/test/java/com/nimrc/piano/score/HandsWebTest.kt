package com.nimrc.piano.score

import com.nimrc.piano.practice.Hand
import com.nimrc.piano.practice.Score
import com.nimrc.piano.practice.ScoreNote
import com.nimrc.piano.practice.ScoreStep
import com.nimrc.piano.practice.TimeSignature
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HandsWebTest {
    @Test
    fun pieceKeepsStudentNotesWithHandsAndPrintedFingers() {
        val score = Score(
            listOf(
                ScoreStep(0, 0, 0.0, listOf(ScoreNote(60, Hand.RIGHT, duration = 0.5, finger = 1), ScoreNote(48, Hand.LEFT, duration = 0.5), ScoreNote(36, Hand.TEACHER))),
                ScoreStep(1, 0, 0.5, listOf(ScoreNote(60, Hand.RIGHT, tieContinuation = true), ScoreNote(62, Hand.RIGHT, finger = 2))),
            ),
            1.0,
            listOf(TimeSignature(4, 4)),
        )
        val o = JSONObject(HandsWeb.pieceJson(score, 2.0))
        assertEquals(2.0, o.getDouble("secPerWhole"), 0.0)
        val notes = o.getJSONArray("notes")
        assertEquals(3, notes.length())
        val c = notes.getJSONObject(0)
        assertEquals(60, c.getInt("midi"))
        assertEquals("R", c.getString("hand"))
        assertEquals(1, c.getInt("finger"))
        assertEquals(0.5, c.getDouble("dur"), 0.0)
        val bass = notes.getJSONObject(1)
        assertEquals("L", bass.getString("hand"))
        assertFalse(bass.has("finger"))
        val d = notes.getJSONObject(2)
        assertEquals(62, d.getInt("midi"))
        assertEquals(0.5, d.getDouble("start"), 0.0)
    }
}
