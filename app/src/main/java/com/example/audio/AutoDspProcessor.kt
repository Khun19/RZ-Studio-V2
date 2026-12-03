package com.example.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Bounded, deterministic offline DSP primitives for PCM16 interleaved audio.
 *
 * This is a first production-processing layer, not a complete AI mix/mastering engine.
 * It deliberately does not perform loudness normalization or automatic source balancing.
 */
data class AutoDspSettings(
    val highPassHz: Double = 75.0,
    val eqFrequencyHz: Double = 3_200.0,
    val eqGainDb: Double = 1.5,
    val eqQ: Double = 0.8,
    val compressorThresholdDbfs: Double = -18.0,
    val compressorRatio: Double = 2.5,
    val compressorAttackMs: Double = 10.0,
    val compressorReleaseMs: Double = 120.0,
    val limiterCeilingDbfs: Double = -1.0
) {
    fun validate(sampleRateHz: Int) {
        require(sampleRateHz in 8_000..96_000) { "Unsupported PCM sample rate." }
        require(highPassHz in 20.0..(sampleRateHz * 0.45)) { "High-pass frequency is out of range." }
        require(eqFrequencyHz in 20.0..(sampleRateHz * 0.45)) { "EQ frequency is out of range." }
        require(eqGainDb in -12.0..12.0) { "EQ gain must be between -12 and +12 dB." }
        require(eqQ in 0.3..4.0) { "EQ Q must be between 0.3 and 4.0." }
        require(compressorThresholdDbfs in -48.0..-3.0) { "Compressor threshold is out of range." }
        require(compressorRatio in 1.0..8.0) { "Compressor ratio is out of range." }
        require(compressorAttackMs in 1.0..100.0) { "Compressor attack is out of range." }
        require(compressorReleaseMs in 10.0..1_000.0) { "Compressor release is out of range." }
        require(limiterCeilingDbfs in -6.0..-0.1) { "Limiter ceiling is out of range." }
    }
}

data class DspProcessResult(
    val samples: ShortArray,
    val inputPeak: Int,
    val outputPeak: Int,
    val limiterCeilingAmplitude: Int
)

object AutoDspProcessor {
    private const val FULL_SCALE = 32768.0

    fun process(
        input: ShortArray,
        sampleRateHz: Int,
        channels: Int = 1,
        settings: AutoDspSettings = AutoDspSettings()
    ): DspProcessResult {
        require(input.isNotEmpty()) { "PCM input is empty." }
        require(channels in 1..2) { "Only mono and stereo PCM are supported." }
        require(input.size % channels == 0) { "PCM sample count is not frame-aligned." }
        settings.validate(sampleRateHz)

        val highPass = Biquad.highPass(sampleRateHz, settings.highPassHz)
        val eq = Biquad.peaking(
            sampleRateHz,
            settings.eqFrequencyHz,
            settings.eqQ,
            settings.eqGainDb
        )
        val highPassState = Array(channels) { Biquad.State() }
        val eqState = Array(channels) { Biquad.State() }

        val attackCoefficient = exp(-1.0 / (sampleRateHz * settings.compressorAttackMs / 1_000.0))
        val releaseCoefficient = exp(-1.0 / (sampleRateHz * settings.compressorReleaseMs / 1_000.0))
        val threshold = 10.0.pow(settings.compressorThresholdDbfs / 20.0)
        val ceiling = 10.0.pow(settings.limiterCeilingDbfs / 20.0)
        val ceilingAmplitude = (ceiling * FULL_SCALE).toInt().coerceIn(1, 32767)
        val envelope = DoubleArray(channels)
        val output = ShortArray(input.size)
        var inputPeak = 0
        var outputPeak = 0

        for (index in input.indices) {
            val channel = index % channels
            val dry = input[index].toInt() / FULL_SCALE
            inputPeak = maxOf(inputPeak, abs(input[index].toInt()))

            var processed = highPass.process(dry, highPassState[channel])
            processed = eq.process(processed, eqState[channel])

            val magnitude = abs(processed)
            val coefficient = if (magnitude > envelope[channel]) attackCoefficient else releaseCoefficient
            envelope[channel] = coefficient * envelope[channel] + (1.0 - coefficient) * magnitude

            var compressed = processed
            if (envelope[channel] > threshold && settings.compressorRatio > 1.0) {
                val targetEnvelope = threshold * (envelope[channel] / threshold)
                    .pow(1.0 / settings.compressorRatio)
                val gain = (targetEnvelope / envelope[channel]).coerceIn(0.0, 1.0)
                compressed *= gain
            }

            // Hard peak protection is intentionally the final stage: no sample can exceed ceiling.
            val limited = compressed.coerceIn(-ceiling, ceiling)
            val pcm = (limited * FULL_SCALE).toInt().coerceIn(-ceilingAmplitude, ceilingAmplitude)
            output[index] = pcm.toShort()
            outputPeak = maxOf(outputPeak, abs(pcm))
        }

        return DspProcessResult(
            samples = output,
            inputPeak = inputPeak,
            outputPeak = outputPeak,
            limiterCeilingAmplitude = ceilingAmplitude
        )
    }

    private class Biquad(
        private val b0: Double,
        private val b1: Double,
        private val b2: Double,
        private val a1: Double,
        private val a2: Double
    ) {
        class State(var x1: Double = 0.0, var x2: Double = 0.0, var y1: Double = 0.0, var y2: Double = 0.0)

        fun process(input: Double, state: State): Double {
            val output = b0 * input + b1 * state.x1 + b2 * state.x2 -
                a1 * state.y1 - a2 * state.y2
            state.x2 = state.x1
            state.x1 = input
            state.y2 = state.y1
            state.y1 = output
            return if (output.isFinite()) output else 0.0
        }

        companion object {
            fun highPass(sampleRateHz: Int, frequencyHz: Double): Biquad {
                val omega = 2.0 * PI * frequencyHz / sampleRateHz
                val c = cos(omega)
                val alpha = sin(omega) / (2.0 * sqrt(0.5))
                val a0 = 1.0 + alpha
                return Biquad(
                    (1.0 + c) / (2.0 * a0),
                    -(1.0 + c) / a0,
                    (1.0 + c) / (2.0 * a0),
                    -2.0 * c / a0,
                    (1.0 - alpha) / a0
                )
            }

            fun peaking(sampleRateHz: Int, frequencyHz: Double, q: Double, gainDb: Double): Biquad {
                if (abs(gainDb) < 0.0001) return Biquad(1.0, 0.0, 0.0, 0.0, 0.0)
                val a = 10.0.pow(gainDb / 40.0)
                val omega = 2.0 * PI * frequencyHz / sampleRateHz
                val c = cos(omega)
                val alpha = sin(omega) / (2.0 * q)
                val a0 = 1.0 + alpha / a
                return Biquad(
                    (1.0 + alpha * a) / a0,
                    (-2.0 * c) / a0,
                    (1.0 - alpha * a) / a0,
                    (-2.0 * c) / a0,
                    (1.0 - alpha / a) / a0
                )
            }
        }
    }
}
