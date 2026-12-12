package com.nimrc.piano.score

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import com.nimrc.piano.practice.Hand
import com.nimrc.piano.practice.Score
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class PlanState { IDLE, PLANNING, READY, FAILED }

/**
 * The robot hands seen from above (`assets/hands`, built from `web/hands`): mechanical-pianist's
 * fingering and motion, planned once per piece in the page, then played in step with the demo.
 * Served through WebViewAssetLoader, since module scripts and workers do not load from file://.
 * Calls before the page is ready are queued.
 */
class HandsWeb(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    @Volatile private var destroyed = false
    private val queue = mutableListOf<String>()
    private val _planState = MutableStateFlow(PlanState.IDLE)
    val planState: StateFlow<PlanState> = _planState.asStateFlow()

    private val assets = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    @SuppressLint("SetJavaScriptEnabled")
    val view: WebView = WebView(context).apply {
        // AndroidView would give it WRAP_CONTENT, and a wrap-content WebView lays the page out 0 px tall.
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true // IndexedDB keeps planned pieces
        settings.allowFileAccess = false
        setBackgroundColor(Color.TRANSPARENT)
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                assets.shouldInterceptRequest(request.url)
        }
        addJavascriptInterface(Bridge(), "Android")
        loadUrl("https://${WebViewAssetLoader.DEFAULT_DOMAIN}/assets/hands/index.html")
    }

    /** Plans [score] (teacher part left out) at [secPerWhole], its target tempo. */
    fun load(score: Score, secPerWhole: Double) {
        _planState.value = PlanState.PLANNING
        js("hands.load(${JSONObject.quote(pieceJson(score, secPerWhole))})")
    }

    /** Plays from [fromWhole] (whole notes from the start of the piece) at [msPerWhole], heard at [startNanos] (System.nanoTime). */
    fun play(fromWhole: Double, msPerWhole: Double, startNanos: Long) {
        main.post {
            val delayMs = (startNanos - System.nanoTime()) / 1e6
            run("hands.play($fromWhole, $msPerWhole, $delayMs)")
        }
    }

    fun stop() = js("hands.stop()")

    fun seek(whole: Double) = js("hands.seek($whole)")

    fun destroy() {
        destroyed = true
        view.destroy()
    }

    private fun js(code: String) = main.post { run(code) }

    private fun run(code: String) {
        if (destroyed) return
        if (ready) view.evaluateJavascript(code, null) else queue += code
    }

    private inner class Bridge {
        @JavascriptInterface
        fun onReady() {
            main.post {
                if (destroyed) return@post
                ready = true
                queue.forEach { view.evaluateJavascript(it, null) }
                queue.clear()
            }
        }

        @JavascriptInterface
        fun onPlanned(ok: Boolean, message: String) {
            if (ok) Log.i(TAG, "hands $message") else Log.w(TAG, "hands not planned: $message")
            if (!destroyed) _planState.value = if (ok) PlanState.READY else PlanState.FAILED
        }
    }

    companion object {
        private const val TAG = "HandsWeb"

        /** The piece as the page takes it: every student note with its hand, start and length in whole notes, and printed finger. */
        fun pieceJson(score: Score, secPerWhole: Double): String {
            val notes = JSONArray()
            for (s in score.steps) for (n in s.notes) {
                if (n.hand == Hand.TEACHER || n.tieContinuation || n.grace) continue
                val o = JSONObject().put("midi", n.midi).put("start", s.time).put("dur", n.duration)
                    .put("hand", if (n.hand == Hand.LEFT) "L" else "R")
                if (n.finger in 1..5) o.put("finger", n.finger)
                notes.put(o)
            }
            return JSONObject().put("secPerWhole", secPerWhole).put("notes", notes).toString()
        }
    }
}
