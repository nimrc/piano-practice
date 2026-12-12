package com.nimrc.piano.score

import com.nimrc.piano.practice.Hand
import com.nimrc.piano.practice.TimeSignature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreWebParseTest {
    @Test
    fun teacherNotesDurationsAndTimeSignatures() {
        val json = """
            {"title": "t", "end": 2.0, "measures": 2, "bpm": 96, "parts": 2,
             "sigs": [[4, 4], [3, 4]],
             "steps": [
               {"measure": 0, "time": 0, "notes": [
                 {"midi": 72, "hand": "R", "tie": false, "dur": 0.25},
                 {"midi": 60, "hand": "L", "tie": false, "dur": 0.5},
                 {"midi": 48, "hand": "T", "tie": false, "dur": 1.0},
                 {"midi": null, "hand": "R"}]},
               {"measure": 1, "time": 1.0, "notes": [{"midi": 72, "hand": "R", "tie": true, "dur": 0.25}]}
             ]}
        """
        val l = ScoreWeb.parse(json)
        val notes = l.score.steps[0].notes
        assertEquals(listOf(Hand.RIGHT, Hand.LEFT, Hand.TEACHER), notes.map { it.hand })
        assertEquals(listOf(0.25, 0.5, 1.0), notes.map { it.duration })
        assertTrue(l.score.hasTeacher)
        assertTrue(l.score.steps[1].notes.single().tieContinuation)
        assertEquals(listOf(TimeSignature(4, 4), TimeSignature(3, 4)), l.score.signatures)
        assertEquals(96.0, l.quarterBpm, 1e-9)
    }

    @Test
    fun withoutSignaturesFallsBackToBeats() {
        val l = ScoreWeb.parse("""{"end": 1.0, "beats": 3, "beatType": 8, "steps": []}""")
        assertEquals(listOf(TimeSignature(3, 8)), l.score.signatures)
        assertEquals(8, l.score.beatUnit)
    }

    @Test
    fun parsesSlurFlagWithFalseDefault() {
        val json = """
            {"title": "slurs", "end": 1.0, "measures": 1, "steps": [
              {"measure": 0, "time": 0, "notes": [
                {"midi": 60, "hand": "R", "dur": 0.25, "slur": true},
                {"midi": 64, "hand": "R", "dur": 0.25, "slur": false},
                {"midi": 67, "hand": "R", "dur": 0.25}
              ]}
            ]}
        """
        val notes = ScoreWeb.parse(json).score.steps.single().notes
        assertEquals(listOf(true, false, false), notes.map { it.slur })
    }

    @Test
    fun handsPlanStateHasExpectedLifecycleEntries() {
        assertEquals(listOf(PlanState.IDLE, PlanState.PLANNING, PlanState.READY, PlanState.FAILED), PlanState.entries)
    }
}
