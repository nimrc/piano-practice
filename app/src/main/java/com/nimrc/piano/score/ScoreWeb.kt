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

/** [quarterBpm] is the score's own tempo marking, 0 when it has none. */
data class LoadedScore(val title: String, val score: Score, val measures: Int, val quarterBpm: Double)

/**
 * Owns the WebView that renders the score with OpenSheetMusicDisplay (bundled in assets,
 * loaded offline). Calls before the page is ready are queued.
 */
class ScoreWeb(
    context: Context,
    private val onLoaded: (LoadedScore) -> Unit,
    private val onError: (String) -> Unit,
    var onMeasureTap: (Int) -> Unit = {},
    var onMeasureLongPress: (Int) -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private val queue = mutableListOf<String>()
    @Volatile private var pendingXml: String = ""
    @Volatile var zoom: Double = 1.0
        private set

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
        fun onMeasureLongPress(measure: Int) {
            main.post { onMeasureLongPress.invoke(measure) }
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
            val score = Score(steps, o.getDouble("end"), signatures)
            return LoadedScore(o.optString("title"), score, o.optInt("measures", score.measureCount), o.optDouble("bpm", 0.0))
        }
    }
}
