package com.nimrc.piano

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nimrc.piano.ui.PianoApp
import com.nimrc.piano.ui.PianoTheme
import com.nimrc.piano.ui.Tab

class MainActivity : ComponentActivity() {
    private val state: AppState by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // On the music stand every pixel of height goes to the score; the bars come back with a swipe.
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        // Hands are on the keys, not the screen: never let it time out mid-practice.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Screenshot hook: --es tab score|course|…
        val tab = intent.getStringExtra("tab")?.let { x -> Tab.entries.firstOrNull { it.name.equals(x, true) } } ?: Tab.LIVE
        setContent {
            val settings by state.settings.collectAsStateWithLifecycle()
            val dark = when (settings.appearance) {
                Appearance.SYSTEM -> isSystemInDarkTheme()
                Appearance.LIGHT -> false
                Appearance.DARK -> true
            }
            PianoTheme(dark) {
                PianoApp(state, tab)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        state.onForeground()
    }

    override fun onStop() {
        super.onStop()
        state.onBackground()
    }
}
