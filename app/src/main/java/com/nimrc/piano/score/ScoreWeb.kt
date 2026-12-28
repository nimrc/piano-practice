package com.nimrc.piano.score

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.nimrc.piano.R
import com.nimrc.piano.practice.Hand
import com.nimrc.piano.practice.Score
import com.nimrc.piano.practice.ScoreNote
import com.nimrc.piano.practice.ScoreStep
import com.nimrc.piano.practice.TimeSignature
import org.json.JSONArray
import org.json.JSONObject

/**
 * Measure numbers as the score prints them, for everything the app shows the student. Measures are
 * indexed from 0 inside the app; a score without a pickup prints index + 1, so nothing changes there.
 * A pickup (anacrusis) bar is numbered 0 in MusicXML and prints no number, so it reads 弱起 and does not count:
 * Beyer 67 is 弱起 then 1…17, and the counter reads "第 3 / 17 小节" on the bar printed 3.
 */
data class MeasureNumbers(val printed: List<Int> = emptyList()) {
    /** The number printed over measure [index]; 0 or less is a pickup. */
    fun number(index: Int): Int {
        if (index in printed.indices) return printed[index]
        val last = printed.lastOrNull() ?: return index + 1
        return last + index - (printed.size - 1)
    }

    fun isPickup(index: Int): Boolean = number(index) <= 0

    /** A measure on its own, as on the heat map: "3", or "弱起". */
    fun label(index: Int): String = if (isPickup(index)) "弱起" else number(index).toString()

    /** A measure in a sentence: "第 3 小节", or "弱起小节". */
    fun phrase(index: Int): String = if (isPickup(index)) "弱起小节" else "第 ${number(index)} 小节"

    /** A span in a sentence: "第 2–5 小节", "弱起–第 3 小节", or "弱起小节" for the pickup alone. */
    fun span(lo: Int, hi: Int, dash: String = "–"): String {
        if (isPickup(lo)) return if (isPickup(hi)) "弱起小节" else "弱起${dash}第 ${number(hi)} 小节"
        return "第 ${number(lo)}${dash}${number(hi)} 小节"
    }

    /** How many measures a score of [count] measure indices counts: the last printed number, pickup left out. */
    fun total(count: Int): Int = if (count > 0) maxOf(0, number(count - 1)) else 0

    /** The counter over the score: "第 3 / 17 小节", or "弱起 / 17 小节" on the pickup. */
    fun progress(index: Int, of: Int): String =
        if (isPickup(index)) "弱起 / ${total(of)} 小节" else "第 ${number(index)} / ${total(of)} 小节"

    /** What accessibility reads for the counter: "第 3 小节，共 17 小节". */
    fun progressSpoken(index: Int, of: Int): String = "${phrase(index)}，共 ${total(of)} 小节"

    /** The loop pill: "循环 3–5 ×", "循环 弱起–3 ×", or "循环 弱起 ×". */
    fun loopPill(lo: Int, hi: Int): String =
        if (isPickup(lo) && isPickup(hi)) "循环 弱起 ×" else "循环 ${label(lo)}–${label(hi)} ×"
}

/** [quarterBpm] is the score's own tempo marking, 0 when it has none. */
data class LoadedScore(
    val title: String,
    val score: Score,
    val measures: Int,
    val quarterBpm: Double,
    val numbers: MeasureNumbers = MeasureNumbers(),
)

/**
 * Owns the WebView that renders the score with OpenSheetMusicDisplay (bundled in assets,
 * loaded offline). Calls before the page is ready are queued.
 */
