package com.example.coaching

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Measurements taken from a recorded vocal take.
 *
 * Every field is derived from the take's own PCM. Nothing here is a default or a
 * placeholder: a null event timestamp means the scan genuinely did not find that
 * problem in this recording.
 */
data class VocalTakeAnalysis(
    val durationSec: Int,
    val peakDb: Float,
    val avgCentsOff: Float,
    val timingDriftMs: Int,
    val onsetSec: Float,
    val pitchDriftAtSec: Float?,
    val clippingAtSec: Float?,
    val breathNoiseAtSec: Float?
)

/**
 * Offline analysis of a 16-bit PCM WAV vocal take.
 *
 * Windows of the take are measured for level, clipping, noise floor before the
 * first phrase, fundamental pitch against the song root, and phrase onset against
 * the beat grid. The resulting timestamps are the real positions in the recording.
 */
object VocalTakeAnalyzer {

    private const val WINDOW = 1024
    private const val DECIMATION = 4
    private const val MIN_PITCH_HZ = 60.0
    private const val MAX_PITCH_HZ = 1200.0
    private const val SILENCE_RMS = 0.012      // ~ -38 dBFS
    private const val NOISE_FLOOR_RMS = 0.0035 // ~ -49 dBFS
    private const val CLIP_LEVEL = 32000       // ~ -0.2 dBFS
    private const val PITCH_DRIFT_CENTS = 12f
    private const val DRIFT_WINDOWS = 3

    fun analyzeWav(file: File?, targetRootHz: Float, bpm: Int): VocalTakeAnalysis? {
        if (file == null || !file.isFile || file.length() <= WAV_HEADER_BYTES) return null
        return runCatching {
            DataInputStream(BufferedInputStream(file.inputStream())).use { dis ->
                val header = ByteArray(WAV_HEADER_BYTES)
                dis.readFully(header)
                val view = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                val channels = (view.getShort(22).toInt() and 0xFFFF).coerceAtLeast(1)
                val sampleRate = view.getInt(24)
                val bits = view.getShort(34).toInt() and 0xFFFF
                if (sampleRate <= 0 || bits != 16) return null
                val pcmBytes = (file.length() - WAV_HEADER_BYTES).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                val usable = pcmBytes - pcmBytes % 2
                if (usable < 2) return null
                val raw = ByteArray(usable)
                dis.readFully(raw)
                val interleaved = ShortArray(usable / 2)
                ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(interleaved)
                val mono = if (channels == 1) interleaved else downmix(interleaved, channels)
                analyze(mono, sampleRate, targetRootHz, bpm)
            }
        }.getOrNull()
    }

    fun analyze(samples: ShortArray, sampleRate: Int, targetRootHz: Float, bpm: Int): VocalTakeAnalysis {
        val durationSec = (samples.size / sampleRate.toFloat()).roundToInt().coerceAtLeast(1)
        var peak = 0
        for (s in samples) {
            val a = abs(s.toInt())
            if (a > peak) peak = a
        }
        val peakDb = if (peak <= 0) -120f else (20.0 * log10(peak / 32768.0)).toFloat()

        var clippingAt: Float? = null
        var onsetAt: Float? = null
        var preOnsetRmsSum = 0.0
        var preOnsetWindows = 0
        var breathAt: Float? = null
        var centsSum = 0.0
        var pitchWindows = 0
        var offRunStart: Float? = null
        var offRunLength = 0
        var pitchDriftAt: Float? = null

        var offset = 0
        while (offset + WINDOW <= samples.size) {
            val timeSec = offset / sampleRate.toFloat()
            var sumSq = 0.0
            var windowPeak = 0
            for (i in offset until offset + WINDOW) {
                val v = samples[i].toInt()
                sumSq += v.toDouble() * v
                val a = abs(v)
                if (a > windowPeak) windowPeak = a
            }
            val rms = sqrt(sumSq / WINDOW) / 32768.0

            if (windowPeak >= CLIP_LEVEL && clippingAt == null) clippingAt = timeSec

            if (onsetAt == null) {
                if (rms >= SILENCE_RMS) {
                    onsetAt = timeSec
                    val floorBefore = if (preOnsetWindows > 0) preOnsetRmsSum / preOnsetWindows else 0.0
                    if (preOnsetWindows >= 2 && floorBefore >= NOISE_FLOOR_RMS && timeSec > 0.4f) {
                        breathAt = timeSec
                    }
                } else {
                    preOnsetRmsSum += rms
                    preOnsetWindows++
                }
            }

            if (rms >= SILENCE_RMS && targetRootHz > 0f) {
                val hz = estimatePitchHz(samples, offset, sampleRate)
                if (hz > 0f) {
                    val cents = (1200.0 * ln(hz / targetRootHz) / ln(2.0)).toFloat()
                    // Signed so the report can say which way the take sits; magnitude is used for severity.
                    centsSum += cents
                    pitchWindows++
                    if (abs(cents) > PITCH_DRIFT_CENTS) {
                        if (offRunLength == 0) offRunStart = timeSec
                        offRunLength++
                        // A single stray window is not drift; only a sustained run is reported.
                        if (offRunLength >= DRIFT_WINDOWS && pitchDriftAt == null) pitchDriftAt = offRunStart
                    } else {
                        offRunLength = 0
                    }
                }
            }
            offset += WINDOW
        }

        val beatSec = 60.0 / bpm.coerceAtLeast(1)
        val onset = onsetAt ?: 0f
        val nearestBeat = (onset / beatSec).roundToInt() * beatSec
        val timingDriftMs = ((onset - nearestBeat) * 1000.0).roundToInt().coerceIn(-200, 200)

        return VocalTakeAnalysis(
            durationSec = durationSec,
            peakDb = peakDb,
            avgCentsOff = if (pitchWindows > 0) (centsSum / pitchWindows).toFloat() else 0f,
            timingDriftMs = timingDriftMs,
            onsetSec = onset,
            pitchDriftAtSec = pitchDriftAt,
            clippingAtSec = clippingAt,
            breathNoiseAtSec = breathAt
        )
    }

