package com.example.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AutoProductionMixRendererTest {
    @Test fun derivesGainFromMeasuredRmsAndKeepsSourcesSeparate() {
        val vocal = sine(48_000, 220.0, 4_800, 5_000)
        val backing = sine(48_000, 440.0, 4_800, 12_000)
        val vocalBefore = vocal.copyOf()
        val backingBefore = backing.copyOf()
        val result = AutoProductionMixRenderer.render(
            vocal, backing, 48_000, reverbAmount = 0.0, deEsserAmount = 0.0
        )
        assertTrue(result.gainPlan.vocalGain > result.gainPlan.backingGain)
        assertTrue(vocal.contentEquals(vocalBefore))
        assertTrue(backing.contentEquals(backingBefore))
        assertEquals(4_800, result.samples.size)
        assertTrue(result.outputPeak <= 32_767)
    }

    @Test fun backingOffsetShortensBackingTailAndProducesVocalLength() {
        val vocal = ShortArray(4_800) { 2_000 }
        val backing = ShortArray(9_600) { 1_000 }
        val result = AutoProductionMixRenderer.render(vocal, backing, 48_000, backingOffsetMs = 100)
        assertEquals(4_800, result.samples.size)
    }

    @Test fun reverbChangesTailAndOutputRemainsBounded() {
        val vocal = ShortArray(4_800)
        vocal[0] = 12_000
        val backing = ShortArray(4_800)
        val dry = AutoProductionMixRenderer.render(vocal, backing, 48_000, reverbAmount = 0.0)
        val wet = AutoProductionMixRenderer.render(vocal, backing, 48_000, reverbAmount = 0.4)
        assertNotEquals(dry.samples.contentHashCode(), wet.samples.contentHashCode())
        assertTrue(wet.outputPeak <= 32_767)
    }

    @Test fun rejectsEmptySources() {
        try {
            AutoProductionMixRenderer.render(shortArrayOf(), shortArrayOf(1), 48_000)
            throw AssertionError("Expected empty vocal rejection")
        } catch (_: IllegalArgumentException) { }
    }

    private fun sine(rate: Int, hz: Double, size: Int, amplitude: Int) =
        ShortArray(size) { i -> (sin(2.0 * PI * hz * i / rate) * amplitude).toInt().toShort() }
}
