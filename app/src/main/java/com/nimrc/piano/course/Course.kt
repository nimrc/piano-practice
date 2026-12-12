package com.nimrc.piano.course

import com.nimrc.piano.practice.Attempt
import com.nimrc.piano.practice.CourseState
import com.nimrc.piano.practice.Hand
import com.nimrc.piano.practice.HandSelection
import com.nimrc.piano.practice.PieceRecord
import org.json.JSONArray

/** A course book: its scores and `index.json` live in `assets/scores/<id>/`. [unit] counts its entries (12 条练习). */
enum class Book(val id: String, val zh: String, val title: String, val unit: String) {
    BEYER("beyer", "拜厄", "拜厄钢琴基本教程 Op.101", "条练习"),
    THOMPSON1("thompson1", "小汤1", "约翰·汤普森简易钢琴教程 第一册", "首曲子"),
    ;

    val indexPath: String get() = "scores/$id/index.json"

    companion object {
        fun of(id: String?): Book? = entries.firstOrNull { it.id == id }
    }
}

/**
 * One row of a book's `index.json`. [number] is the printed number (Beyer Op. 101), null when there is none;
 * a theme and its variations share one. [title] is the printed title, [group] the heading it is listed under.
 */
data class CourseEntry(
    val book: Book,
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
    val title: String? = null,
    val group: String? = null,
) {
    val storeKey: String get() = "${book.id}:$id"

    /** [bpm] is per quarter; 跟弹 counts (and attempts record) beats of the time signature's unit, e.g. eighths in 6/8. */
    val targetBpm: Int get() = bpm * (time.substringAfter('/', "4").toIntOrNull() ?: 4) / 4
    val studentHand: Hand? get() = when (hand) {
        "left" -> Hand.LEFT
        "right" -> Hand.RIGHT
        else -> null
    }
}

object CourseIndex {
    /** Entries in course order; an empty list when the text is blank or not a valid index. */
    fun parse(book: Book, json: String?): List<CourseEntry> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                CourseEntry(
                    book = book,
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
                    title = o.optString("title").ifBlank { null },
                    group = o.optString("group").ifBlank { null },
                )
            }
        }.getOrDefault(emptyList())
    }

    /**
     * The headings of the course page. Consecutive entries with the same `group` share it. Without one, by id prefix
     * (Beyer): `prep-*` under 预备练习, consecutive entries that share a number (a theme and its variations) under
     * 第 N 条, and every `scale-*` entry in one 音阶练习 group at the end.
     */
    fun groups(entries: List<CourseEntry>): List<CourseGroup> {
        val out = mutableListOf<CourseGroup>()
        val scales = mutableListOf<IndexedValue<CourseEntry>>()
        entries.withIndex().forEach { e ->
            val kind = when {
                e.value.group != null -> CourseGroup.Kind.SECTION
                e.value.id.startsWith("scale-") -> CourseGroup.Kind.SCALE
                e.value.id.startsWith("prep-") || e.value.number == null -> CourseGroup.Kind.PREP
                else -> CourseGroup.Kind.NUMBERED
            }
            if (kind == CourseGroup.Kind.SCALE) {
                scales += e
                return@forEach
            }
            val number = if (kind == CourseGroup.Kind.NUMBERED) e.value.number else null
            val last = out.lastOrNull()
            if (last != null && last.kind == kind && last.number == number && last.name == e.value.group) {
                out[out.lastIndex] = last.copy(members = last.members + e)
            } else {
                out += CourseGroup(kind, number, listOf(e), e.value.group)
            }
        }
        if (scales.isNotEmpty()) out += CourseGroup(CourseGroup.Kind.SCALE, null, scales)
        return out
    }
}

/** One heading on the course page and the entries under it, with their positions in the index. [name] titles a SECTION. */
data class CourseGroup(val kind: Kind, val number: Int?, val members: List<IndexedValue<CourseEntry>>, val name: String? = null) {
    enum class Kind { SECTION, PREP, NUMBERED, SCALE }

    /** A lone numbered exercise needs no heading; preparatory, scale and named groups always get one. */
    val headed: Boolean get() = members.size > 1 || kind != Kind.NUMBERED

    val title: String
        get() = when (kind) {
            Kind.SECTION -> name.orEmpty()
            Kind.PREP -> "预备练习"
            Kind.NUMBERED -> "第 $number 条"
            Kind.SCALE -> "音阶练习"
        }
}

/** 过关标准: hands, tempo and score a full pass must reach. */
data class PassCriteria(val requireBothHands: Boolean = true, val percent: Int = 100, val score: Int = 90) {
    fun passes(a: Attempt): Boolean = counts(a) && a.percent >= percent && a.result.overall >= score

    /** Meets everything but tempo and score: 按速度, the whole piece, the right hands. Only these attempts show on the cards. */
    fun counts(a: Attempt): Boolean = a.tempoMode && a.loop == null && (!requireBothHands || a.hands == HandSelection.BOTH)

