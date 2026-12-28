package com.nimrc.piano.score

import com.nimrc.piano.course.Book
import com.nimrc.piano.course.CourseIndex
import com.nimrc.piano.practice.FollowEvent
import com.nimrc.piano.practice.Hand
import com.nimrc.piano.practice.HandSelection
import com.nimrc.piano.practice.Score
import com.nimrc.piano.practice.ScoreNote
import com.nimrc.piano.practice.TimeSignature
import com.nimrc.piano.practice.WaitFollower
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Every entry of every shipped course index parses with [CourseIndex], decodes with [MusicXml.decode]
 * and yields follow steps that [WaitFollower] can play through. [extractJson] stands in for
 * score.js extract() (OSMD is not available on the JVM); its output goes through the app's own
 * [ScoreWeb.parse] and [Score.withStudentHand].
 */
class CourseScoresTest {
    private val dir = File("src/main/assets/scores")
    private val entries = Book.entries.flatMap { CourseIndex.parse(it, File(dir, it.indexPath.removePrefix("scores/")).readText()) }

    @Test
    fun everyIndexRowParses() {
        for (b in Book.entries) {
            val rows = JSONArray(File(dir, b.indexPath.removePrefix("scores/")).readText()).length()
            assertTrue(b.id, rows > 0)
            assertEquals(b.id, rows, entries.count { it.book == b })
        }
    }

    @Test
    fun thompson2IndexListsEveryScoreOnce() {
        val book = Book.THOMPSON2
        val rows = CourseIndex.parse(book, File(dir, book.indexPath.removePrefix("scores/")).readText())
        assertEquals(91, rows.size)
        assertEquals(rows.size, rows.map { it.id }.toSet().size)
        val listed = rows.map { it.file.substringAfter('/') }.toSet()
        val onDisk = File(dir, book.id).listFiles { f -> f.name.endsWith(".musicxml") }!!.map { it.name }.toSet()
        assertEquals(listed, onDisk)
        for (e in rows) {
            assertTrue(e.file, File(dir, e.file).isFile)
            assertEquals("thompson2:${e.id}", e.storeKey)
        }
        assertEquals(13, rows.count { it.teacherPart })
        assertEquals(45, rows.count { it.hand != null })
    }

