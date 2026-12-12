package com.nimrc.piano.ui

import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PianoKeyboardUiTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun tapWhiteKeyC4TriggersDownAndUp() {
        val downs = mutableListOf<Int>()
        val ups = mutableListOf<Int>()

        rule.setContent {
            PianoKeyboard(
                low = 48,
                high = 72,
                sounding = emptySet(),
                onDown = { downs += it },
                onUp = { ups += it },
                modifier = Modifier.size(width = 600.dp, height = 180.dp),
            )
        }

        rule.onNodeWithTag(TestTags.KEYBOARD).performTouchInput {
            click(pianoKeyCenterOffset(48, 72, 60, visibleSize.width.toFloat(), visibleSize.height.toFloat()))
        }

        rule.runOnIdle {
            assertEquals(listOf(60), downs)
            assertEquals(listOf(60), ups)
        }
    }

    @Test
    fun tapBlackKeyCSharp4DoesNotTriggerNeighbors() {
        val downs = mutableListOf<Int>()
        val ups = mutableListOf<Int>()

        rule.setContent {
            PianoKeyboard(
                low = 48,
                high = 72,
                sounding = emptySet(),
                onDown = { downs += it },
                onUp = { ups += it },
                modifier = Modifier.size(width = 600.dp, height = 180.dp),
            )
        }

        rule.onNodeWithTag(TestTags.KEYBOARD).performTouchInput {
            click(pianoKeyCenterOffset(48, 72, 61, visibleSize.width.toFloat(), visibleSize.height.toFloat()))
        }

        rule.runOnIdle {
            assertEquals(listOf(61), downs)
            assertEquals(listOf(61), ups)
            assertFalse(60 in downs)
            assertFalse(62 in downs)
        }
    }

    @Test
    fun multiTouchSimultaneousCMajorChordTriggersAllThreeKeys() {
        val held = linkedSetOf<Int>()
        var peakChord = emptySet<Int>()
        val downs = mutableListOf<Int>()
        val ups = mutableListOf<Int>()

        rule.setContent {
            PianoKeyboard(
                low = 48,
                high = 72,
                sounding = emptySet(),
                onDown = { midi ->
                    downs += midi
                    held += midi
                    if (held.size > peakChord.size) peakChord = held.toSet()
                },
                onUp = { midi ->
                    ups += midi
                    held -= midi
                },
                modifier = Modifier.size(width = 600.dp, height = 180.dp),
            )
        }

        rule.onNodeWithTag(TestTags.KEYBOARD).performTouchInput {
            val w = visibleSize.width.toFloat()
            val h = visibleSize.height.toFloat()
            down(0, pianoKeyCenterOffset(48, 72, 60, w, h))
            down(1, pianoKeyCenterOffset(48, 72, 64, w, h))
            down(2, pianoKeyCenterOffset(48, 72, 67, w, h))
            up(0)
            up(1)
            up(2)
        }

        rule.runOnIdle {
            assertEquals(setOf(60, 64, 67), peakChord)
            assertEquals(setOf(60, 64, 67), downs.toSet())
            assertEquals(setOf(60, 64, 67), ups.toSet())
            assertTrue(held.isEmpty())
        }
    }

    @Test
    fun semanticsExposeKeyboardState() {
        val sounding = setOf(60, 64)
        val marks = mapOf(60 to Color.Green, 67 to Color.Red)
        val glyphs = mapOf(60 to "1", 64 to "3", 67 to "5")

        rule.setContent {
            PianoKeyboard(
                low = 48,
                high = 72,
                sounding = sounding,
                onDown = {},
                onUp = {},
                marks = marks,
                glyphs = glyphs,
                modifier = Modifier.size(width = 600.dp, height = 180.dp),
            )
        }

        val config = rule.onNodeWithTag(TestTags.KEYBOARD).fetchSemanticsNode().config
        assertEquals(48..72, config[KeyboardRangeKey])
        assertEquals(sounding, config[KeyboardSoundingKey])
        assertEquals(marks.keys, config[KeyboardMarkedKey])
        assertEquals(glyphs, config[KeyboardGlyphsKey])
    }
}
