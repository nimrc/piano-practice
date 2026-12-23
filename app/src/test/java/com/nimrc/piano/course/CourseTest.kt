package com.nimrc.piano.course

import com.nimrc.piano.practice.Attempt
import com.nimrc.piano.practice.CourseState
import com.nimrc.piano.practice.Hand
import com.nimrc.piano.practice.HandSelection
import com.nimrc.piano.practice.PassResult
import com.nimrc.piano.practice.PieceRecord
import com.nimrc.piano.score.MusicXml
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class CourseTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun resource(path: String) = javaClass.classLoader!!.getResourceAsStream(path)!!.readBytes()
    private val entries = CourseIndex.parse(Book.BEYER, String(resource("beyer/index.json")))

    @Test
    fun parsesTheSampleIndex() {
        assertEquals(listOf("prep-01", "beyer-001-theme", "beyer-001-v01", "beyer-003"), entries.map { it.id })
        val prep = entries[0]
        assertNull(prep.number)
        assertEquals(Hand.RIGHT, prep.studentHand)
        val theme = entries[1]
        assertEquals(1, theme.number)
        assertEquals("第1条 主题", theme.label)
        assertEquals(96, theme.bpm)
        assertTrue(theme.teacherPart)
        assertNull(theme.studentHand)
        assertNull(entries[2].focus)
        assertEquals("a", entries[3].key)
        assertEquals("beyer:beyer-003", entries[3].storeKey)
    }

    @Test
    fun everySampleFileIsMusicXmlWithTheContractedParts() {
        for (e in entries) {
            val xml = MusicXml.decode(resource(e.file))
            assertTrue(e.file, xml.contains("<part-name>Piano</part-name>"))
            assertEquals(e.file, e.teacherPart, xml.contains("<part-name>Teacher</part-name>"))
        }
    }

    @Test
    fun missingEmptyOrBrokenIndexIsEmpty() {
        assertTrue(CourseIndex.parse(Book.BEYER, null).isEmpty())
        assertTrue(CourseIndex.parse(Book.BEYER, "").isEmpty())
        assertTrue(CourseIndex.parse(Book.BEYER, "[]").isEmpty())
        assertTrue(CourseIndex.parse(Book.BEYER, "{not json").isEmpty())
        assertTrue(CourseIndex.parse(Book.BEYER, """[{"label": "no id"}]""").isEmpty())
    }

    @Test
    fun themeAndVariationsGroupUnderOneNumber() {
        val g = CourseIndex.groups(entries)
        assertEquals(listOf(null, 1, 3), g.map { it.number })
        assertEquals(listOf(CourseGroup.Kind.PREP, CourseGroup.Kind.NUMBERED, CourseGroup.Kind.NUMBERED), g.map { it.kind })
        assertEquals(listOf(1, 2), g[1].members.map { it.index })
        // Only a lone numbered exercise goes without a heading.
        assertEquals(listOf(true, true, false), g.map { it.headed })
    }

    @Test
    fun preparatoryAndScaleEntriesGroupByIdPrefix() {
        val withScales = CourseIndex.parse(Book.BEYER, String(resource("beyer/index-scales.json")))
        val g = CourseIndex.groups(withScales)
        assertEquals(listOf("预备练习", "第 1 条", "第 109 条", "音阶练习"), g.map { it.title })
        assertEquals(listOf("prep-01", "prep-02"), g[0].members.map { it.value.id })
        // Scales keep their index positions, so progress and opening still line up with the file.
        assertEquals(listOf("scale-01", "scale-02") to listOf(4, 5), g[3].members.map { it.value.id } to g[3].members.map { it.index })
    }

    @Test
    fun namedGroupsHeadConsecutiveEntriesAndKeepTheBookInTheStoreKey() {
        fun entry(id: String, group: String?) = """{"id": "$id", "number": null, "label": "$id", "file": "x/$id.musicxml", "group": ${group?.let { "\"$it\"" }}}"""
        val json = "[" + listOf(entry("th1-01", "中央 C"), entry("th1-02", "中央 C"), entry("th1-03", "新音 D、B"), entry("th1-04", "中央 C")).joinToString() + "]"
        val th = CourseIndex.parse(Book.THOMPSON1, json)
        assertEquals("thompson1:th1-01", th[0].storeKey)
        val g = CourseIndex.groups(th)
        assertEquals(listOf("中央 C", "新音 D、B", "中央 C"), g.map { it.title })
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3)), g.map { gr -> gr.members.map { it.index } })
        assertTrue(g.all { it.kind == CourseGroup.Kind.SECTION })
    }

    // Marked tempo 88: percent is derived from bpm and floored, as 跟弹 records it.
    private fun attempt(
        bpm: Int,
        overall: Int,
        hands: HandSelection = HandSelection.BOTH,
        loop: IntRange? = null,
        tempo: Boolean = true,
        target: Int = 88,
    ) = Attempt(0, tempo, hands, loop, bpm * 100 / target, bpm, PassResult(10, 10, 0, 0, overall, if (tempo) overall else null, null, emptyList()))

    @Test
    fun passCriteriaNeedBothHandsFullSpeedScoreAndAWholePass() {
        val c = PassCriteria()
        assertTrue(c.passes(attempt(88, 90)))
        assertTrue(c.passes(attempt(92, 90)))
        assertFalse(c.passes(attempt(87, 99)))
        assertFalse(c.passes(attempt(88, 89)))
        assertFalse(c.passes(attempt(88, 95, hands = HandSelection.RIGHT)))
        assertFalse(c.passes(attempt(88, 95, loop = 0..1)))
        assertFalse(c.passes(attempt(88, 95, tempo = false)))
        assertTrue(PassCriteria(requireBothHands = false, percent = 80, score = 85).passes(attempt(71, 85, hands = HandSelection.LEFT)))
        assertEquals(88, c.neededBpm(88))
        assertEquals(71, PassCriteria(percent = 80).neededBpm(88))
    }

    private val c = PassCriteria()
    private fun progress(vararg attempts: Attempt, tempoPercent: Double? = 60.0, criteria: PassCriteria = c) =
        progressOf(0, PieceRecord(tempoPercent, attempts.toList()), CourseState(), criteria, 88)

    @Test
    fun progressStatuses() {
        assertEquals(Progress(Status.NOT_STARTED, 88), progressOf(0, PieceRecord(), CourseState(), c, 88))
        val chosenTempoOnly = progress()
        assertEquals(Status.PRACTICING, chosenTempoOnly.status)
        assertEquals("还差：按速度模式完整弹一遍", chosenTempoOnly.missingLine())
        assertNull(chosenTempoOnly.resultLine())
        val manual = progressOf(2, PieceRecord(), CourseState(learnedThrough = 2), c, 88)
        assertEquals(Progress(Status.PASSED, 88, manual = true), manual)
        assertNull(manual.missingLine())
        assertEquals(Status.NOT_STARTED, progressOf(3, PieceRecord(), CourseState(learnedThrough = 2), c, 88).status)
    }

    @Test
    fun waitModeHundredsDoNotCount() {
        val p = progress(attempt(88, 100, tempo = false), attempt(60, 100, tempo = false), attempt(88, 98, loop = 0..3))
        assertEquals(Status.PRACTICING, p.status)
        assertNull(p.resultLine())
        assertEquals("等待模式最高 100 分", p.practiceLine())
        assertEquals("还差：按速度模式完整弹一遍", p.missingLine())
    }

    @Test
    fun belowTempoAsksForTempo() {
        val p = progress(attempt(84, 93), attempt(72, 96, tempo = false), tempoPercent = 100.0)
        assertEquals("按速度最高 93 分 · ♩84", p.resultLine())
        assertEquals("还差：原速（最快 ♩84 / 88）", p.missingLine())
        // A lower pass bar names the bpm instead of 原速.
        assertEquals("还差：速度 ♩84（最快 ♩80）", progress(attempt(80, 93), criteria = PassCriteria(percent = 95)).missingLine())
    }

    @Test
    fun atTempoAsksForScore() {
        val p = progress(attempt(88, 85), attempt(84, 93))
        assertEquals("按速度最高 93 分 · ♩84", p.resultLine())
        assertEquals("还差：90 分（原速最高 85）", p.missingLine())
        assertEquals("按速度最高 85 分 · 原速", progress(attempt(88, 85)).resultLine())
    }

    @Test
    fun oneHandRunsOfATwoHandPieceAskForBothHands() {
        val p = progress(attempt(88, 95, hands = HandSelection.RIGHT))
        assertEquals("还差：双手", p.missingLine())
        assertEquals("单手最高 95 分", p.practiceLine())
        // Not when the criteria allow one hand.
        assertEquals(Status.PASSED, progress(attempt(88, 95, hands = HandSelection.RIGHT), criteria = PassCriteria(requireBothHands = false)).status)
    }

    @Test
    fun passingAttemptPasses() {
        val p = progress(attempt(88, 91), attempt(84, 99), attempt(88, 100, tempo = false))
        assertEquals(Status.PASSED, p.status)
        assertFalse(p.manual)
        assertNull(p.missingLine())
        assertEquals("过关 91 分 · 原速", p.resultLine())
        // Passing by play beats 已学到.
        assertFalse(progressOf(0, PieceRecord(null, listOf(attempt(88, 91))), CourseState(learnedThrough = 0), c, 88).manual)
    }

    @Test
    fun targetBpmCountsTheTimeSignatureBeat() {
        val e = entries[1]
        assertEquals(e.bpm, e.copy(time = "3/4").targetBpm)
        assertEquals(e.bpm * 2, e.copy(time = "6/8").targetBpm)
    }

    @Test
    fun continueGoesToTheLastOpenedUnlessItIsPassed() {
        fun progress(passed: Set<Int>) = { i: Int -> Progress(if (i in passed) Status.PASSED else Status.NOT_STARTED, 88) }
        assertEquals(0, currentEntry(entries, CourseState(), progress(emptySet())))
        assertEquals(2, currentEntry(entries, CourseState(lastOpened = "beyer-001-v01"), progress(setOf(0, 1))))
        // Last opened is passed: the next one that is not.
        assertEquals(3, currentEntry(entries, CourseState(lastOpened = "beyer-001-v01"), progress(setOf(0, 1, 2))))
        // Nothing after it is open: wrap to an earlier gap.
        assertEquals(1, currentEntry(entries, CourseState(lastOpened = "beyer-003"), progress(setOf(0, 2, 3))))
        assertNull(currentEntry(entries, CourseState(), progress(setOf(0, 1, 2, 3))))
        assertNull(currentEntry(emptyList(), CourseState(), progress(emptySet())))
    }

    private fun attemptAt(at: Long, overall: Int, tempo: Boolean = true, hands: HandSelection = HandSelection.BOTH) =
        Attempt(at, tempo, hands, null, 100, 88, PassResult(10, 10, 0, 0, overall, if (tempo) overall else null, null, emptyList()))

    @Test
    fun reviewEntryPicksLowestCountingScoreAndBreaksTiesByOldestAttempt() {
        assertNull(reviewEntry(emptyList(), { PieceRecord() }))

        val records = mapOf(
            entries[0].storeKey to PieceRecord(attempts = listOf(attemptAt(300, 95))),
            entries[1].storeKey to PieceRecord(attempts = listOf(attemptAt(500, 82), attemptAt(600, 88))),
            entries[2].storeKey to PieceRecord(attempts = listOf(attemptAt(100, 88))),
            entries[3].storeKey to PieceRecord(attempts = listOf(attemptAt(200, 92))),
        )
        // Best counting scores: [95, 88 (lastAt 600), 88 (lastAt 100), 92] -> tie at 88 broken by oldest lastAt -> index 2.
        assertEquals(2, reviewEntry(entries, { records[it.storeKey] ?: PieceRecord() }))

        // An entry with only non-counting (wait-mode) attempts scores -1 and beats any scored entry.
        val withUnscored = records + (entries[3].storeKey to PieceRecord(attempts = listOf(attemptAt(999, 100, tempo = false))))
        assertEquals(3, reviewEntry(entries, { withUnscored[it.storeKey] ?: PieceRecord() }))
    }

    @Test
    fun parseCustomBookIdSupportsObjectAndArrayAndSetsStoreKey() {
        val objectJson = """
            {
              "id": "czerny599",
              "zh": "车尔尼599",
              "title": "车尔尼钢琴初步教程 Op.599",
              "unit": "条练习",
              "entries": [
                {"id": "op599-01", "number": 1, "label": "第1条", "file": "01.musicxml", "bpm": 84}
              ]
            }
        """.trimIndent()
        val parsed = CourseIndex.parse("czerny599", objectJson)
        assertEquals(1, parsed.size)
        assertEquals("czerny599", parsed[0].bookId)
        assertEquals("czerny599:op599-01", parsed[0].storeKey)
        assertEquals(84, parsed[0].bpm)
    }

    private fun makeZip(vararg files: Pair<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, bytes) in files) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun coursePacksImportListReadAndDelete() {
        val packs = CoursePacks(tmp.newFolder())
        // Built-ins always listed first.
        assertEquals(listOf("beyer", "thompson1", "thompson2"), packs.list().map { it.id })
        assertEquals(Book.BEYER, packs.list()[0].builtin)

        // Built-in entries and score bytes delegate to asset callbacks.
        val builtinBeyer = Book.BEYER.toCourseBook()
        val beyerEntries = packs.entries(builtinBeyer) { path ->
            assertEquals("scores/beyer/index.json", path)
            String(resource("beyer/index.json"))
        }
        assertEquals(4, beyerEntries.size)
        val beyerBytes = packs.readScoreBytes(builtinBeyer, "beyer/prep-01.musicxml") { path ->
            assertEquals("scores/beyer/prep-01.musicxml", path)
            "xml-bytes".toByteArray()
        }
        assertEquals("xml-bytes", String(beyerBytes!!))

        // Import object-format pack zip.
        val xml1 = "<score-partwise>czerny-1</score-partwise>"
        val objIndex = """
            {
              "id": "czerny599",
              "zh": "车尔尼599",
              "title": "车尔尼 Op.599",
              "unit": "条练习",
              "entries": [
                {"id": "c01", "number": 1, "label": "第1条", "file": "01.musicxml", "bpm": 90}
              ]
            }
        """.trimIndent()
        val pack1 = packs.importZip("ignored.zip", makeZip("index.json" to objIndex.toByteArray(), "01.musicxml" to xml1.toByteArray()))
        assertEquals("czerny599", pack1.id)
        assertEquals("车尔尼599", pack1.zh)
        assertNull(pack1.builtin)

        // Import array-format pack zip wrapped in a top-level folder.
        val arrIndex = """[{"id": "a01", "number": 1, "label": "曲1", "file": "scores/a01.musicxml"}]"""
        val xml2 = "<score-partwise>album-1</score-partwise>"
        val pack2 = packs.importZip(
            "AlbumPack.zip",
            makeZip("AlbumPack/index.json" to arrIndex.toByteArray(), "AlbumPack/scores/a01.musicxml" to xml2.toByteArray()),
        )
        assertEquals("albumpack", pack2.id)
        assertEquals("AlbumPack", pack2.zh)

        // list() has built-ins followed by imported packs sorted by id.
        assertEquals(listOf("beyer", "thompson1", "thompson2", "albumpack", "czerny599"), packs.list().map { it.id })

        val loaded1 = packs.entries(pack1) { null }
        assertEquals(1, loaded1.size)
        assertEquals("czerny599:c01", loaded1[0].storeKey)
        assertEquals(xml1, String(packs.readScoreBytes(pack1, loaded1[0].file) { null }!!))
        assertNull(packs.readScoreBytes(pack1, "../escape.xml") { null })

        val loaded2 = packs.entries(pack2) { null }
        assertEquals("albumpack:a01", loaded2[0].storeKey)
        assertEquals(xml2, String(packs.readScoreBytes(pack2, loaded2[0].file) { null }!!))

        // Delete removes imported pack, ignores built-in ids.
        packs.delete("beyer")
        packs.delete("czerny599")
        assertEquals(listOf("beyer", "thompson1", "thompson2", "albumpack"), packs.list().map { it.id })
    }

    @Test
    fun coursePacksRejectsZipSlipAndInvalidPacks() {
        val packs = CoursePacks(tmp.newFolder())
        val validIndex = """[{"id": "x1", "number": 1, "label": "X", "file": "x.musicxml"}]""".toByteArray()

        fun assertRejected(zip: ByteArray) {
            val failed = runCatching { packs.importZip("bad.zip", zip) }.isFailure
            assertTrue("Expected zip import to be rejected", failed)
        }

        // Zip-slip via ..
        assertRejected(makeZip("index.json" to validIndex, "../evil.txt" to "nope".toByteArray()))
        assertRejected(makeZip("index.json" to validIndex, "sub/../../evil.txt" to "nope".toByteArray()))
        // Absolute path
        assertRejected(makeZip("index.json" to validIndex, "/etc/passwd" to "nope".toByteArray()))
        // Missing index.json
        assertRejected(makeZip("01.musicxml" to "<score/>".toByteArray()))
        // Empty entries
        assertRejected(makeZip("index.json" to "[]".toByteArray()))
        // No partial packs left behind
        assertEquals(listOf("beyer", "thompson1", "thompson2"), packs.list().map { it.id })
    }

    @Test
    fun preImportedThompson2YieldsToTheBuiltInBook() {
        val dir = tmp.newFolder()
        val packs = CoursePacks(dir)
        val packDir = java.io.File(dir, "thompson2").apply { mkdirs() }
        java.io.File(packDir, "pack.json").writeText(
            """{"id":"thompson2","zh":"小汤2","title":"imported","unit":"首曲子"}""",
        )
        java.io.File(packDir, "index.json").writeText(
            """[{"id":"th2-01","number":null,"label":"imported","file":"01.musicxml"}]""",
        )
        java.io.File(packDir, "01.musicxml").writeText("<score-partwise>imported</score-partwise>")

        assertEquals(listOf("beyer", "thompson1", "thompson2"), packs.list().map { it.id })
        assertEquals(Book.THOMPSON2, packs.list().first { it.id == "thompson2" }.builtin)
        assertTrue(packDir.isDirectory)
        assertEquals("imported", org.json.JSONObject(java.io.File(packDir, "pack.json").readText()).getString("title"))

        val imported = packs.importZip(
            "thompson2.zip",
            makeZip(
                "index.json" to """{"id":"thompson2","zh":"小汤2","entries":[{"id":"x1","number":null,"label":"X","file":"x.musicxml"}]}""".toByteArray(),
                "x.musicxml" to "<score-partwise>new</score-partwise>".toByteArray(),
            ),
        )
        assertEquals("pack-thompson2", imported.id)
        assertEquals(listOf("beyer", "thompson1", "thompson2", "pack-thompson2"), packs.list().map { it.id })
        assertTrue(packDir.isDirectory)
    }
}