    /** The slowest bpm that meets [percent] of [target]. Attempt percent is floored, so this matches [passes]. */
    fun neededBpm(target: Int): Int = (percent * target + 99) / 100
}

enum class Status(val zh: String) { NOT_STARTED("未开始"), PRACTICING("练习中"), PASSED("已过关") }

/** What a piece that is not passed still lacks, judged from the attempts that count. */
sealed interface Missing {
    /** No 按速度 run of the whole piece yet. */
    data object TempoRun : Missing
    /** Only one-hand 按速度 runs of a two-hand piece. */
    data object BothHands : Missing
    /** No counting run at [needed] bpm yet; [fastest] is the fastest one. */
    data class Tempo(val fastest: Int, val needed: Int) : Missing
    /** Runs at [tempo] bpm or faster, none at [needed] points; [best] is the best of them. */
    data class Score(val needed: Int, val best: Int, val tempo: Int) : Missing
}

/**
 * One course entry's progress. [best] is the best counting attempt (highest score, then fastest), [passing] the best
 * passing one. [practice] is the best attempt that cannot count (等待模式, a loop, one hand of a two-hand piece).
 * [manual] when the entry counts as passed only because of 已学到第 N 条. [target] is the marked tempo in attempt bpm.
 */
data class Progress(
    val status: Status,
    val target: Int,
    val best: Attempt? = null,
    val passing: Attempt? = null,
    val practice: Attempt? = null,
    val missing: Missing? = null,
    val manual: Boolean = false,
)

private val byScoreThenTempo = compareBy<Attempt>({ it.result.overall }, { it.bpm })

fun progressOf(index: Int, record: PieceRecord, course: CourseState, criteria: PassCriteria, target: Int): Progress {
    val counting = record.attempts.filter(criteria::counts)
    val passing = counting.filter(criteria::passes).maxWithOrNull(byScoreThenTempo)
    val manual = index <= course.learnedThrough
    val status = when {
        passing != null || manual -> Status.PASSED
        record.attempts.isNotEmpty() || record.tempoPercent != null -> Status.PRACTICING
        else -> Status.NOT_STARTED
    }
    val missing = if (status != Status.PRACTICING) null else {
        val fast = counting.filter { it.percent >= criteria.percent }
        when {
            fast.isNotEmpty() -> Missing.Score(criteria.score, fast.maxOf { it.result.overall }, criteria.neededBpm(target))
            counting.isNotEmpty() -> Missing.Tempo(counting.maxOf { it.bpm }, criteria.neededBpm(target))
            record.attempts.any { it.tempoMode && it.loop == null } -> Missing.BothHands
            else -> Missing.TempoRun
        }
    }
    return Progress(
        status = status,
        target = target,
        best = counting.maxWithOrNull(byScoreThenTempo),
        passing = passing,
        practice = record.attempts.filterNot(criteria::counts).maxWithOrNull(byScoreThenTempo),
        missing = missing,
        manual = manual && passing == null,
    )
}

private fun tempoLabel(bpm: Int, target: Int) = if (bpm >= target) "原速" else "♩$bpm"

/** The card's result line: the passing attempt, else the best counting one; null when nothing counts yet. */
fun Progress.resultLine(): String? =
    passing?.let { "过关 ${it.result.overall} 分 · ${tempoLabel(it.bpm, target)}" }
        ?: best?.let { "按速度最高 ${it.result.overall} 分 · ${tempoLabel(it.bpm, target)}" }

/** Practice that cannot count, for a card with no counting attempt yet. */
fun Progress.practiceLine(): String? = practice?.let {
    val kind = when {
        !it.tempoMode -> "等待模式"
        it.loop != null -> "分段练习"
        else -> "单手"
    }
    "${kind}最高 ${it.result.overall} 分"
}

/** One line: the first thing still missing for a pass. */
fun Progress.missingLine(): String? = when (val m = missing) {
    null -> null
    Missing.TempoRun -> "还差：按速度模式完整弹一遍"
    Missing.BothHands -> "还差：双手"
    is Missing.Tempo ->
        if (m.needed == target) "还差：原速（最快 ♩${m.fastest} / $target）" else "还差：速度 ♩${m.needed}（最快 ♩${m.fastest}）"
    is Missing.Score -> "还差：${m.needed} 分（${if (m.tempo == target) "原速" else "♩${m.tempo} 以上"}最高 ${m.best}）"
}

/**
 * 继续上次: the entry last opened if it is not passed yet, otherwise the first entry after it
 * (or from the start) that is not passed. Null when everything is passed or there are no entries.
 */
fun currentEntry(entries: List<CourseEntry>, course: CourseState, progress: (Int) -> Progress): Int? {
    if (entries.isEmpty()) return null
    val last = entries.indexOfFirst { it.id == course.lastOpened }
    if (last >= 0 && progress(last).status != Status.PASSED) return last
    val from = if (last >= 0) last + 1 else 0
    return (from until entries.size).firstOrNull { progress(it).status != Status.PASSED }
        ?: (0 until from).firstOrNull { progress(it).status != Status.PASSED }
}