class ScoreWeb(
    context: Context,
    private val onLoaded: (LoadedScore) -> Unit,
    private val onError: (String) -> Unit,
    var onMeasureTap: (Int) -> Unit = {},
    var onShownZoom: (Double) -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private val queue = mutableListOf<String>()
    @Volatile private var pendingXml: String = ""
    @Volatile var zoom: Double = 1.0
        private set
    @Volatile var shownZoom: Double = 1.0
        private set
    @Volatile private var titleShown: Boolean = true

    @SuppressLint("SetJavaScriptEnabled")
    val view: WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.blockNetworkLoads = true
        addJavascriptInterface(Bridge(), "Android")
        loadUrl("file:///android_asset/score.html")
    }

    fun load(xml: String) {
        pendingXml = xml
        js("loadScore()")
    }

    fun gotoStep(i: Int) = js("gotoStep($i)")

    fun color(step: Int, midis: Collection<Int>, color: String) =
        js("colorNotes($step, ${JSONArray(midis.toList())}, ${JSONObject.quote(color)})")

    fun tag(step: Int, kind: String, text: String) =
        js("tag($step, ${JSONObject.quote(kind)}, ${JSONObject.quote(text)})")

    fun clearMarks() = js("clearMarks()")

    fun setTeacherVisible(visible: Boolean) = js("setTeacherVisible($visible)")

    /** Whether the score draws its title block (title, subtitle, composer). Off on a compact-height screen. */
    fun setTitleShown(shown: Boolean) {
        titleShown = shown
        js("setTitleShown($shown)")
    }

    fun setZoom(z: Double) {
        val clamped = z.coerceIn(0.6, 1.8)
        zoom = clamped
        js("setZoom($clamped)")
    }

    /** Colours as `#RRGGBB`. */
    fun setTheme(paper: String, ink: String, cursor: String, cursorAlpha: Double, wrong: String, missed: String, tagBg: String) {
        view.setBackgroundColor(android.graphics.Color.parseColor(paper))
        val o = JSONObject().put("paper", paper).put("ink", ink).put("cursor", cursor).put("cursorAlpha", cursorAlpha)
            .put("wrong", wrong).put("missed", missed).put("tagBg", tagBg)
        js("setTheme($o)")
    }

    fun destroy() {
        view.destroy()
    }

    private fun js(code: String) {
        main.post {
            if (ready) view.evaluateJavascript(code, null) else queue += code
        }
    }

    private inner class Bridge {
        @JavascriptInterface
        fun pendingXml(): String = pendingXml

        @JavascriptInterface
        fun zoom(): String = zoom.toString()

        @JavascriptInterface
        fun titleShown(): String = if (titleShown) "1" else "0"

        @JavascriptInterface
        fun onReady() {
            main.post {
                ready = true
                queue.forEach { view.evaluateJavascript(it, null) }
                queue.clear()
            }
        }

        @JavascriptInterface
        fun onLoaded(json: String) {
            val parsed = runCatching { parse(json) }
            main.post { parsed.fold(onLoaded) { onError(it.message ?: appContext.getString(R.string.error_score_parse_failed)) } }
        }

        @JavascriptInterface
        fun onError(message: String) {
            main.post { onError.invoke(message) }
        }

        @JavascriptInterface
        fun onMeasureTap(measure: Int) {
            main.post { onMeasureTap.invoke(measure) }
        }

        @JavascriptInterface
        fun onZoom(z: Double) {
            if (!z.isFinite() || z <= 0.0) return
            shownZoom = z
            main.post { onShownZoom.invoke(z) }
        }
    }

    companion object {
        fun parse(json: String): LoadedScore {
            val o = JSONObject(json)
            val arr = o.getJSONArray("steps")
            val steps = (0 until arr.length()).map { i ->
                val s = arr.getJSONObject(i)
                val ns = s.getJSONArray("notes")
                ScoreStep(
                    index = i,
                    measure = s.getInt("measure"),
                    time = s.getDouble("time"),
                    notes = (0 until ns.length()).mapNotNull { k ->
                        val n = ns.getJSONObject(k)
                        if (n.isNull("midi")) return@mapNotNull null
                        ScoreNote(
                            midi = n.getInt("midi"),
                            hand = when (n.getString("hand")) {
                                "L" -> Hand.LEFT
                                "T" -> Hand.TEACHER
                                else -> Hand.RIGHT
                            },
                            tieContinuation = n.optBoolean("tie"),
                            duration = n.optDouble("dur", 0.25),
                            finger = n.optInt("fing"),
                            slur = n.optBoolean("slur"),
                            grace = n.optBoolean("grace"),
                            staccato = n.optBoolean("stac"),
                        )
                    },
                )
            }
            val sigs = o.optJSONArray("sigs")
            val signatures = if (sigs != null && sigs.length() > 0) {
                (0 until sigs.length()).map { sigs.getJSONArray(it).let { a -> TimeSignature(a.getInt(0), a.getInt(1)) } }
            } else {
                listOf(TimeSignature(o.optInt("beats", 4), o.optInt("beatType", 4)))
            }
            val numsArr = o.optJSONArray("nums")
            val printed = if (numsArr != null) (0 until numsArr.length()).map { numsArr.getInt(it) } else emptyList()
            val score = Score(steps, o.getDouble("end"), signatures)
            return LoadedScore(
                title = o.optString("title"),
                score = score,
                measures = o.optInt("measures", score.measureCount),
                quarterBpm = o.optDouble("bpm", 0.0),
                numbers = MeasureNumbers(printed),
            )
        }
    }
}
