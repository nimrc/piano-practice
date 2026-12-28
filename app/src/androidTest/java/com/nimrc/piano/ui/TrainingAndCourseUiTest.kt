package com.nimrc.piano.ui

import android.content.Context
import androidx.annotation.StringRes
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
import com.nimrc.piano.R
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

    private fun str(@StringRes id: Int, vararg args: Any): String = rule.activity.getString(id, *args)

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
        val expectedChord = "C ${str(R.string.chord_major)}"
        val pedalDown = str(R.string.live_pedal_down)
        val pedalUp = str(R.string.live_pedal_up)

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
            rule.onAllNodesWithText(expectedChord).fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithTag(TestTags.LIVE_NOTE_TITLE)
            .assertIsDisplayed()
            .assertTextContains("C4", substring = true)
            .assertTextContains("E4", substring = true)
            .assertTextContains("G4", substring = true)
        rule.onNodeWithText(expectedChord).assertIsDisplayed()
        rule.onNodeWithTag(TestTags.LIVE_PEDAL)
            .assertIsDisplayed()
            .assertTextContains(pedalDown)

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
            rule.onAllNodesWithText(pedalUp).fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithTag(TestTags.LIVE_PEDAL)
            .assertIsDisplayed()
            .assertTextContains(pedalUp)
    }

    @Test
    fun sightReadingKeySignatureChordAndPersistence() {
        navigateTo(Tab.SIGHT)
        val state = requireNotNull(AppState.current) { "AppState.current should be initialized" }
        val sightOptions = str(R.string.sight_options_title)
        val gMajor = str(R.string.key_sig_g)
        val dyad = str(R.string.sight_mode_interval)
        val wrongMsg = str(R.string.sight_feedback_wrong, "C2")
        val wrongStat = str(R.string.stat_wrong)

        rule.onNodeWithContentDescription(sightOptions).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(gMajor).performClick()
        rule.onNodeWithText(dyad).performClick()
        closeSheet(sightOptions)

        rule.onNodeWithTag(TestTags.GRAND_STAFF)
            .assertIsDisplayed()
            .assertContentDescriptionContains(gMajor, substring = true)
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
            .assertContentDescriptionContains(gMajor, substring = true)
        val persistedDesc = rule.onNodeWithTag(TestTags.GRAND_STAFF)
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .joinToString(" ")
        assertEquals(2, persistedDesc.substringAfter(": ").trim().split(" ").filter { it.isNotEmpty() }.size)

        // Inject C2 (MIDI 36), guaranteed outside treble default range C4..A5.
        state.injectMidi(byteArrayOf(0x90.toByte(), 36, 90, 0x80.toByte(), 36, 0))
        rule.waitUntil(3_000) {
            rule.onAllNodesWithText(wrongMsg).fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText(wrongMsg).assertIsDisplayed()
        val compactErrors = rule.onAllNodesWithText("$wrongStat 1", substring = true).fetchSemanticsNodes().isNotEmpty()
        val figureErrors = rule.onAllNodesWithText("1").fetchSemanticsNodes().isNotEmpty() &&
            rule.onAllNodesWithText(wrongStat).fetchSemanticsNodes().isNotEmpty()
        assertTrue("Expected sight-reading error count to increment to 1", compactErrors || figureErrors)
    }

    @Test
    fun courseScreenSwitchJumpAndReviewWhenAllPassed() {
        navigateTo(Tab.COURSE)
        val state = requireNotNull(AppState.current) { "AppState.current should be initialized" }
        val isZh = rule.activity.isChineseLocale()
        val beyerShort = str(Book.BEYER.shortNameRes)
        val beyerTitle = str(Book.BEYER.titleRes)
        val thompson1Short = str(Book.THOMPSON1.shortNameRes)
        val thompson1Title = str(Book.THOMPSON1.titleRes)

        // Switch Beyer -> Thompson 1 -> Beyer -> Thompson 1.
        rule.onNodeWithText(thompson1Short).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(thompson1Title).assertIsDisplayed()

        rule.onNodeWithText(beyerShort).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(beyerTitle).assertIsDisplayed()

        rule.onNodeWithText(thompson1Short).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(thompson1Title).assertIsDisplayed()

        // Open directory jump sheet and verify tiles show, then tap first tile to close.
        val thompsonEntries = state.course(Book.THOMPSON1)
        assertTrue(thompsonEntries.isNotEmpty())
        val firstGroupTitle = CourseIndex.groups(thompsonEntries).first().localizedTitle(rule.activity)

        rule.onNodeWithTag(TestTags.COURSE_JUMP).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(str(R.string.course_jump_title)).assertIsDisplayed()
        rule.onAllNodes(hasText(firstGroupTitle) and hasClickAction()).onLast().assertIsDisplayed().performClick()
        rule.waitForIdle()

        // Mark "Learned up to…" to the last entry so every entry is passed.
        val lastLabel = thompsonEntries.last().localizedLabel(isZh)
        rule.onNodeWithText(str(R.string.course_learned_through)).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText(lastLabel).onLast().performScrollTo().performClick()
        rule.waitForIdle()

        // Scroll back to item 0 (Hero), since tapping a jump tile scrolled to index 1.
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToIndex(0)
        rule.waitForIdle()

        // Verify "Review" button is enabled and clicking it navigates to Play Along.
        rule.onNodeWithText(str(R.string.course_hero_all_passed)).assertIsDisplayed()
        rule.onNodeWithTag(TestTags.COURSE_CONTINUE)
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertTextContains(str(R.string.course_review))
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
        val intervalOptions = str(R.string.interval_options_title)
        val namePrompt = str(R.string.interval_prompt_name)
        val downLabel = str(R.string.direction_down)

        // Configure IntervalScreen mode & direction option.
        navigateTo(Tab.INTERVAL)
        rule.onNodeWithText(str(R.string.interval_mode_name_shown)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(namePrompt).assertIsDisplayed()

        rule.onNodeWithContentDescription(intervalOptions).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(downLabel).performClick()
        closeSheet(intervalOptions)

        // Configure MetronomeScreen BPM preset (120) and time signature (3/4).
        navigateTo(Tab.METRONOME)
        rule.onNodeWithText("120").performClick()
        rule.onNodeWithText("3/4").performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TestTags.METRONOME_BPM)
            .assertTextContains("120", substring = true)
            .assertTextContains("3/4", substring = true)

        // Switch away to Live, then verify Metronome and Intervals preserved their settings.
        navigateTo(Tab.LIVE)

        navigateTo(Tab.METRONOME)
        rule.onNodeWithTag(TestTags.METRONOME_BPM)
            .assertTextContains("120", substring = true)
            .assertTextContains("3/4", substring = true)

        navigateTo(Tab.INTERVAL)
        rule.onNodeWithText(namePrompt).assertIsDisplayed()
        rule.onNodeWithContentDescription(intervalOptions).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("✓ $downLabel").assertIsDisplayed()
        closeSheet(intervalOptions)
    }

    private fun navigateTo(tab: Tab) {
        val byTag = rule.onAllNodesWithTag(TestTags.railTab(tab.name))
        if (byTag.fetchSemanticsNodes().isNotEmpty()) {
            byTag.onFirst().performClick()
        } else {
            val label = str(tab.labelRes)
            val byDesc = rule.onAllNodesWithContentDescription(label)
            if (byDesc.fetchSemanticsNodes().isNotEmpty()) {
                byDesc.onFirst().performClick()
            } else {
                rule.onAllNodesWithText(label).onFirst().performClick()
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
