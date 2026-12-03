package com.example.audio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class AutoGainPlan(
    val vocalGain: Double,
    val backingGain: Double,
    val vocalInputRmsDbfs: Double,
    val backingInputRmsDbfs: Double
)

data class AutoProductionResult(
    val samples: ShortArray,
    val sampleRateHz: Int,
    val gainPlan: AutoGainPlan,
    val outputPeak: Int,
    val outputRmsDbfs: Double
)

/**
 * Offline two-source production renderer. Input and output are mono PCM16 buffers.
 * The original source buffers are never modified. File decoding/encoding is handled
 * by the app adapter; this class remains deterministic and unit-testable.
 */
object AutoProductionMixRenderer {
    private const val FULL_SCALE = 32768.0
    private const val VOCAL_TARGET_DBFS = -20.0
    private const val BACKING_TARGET_DBFS = -28.0
    private const val MIN_GAIN = 0.05
    private const val MAX_GAIN = 4.0

    fun render(
        vocal: ShortArray,
        backing: ShortArray,
        sampleRateHz: Int,
        backingOffsetMs: Long = 0L,
        vocalTrimDb: Double = 0.0,
        backingTrimDb: Double = 0.0,
        settings: AutoDspSettings = AutoDspSettings(),
        deEsserAmount: Double = 0.35,
        reverbAmount: Double = 0.12
    ): AutoProductionResult {
        require(sampleRateHz in 8_000..96_000)
        require(vocal.isNotEmpty()) { "Vocal source is empty." }
        require(backing.isNotEmpty()) { "Backing source is empty." }
        require(backingOffsetMs >= 0L)
        require(vocalTrimDb in -12.0..12.0 && backingTrimDb in -18.0..6.0)
        require(deEsserAmount in 0.0..1.0 && reverbAmount in 0.0..0.5)

        val vocalAnalysis = AudioAnalysisEngine.analyze(vocal, sampleRateHz)
        val backingAnalysis = AudioAnalysisEngine.analyze(backing, sampleRateHz)
        val vocalAuto = gainToTarget(vocalAnalysis.rmsDbfs, VOCAL_TARGET_DBFS)
        val backingAuto = gainToTarget(backingAnalysis.rmsDbfs, BACKING_TARGET_DBFS)
        val vocalGain = (vocalAuto * dbToLinear(vocalTrimDb)).coerceIn(MIN_GAIN, MAX_GAIN)
        val backingGain = (backingAuto * dbToLinear(backingTrimDb)).coerceIn(MIN_GAIN, MAX_GAIN)
        val gainPlan = AutoGainPlan(vocalGain, backingGain, vocalAnalysis.rmsDbfs, backingAnalysis.rmsDbfs)

        // Apply independent DSP to each source before mix-bus summing.
        val processedVocal = AutoDspProcessor.process(vocal, sampleRateHz, settings = settings).samples
        val processedBacking = AutoDspProcessor.process(
            backing,
            sampleRateHz,
            settings = settings.copy(
                highPassHz = 35.0,
                eqGainDb = 0.0,
                compressorThresholdDbfs = -12.0,
                compressorRatio = 1.4
            )
        ).samples

        val offsetFrames = (backingOffsetMs * sampleRateHz / 1000L)
            .coerceAtMost(processedBacking.size.toLong()).toInt()
        val outputSize = maxOf(processedVocal.size, processedBacking.size - offsetFrames)
        val output = ShortArray(outputSize)
        val deEsser = DeEsser(sampleRateHz, deEsserAmount)
        val reverb = ShortRoomReverb(sampleRateHz, reverbAmount)
        val ceiling = dbToLinear(-1.0) * FULL_SCALE
        var peak = 0
        var sumSquares = 0.0

        for (i in output.indices) {
            val vocalSample = if (i < processedVocal.size) processedVocal[i].toDouble() * vocalGain else 0.0
            val backingIndex = i + offsetFrames
            val backingSample = if (backingIndex < processedBacking.size) {
                processedBacking[backingIndex].toDouble() * backingGain
            } else 0.0

            val deEssed = deEsser.process(vocalSample)
            val reverberated = reverb.process(deEssed)
            val mixed = (reverberated + backingSample).coerceIn(-ceiling, ceiling)
            val pcm = mixed.roundToInt().coerceIn(-ceiling.toInt(), ceiling.toInt())
            output[i] = pcm.toShort()
            peak = maxOf(peak, abs(pcm))
            sumSquares += pcm.toDouble() * pcm.toDouble()
        }

        val rms = sqrt(sumSquares / output.size)
        val rmsDb = if (rms <= 0.0) -120.0 else (20.0 * kotlin.math.log10(rms / FULL_SCALE)).coerceAtLeast(-120.0)
        return AutoProductionResult(output, sampleRateHz, gainPlan, peak, rmsDb)
    }


