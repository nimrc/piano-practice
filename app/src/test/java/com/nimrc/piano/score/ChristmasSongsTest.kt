package com.nimrc.piano.score

import com.nimrc.piano.practice.Hand
import com.nimrc.piano.practice.TimeSignature
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Pins both hands of the two carols (tools/gen_scores.py) note by note: "midi:quarters", "|" between measures. */
class ChristmasSongsTest {
    private val dir = File("src/main/assets/scores")

    @Test
    fun jingleBells() = check(
        "jingle-bells.musicxml", "铃儿响叮当", TimeSignature(4, 4),
        right = "64:1 64:1 64:2 | 64:1 64:1 64:2 | 64:1 67:1 60:1.5 62:0.5 | 64:4 | " +
            "65:1 65:1 65:1.5 65:0.5 | 65:1 64:1 64:1 64:0.5 64:0.5 | 64:1 62:1 62:1 64:1 | 62:2 67:2 | " +
            "64:1 64:1 64:2 | 64:1 64:1 64:2 | 64:1 67:1 60:1.5 62:0.5 | 64:4 | " +
            "65:1 65:1 65:1.5 65:0.5 | 65:1 64:1 64:1 64:0.5 64:0.5 | 67:1 67:1 65:1 62:1 | 60:4",
        left = "48:2 55:2 | 48:2 55:2 | 48:2 55:2 | 48:4 | 53:4 | 48:4 | 50:4 | 55:4 | " +
            "48:2 55:2 | 48:2 55:2 | 48:2 55:2 | 48:4 | 53:4 | 48:4 | 55:4 | 48:4 55:4",
    )

    @Test
    fun weWishYouAMerryChristmas() = check(
        "we-wish-you-a-merry-christmas.musicxml", "祝你圣诞快乐", TimeSignature(3, 4),
        right = "62:1 | 67:1 67:0.5 69:0.5 67:0.5 66:0.5 | 64:1 64:1 64:1 | 69:1 69:0.5 71:0.5 69:0.5 67:0.5 | 66:1 62:1 62:1 | " +
            "71:1 71:0.5 72:0.5 71:0.5 69:0.5 | 67:1 64:1 62:0.5 62:0.5 | 64:1 69:1 66:1 | 67:2 62:1 | " +
            "67:1 67:1 67:1 | 66:2 66:1 | 67:1 66:1 64:1 | 62:2 69:1 | " +
            "71:1 69:1 67:1 | 74:1 62:1 62:0.5 62:0.5 | 64:1 69:1 66:1 | 67:2",
        left = " | 43:3 | 48:3 | 45:3 | 50:3 | 47:3 | 52:3 | 48:2 50:1 | 43:3 | " +
            "43:3 | 50:3 | 45:3 | 50:3 | 43:3 | 47:3 | 48:2 50:1 | 43:2 50:2",
    )

    @Test
    fun santaClausIsCominToTown() = check(
        "santa-claus-is-comin-to-town.musicxml", "圣诞老人进城", TimeSignature(4, 4),
        right = "67:1 | 64:0.5 65:0.5 67:1 67:1.5 67:0.5 | 69:0.5 71:0.5 72:1 72:2 | 64:0.5 65:0.5 67:1 67:1 67:1 | " +
            "69:0.5 67:0.5 65:1 65:2 | 64:1 67:1 60:1 64:1 | 62:1 65:2 59:1 | 60:4 | 60:3 67:0.5 | " +
            "64:0.5 65:0.5 67:1 67:1.5 67:0.5 | 69:0.5 71:0.5 72:1 72:2 | 64:0.5 65:0.5 67:1 67:1 67:1 | " +
            "69:0.5 67:0.5 65:1 65:2 | 64:1 67:1 60:1 64:1 | 62:1 65:2 59:1 | 60:4 | 60:3",
        left = " | 48:4 | 53:4 | 48:4 | 53:4 | 48:2 45:2 | 50:2 43:2 | 48:4 | 48:3 | " +
            "48:4 | 53:4 | 48:4 | 53:4 | 48:2 45:2 | 50:2 43:2 | 48:4 | 48:3 55:3",
    )

    @Test
    fun rudolphTheRedNosedReindeer() = check(
        "rudolph-the-red-nosed-reindeer.musicxml", "红鼻子驯鹿鲁道夫", TimeSignature(4, 4),
        right = "67:0.5 69:1 67:0.5 64:1 72:1 | 69:1 67:3 | 67:0.5 69:0.5 67:0.5 69:0.5 67:1 72:1 | 71:4 | " +
            "65:0.5 67:1 65:0.5 62:1 71:1 | 69:1 67:3 | 67:0.5 69:0.5 67:0.5 69:0.5 67:1 69:1 | 64:4 | " +
            "69:1 69:1 72:1 69:1 | 67:1 64:0.5 67:0.5 67:2 | 65:1 69:1 67:1 65:1 | 64:4 | " +
            "62:1 64:1 67:1 69:1 | 71:1 71:1 71:2 | 72:1 72:1 71:1 69:1 | 67:1 65:0.5 62:0.5 62:2 | " +
            "67:0.5 69:1 67:0.5 64:1 72:1 | 69:1 67:3 | 67:0.5 69:0.5 67:0.5 69:0.5 67:1 72:1 | 71:4 | " +
            "65:0.5 67:1 65:0.5 62:1 71:1 | 69:1 67:3 | 67:0.5 69:0.5 67:0.5 69:0.5 67:1 74:1 | 72:4",
        left = "48:2 55:2 | 48:4 | 43:2 50:2 | 43:4 | 43:2 50:2 | 43:4 | 48:2 55:2 | 48:4 | " +
            "53:4 | 48:4 | 50:2 43:2 | 48:4 | 43:2 50:2 | 43:4 | 50:4 | 43:4 | " +
            "48:2 55:2 | 48:4 | 43:2 50:2 | 43:4 | 43:2 50:2 | 43:4 | 43:2 50:2 | 48:4 55:4",
    )

    private fun check(file: String, title: String, time: TimeSignature, right: String, left: String) {
        val index = JSONArray(File(dir, "index.json").readText())
        val row = (0 until index.length()).map(index::getJSONObject).single { it.getString("file") == file }
        assertEquals(title, row.getString("zh"))

        val score = ScoreWeb.parse(CourseScoresTest.extractJson(MusicXml.decode(File(dir, file).readBytes()))).score
        assertEquals(time, score.signatures.first())
        for ((hand, want) in listOf(Hand.RIGHT to right, Hand.LEFT to left)) {
            val measures = want.split("|").map(String::trim)
            assertEquals(measures.size, score.measureCount)
            val got = measures.indices.map { m ->
                score.steps.filter { it.measure == m }.flatMap { it.notes }.filter { it.hand == hand }
                    .joinToString(" ") { "${it.midi}:${(it.duration * 4).toString().removeSuffix(".0")}" }
            }
            assertEquals("$file $hand", measures, got)
        }
    }
}
