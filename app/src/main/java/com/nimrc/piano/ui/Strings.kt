package com.nimrc.piano.ui

import android.content.Context
import androidx.annotation.StringRes
import com.nimrc.piano.Appearance
import com.nimrc.piano.R
import com.nimrc.piano.course.Book
import com.nimrc.piano.course.CourseBook
import com.nimrc.piano.course.CourseEntry
import com.nimrc.piano.course.CourseGroup
import com.nimrc.piano.course.Missing
import com.nimrc.piano.course.Progress
import com.nimrc.piano.course.Status
import com.nimrc.piano.midi.Transport
import com.nimrc.piano.music.ChordMatch
import com.nimrc.piano.music.ChordQuality
import com.nimrc.piano.music.Clef
import com.nimrc.piano.music.Interval
import com.nimrc.piano.music.IntervalDirection
import com.nimrc.piano.music.KeySignature
import com.nimrc.piano.music.NoteNaming
import com.nimrc.piano.music.StaffLayout
import com.nimrc.piano.music.StaffLayout.StaffLandmark
import com.nimrc.piano.music.StaffLayout.StaffPosition
import com.nimrc.piano.music.StaffLayout.StaffZone
import com.nimrc.piano.practice.ClefChoice
import com.nimrc.piano.practice.FollowMode
import com.nimrc.piano.practice.HandSelection
import com.nimrc.piano.practice.IntervalMode
import com.nimrc.piano.practice.PassResult
import com.nimrc.piano.practice.Rhythm
import com.nimrc.piano.practice.RhythmHit
import com.nimrc.piano.practice.SightMode
import com.nimrc.piano.practice.TimingTolerance
import com.nimrc.piano.score.MeasureNumbers
import com.nimrc.piano.score.MusicXmlException
import kotlin.math.abs
import kotlin.math.roundToInt

fun Context.isChineseLocale(): Boolean = resources.configuration.locales[0].language == "zh"

@get:StringRes
val Appearance.labelRes: Int
    get() = when (this) {
        Appearance.SYSTEM -> R.string.appearance_system
        Appearance.LIGHT -> R.string.appearance_light
        Appearance.DARK -> R.string.appearance_dark
    }

@get:StringRes
val Transport.labelRes: Int
    get() = when (this) {
        Transport.USB -> R.string.midi_transport_usb
        Transport.BLUETOOTH -> R.string.midi_transport_bluetooth
        Transport.VIRTUAL -> R.string.midi_transport_virtual
    }

@get:StringRes
val HandSelection.labelRes: Int
    get() = when (this) {
        HandSelection.RIGHT -> R.string.hand_right
        HandSelection.LEFT -> R.string.hand_left
        HandSelection.BOTH -> R.string.hand_both
    }

@get:StringRes
val FollowMode.labelRes: Int
    get() = when (this) {
        FollowMode.WAIT -> R.string.follow_mode_wait
        FollowMode.ELASTIC -> R.string.follow_mode_elastic
        FollowMode.TEMPO -> R.string.follow_mode_tempo
    }

@get:StringRes
val TimingTolerance.labelRes: Int
    get() = when (this) {
        TimingTolerance.RELAXED -> R.string.tolerance_relaxed
        TimingTolerance.STANDARD -> R.string.tolerance_standard
        TimingTolerance.STRICT -> R.string.tolerance_strict
    }

@get:StringRes
val ClefChoice.labelRes: Int
    get() = when (this) {
        ClefChoice.TREBLE -> R.string.clef_choice_treble
        ClefChoice.BASS -> R.string.clef_choice_bass
        ClefChoice.GRAND -> R.string.clef_choice_grand
    }

@get:StringRes
val SightMode.labelRes: Int
    get() = when (this) {
        SightMode.SINGLE -> R.string.sight_mode_single
        SightMode.INTERVAL -> R.string.sight_mode_interval
        SightMode.TRIAD -> R.string.sight_mode_triad
    }

@get:StringRes
val IntervalMode.labelRes: Int
    get() = when (this) {
        IntervalMode.PLAY_SECOND -> R.string.interval_mode_play_second
        IntervalMode.NAME_SHOWN -> R.string.interval_mode_name_shown
        IntervalMode.EAR -> R.string.interval_mode_ear
    }

@get:StringRes
val Interval.labelRes: Int
    get() = when (this) {
        Interval.MINOR_2 -> R.string.interval_minor_2
        Interval.MAJOR_2 -> R.string.interval_major_2
        Interval.MINOR_3 -> R.string.interval_minor_3
        Interval.MAJOR_3 -> R.string.interval_major_3
        Interval.PERFECT_4 -> R.string.interval_perfect_4
        Interval.TRITONE -> R.string.interval_tritone
        Interval.PERFECT_5 -> R.string.interval_perfect_5
        Interval.MINOR_6 -> R.string.interval_minor_6
        Interval.MAJOR_6 -> R.string.interval_major_6
        Interval.MINOR_7 -> R.string.interval_minor_7
        Interval.MAJOR_7 -> R.string.interval_major_7
        Interval.OCTAVE -> R.string.interval_octave
    }