    fun renderWavFiles(
        vocalFile: File,
        backingFile: File,
        outputFile: File,
        backingOffsetMs: Long = 0L,
        vocalTrimDb: Double = 0.0,
        backingTrimDb: Double = 0.0
    ): AutoProductionResult? {
        require(vocalFile.isFile && backingFile.isFile) { "Vocal or backing WAV file is missing." }
        val estimatedWorkingBytes = (vocalFile.length() + backingFile.length()) * 4L
        val heapBudgetBytes = (Runtime.getRuntime().maxMemory() * 0.60).toLong()
        require(estimatedWorkingBytes <= heapBudgetBytes) {
            "Track is too large for the current memory budget. Use a shorter take until streaming rendering is available."
        }
        val vocal = AutoProductionWavFiles.readMono(vocalFile) ?: return null
        val backingSource = AutoProductionWavFiles.readMono(backingFile) ?: return null
        val backing = resampleLinear(backingSource.first, backingSource.second, vocal.second)
        val result = render(
            vocal = vocal.first,
            backing = backing,
            sampleRateHz = vocal.second,
            backingOffsetMs = backingOffsetMs,
            vocalTrimDb = vocalTrimDb,
            backingTrimDb = backingTrimDb
        )
        AutoProductionWavFiles.writeMono(outputFile, result.samples, result.sampleRateHz)
        return result
    }

    private fun resampleLinear(input: ShortArray, sourceRate: Int, targetRate: Int): ShortArray {
        require(sourceRate in 8_000..96_000 && targetRate in 8_000..96_000)
        if (sourceRate == targetRate) return input
        val outputSize = ((input.size.toLong() * targetRate) / sourceRate).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return ShortArray(outputSize) { index ->
            val position = index.toDouble() * sourceRate / targetRate
            val lower = position.toInt().coerceIn(0, input.lastIndex)
            val upper = (lower + 1).coerceAtMost(input.lastIndex)
            val fraction = position - lower
            (input[lower] * (1.0 - fraction) + input[upper] * fraction).roundToInt()
                .coerceIn(-32768, 32767).toShort()
        }
    }

    private fun gainToTarget(inputDbfs: Double, targetDbfs: Double): Double =
        if (inputDbfs <= -119.9) 1.0 else dbToLinear((targetDbfs - inputDbfs).coerceIn(-26.0, 12.0))

    private fun dbToLinear(db: Double): Double = 10.0.pow(db / 20.0)

    private class DeEsser(sampleRate: Int, private val amount: Double) {
        private val highPassCoefficient = kotlin.math.exp(-2.0 * Math.PI * 5_500.0.coerceAtMost(sampleRate * 0.4) / sampleRate)
        private var previousInput = 0.0
        private var previousLow = 0.0
        private var envelope = 0.0

