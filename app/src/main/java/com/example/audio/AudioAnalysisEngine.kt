package com.example.audio

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Measurable PCM statistics used by the automatic mix planner.
 *
 * Samples are signed 16-bit PCM values. For interleaved stereo, pass channels = 2.
 * This class is pure Kotlin and intentionally has no Android/UI dependencies.
 */
data class AudioAnalysisResult(
    val sampleRateHz: Int,
    val channels: Int,
    val sampleCount: Long,
    val frameCount: Long,
    val durationMs: Long,
    val peakAmplitude: Int,
    val peakDbfs: Double,
    val rmsDbfs: Double,
    val dcOffset: Double,
    val clippedSampleRatio: Double,
    val nearSilenceRatio: Double
)

object AudioAnalysisEngine {
    private const val FULL_SCALE = 32768.0
    private const val CLIP_THRESHOLD = 32760
    private const val NEAR_SILENCE_THRESHOLD = 128
    private const val DB_FLOOR = -120.0

    fun analyze(
        samples: ShortArray,
        sampleRateHz: Int,
        channels: Int = 1
    ): AudioAnalysisResult {
        require(sampleRateHz in 8_000..96_000) { "Unsupported PCM sample rate." }
        require(channels in 1..2) { "Only mono and stereo PCM are supported." }
        require(samples.isNotEmpty()) { "PCM input is empty." }
        require(samples.size % channels == 0) { "PCM sample count is not frame-aligned." }

        var peak = 0
        var clipped = 0L
        var nearSilence = 0L
        var sum = 0.0
        var sumSquares = 0.0

        for (sample in samples) {
            val value = sample.toInt()
            val magnitude = abs(value)
            if (magnitude > peak) peak = magnitude
            if (magnitude >= CLIP_THRESHOLD) clipped++
            if (magnitude <= NEAR_SILENCE_THRESHOLD) nearSilence++
            sum += value
            sumSquares += value.toDouble() * value.toDouble()
        }

        val count = samples.size.toLong()
        val rms = sqrt(sumSquares / count)
        val peakDb = toDbfs(peak.toDouble())
        val rmsDb = toDbfs(rms)

        return AudioAnalysisResult(
            sampleRateHz = sampleRateHz,
            channels = channels,
            sampleCount = count,
            frameCount = count / channels,
            durationMs = ((count / channels) * 1_000L) / sampleRateHz,
            peakAmplitude = peak,
            peakDbfs = peakDb,
            rmsDbfs = rmsDb,
            dcOffset = (sum / count) / FULL_SCALE,
            clippedSampleRatio = clipped.toDouble() / count,
            nearSilenceRatio = nearSilence.toDouble() / count
        )
    }

    private fun toDbfs(amplitude: Double): Double =
        if (amplitude <= 0.0) DB_FLOOR else (20.0 * log10(amplitude / FULL_SCALE)).coerceAtLeast(DB_FLOOR)
}

/** Metadata for a validated little-endian RIFF/WAVE PCM16 file. */
data class PcmWavInfo(
    val sampleRateHz: Int,
    val channels: Int,
    val bitsPerSample: Int,
    val dataOffset: Long,
    val dataSizeBytes: Long,
    val frameCount: Long,
    val durationMs: Long
)

/**
 * Inspects RIFF chunks instead of assuming the PCM payload always starts at byte 44.
 * Supports integer PCM16 mono/stereo only; compressed, float, and >16-bit WAV are rejected.
 */
object PcmWavInspector {
    fun inspect(file: File): PcmWavInfo? = runCatching {
        require(file.isFile && file.length() >= 12L) { "WAV file is missing or too small." }
        RandomAccessFile(file, "r").use { input ->
            require(readFourCc(input) == "RIFF") { "Missing RIFF signature." }
            val riffSize = readUnsignedIntLe(input)
            require(readFourCc(input) == "WAVE") { "Missing WAVE signature." }
            val riffEnd = 8L + riffSize
            require(riffEnd in 12L..file.length()) { "Invalid RIFF size." }

            var sampleRate = 0
            var channels = 0
            var bitsPerSample = 0
            var blockAlign = 0
            var dataOffset = -1L
            var dataSize = -1L

            while (input.filePointer + 8L <= riffEnd) {
                val chunkId = readFourCc(input)
                val chunkSize = readUnsignedIntLe(input)
                val chunkStart = input.filePointer
                val chunkEnd = chunkStart + chunkSize
                val paddedEnd = chunkEnd + (chunkSize and 1L)
                require(chunkEnd >= chunkStart && paddedEnd <= riffEnd) { "WAV chunk exceeds RIFF boundary." }

                when (chunkId) {
                    "fmt " -> {
                        require(chunkSize >= 16L) { "WAV fmt chunk is too short." }
                        val formatCode = readUnsignedShortLe(input)
                        channels = readUnsignedShortLe(input)
                        sampleRate = readUnsignedIntLe(input).toInt()
                        readUnsignedIntLe(input) // byte rate
                        blockAlign = readUnsignedShortLe(input)
                        bitsPerSample = readUnsignedShortLe(input)
                        require(formatCode == 1) { "Only uncompressed PCM WAV is supported." }
                    }
                    "data" -> {
                        dataOffset = chunkStart
                        dataSize = chunkSize
                    }
                }
                input.seek(paddedEnd)
            }

            require(sampleRate in 8_000..96_000) { "Unsupported WAV sample rate." }
            require(channels in 1..2) { "Only mono and stereo WAV are supported." }
            require(bitsPerSample == 16) { "Only PCM16 WAV is supported." }
            require(blockAlign == channels * 2) { "Invalid PCM block alignment." }
            require(dataOffset >= 0L && dataSize > 0L) { "WAV data chunk is missing or empty." }
            require(dataSize % blockAlign == 0L) { "WAV data is not frame-aligned." }

            val frames = dataSize / blockAlign
            PcmWavInfo(
                sampleRateHz = sampleRate,
                channels = channels,
                bitsPerSample = bitsPerSample,
                dataOffset = dataOffset,
                dataSizeBytes = dataSize,
                frameCount = frames,
                durationMs = frames * 1_000L / sampleRate
            )
        }
    }.getOrNull()

    private fun readFourCc(input: RandomAccessFile): String {
        val bytes = ByteArray(4)
        input.readFully(bytes)
        return String(bytes, Charsets.US_ASCII)
    }

    private fun readUnsignedShortLe(input: RandomAccessFile): Int {
        val a = input.read()
        val b = input.read()
        require(a >= 0 && b >= 0) { "Unexpected end of WAV file." }
        return a or (b shl 8)
    }

    private fun readUnsignedIntLe(input: RandomAccessFile): Long {
        val a = input.read()
        val b = input.read()
        val c = input.read()
        val d = input.read()
        require(a >= 0 && b >= 0 && c >= 0 && d >= 0) { "Unexpected end of WAV file." }
        return (a.toLong()) or (b.toLong() shl 8) or
            (c.toLong() shl 16) or (d.toLong() shl 24)
    }
}
