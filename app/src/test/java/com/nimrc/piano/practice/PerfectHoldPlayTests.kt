package com.nimrc.piano.practice

import com.nimrc.piano.course.Book
import com.nimrc.piano.course.CourseIndex
import com.nimrc.piano.score.CourseScoresTest
import com.nimrc.piano.score.MusicXml
import com.nimrc.piano.score.ScoreWeb
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/** Perfect wait-mode play of every bundled score: together, full beats, no mistakes. */
class PerfectHoldPlayTests {
    private val dir = File("src/main/assets/scores")

    @Test
    fun everyBundledScorePlaysCleanlyWithFullBeats() {
        for ((name, score) in bundledScores()) {
            play(score, name, overlapMs = 0.0)
            play(score, name, overlapMs = 50.0)
        }
    }

    @Test
    fun everyBundledScoreStallsThenPlaysTogether() {
        for ((name, score) in bundledScores()) {
            stallTogether(score, name, lowestFirst = true)
            stallTogether(score, name, lowestFirst = false)
        }
    }

    private fun bundledScores(): List<Pair<String, Score>> {
        val out = mutableListOf<Pair<String, Score>>()
        val builtIns = JSONArray(File(dir, "index.json").readText())
        for (i in 0 until builtIns.length()) {
            val file = builtIns.getJSONObject(i).getString("file")
            out += file to load(file)
        }
        for (book in Book.entries) {
            val index = File(dir, book.indexPath.removePrefix("scores/")).readText()
            for (e in CourseIndex.parse(book, index)) {
                var score = load(e.file)
                e.studentHand?.let { score = score.withStudentHand(it) }
                out += e.storeKey to score
            }
        }
        return out
    }

    private fun load(file: String): Score {
        val xml = MusicXml.decode(File(dir, file).readBytes())
        return ScoreWeb.parse(CourseScoresTest.extractJson(xml)).score
    }

    private fun play(score: Score, name: String, overlapMs: Double) {
        val mpw = 2000.0
        val f = WaitFollower(score, HandSelection.BOTH, toleranceMs = 180.0, holdFullBeats = true, msPerWhole = mpw)
        var t = 0.0
        val sounding = mutableMapOf<Int, Double>()
        var steps = 0
        val expected = score.steps.sumOf { score.expected(it, HandSelection.BOTH).size }
        var struck = 0
        // Keys already struck for the step the follower sits on (the legato branch strikes
        // the next step's keys ahead of the loop); re-striking them would cut the hold.
        var struckFor = -2
        var struckKeys = mutableSetOf<Int>()
        while (!f.finished) {
            steps++
            assertTrue("$name did not finish", steps < score.steps.size + 5)
            val pos = f.position
            assertTrue("$name position $pos", pos >= 0 && pos in score.steps.indices)
            // Lift keys whose written note has ended before this step's keys are struck:
            // remaining excludes keys still physically down, and a stale down-time would
            // mark a clean chord apart.
            val stepTime = score.steps[pos].time
            for ((midi, end) in sounding.toList()) {
                if (end <= stepTime + 1e-9) {
                    f.onNoteOff(midi, at = t)
                    sounding.remove(midi)
                }
            }
            if (pos != struckFor) {
                struckFor = pos
                struckKeys = mutableSetOf()
            }
            val toStrike = score.expected(score.steps[pos], HandSelection.BOTH).sorted().filter { it !in struckKeys }
            // Lift every colliding key BEFORE the first strike: a stale down-time left in
            // the chord would mark it apart the moment the subset check passes.
            for (midi in toStrike) {
                if (sounding[midi] != null) {
                    f.onNoteOff(midi, at = t)
                    sounding.remove(midi)
                }
            }
            for (midi in toStrike) {
                val events = f.onNoteOn(midi, at = t)
                assertTrue(
                    "$name step $pos midi $midi overlap $overlapMs: $events",
                    events.none { it is FollowEvent.Wrong || it is FollowEvent.Apart || it is FollowEvent.Short },
                )
                sounding[midi] = score.steps[pos].time + holdDuration(score, pos, midi)
                struckKeys += midi
                struck++
            }
            if (f.holding) {
                val gate = gateMs(score, pos, mpw)
                val window = maxOf(gate / 2, gate - 180)
                val next = f.nextStudentStep()
                if (overlapMs > 0 && next != null && gate - overlapMs + 1e-9 >= window) {
                    t += gate - overlapMs
                    f.tick(t)
                    for ((midi, end) in sounding.toList()) {
                        if (end <= score.steps[next].time + 1e-9) {
                            f.onNoteOff(midi, at = t)
                            sounding.remove(midi)
                        }
                    }
                    struckFor = next
                    struckKeys = score.expected(score.steps[next], HandSelection.BOTH).toMutableSet()
                    val legatoStrike = score.expected(score.steps[next], HandSelection.BOTH).sorted()
                    for (midi in legatoStrike) {
                        if (sounding[midi] != null) {
                            f.onNoteOff(midi, at = t)
                            sounding.remove(midi)
                        }
                    }
                    for (midi in legatoStrike) {
                        val events = f.onNoteOn(midi, at = t)
                        assertTrue(
                            "$name legato step $pos: $events",
                            events.none { it is FollowEvent.Wrong || it is FollowEvent.Short || it is FollowEvent.SpanShort },
                        )
                        val np = f.position
                        sounding[midi] = score.steps[np].time + holdDuration(score, np, midi)
                        struck++
                    }
                    t += overlapMs
                    f.tick(t)
                } else {
                    t += gate
                    f.tick(t)
                }
                val nowTime = if (f.finished) score.endTime else score.steps.getOrNull(f.position)?.time ?: score.endTime
                for ((midi, end) in sounding.toList()) {
                    if (end <= nowTime + 1e-9) {
                        val events = f.onNoteOff(midi, at = t)
                        assertTrue(
                            "$name release $midi at $nowTime: $events",
                            events.none { it is FollowEvent.Short || it is FollowEvent.SpanShort },
                        )
                        sounding.remove(midi)
                    }
                }
            } else if (!f.finished) {
                fail("$name step $pos did not hold or advance: remaining ${f.remaining}")
            }
        }
        assertTrue("$name overlap $overlapMs", f.finished)
        assertTrue("$name overlap $overlapMs mistakes ${f.mistakes}", f.mistakes.isEmpty())
        assertEquals("$name overlap $overlapMs struck $struck expected $expected", expected, struck)
    }

