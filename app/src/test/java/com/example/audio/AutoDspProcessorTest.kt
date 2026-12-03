package com.example.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class AutoDspProcessorTest {

    @Test
    fun outputHasSameLengthAndDoesNotMutateInput() {
        val input = ShortArray(4_800) { if (it % 2 == 0) 2_000 else -2_000 }
        val original = input.copyOf()
        val result = AutoDspProcessor.process(input, 48_000)
        assertEquals(input.size, result.samples.size)
        assertTrue(input.contentEquals(original))
        assertTrue(result.samples.any { it.toInt() != 0 })
    }

    @Test
    fun limiterKeepsEverySampleBelowConfiguredCeiling() {
        val input = ShortArray(4_800) { if (it % 2 == 0) 32_767 else -32_768 }
        val result = AutoDspProcessor.process(
            input,
            48_000,
            settings = AutoDspSettings(
                highPassHz = 20.0,
                eqGainDb = 0.0,
                compressorThresholdDbfs = -3.0,
                compressorRatio = 1.0,
                limiterCeilingDbfs = -6.0
            )
        )
        assertTrue(result.outputPeak <= result.limiterCeilingAmplitude)
        assertTrue(result.outputPeak < result.inputPeak)
    }

    @Test
    fun highPassReducesLowFrequencyEnergy() {
        val input = sine(48_000, 100.0, 48_000)
        val result = AutoDspProcessor.process(
            input,
            48_000,
            settings = AutoDspSettings(
                highPassHz = 180.0,
                eqGainDb = 0.0,
                compressorThresholdDbfs = -3.0,
                compressorRatio = 1.0,
                limiterCeilingDbfs = -0.1
            )
        )
        assertTrue(rms(result.samples) < rms(input) * 0.5)
    }

    @Test
    fun eqChangesSignalWhenGainIsEnabled() {
        val input = sine(48_000, 3_200.0, 48_000)
        val flat = AutoDspProcessor.process(
            input, 48_000,
            settings = AutoDspSettings(
                highPassHz = 20.0, eqGainDb = 0.0,
                compressorThresholdDbfs = -3.0, compressorRatio = 1.0,
                limiterCeilingDbfs = -0.1
            )
        )
        val boosted = AutoDspProcessor.process(
            input, 48_000,
            settings = AutoDspSettings(
                highPassHz = 20.0, eqFrequencyHz = 3_200.0, eqGainDb = 6.0,
                compressorThresholdDbfs = -3.0, compressorRatio = 1.0,
                limiterCeilingDbfs = -0.1
            )
        )
        assertNotEquals(rms(flat.samples), rms(boosted.samples), 0.001)
    }

    @Test
    fun stereoChannelsAreProcessedIndependentlyAndFrameCountPreserved() {
        val input = ShortArray(4_800) { index -> if (index % 2 == 0) 1_000 else -1_000 }
        val result = AutoDspProcessor.process(input, 48_000, channels = 2)
        assertEquals(input.size, result.samples.size)
        assertEquals(input.size / 2, result.samples.size / 2)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsafeEqGain() {
        AutoDspProcessor.process(
            shortArrayOf(1, 2), 48_000,
            settings = AutoDspSettings(eqGainDb = 18.0)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnalignedStereoInput() {
        AutoDspProcessor.process(shortArrayOf(1, 2, 3), 48_000, channels = 2)
    }

    private fun sine(sampleRate: Int, frequency: Double, count: Int): ShortArray =
        ShortArray(count) { index ->
            (sin(2.0 * PI * frequency * index / sampleRate) * 12_000.0).toInt().toShort()
        }

    private fun rms(samples: ShortArray): Double {
        val sum = samples.sumOf { it.toDouble() * it.toDouble() }
        return sqrt(sum / samples.size)
    }
}