        fun process(input: Double): Double {
            val low = (1.0 - highPassCoefficient) * input + highPassCoefficient * previousLow
            previousLow = low
            val high = input - low
            val coefficient = if (abs(high) > envelope) 0.18 else 0.015
            envelope += coefficient * (abs(high) - envelope)
            val threshold = 1_800.0
            val reduction = if (envelope > threshold) {
                (1.0 - amount * ((envelope - threshold) / 8_000.0).coerceIn(0.0, 0.65))
            } else 1.0
            previousInput = input
            return low + high * reduction
        }
    }

    private class ShortRoomReverb(sampleRate: Int, private val amount: Double) {
        private val delayA = DoubleArray((sampleRate * 0.031).roundToInt().coerceAtLeast(1))
        private val delayB = DoubleArray((sampleRate * 0.047).roundToInt().coerceAtLeast(1))
        private var indexA = 0
        private var indexB = 0

        fun process(input: Double): Double {
            val a = delayA[indexA]
            val b = delayB[indexB]
            delayA[indexA] = input + a * 0.18
            delayB[indexB] = input + b * 0.12
            indexA = (indexA + 1) % delayA.size
            indexB = (indexB + 1) % delayB.size
            return input + (a * 0.55 + b * 0.35) * amount
        }
    }
}

/** PCM16 WAV adapter used by AUTO PRODUCE. Converts mono/stereo input to mono. */
object AutoProductionWavFiles {
    fun readMono(file: File): Pair<ShortArray, Int>? = runCatching {
        val info = PcmWavInspector.inspect(file) ?: return null
        RandomAccessFile(file, "r").use { input ->
            input.seek(info.dataOffset)
            val frames = info.frameCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val samples = ShortArray(frames)
            val bytesPerFrame = info.channels * 2
            val frameBytes = ByteArray(bytesPerFrame)
            for (i in 0 until frames) {
                input.readFully(frameBytes)
                var sum = 0
                for (channel in 0 until info.channels) {
                    val lo = frameBytes[channel * 2].toInt() and 0xff
                    val hi = frameBytes[channel * 2 + 1].toInt()
                    sum += ((hi shl 8) or lo).toShort().toInt()
                }
                samples[i] = (sum / info.channels).coerceIn(-32768, 32767).toShort()
            }
            samples to info.sampleRateHz
        }
    }.getOrNull()

    fun writeMono(file: File, samples: ShortArray, sampleRateHz: Int) {
        require(sampleRateHz in 8_000..96_000)
        val dataBytes = samples.size.toLong() * 2L
        require(dataBytes <= Int.MAX_VALUE - 36L) { "WAV exceeds RIFF PCM size limit." }
        RandomAccessFile(file, "rw").use { out ->
            out.setLength(0L)
            out.write("RIFF".toByteArray(Charsets.US_ASCII))
            writeIntLe(out, (36L + dataBytes).toInt())
            out.write("WAVEfmt ".toByteArray(Charsets.US_ASCII))
            writeIntLe(out, 16)
            writeShortLe(out, 1)
            writeShortLe(out, 1)
            writeIntLe(out, sampleRateHz)
            writeIntLe(out, sampleRateHz * 2)
            writeShortLe(out, 2)
            writeShortLe(out, 16)
            out.write("data".toByteArray(Charsets.US_ASCII))
            writeIntLe(out, dataBytes.toInt())
            val buffer = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
            for (sample in samples) {
                if (buffer.remaining() < 2) {
                    out.write(buffer.array(), 0, buffer.position())
                    buffer.clear()
                }
                buffer.putShort(sample)
            }
            if (buffer.position() > 0) out.write(buffer.array(), 0, buffer.position())
        }
    }

    private fun writeIntLe(out: RandomAccessFile, value: Int) {
        out.write(value and 0xff); out.write(value ushr 8 and 0xff)
        out.write(value ushr 16 and 0xff); out.write(value ushr 24 and 0xff)
    }
    private fun writeShortLe(out: RandomAccessFile, value: Int) {
        out.write(value and 0xff); out.write(value ushr 8 and 0xff)
    }
}
