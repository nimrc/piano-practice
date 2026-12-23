package com.nimrc.piano.ui

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nimrc.piano.AppState
import com.nimrc.piano.MainActivity
import com.nimrc.piano.course.Book
import com.nimrc.piano.course.CourseIndex
import com.nimrc.piano.music.NoteNaming
import com.nimrc.piano.practice.CourseState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrainingAndCourseUiTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Before
    fun resetState() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        for (name in listOf("sight_prefs", "interval_prefs", "metronome_prefs", "course_prefs")) {
            ctx.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        AppState.current?.let { state ->
            state.input.reset()
            state.updateSettings { it.copy(naming = NoteNaming.LETTER, preferFlat = false) }
            state.selectBook(Book.BEYER)
            state.store.saveCourse(Book.BEYER.id, CourseState())
            state.store.saveCourse(Book.THOMPSON1.id, CourseState())
            state.store.saveCourse(Book.THOMPSON2.id, CourseState())
        }
        rule.waitForIdle()
    }

    @Test
    fun liveScreenChordOnsetAndPedal() {
        navigateTo(Tab.LIVE)
        val state = requireNotNull(AppState.current) { "AppState.current should be initialized" }

        // Inject C major chord (C4=60, E4=64, G4=67) and sustain pedal CC64=127.
        state.injectMidi(
            byteArrayOf(
                0x90.toByte(), 60, 100,
                0x90.toByte(), 64, 100,
                0x90.toByte(), 67, 100,
                0xB0.toByte(), 64, 127,
            ),
        )
        rule.waitUntil(3_000) {
            rule.onAllNodesWithText("C 大三和弦").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithTag(TestTags.LIVE_NOTE_TITLE)
            .assertIsDisplayed()
            .assertTextContains("C4", substring = true)
            .assertTextContains("E4", substring = true)
            .assertTextContains("G4", substring = true)
        rule.onNodeWithText("C 大三和弦").assertIsDisplayed()
        rule.onNodeWithTag(TestTags.LIVE_PEDAL)
            .assertIsDisplayed()
            .assertTextContains("● 延音踏板")

        // Release notes and sustain pedal CC64=0.
        state.injectMidi(
            byteArrayOf(
                0x80.toByte(), 60, 0,
                0x80.toByte(), 64, 0,
                0x80.toByte(), 67, 0,
                0xB0.toByte(), 64, 0,
            ),
        )
        rule.waitUntil(3_000) {
            rule.onAllNodesWithText("○ 延音踏板").fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithTag(TestTags.LIVE_PEDAL)
            .assertIsDisplayed()
            .assertTextContains("○ 延音踏板")
    }

    @Test
    fun sightReadingKeySignatureChordAndPersistence() {
        navigateTo(Tab.SIGHT)
        val state = requireNotNull(AppState.current) { "AppState.current should be initialized" }

        rule.onNodeWithContentDescription("识谱选项").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("G 大调").performClick()
        rule.onNodeWithText("双音").performClick()
        closeSheet("识谱选项")

        rule.onNodeWithTag(TestTags.GRAND_STAFF)
            .assertIsDisplayed()
            .assertContentDescriptionContains("G 大调", substring = true)
        val initialDesc = rule.onNodeWithTag(TestTags.GRAND_STAFF)
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .joinToString(" ")
        assertEquals(2, initialDesc.substringAfter(": ").trim().split(" ").filter { it.isNotEmpty() }.size)

        // Switch away and back; key signature and dyad mode should persist.
        navigateTo(Tab.LIVE)
        navigateTo(Tab.SIGHT)

        rule.onNodeWithTag(TestTags.GRAND_STAFF)
            .assertIsDisplayed()
            .assertContentDescriptionContains("G 大调", substring = true)
        val persistedDesc = rule.onNodeWithTag(TestTags.GRAND_STAFF)
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .joinToString(" ")
        assertEquals(2, persistedDesc.substringAfter(": ").trim().split(" ").filter { it.isNotEmpty() }.size)

        // Inject C2 (MIDI 36), guaranteed outside treble default range C4..A5.
        state.injectMidi(byteArrayOf(0x90.toByte(), 36, 90, 0x80.toByte(), 36, 0))
        rule.waitUntil(3_000) {
            rule.onAllNodesWithText("错音：", substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText("错音：", substring = true).assertIsDisplayed()
        val compactErrors = rule.onAllNodesWithText("✗ 错误 1", substring = true).fetchSemanticsNodes().isNotEmpty()
        val figureErrors = rule.onAllNodesWithText("1").fetchSemanticsNodes().isNotEmpty() &&
            rule.onAllNodesWithText("✗ 错误").fetchSemanticsNodes().isNotEmpty()
        assertTrue("Expected sight-reading error count to increment to 1", compactErrors || figureErrors)
    }

    @Test
    fun courseScreenSwitchJumpAndReviewWhenAllPassed() {
        navigateTo(Tab.COURSE)
        val state = requireNotNull(AppState.current) { "AppState.current should be initialized" }

        // Switch 拜厄 -> 小汤1 -> 拜厄 -> 小汤1.
        rule.onNodeWithText("小汤1").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(Book.THOMPSON1.title).assertIsDisplayed()

        rule.onNodeWithText("拜厄").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(Book.BEYER.title).assertIsDisplayed()

        rule.onNodeWithText("小汤1").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(Book.THOMPSON1.title).assertIsDisplayed()

        // Open directory jump sheet and verify tiles show, then tap first tile to close.
        val thompsonEntries = state.course(Book.THOMPSON1)
        assertTrue(thompsonEntries.isNotEmpty())
        val firstGroupTitle = CourseIndex.groups(thompsonEntries).first().title

        rule.onNodeWithTag(TestTags.COURSE_JUMP).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("跳到").assertIsDisplayed()
        rule.onAllNodes(hasText(firstGroupTitle) and hasClickAction()).onLast().assertIsDisplayed().performClick()
        rule.waitForIdle()

        // Mark "已学到…" to the last entry so every entry is passed.
        val lastLabel = thompsonEntries.last().label
        rule.onNodeWithText("已学到…").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText(lastLabel).onLast().performScrollTo().performClick()
        rule.waitForIdle()

        // Scroll back to item 0 (Hero), since tapping a jump tile scrolled to index 1.
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(0)
        rule.waitForIdle()

        // Verify "复习" button is enabled and clicking it navigates to 跟弹.
        rule.onNodeWithText("全部过关").assertIsDisplayed()
        rule.onNodeWithTag(TestTags.COURSE_CONTINUE)
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertTextContains("复习")
            .performClick()

        rule.waitUntil(5_000) {
            rule.onAllNodesWithTag(TestTags.SCORE_WEB).fetchSemanticsNodes().isNotEmpty()
        }
        val opened = state.piece.value
        assertNotNull(opened)
        assertTrue(opened!!.key.startsWith("${Book.THOMPSON1.id}:"))
    }

    @Test
    fun intervalAndMetronomePersistAcrossTabSwitches() {
        // Configure IntervalScreen mode & direction option.
        navigateTo(Tab.INTERVAL)
        rule.onNodeWithText("识别谱上音程").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("谱上是什么音程？选出名称，或在键盘上弹出这两个音").assertIsDisplayed()

        rule.onNodeWithContentDescription("音程选项").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("下行").performClick()
        closeSheet("音程选项")

        // Configure MetronomeScreen BPM preset (120) and time signature (3/4).
        navigateTo(Tab.METRONOME)
        rule.onNodeWithText("120").performClick()
        rule.onNodeWithText("3/4").performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TestTags.METRONOME_BPM)
            .assertTextContains("120", substring = true)
            .assertTextContains("3/4", substring = true)

        // Switch away to 实时, then verify 节拍器 and 音程 preserved their settings.
        navigateTo(Tab.LIVE)

        navigateTo(Tab.METRONOME)
        rule.onNodeWithTag(TestTags.METRONOME_BPM)
            .assertTextContains("120", substring = true)
            .assertTextContains("3/4", substring = true)

        navigateTo(Tab.INTERVAL)
        rule.onNodeWithText("谱上是什么音程？选出名称，或在键盘上弹出这两个音").assertIsDisplayed()
        rule.onNodeWithContentDescription("音程选项").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("✓ 下行").assertIsDisplayed()
        closeSheet("音程选项")
    }

    private fun navigateTo(tab: Tab) {
        val byTag = rule.onAllNodesWithTag(TestTags.railTab(tab.name))
        if (byTag.fetchSemanticsNodes().isNotEmpty()) {
            byTag.onFirst().performClick()
        } else {
            val byDesc = rule.onAllNodesWithContentDescription(tab.zh)
            if (byDesc.fetchSemanticsNodes().isNotEmpty()) {
                byDesc.onFirst().performClick()
            } else {
                rule.onAllNodesWithText(tab.zh).onFirst().performClick()
            }
        }
        rule.waitForIdle()
    }

    private fun closeSheet(sheetTitle: String) {
        rule.runOnUiThread {
            rule.activity.onBackPressedDispatcher.onBackPressed()
        }
        rule.waitUntil(3_000) {
            rule.onAllNodesWithText(sheetTitle).fetchSemanticsNodes().isEmpty()
        }
        rule.waitForIdle()
    }
}