    @Test
    fun everyEntryDecodesAndFollows() {
        val failures = mutableListOf<String>()
        for (e in entries) {
            runCatching {
                val xml = MusicXml.decode(File(dir, e.file).readBytes())
                val loaded = ScoreWeb.parse(extractJson(xml))
                val score = e.studentHand?.let(loaded.score::withStudentHand) ?: loaded.score
                val (beats, beatType) = e.time.split("/").map(String::toInt)
                check(score.signatures.first() == TimeSignature(beats, beatType)) { "time ${score.signatures.first()}" }
                check(score.hasTeacher == e.teacherPart) { "teacher notes: ${score.hasTeacher}" }
                val student = score.steps.flatMap { s -> s.notes.filter { it.hand != Hand.TEACHER } }
                check(student.isNotEmpty()) { "no student notes" }
                for (n in student) {
                    check(n.midi in 21..108) { "midi ${n.midi}" }
                    e.studentHand?.let { h -> check(n.hand == h) { "a ${n.hand} note in a ${e.hand}-hand piece" } }
                }
                checkPlaysThrough(score)
            }.onFailure { failures += "${e.storeKey}: ${it.message}" }
        }
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    @Test
    fun teacherPartIsNotFollowed() {
        val xml = """<score-partwise><part-list>
            <score-part id="P1"><part-name>Piano</part-name></score-part>
            <score-part id="P2"><part-name>Teacher</part-name></score-part></part-list>
            <part id="P1"><measure number="1"><attributes><divisions>1</divisions></attributes>
              <note><pitch><step>C</step><octave>5</octave></pitch><duration>4</duration><staff>1</staff></note></measure></part>
            <part id="P2"><measure number="1"><attributes><divisions>1</divisions></attributes>
              <note><pitch><step>C</step><octave>3</octave></pitch><duration>4</duration><staff>1</staff></note></measure></part>
            </score-partwise>"""
        val score = ScoreWeb.parse(extractJson(xml)).score
        assertEquals(listOf(listOf(ScoreNote(72, Hand.RIGHT, duration = 1.0), ScoreNote(48, Hand.TEACHER, duration = 1.0))), score.steps.map { it.notes })
        assertEquals(setOf(72), score.expected(score.steps[0], HandSelection.BOTH))
    }

    private fun checkPlaysThrough(score: Score) {
        val f = WaitFollower(score, HandSelection.BOTH)
        var guard = 0
        val struck = mutableSetOf<Int>()
        while (!f.finished) {
            check(guard++ < 100_000) { "follower does not finish" }
            val want = f.remaining.firstOrNull()
            check(want != null) { "stuck at step ${f.position}" }
            val events = f.onNoteOn(want)
            check(events.none { it is FollowEvent.Wrong }) { "expected key rejected at step ${f.position}" }
            struck += want
            if (f.remaining.isEmpty()) {
                // The step passed: release the struck keys so a repeated note in the next
                // step is struck fresh — remaining now excludes keys still physically down.
                for (midi in struck) f.onNoteOff(midi)
                struck.clear()
            }
        }
    }

    companion object {
        /**
         * MusicXML -> the JSON score.js extract() hands to the app: every part, repeats unrolled,
         * hand R/L from the staff of the first part and T for later parts, one signature per measure.
         */
        fun extractJson(xml: String): String {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isValidating = false
                setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            }
            val doc = factory.newDocumentBuilder().parse(xml.byteInputStream())
            val parts = doc.documentElement.childElements("part")
            val first = parts[0].childElements("measure")
            val order = unrollRepeats(first)
            val notesAt = sortedMapOf<Double, MutableList<JSONObject>>()
            val measureAt = HashMap<Double, Int>()
            var end = 0.0
            for ((pi, part) in parts.withIndex()) {
                val measures = part.childElements("measure")
                var divisions = 1.0
                var offset = 0.0 // whole notes
                for (mi in order) {
                    var t = 0.0
                    var longest = 0.0
                    var lastOnset = 0.0
                    for (c in measures[mi].childElements()) {
                        when (c.tagName) {
                            "attributes" -> c.child("divisions")?.let { divisions = it.textContent.trim().toDouble() }
                            "backup" -> t -= c.duration(divisions)
                            "forward" -> t += c.duration(divisions)
                            "note" -> {
                                if (c.child("grace") != null) continue
                                val len = c.duration(divisions)
                                val onset = if (c.child("chord") != null) lastOnset else t
                                if (c.child("chord") == null) {
                                    lastOnset = t
                                    t += len
                                }
                                longest = maxOf(longest, t)
                                val pitch = c.child("pitch") ?: continue
                                val step = pitch.child("step")!!.textContent.trim()
                                val alter = pitch.child("alter")?.textContent?.trim()?.toDouble()?.toInt() ?: 0
                                val octave = pitch.child("octave")!!.textContent.trim().toInt()
                                val staff = c.child("staff")?.textContent?.trim()?.toInt() ?: 1
                                val ties = c.childElements("tie").map { it.getAttribute("type") }
                                val time = offset + onset
                                notesAt.getOrPut(time) { mutableListOf() } += JSONObject()
                                    .put("midi", (octave + 1) * 12 + "C D EF G A B".indexOf(step) + alter)
                                    .put("hand", if (pi >= 1) "T" else if (staff >= 2) "L" else "R")
                                    .put("tie", "stop" in ties)
                                    .put("dur", len)
                                measureAt.putIfAbsent(time, mi)
                            }
                        }
                    }
                    offset += longest
                }
                end = maxOf(end, offset)
            }
            val steps = JSONArray()
            for ((time, notes) in notesAt) {
                steps.put(JSONObject().put("measure", measureAt[time]).put("time", time).put("notes", JSONArray(notes)))
            }
            var sig = listOf(4, 4)
            val sigs = JSONArray()
            for (m in first) {
                m.child("attributes")?.child("time")?.let { ts ->
                    sig = listOf(ts.child("beats")!!.textContent.trim().toInt(), ts.child("beat-type")!!.textContent.trim().toInt())
                }
                sigs.put(JSONArray(sig))
            }
            return JSONObject().put("end", end).put("measures", first.size).put("parts", parts.size)
                .put("sigs", sigs).put("steps", steps).toString()
        }

        /**
         * Measure indices in playing order: each backward repeat jumps once to the last forward
         * repeat; on the second pass the bars of a first ending are skipped.
         */
        private fun unrollRepeats(measures: List<Element>): List<Int> {
            val out = mutableListOf<Int>()
            var start = 0
            val done = HashSet<Int>()
            var secondPass = false
            var open: String? = null // number of the volta bracket the bar is in
            var i = 0
            while (i < measures.size) {
                val bars = measures[i].childElements("barline")
                val marks = bars.mapNotNull { it.child("ending") }
                marks.firstOrNull { it.getAttribute("type") == "start" }?.let { open = it.getAttribute("number") }
                val ending = open ?: marks.firstOrNull()?.getAttribute("number")
                if (marks.any { it.getAttribute("type") != "start" }) open = null
                if (secondPass && ending == "1") {
                    i++
                    continue
                }
                if (ending != null && ending != "1") secondPass = false
                if (bars.any { it.child("repeat")?.getAttribute("direction") == "forward" }) start = i
                out += i
                if (bars.any { it.child("repeat")?.getAttribute("direction") == "backward" }) {
                    if (done.add(i)) {
                        secondPass = true
                        i = start
                        continue
                    }
                    secondPass = false
                }
                i++
            }
            return out
        }

        private fun Element.childElements(tag: String? = null): List<Element> {
            val out = mutableListOf<Element>()
            val nodes = childNodes
            for (k in 0 until nodes.length) {
                val n = nodes.item(k)
                if (n is Element && (tag == null || n.tagName == tag)) out += n
            }
            return out
        }

        private fun Element.child(tag: String): Element? = childElements(tag).firstOrNull()

        // MusicXML durations are in divisions per quarter; steps use whole notes
        private fun Element.duration(divisions: Double): Double =
            (child("duration")?.textContent?.trim()?.toDouble() ?: 0.0) / divisions / 4.0
    }
}
