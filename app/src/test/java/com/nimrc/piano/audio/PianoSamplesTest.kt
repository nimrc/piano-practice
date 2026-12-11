package com.nimrc.piano.audio

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import kotlin.math.sqrt

class PianoSamplesTest {
    private val manifest = File("src/main/assets/piano/manifest.json").readText()
    private val piano = PianoSamples.parse(manifest) { ShortArray(4) to 44_100 }

    @Test
    fun bundledManifestCoversTheKeyboard() {
        assertEquals(2, piano.layers.size)
        for (layer in piano.layers) for (midi in 21..108) {
            assertEquals("key $midi", 1, layer.zones.count { midi in it.lo..it.hi })
        }
    }

    @Test
    fun noteBetweenRecordingsIsPitchShiftedFromItsZone() {
        val p = piano.pick(61, 0.1f, 44_100).single() // C#4, mapped to the C4 recording
        assertEquals(60, p.zone.root)
        assertEquals(Math.pow(2.0, 1 / 12.0), p.step, 1e-9)
    }

    @Test
    fun stepAllowsForTheOutputRate() {
        val p = piano.pick(60, 0.1f, 48_000).single()
        assertEquals(44_100 / 48_000.0, p.step, 1e-9)
    }

    @Test
    fun velocityOutsideTheLayersPlaysOneLayer() {
        assertEquals(piano.layers.first().velocity, layerOf(piano.pick(60, 0.05f, 44_100).single()), 0f)
        assertEquals(piano.layers.last().velocity, layerOf(piano.pick(60, 1f, 44_100).single()), 0f)
    }

    @Test
    fun velocityBetweenLayersCrossfadesAtEqualPower() {
        val mid = (piano.layers[0].velocity + piano.layers[1].velocity) / 2
        val parts = piano.pick(60, mid, 44_100)
        assertEquals(2, parts.size)
        assertEquals(1 / sqrt(2f), parts[0].gain, 1e-4f)
        assertEquals(1f, parts.sumOf { (it.gain * it.gain).toDouble() }.toFloat(), 1e-4f)
    }

    private fun layerOf(p: PianoSamples.Part) = piano.layers.first { p.zone in it.zones }.velocity
}
