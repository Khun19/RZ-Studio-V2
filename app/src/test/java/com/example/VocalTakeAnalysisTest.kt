package com.example

import com.example.coaching.VocalErrorReporter
import com.example.coaching.VocalTakeAnalysis
import com.example.coaching.VocalTakeAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * The on-device vocal scan must describe the take that was actually recorded:
 * measured timestamps and measured values, never fixed placeholder numbers.
 */
class VocalTakeAnalysisTest {

    private val sampleRate = 44100

    private fun tone(freqHz: Double, seconds: Double, amplitude: Double): ShortArray {
        val count = (sampleRate * seconds).toInt()
        return ShortArray(count) { i ->
            (sin(2.0 * PI * freqHz * i / sampleRate) * amplitude * 32767.0).toInt().toShort()
        }
    }

    private fun silence(seconds: Double, amplitude: Double = 0.0): ShortArray {
        val count = (sampleRate * seconds).toInt()
        return ShortArray(count) { i ->
            if (amplitude <= 0.0) 0 else {
                (sin(2.0 * PI * 90.0 * i / sampleRate) * amplitude * 32767.0).toInt().toShort()
            }
        }
    }

    @Test
    fun clippingIsReportedAtTheRealPositionInTheTake() {
        val samples = silence(1.0) + tone(440.0, 0.5, 1.0)
        val analysis = VocalTakeAnalyzer.analyze(samples, sampleRate, targetRootHz = 440f, bpm = 120)

        val clipAt = analysis.clippingAtSec
        assertNotNull("clipping should be detected in the loud section", clipAt)
        assertTrue("clip timestamp should sit in the loud section, was $clipAt", clipAt!! in 0.95f..1.1f)
        assertTrue("peak should be near full scale, was ${analysis.peakDb}", analysis.peakDb > -1f)
    }

    @Test
    fun aTakeInTuneWithTheSongRootReportsNoPitchDrift() {
        val samples = tone(440.0, 2.0, 0.5)
        val analysis = VocalTakeAnalyzer.analyze(samples, sampleRate, targetRootHz = 440f, bpm = 120)

        assertNull(analysis.pitchDriftAtSec)
        assertTrue("cents off should be small, was ${analysis.avgCentsOff}", abs(analysis.avgCentsOff) < 15f)
    }

    @Test
    fun aDetunedTakeReportsPitchDriftWithItsTimestamp() {
        val samples = tone(415.0, 2.0, 0.5)
        val analysis = VocalTakeAnalyzer.analyze(samples, sampleRate, targetRootHz = 440f, bpm = 120)

        assertNotNull(analysis.pitchDriftAtSec)
        assertTrue("expected a flat reading, was ${analysis.avgCentsOff}", analysis.avgCentsOff < -40f)
    }

    @Test
    fun roomFloorBeforeTheFirstPhraseIsReportedAsBreathNoise() {
        val samples = silence(1.0, amplitude = 0.006) + tone(440.0, 0.5, 0.5)
        val analysis = VocalTakeAnalyzer.analyze(samples, sampleRate, targetRootHz = 440f, bpm = 120)

        val breathAt = analysis.breathNoiseAtSec
        assertNotNull("noise floor before the phrase should be detected", breathAt)
        assertTrue("breath timestamp should mark the phrase onset, was $breathAt", breathAt!! in 0.95f..1.1f)
    }

    @Test
    fun aRecordedWavFileIsMeasuredFromItsOwnPcm() {
        val file = java.io.File.createTempFile("take", ".wav").apply { deleteOnExit() }
        val samples = silence(0.5) + tone(440.0, 1.5, 0.5)
        java.io.DataOutputStream(java.io.BufferedOutputStream(file.outputStream())).use { out ->
            val dataBytes = samples.size.toLong() * 2
            out.writeBytes("RIFF")
            out.write(intLe((36 + dataBytes).toInt()))
            out.writeBytes("WAVEfmt ")
            out.write(intLe(16))
            out.write(shortLe(1))
            out.write(shortLe(1))
            out.write(intLe(sampleRate))
            out.write(intLe(sampleRate * 2))
            out.write(shortLe(2))
            out.write(shortLe(16))
            out.writeBytes("data")
            out.write(intLe(dataBytes.toInt()))
            for (s in samples) out.write(shortLe(s.toInt()))
        }

        val analysis = VocalTakeAnalyzer.analyzeWav(file, targetRootHz = 440f, bpm = 120)

        assertNotNull(analysis)
        assertEquals(2, analysis!!.durationSec)
        assertTrue("peak should reflect the take, was ${analysis.peakDb}", analysis.peakDb > -12f)
        assertNull(analysis.clippingAtSec)
    }

    private fun intLe(value: Int): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte(),
        ((value ushr 16) and 0xFF).toByte(),
        ((value ushr 24) and 0xFF).toByte()
    )

    private fun shortLe(value: Int): ByteArray = byteArrayOf(
        (value and 0xFF).toByte(),
        ((value ushr 8) and 0xFF).toByte()
    )

    @Test
    fun analysisWithoutProblemsProducesNoIssues() {
        val analysis = VocalTakeAnalysis(
            durationSec = 42,
            peakDb = -6f,
            avgCentsOff = 0f,
            timingDriftMs = 0,
            onsetSec = 1.0f,
            pitchDriftAtSec = null,
            clippingAtSec = null,
            breathNoiseAtSec = null
        )
        val (summary, issues) = VocalErrorReporter.build(analysis, isBurmeseUi = false)

        assertTrue(issues.isEmpty())
        assertTrue(summary.contains("no correctable issues"))
    }

    @Test
    fun issuesCarryTheMeasuredTimestampsInsteadOfPlaceholders() {
        val analysis = VocalTakeAnalysis(
            durationSec = 42,
            peakDb = -0.4f,
            avgCentsOff = -52f,
            timingDriftMs = -140,
            onsetSec = 3.25f,
            pitchDriftAtSec = 12.3f,
            clippingAtSec = 27.8f,
            breathNoiseAtSec = null
        )
        val (_, issues) = VocalErrorReporter.build(analysis, isBurmeseUi = false)

        assertEquals(3, issues.size)
        val clip = issues.first { it.type.name == "CLIPPING_PEAK" }
        assertEquals(27.8f, clip.timestampSec, 0.001f)
        val pitch = issues.first { it.type.name == "PITCH_DRIFT" }
        assertEquals(12.3f, pitch.timestampSec, 0.001f)
        val timing = issues.first { it.type.name == "TIMING_LAG" }
        assertEquals(3.25f, timing.timestampSec, 0.001f)
    }
}
