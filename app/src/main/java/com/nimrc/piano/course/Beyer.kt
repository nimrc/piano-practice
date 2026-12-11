package com.nimrc.piano.course

import com.nimrc.piano.practice.Attempt
import com.nimrc.piano.practice.CourseState
import com.nimrc.piano.practice.Hand
import com.nimrc.piano.practice.HandSelection
import com.nimrc.piano.practice.PieceRecord
import org.json.JSONArray

/** One row of `scores/beyer/index.json`. [number] is null for the preparatory exercises; theme and variations share one. */
data class BeyerEntry(
    val id: String,
    val number: Int?,
    val label: String,
    val file: String,
    val key: String,
    val time: String,
    val bpm: Int,
    val teacherPart: Boolean,
    val focus: String?,
    val source: String?,
    val license: String?,
    /** "left" / "right" when the piece is for one hand on one staff; null takes the hand from the staff. */
    val hand: String? = null,
) {
    val storeKey: String get() = "beyer:$id"
    val studentHand: Hand? get() = when (hand) {
        "left" -> Hand.LEFT
        "right" -> Hand.RIGHT
        else -> null
    }
}

object BeyerIndex {
    const val PATH = "scores/beyer/index.json"
    const val COURSE = "beyer"

    /** Entries in course order; an empty list when the text is blank or not a valid index. */
    fun parse(json: String?): List<BeyerEntry> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                BeyerEntry(
                    id = o.getString("id"),
                    number = if (o.isNull("number")) null else o.getInt("number"),
                    label = o.getString("label"),
                    file = o.getString("file"),
                    key = o.optString("key"),
                    time = o.optString("time"),
                    bpm = o.optInt("bpm", 80),
                    teacherPart = o.optBoolean("teacherPart"),
                    focus = o.optString("focus").ifBlank { null },
                    source = o.optString("source").ifBlank { null },
                    license = o.optString("license").ifBlank { null },
                    hand = o.optString("hand").ifBlank { null },
                )
            }
        }.getOrDefault(emptyList())
    }

    /**
     * The headings of the course page, by id prefix: `prep-*` under 预备练习, consecutive entries that share a
     * number (a theme and its variations) under 第 N 条, and every `scale-*` entry in one 音阶练习 group at the end.
     */
    fun groups(entries: List<BeyerEntry>): List<BeyerGroup> {
        val out = mutableListOf<BeyerGroup>()
        val scales = mutableListOf<IndexedValue<BeyerEntry>>()
        entries.withIndex().forEach { e ->
            val kind = when {
                e.value.id.startsWith("scale-") -> BeyerGroup.Kind.SCALE
                e.value.id.startsWith("prep-") || e.value.number == null -> BeyerGroup.Kind.PREP
                else -> BeyerGroup.Kind.NUMBERED
            }
            if (kind == BeyerGroup.Kind.SCALE) {
                scales += e
                return@forEach
            }
            val number = if (kind == BeyerGroup.Kind.NUMBERED) e.value.number else null
            val last = out.lastOrNull()
            if (last != null && last.kind == kind && last.number == number) {
                out[out.lastIndex] = last.copy(members = last.members + e)
            } else {
                out += BeyerGroup(kind, number, listOf(e))
            }
        }
        if (scales.isNotEmpty()) out += BeyerGroup(BeyerGroup.Kind.SCALE, null, scales)
        return out
    }
}

/** One heading on the course page and the entries under it, with their positions in the index. */
data class BeyerGroup(val kind: Kind, val number: Int?, val members: List<IndexedValue<BeyerEntry>>) {
    enum class Kind { PREP, NUMBERED, SCALE }

    val title: String
        get() = when (kind) {
            Kind.PREP -> "预备练习"
            Kind.NUMBERED -> "第 $number 条"
            Kind.SCALE -> "音阶练习"
        }
}

/** 过关标准: hands, tempo and score a full pass must reach. */
data class PassCriteria(val requireBothHands: Boolean = true, val percent: Int = 100, val score: Int = 90) {
    fun passes(a: Attempt): Boolean =
        a.tempoMode && a.loop == null && (!requireBothHands || a.hands == HandSelection.BOTH) &&
            a.percent >= percent && a.result.overall >= score
}

enum class Status(val zh: String) { NOT_STARTED("未开始"), PRACTICING("练习中"), PASSED("已过关") }

/** [manual] when the entry counts as passed only because of 已学到第 N 条. [bestPercent] is the tempo reached, null if never practised. */
data class Progress(val status: Status, val bestScore: Int?, val bestPercent: Int?, val manual: Boolean)

fun progressOf(index: Int, record: PieceRecord, course: CourseState, criteria: PassCriteria): Progress {
    val passedByPlay = record.attempts.any(criteria::passes)
    val manual = index <= course.learnedThrough
    val status = when {
        passedByPlay || manual -> Status.PASSED
        record.attempts.isNotEmpty() || record.tempoPercent != null -> Status.PRACTICING
        else -> Status.NOT_STARTED
    }
    return Progress(
        status = status,
        bestScore = record.attempts.maxOfOrNull { it.result.overall },
        bestPercent = record.tempoPercent ?: record.attempts.maxOfOrNull { it.percent },
        manual = manual && !passedByPlay,
    )
}

/**
 * 继续上次: the entry last opened if it is not passed yet, otherwise the first entry after it
 * (or from the start) that is not passed. Null when everything is passed or there are no entries.
 */
fun currentEntry(entries: List<BeyerEntry>, course: CourseState, progress: (Int) -> Progress): Int? {
    if (entries.isEmpty()) return null
    val last = entries.indexOfFirst { it.id == course.lastOpened }
    if (last >= 0 && progress(last).status != Status.PASSED) return last
    val from = if (last >= 0) last + 1 else 0
    return (from until entries.size).firstOrNull { progress(it).status != Status.PASSED }
        ?: (0 until from).firstOrNull { progress(it).status != Status.PASSED }
}
