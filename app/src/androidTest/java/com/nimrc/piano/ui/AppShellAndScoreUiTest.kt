package com.nimrc.piano.ui

import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nimrc.piano.AppState
import com.nimrc.piano.MainActivity
import com.nimrc.piano.Piece
import com.nimrc.piano.R
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppShellAndScoreUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun str(@StringRes id: Int, vararg args: Any): String = rule.activity.getString(id, *args)

    private fun navigateTo(tab: Tab) {
        rule.onNodeWithTag(TestTags.railTab(tab.name)).performClick()
        rule.waitForIdle()
    }

    private fun waitForScoreLoaded() {
        val loading = str(R.string.score_loading)
        rule.waitUntil(timeoutMillis = 15_000L) {
            rule.onAllNodesWithText(loading).fetchSemanticsNodes().isEmpty()
        }
        rule.waitForIdle()
    }

    private fun dismissSheet() {
        rule.runOnUiThread {
            rule.activity.onBackPressedDispatcher.onBackPressed()
        }
        rule.waitForIdle()
    }

    private fun readoutText(): String {
        val node = rule.onNodeWithTag(TestTags.SPEED_READOUT).fetchSemanticsNode()
        return node.config.getOrElse(SemanticsProperties.Text) { emptyList() }
            .joinToString(" ") { it.text }
    }

    @Test
    fun tabNavigationAndStateRetention() {
        rule.onNodeWithTag(TestTags.RAIL).assertExists()
        rule.onNodeWithTag(TestTags.TOP_BAR).assertExists()

        // Navigate across all 6 tabs and verify each opens cleanly.
        for (tab in Tab.entries) {
            navigateTo(tab)
        }

        // Open Score tab and wait for OSMD to finish loading.
        navigateTo(Tab.SCORE)
        waitForScoreLoaded()

        // Switch follow mode to Elastic via Practice Options sheet.
        rule.onNodeWithContentDescription(str(R.string.score_options_title)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(str(R.string.follow_mode_elastic)).performClick()
        rule.waitForIdle()
        dismissSheet()

        rule.onNodeWithText(str(R.string.action_start)).assertExists()

        // Switch away to Metronome and return to Score: state and loaded score must survive.
        navigateTo(Tab.METRONOME)
        navigateTo(Tab.SCORE)

        rule.onNodeWithText(str(R.string.action_start)).assertExists()
        assertTrue(
            "Expected retained ScoreWeb to avoid reloading",
            rule.onAllNodesWithText(str(R.string.score_loading)).fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun settingsSheetShowsUpdatedCopyZoomAndStats() {
        rule.onNodeWithTag(TestTags.SETTINGS_BTN).performClick()
        rule.waitForIdle()

        rule.onNodeWithText(str(R.string.settings_section_pass)).assertExists()
        rule.onNodeWithText("拜厄过关标准").assertDoesNotExist()
        rule.onNodeWithText(str(R.string.settings_score_zoom)).assertExists()
        rule.onNodeWithText(str(R.string.settings_timing_tolerance)).assertExists()
        rule.onNodeWithText(str(R.string.settings_check_duration)).assertExists()
        rule.onNodeWithText(str(R.string.settings_section_stats)).assertExists()

        dismissSheet()
    }

    @Test
    fun scoreScreenLoadsSpeedToggleAndMidiFollow() {
        val state = AppState.current
        assertNotNull("AppState.current must be initialized", state)
        state!!

        // Ensure Twinkle (90 bpm, starts on C3+C4) is active for deterministic assertions.
        val twinkleXml = rule.activity.assets.open("scores/twinkle.musicxml").bufferedReader().use { it.readText() }
        val twinkleName = if (rule.activity.isChineseLocale()) "小星星" else "Twinkle, Twinkle, Little Star"
        rule.runOnUiThread {
            state.setPiece(Piece("builtin:twinkle.musicxml", twinkleName, twinkleXml, 90))
        }

        navigateTo(Tab.SCORE)
        waitForScoreLoaded()

        rule.onNodeWithTag(TestTags.SCORE_WEB).assertExists()
        rule.onNodeWithTag(TestTags.FEEDBACK_LINE).assertExists()
        rule.onNodeWithTag(TestTags.SPEED_READOUT).assertIsDisplayed()

        // Toggle speed readout between slow anchor and target tempo and back.
        val initialSpeed = readoutText()
        rule.onNodeWithTag(TestTags.SPEED_READOUT).performClick()
        rule.waitForIdle()
        val toggledSpeed = readoutText()
        assertNotEquals("Speed readout should toggle between slow and target tempo", initialSpeed, toggledSpeed)
        assertTrue(
            "Expected slow (♩ 60) or target (♩ 90), got: $initialSpeed / $toggledSpeed",
            (initialSpeed.contains("60") && toggledSpeed.contains("90")) ||
                (initialSpeed.contains("90") && toggledSpeed.contains("60")),
        )
        rule.onNodeWithTag(TestTags.SPEED_READOUT).performClick()
        rule.waitForIdle()
        assertTrue(
            "Speed readout should toggle back to initial tempo",
            readoutText().contains(if (initialSpeed.contains("60")) "60" else "90"),
        )

        // Switch follow mode across Elastic -> Tempo -> Wait in Practice Options.
        rule.onNodeWithContentDescription(str(R.string.score_options_title)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(str(R.string.follow_mode_elastic)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(str(R.string.follow_mode_tempo)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(str(R.string.follow_mode_wait)).performClick()
        rule.waitForIdle()
        dismissSheet()

        // Inject a wrong MIDI note then the expected first-step chord (C3=48, C4=60) in Wait mode.
        val wrongPrefix = str(R.string.score_wrong_note, "C♯4")
        state.injectMidi(byteArrayOf(0x90.toByte(), 61.toByte(), 90.toByte()))
        state.injectMidi(byteArrayOf(0x80.toByte(), 61.toByte(), 0.toByte()))
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithText(wrongPrefix, substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        state.injectMidi(byteArrayOf(0x90.toByte(), 48.toByte(), 90.toByte()))
        state.injectMidi(byteArrayOf(0x90.toByte(), 60.toByte(), 90.toByte()))
        state.injectMidi(byteArrayOf(0x80.toByte(), 48.toByte(), 0.toByte()))
        state.injectMidi(byteArrayOf(0x80.toByte(), 60.toByte(), 0.toByte()))
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithText(wrongPrefix, substring = true).fetchSemanticsNodes().isEmpty()
        }

        // Import a score into PracticeStore and verify it appears in the two-column pieces sheet.
        val importName = "Test Imported Score"
        val imported = state.store.importScore(importName, "$twinkleXml<!-- ui-test -->", quarterBpm = 90)
        try {
            rule.onNodeWithText(twinkleName).performClick()
            rule.waitForIdle()
            rule.onNodeWithText(str(R.string.score_section_imported_short)).assertExists()
            rule.onNodeWithText(importName).assertExists()
            rule.onNodeWithText(str(R.string.action_done)).performClick()
            rule.waitForIdle()
        } finally {
            state.store.deleteImport(imported.key)
        }
    }
}