@get:StringRes
val IntervalDirection.labelRes: Int
    get() = when (this) {
        IntervalDirection.UP -> R.string.direction_up
        IntervalDirection.DOWN -> R.string.direction_down
    }

@get:StringRes
val KeySignature.labelRes: Int
    get() = when (this) {
        KeySignature.C -> R.string.key_sig_c
        KeySignature.G -> R.string.key_sig_g
        KeySignature.D -> R.string.key_sig_d
        KeySignature.A -> R.string.key_sig_a
        KeySignature.F -> R.string.key_sig_f
        KeySignature.BB -> R.string.key_sig_bb
        KeySignature.EB -> R.string.key_sig_eb
    }

@get:StringRes
val ChordQuality.labelRes: Int
    get() = when (this) {
        ChordQuality.MAJOR -> R.string.chord_major
        ChordQuality.MINOR -> R.string.chord_minor
        ChordQuality.DIMINISHED -> R.string.chord_diminished
        ChordQuality.AUGMENTED -> R.string.chord_augmented
        ChordQuality.DOMINANT_7 -> R.string.chord_dominant_7
        ChordQuality.MAJOR_7 -> R.string.chord_major_7
        ChordQuality.MINOR_7 -> R.string.chord_minor_7
        ChordQuality.HALF_DIMINISHED_7 -> R.string.chord_half_dim_7
        ChordQuality.DIMINISHED_7 -> R.string.chord_dim_7
        ChordQuality.SUS2 -> R.string.chord_sus2
        ChordQuality.SUS4 -> R.string.chord_sus4
    }

fun ChordMatch.localizedName(context: Context, naming: NoteNaming, preferFlat: Boolean): String {
    val inv = when (inversion) {
        0 -> ""
        1 -> context.getString(R.string.chord_inversion_1)
        2 -> context.getString(R.string.chord_inversion_2)
        else -> context.getString(R.string.chord_inversion_3)
    }
    return "${symbol(naming, preferFlat)} ${context.getString(quality.labelRes)}$inv"
}

fun StaffPosition.localizedDescription(context: Context): String {
    val clefName = context.getString(if (clef == Clef.TREBLE) R.string.clef_treble_staff else R.string.clef_bass_staff)
    val posText = when (zone) {
        StaffZone.ON_STAFF -> context.getString(if (isLine) R.string.staff_pos_line else R.string.staff_pos_space, number)
        StaffZone.BELOW -> context.getString(if (isLine) R.string.staff_pos_below_line else R.string.staff_pos_below_space, number)
        StaffZone.ABOVE -> context.getString(if (isLine) R.string.staff_pos_above_line else R.string.staff_pos_above_space, number)
    }
    val anchor = when (landmark) {
        StaffLandmark.MIDDLE_C -> context.getString(R.string.staff_landmark_middle_c)
        StaffLandmark.TREBLE_G -> context.getString(R.string.staff_landmark_treble_g)
        StaffLandmark.TREBLE_C -> context.getString(R.string.staff_landmark_treble_c)
        StaffLandmark.BASS_F -> context.getString(R.string.staff_landmark_bass_f)
        StaffLandmark.BASS_C -> context.getString(R.string.staff_landmark_bass_c)
        null -> ""
    }
    return "$clefName · $posText$anchor"
}

fun StaffLayout.localizedDescribe(context: Context, step: Int, clef: Clef): String =
    position(step, clef).localizedDescription(context)

fun RhythmHit.localizedVerdict(context: Context): String = when {
    abs(deviationMs) <= Rhythm.ON_TIME_MS -> context.getString(R.string.timing_on_time)
    deviationMs < 0 -> context.getString(R.string.timing_early_ms, abs(deviationMs).roundToInt())
    else -> context.getString(R.string.timing_late_ms, deviationMs.roundToInt())
}

fun PassResult.localizedLine(context: Context): String = buildString {
    append(context.getString(R.string.result_pitch, pitch))
    rhythm?.let { append(context.getString(R.string.result_rhythm, it)) }
    holdAccuracy?.let { append(context.getString(R.string.result_hold, it)) }
    append(context.getString(R.string.result_overall, overall))
    append(context.getString(R.string.result_errors, misses, wrongs))
    meanAbsDeviationMs?.let { append(context.getString(R.string.result_mean_dev, it)) }
    append(context.getString(R.string.result_errors_close))
}

@get:StringRes
val Book.shortNameRes: Int
    get() = when (this) {
        Book.BEYER -> R.string.book_beyer_short
        Book.THOMPSON1 -> R.string.book_thompson1_short
        Book.THOMPSON2 -> R.string.book_thompson2_short
    }

@get:StringRes
val Book.titleRes: Int
    get() = when (this) {
        Book.BEYER -> R.string.book_beyer_title
        Book.THOMPSON1 -> R.string.book_thompson1_title
        Book.THOMPSON2 -> R.string.book_thompson2_title
    }

@get:StringRes
val Book.unitRes: Int
    get() = when (this) {
        Book.BEYER -> R.string.book_beyer_unit
        Book.THOMPSON1 -> R.string.book_thompson1_unit
        Book.THOMPSON2 -> R.string.book_thompson2_unit
    }

