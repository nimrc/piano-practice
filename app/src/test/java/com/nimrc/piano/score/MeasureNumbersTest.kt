package com.nimrc.piano.score

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the counter, loop pill, heat map and history show for a measure index. */
class MeasureNumbersTest {
    /** Beyer 67: a pickup numbered 0, then 1…17. */
    private val pickup = MeasureNumbers(printed = (0..17).toList())

    /** Twinkle-like: 1…12, as every score without a pickup prints. */
    private val plain = MeasureNumbers(printed = (1..12).toList())

    @Test
    fun pickupBarReadsWeakStartAndDoesNotCount() {
        assertTrue(pickup.isPickup(0))
        assertFalse(pickup.isPickup(1))
        assertEquals("弱起", pickup.label(0))
        assertEquals("3", pickup.label(3))
        assertEquals("弱起小节", pickup.phrase(0))
        assertEquals("第 3 小节", pickup.phrase(3))
        assertEquals(17, pickup.total(18))
        assertEquals("弱起 / 17 小节", pickup.progress(0, 18))
        assertEquals("第 3 / 17 小节", pickup.progress(3, 18))
        assertEquals("第 17 / 17 小节", pickup.progress(17, 18))
        assertEquals("第 3 小节，共 17 小节", pickup.progressSpoken(3, 18))
        assertEquals("弱起小节，共 17 小节", pickup.progressSpoken(0, 18))
    }

    @Test
    fun pickupLoopRangeUsesPrintedNumbers() {
        assertEquals("循环 3–3 ×", pickup.loopPill(3, 3))
        assertEquals("循环 3–5 ×", pickup.loopPill(3, 5))
        assertEquals("循环 弱起–2 ×", pickup.loopPill(0, 2))
        assertEquals("循环 弱起 ×", pickup.loopPill(0, 0))
        assertEquals("第 3–5 小节", pickup.span(3, 5))
        assertEquals("第 3 – 5 小节", pickup.span(3, 5, dash = " – "))
        assertEquals("弱起 – 第 4 小节", pickup.span(0, 4, dash = " – "))
        assertEquals("弱起小节", pickup.span(0, 0))
    }

    /** Without a pickup every string reads exactly as before: index + 1, total = measure count. */
    @Test
    fun scoresWithoutAPickupAreUnchanged() {
        for (numbers in listOf(plain, MeasureNumbers())) {
            assertFalse(numbers.isPickup(0))
            assertEquals("1", numbers.label(0))
            assertEquals(12, numbers.total(12))
            assertEquals("第 1 / 12 小节", numbers.progress(0, 12))
            assertEquals("第 4 / 12 小节", numbers.progress(3, 12))
            assertEquals("第 4 小节，共 12 小节", numbers.progressSpoken(3, 12))
            assertEquals("循环 4–4 ×", numbers.loopPill(3, 3))
            assertEquals("循环 1–4 ×", numbers.loopPill(0, 3))
            assertEquals("第 1 – 4 小节", numbers.span(0, 3, dash = " – "))
            assertEquals("第 3–6 小节", numbers.span(2, 5))
            assertEquals("第 1 小节", numbers.phrase(0))
        }
    }

    /** An index past what the page reported keeps counting on from the last printed number. */
    @Test
    fun indexPastTheReportedNumbersCountsOn() {
        assertEquals(18, pickup.number(18))
        assertEquals(8, MeasureNumbers().number(7))
        assertEquals(0, MeasureNumbers().total(0))
    }

    @Test
    fun parseReadsThePrintedNumbers() {
        val json = """{"steps":[{"measure":0,"time":0,"notes":[{"midi":67,"hand":"R","dur":0.125}]},{"measure":1,"time":0.125,"notes":[{"midi":64,"hand":"R","dur":0.125}]}],"end":0.75,"measures":3,"nums":[0,1,2],"beats":2,"beatType":4,"bpm":88}"""
        val loaded = ScoreWeb.parse(json)
        assertEquals(listOf(0, 1, 2), loaded.numbers.printed)
        assertEquals("弱起", loaded.numbers.label(0))
        val old = ScoreWeb.parse(json.replace(""""nums":[0,1,2],""", ""))
        assertTrue(old.numbers.printed.isEmpty())
        assertEquals("1", old.numbers.label(0))
    }
}
