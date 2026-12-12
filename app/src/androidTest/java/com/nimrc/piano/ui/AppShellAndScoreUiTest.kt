package com.nimrc.piano.ui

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

    private fun navigateTo(tab: Tab) {
        rule.onNodeWithTag(TestTags.railTab(tab.name)).performClick()
        rule.waitForIdle()
    }

    private fun waitForScoreLoaded() {
        rule.waitUntil(timeoutMillis = 15_000L) {
            rule.onAllNodesWithText("正在加载乐谱…").fetchSemanticsNodes().isEmpty()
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

        // Switch follow mode to 弹性 via 练习选项 sheet.
        rule.onNodeWithContentDescription("练习选项").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("弹性").performClick()
        rule.waitForIdle()
        dismissSheet()

        rule.onNodeWithText("开始").assertExists()

        // Switch away to 节拍器 and return to 跟弹: state and loaded score must survive.
        navigateTo(Tab.METRONOME)
        navigateTo(Tab.SCORE)

        rule.onNodeWithText("开始").assertExists()
        assertTrue(
            "Expected retained ScoreWeb to avoid reloading",
            rule.onAllNodesWithText("正在加载乐谱…").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun settingsSheetShowsUpdatedCopyZoomAndStats() {
        rule.onNodeWithTag(TestTags.SETTINGS_BTN).performClick()
        rule.waitForIdle()

        rule.onNodeWithText("教程过关标准").assertExists()
        rule.onNodeWithText("拜厄过关标准").assertDoesNotExist()
        rule.onNodeWithText("谱面大小 %").assertExists()
        rule.onNodeWithText("判定松紧度").assertExists()
        rule.onNodeWithText("长音时值检测").assertExists()
        rule.onNodeWithText("练琴统计").assertExists()

        dismissSheet()
    }

    @Test
    fun scoreScreenLoadsSpeedToggleAndMidiFollow() {
        val state = AppState.current
        assertNotNull("AppState.current must be initialized", state)
        state!!

        // Ensure Twinkle (90 bpm, starts on C3+C4) is active for deterministic assertions.
        val twinkleXml = rule.activity.assets.open("scores/twinkle.musicxml").bufferedReader().use { it.readText() }
        rule.runOnUiThread {
            state.setPiece(Piece("builtin:twinkle.musicxml", "小星星", twinkleXml, 90))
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

        // Switch follow mode across 弹性 -> 按速度 -> 等待 in 练习选项.
        rule.onNodeWithContentDescription("练习选项").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("弹性").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("按速度").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("等待").performClick()
        rule.waitForIdle()
        dismissSheet()

        // Inject a wrong MIDI note then the expected first-step chord (C3=48, C4=60) in Wait mode.
        state.injectMidi(byteArrayOf(0x90.toByte(), 61.toByte(), 90.toByte()))
        state.injectMidi(byteArrayOf(0x80.toByte(), 61.toByte(), 0.toByte()))
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithText("错音", substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        state.injectMidi(byteArrayOf(0x90.toByte(), 48.toByte(), 90.toByte()))
        state.injectMidi(byteArrayOf(0x90.toByte(), 60.toByte(), 90.toByte()))
        state.injectMidi(byteArrayOf(0x80.toByte(), 48.toByte(), 0.toByte()))
        state.injectMidi(byteArrayOf(0x80.toByte(), 60.toByte(), 0.toByte()))
        rule.waitUntil(timeoutMillis = 3_000L) {
            rule.onAllNodesWithText("错音", substring = true).fetchSemanticsNodes().isEmpty()
        }

        // Import a score into PracticeStore and verify it appears in the 曲目 sheet.
        val importName = "测试导入曲谱"
        val imported = state.store.importScore(importName, "$twinkleXml<!-- ui-test -->", quarterBpm = 90)
        try {
            rule.onNodeWithText("小星星").performClick()
            rule.waitForIdle()
            rule.onNodeWithText("已导入曲谱").assertExists()
            rule.onNodeWithText(importName).assertExists()
            dismissSheet()
        } finally {
            state.store.deleteImport(imported.key)
        }
    }
}
