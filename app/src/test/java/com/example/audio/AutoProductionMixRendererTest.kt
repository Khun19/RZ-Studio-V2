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

    @Test fun wavAdapterWritesReadablePcm16AndRoundTripsSamples() {
        val file = java.io.File.createTempFile("auto-produce", ".wav")
        val source = ShortArray(2_400) { index -> (index % 200 - 100).toShort() }
        try {
            AutoProductionWavFiles.writeMono(file, source, 24_000)
            val info = PcmWavInspector.inspect(file)
            assertTrue(info != null)
            assertEquals(24_000, info!!.sampleRateHz)
            assertEquals(1, info.channels)
            assertEquals(16, info.bitsPerSample)
            val decoded = AutoProductionWavFiles.readMono(file)
            assertTrue(decoded != null)
            assertEquals(24_000, decoded!!.second)
            assertTrue(source.contentEquals(decoded.first))
        } finally {
            file.delete()
        }
    }

    @Test fun fileRendererResamplesBackingToVocalRateAndWritesOutput() {
        val vocalFile = java.io.File.createTempFile("vocal-source", ".wav")
        val backingFile = java.io.File.createTempFile("backing-source", ".wav")
        val outputFile = java.io.File.createTempFile("auto-mix", ".wav")
        val vocal = sine(48_000, 220.0, 4_800, 4_000)
        val backing = sine(24_000, 440.0, 2_400, 8_000)
        try {
            AutoProductionWavFiles.writeMono(vocalFile, vocal, 48_000)
            AutoProductionWavFiles.writeMono(backingFile, backing, 24_000)
            val result = AutoProductionMixRenderer.renderWavFiles(vocalFile, backingFile, outputFile)
            assertTrue(result != null)
            val info = PcmWavInspector.inspect(outputFile)
            assertTrue(info != null)
            assertEquals(48_000, info!!.sampleRateHz)
            assertEquals(1, info.channels)
            assertEquals(vocal.size.toLong(), info.frameCount)
        } finally {
            vocalFile.delete()
            backingFile.delete()
            outputFile.delete()
        }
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