fun CourseBook.localizedShortName(context: Context): String = builtin?.let { context.getString(it.shortNameRes) } ?: zh
fun CourseBook.localizedTitle(context: Context): String = builtin?.let { context.getString(it.titleRes) } ?: title
fun CourseBook.localizedUnit(context: Context): String = builtin?.let { context.getString(it.unitRes) } ?: unit

fun CourseEntry.localizedLabel(isChinese: Boolean): String = if (isChinese) label else (title ?: label)

fun CourseGroup.localizedTitle(context: Context): String = when (kind) {
    CourseGroup.Kind.SECTION -> name.orEmpty()
    CourseGroup.Kind.PREP -> context.getString(R.string.course_group_prep)
    CourseGroup.Kind.NUMBERED -> context.getString(R.string.course_group_numbered, number ?: 0)
    CourseGroup.Kind.SCALE -> context.getString(R.string.course_group_scale)
}

@get:StringRes
val Status.labelRes: Int
    get() = when (this) {
        Status.NOT_STARTED -> R.string.course_status_not_started
        Status.PRACTICING -> R.string.course_status_practicing
        Status.PASSED -> R.string.course_status_passed
    }

private fun tempoLabel(context: Context, bpm: Int, target: Int): String =
    if (bpm >= target) context.getString(R.string.course_tempo_target) else "♩$bpm"

fun Progress.localizedResultLine(context: Context): String? =
    passing?.let { context.getString(R.string.course_result_passed, it.result.overall, tempoLabel(context, it.bpm, target)) }
        ?: best?.let { context.getString(R.string.course_result_best, it.result.overall, tempoLabel(context, it.bpm, target)) }

fun Progress.localizedPracticeLine(context: Context): String? = practice?.let {
    val kind = context.getString(
        when {
            !it.tempoMode -> R.string.course_practice_wait
            it.loop != null -> R.string.course_practice_loop
            else -> R.string.course_practice_one_hand
        },
    )
    context.getString(R.string.course_practice_best, kind, it.result.overall)
}

fun Progress.localizedMissingLine(context: Context): String? = when (val m = missing) {
    null -> null
    Missing.TempoRun -> context.getString(R.string.course_missing_tempo_run)
    Missing.BothHands -> context.getString(R.string.course_missing_both_hands)
    is Missing.Tempo -> if (m.needed == target) {
        context.getString(R.string.course_missing_tempo_target, m.fastest, target)
    } else {
        context.getString(R.string.course_missing_tempo_bpm, m.needed, m.fastest)
    }
    is Missing.Score -> if (m.tempo == target) {
        context.getString(R.string.course_missing_score_target, m.needed, m.best)
    } else {
        context.getString(R.string.course_missing_score_bpm, m.needed, m.best, m.tempo)
    }
}

fun Throwable.localizedMusicXmlMessage(context: Context): String = when (this) {
    is MusicXmlException -> when (reason) {
        MusicXmlException.Reason.NOT_MUSICXML -> context.getString(R.string.error_not_musicxml)
        MusicXmlException.Reason.NO_MUSICXML_IN_ARCHIVE -> context.getString(R.string.error_archive_no_musicxml)
    }
    else -> message ?: ""
}

fun localizedZoomNote(context: Context, asked: Int, shown: Int?): String? {
    if (shown == null || shown >= asked) return null
    return context.getString(R.string.settings_score_zoom_clamped, asked, shown)
}

fun MeasureNumbers.localizedLabel(context: Context, index: Int): String =
    if (isPickup(index)) context.getString(R.string.measure_pickup) else number(index).toString()

fun MeasureNumbers.localizedPhrase(context: Context, index: Int): String =
    if (isPickup(index)) context.getString(R.string.measure_pickup_bar) else context.getString(R.string.measure_bar_n, number(index))

fun MeasureNumbers.localizedSpan(context: Context, lo: Int, hi: Int, dash: String = "–"): String {
    if (isPickup(lo)) {
        return if (isPickup(hi)) {
            context.getString(R.string.measure_pickup_bar)
        } else {
            context.getString(R.string.measure_span_pickup_to, dash, number(hi))
        }
    }
    return context.getString(R.string.measure_span_bars, number(lo), dash, number(hi))
}

fun MeasureNumbers.localizedProgress(context: Context, index: Int, of: Int): String =
    if (isPickup(index)) {
        context.getString(R.string.measure_progress_pickup, total(of))
    } else {
        context.getString(R.string.measure_progress_bar, number(index), total(of))
    }

fun MeasureNumbers.localizedProgressSpoken(context: Context, index: Int, of: Int): String =
    context.getString(R.string.measure_progress_spoken, localizedPhrase(context, index), total(of))

fun MeasureNumbers.localizedLoopPill(context: Context, lo: Int, hi: Int): String =
    if (isPickup(lo) && isPickup(hi)) {
        context.getString(R.string.measure_loop_pill_pickup)
    } else {
        context.getString(R.string.measure_loop_pill_span, localizedLabel(context, lo), localizedLabel(context, hi))
    }