    private fun gateMs(score: Score, pos: Int, mpw: Double): Double {
        val t0 = score.steps[pos].time
        val next = score.steps.indices.firstOrNull { it > pos && score.expected(score.steps[it], HandSelection.BOTH).isNotEmpty() }
        if (next != null) return maxOf(1.0, maxOf(0.0, score.steps[next].time - t0) * mpw)
        val durs = score.steps[pos].notes.filter { it.hand != Hand.TEACHER && !it.tieContinuation && !it.grace }.map { it.duration }
        return maxOf(1.0, (durs.maxOrNull() ?: 0.0) * mpw)
    }

    private fun holdDuration(score: Score, pos: Int, midi: Int): Double =
        score.steps[pos].notes.filter { it.midi == midi && !it.tieContinuation && !it.grace }.map { it.duration }.maxOrNull() ?: 0.25

    private fun stallTogether(score: Score, name: String, lowestFirst: Boolean) {
        val mpw = 2000.0
        val f = ElasticFollower(score, HandSelection.BOTH, msPerWhole = mpw, toleranceMs = 180.0)
        val expected = score.steps.sumOf { score.expected(it, HandSelection.BOTH).size }
        val student = score.steps.filter { score.expected(it, HandSelection.BOTH).isNotEmpty() }
        var t = 0.0
        var i = 0
        f.advanceBy(0.0)
        while (i < student.size) {
            var spun = 0
            while (!f.stalled && !f.finished) {
                spun++
                assertTrue("$name clock did not stall", spun < 20_000)
                f.advanceBy(0.01)
                t += 0.01 * mpw
            }
            assertTrue("$name finished before step ${student[i].index}", f.stalled)
            val keys = score.expected(student[i], HandSelection.BOTH).let { if (lowestFirst) it.sorted() else it.sortedDescending() }
            for (midi in keys) {
                val events = f.onNoteOn(midi, at = t)
                assertTrue("$name wrong $midi at ${student[i].index}", events.none { it is TempoEvent.Wrong && it.midi == midi })
                if (events.any { it is TempoEvent.Apart }) {
                    fail("$name apart at step ${student[i].index} midi $midi lowestFirst $lowestFirst")
                }
                t += 10
            }
            t += 100
            for (midi in keys) f.onNoteOff(midi)
            i++
        }
        var spun = 0
        while (!f.finished) {
            spun++
            assertTrue("$name did not finish", spun < 20_000)
            f.advanceBy(0.01)
        }
        assertTrue("$name lowestFirst $lowestFirst", f.finished)
        assertEquals("$name lowestFirst $lowestFirst wrongs ${f.wrongs}", 0, f.wrongs)
        assertEquals("$name lowestFirst $lowestFirst hits ${f.hits} expected $expected", expected, f.hits)
    }
}
