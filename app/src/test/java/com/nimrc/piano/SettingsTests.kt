package com.nimrc.piano

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsTests {
    private class Mem {
        val strings = mutableMapOf<String, String>()
        val bools = mutableMapOf<String, Boolean>()
        val ints = mutableMapOf<String, Int>()
        val floats = mutableMapOf<String, Float>()

        fun load() = SettingsPrefs.load(
            string = { strings[it] },
            bool = { k, d -> bools[k] ?: d },
            int = { k, d -> ints[k] ?: d },
            float = { k, d -> floats[k] ?: d },
            has = { strings.containsKey(it) || bools.containsKey(it) || ints.containsKey(it) || floats.containsKey(it) },
        )
    }

    @Test
    fun teacherTogglesDefaultOffAndIgnoreOldKeys() {
        val m = Mem()
        m.bools["showTeacher"] = true
        m.bools["teacherMuted"] = false
        m.ints["teacherVolume"] = 55
        val s = m.load()
        assertFalse(s.teacherShown)
        assertFalse(s.teacherSound)
        assertEquals(55, s.teacherVolume)
        assertEquals(0f, s.mix.teacher)
    }

    @Test
    fun newTeacherKeysRoundTripAndKeepVolume() {
        val m = Mem()
        m.bools["teacherShown"] = true
        m.bools["teacherSound"] = true
        m.ints["teacherVolume"] = 40
        val s = m.load()
        assertTrue(s.teacherShown)
        assertTrue(s.teacherSound)
        assertEquals(40, s.teacherVolume)
        assertEquals(0.4f, s.mix.teacher, 1e-6f)
        m.bools["teacherSound"] = false
        val again = m.load()
        assertEquals(0f, again.mix.teacher)
        assertEquals(40, again.teacherVolume)
    }

    @Test
    fun holdFullBeatsDefaultsOnAndIgnoresTheOldKey() {
        val m = Mem()
        m.bools["checkDuration"] = false
        assertTrue(m.load().checkDuration)
        m.bools["holdFullBeats"] = false
        assertFalse(m.load().checkDuration)
    }
}