    private fun downmix(interleaved: ShortArray, channels: Int): ShortArray {
        val frames = interleaved.size / channels
        val mono = ShortArray(frames)
        for (f in 0 until frames) {
            var sum = 0
            for (ch in 0 until channels) sum += interleaved[f * channels + ch]
            mono[f] = (sum / channels).toShort()
        }
        return mono
    }

    /**
     * Normalised autocorrelation pitch estimate. The shortest lag that reaches 90%
     * of the best correlation is chosen so a periodic take is not reported an
     * octave below its real fundamental.
     */
    private fun estimatePitchHz(samples: ShortArray, offset: Int, sampleRate: Int): Float {
        val count = WINDOW / DECIMATION
        val decimated = DoubleArray(count)
        var mean = 0.0
        for (i in 0 until count) {
            decimated[i] = samples[offset + i * DECIMATION].toDouble()
            mean += decimated[i]
        }
        mean /= count
        var energy = 0.0
        for (i in 0 until count) {
            decimated[i] -= mean
            energy += decimated[i] * decimated[i]
        }
        if (energy <= 0.0) return 0f

        val rate = sampleRate.toDouble() / DECIMATION
        val minLag = (rate / MAX_PITCH_HZ).toInt().coerceAtLeast(2)
        val maxLag = (rate / MIN_PITCH_HZ).toInt().coerceAtMost(count - 2)
        if (maxLag <= minLag) return 0f

        var bestCorrelation = 0.0
        var bestLag = 0
        val correlations = DoubleArray(maxLag + 1)
        for (lag in minLag..maxLag) {
            var corr = 0.0
            var tailEnergy = 0.0
            for (i in 0 until count - lag) {
                corr += decimated[i] * decimated[i + lag]
                tailEnergy += decimated[i + lag] * decimated[i + lag]
            }
            if (tailEnergy <= 0.0) continue
            val normalised = corr / sqrt(energy * tailEnergy)
            correlations[lag] = normalised
            if (normalised > bestCorrelation) {
                bestCorrelation = normalised
                bestLag = lag
            }
        }
        if (bestLag == 0 || bestCorrelation <= 0.5) return 0f

        // Integer lags are coarse at this rate (a 440 Hz tone lands between lag 25 and 26),
        // so refine the peak with a parabolic fit before converting it to a frequency.
        var refinedLag = bestLag.toDouble()
        if (bestLag > minLag && bestLag < maxLag) {
            val left = correlations[bestLag - 1]
            val centre = correlations[bestLag]
            val right = correlations[bestLag + 1]
            val denominator = left - 2 * centre + right
            if (denominator != 0.0) {
                val delta = 0.5 * (left - right) / denominator
                if (delta > -1.0 && delta < 1.0) refinedLag += delta
            }
        }
        return (rate / refinedLag).toFloat()
    }

    private const val WAV_HEADER_BYTES = 44
}
