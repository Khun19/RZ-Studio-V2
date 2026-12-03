package com.example.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioAnalysisEngineTest {

    @Test
    fun analysisReportsSilenceWithoutNaN() {
        val result = AudioAnalysisEngine.analyze(ShortArray(4_800), 48_000)
        assertEquals(-120.0, result.rmsDbfs, 0.0)
        assertEquals(-120.0, result.peakDbfs, 0.0)
        assertEquals(1.0, result.nearSilenceRatio, 0.0)
        assertEquals(0.0, result.clippedSampleRatio, 0.0)
        assertTrue(result.rmsDbfs.isFinite())
    }

    @Test
    fun analysisMeasuresPeakRmsDurationAndDcOffset() {
        val samples = ShortArray(4_800) { 1_000 }
        samples[0] = 16_384
        val result = AudioAnalysisEngine.analyze(samples, 48_000)
        assertEquals(16_384, result.peakAmplitude)
        assertEquals(100L, result.durationMs)
        assertEquals(4_800L, result.sampleCount)
        assertEquals(4_800L, result.frameCount)
        assertTrue(result.peakDbfs < 0.0)
        assertTrue(result.rmsDbfs < result.peakDbfs)
        assertTrue(result.dcOffset > 0.0)
    }

    @Test
    fun analysisCountsClippingAndStereoFrames() {
        val samples = shortArrayOf(32_767, -32_768, 0, 0)
        val result = AudioAnalysisEngine.analyze(samples, 48_000, channels = 2)
        assertEquals(2L, result.frameCount)
        assertEquals(32_768, result.peakAmplitude)
        assertEquals(0.5, result.clippedSampleRatio, 0.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun analysisRejectsInvalidSampleRate() {
        AudioAnalysisEngine.analyze(shortArrayOf(1, 2), 7_999)
    }

    @Test(expected = IllegalArgumentException::class)
    fun analysisRejectsMisalignedStereoSamples() {
        AudioAnalysisEngine.analyze(shortArrayOf(1, 2, 3), 44_100, channels = 2)
    }

    @Test
    fun wavInspectorFindsDataChunkAfterUnknownPaddedChunk() {
        val file = createWavWithJunkChunk()
        try {
            val info = PcmWavInspector.inspect(file)
            assertNotNull(info)
            assertEquals(44_100, info!!.sampleRateHz)
            assertEquals(1, info.channels)
            assertEquals(16, info.bitsPerSample)
            assertEquals(2L, info.frameCount)
            assertEquals(0L, info.durationMs)
            assertTrue(info.dataOffset > 44L)
        } finally {
            file.delete()
        }
    }

    @Test
    fun wavInspectorRejectsTruncatedAndNonWavFiles() {
        val file = File.createTempFile("bad-audio", ".wav")
        try {
            FileOutputStream(file).use { it.write(byteArrayOf(1, 2, 3, 4)) }
            assertNull(PcmWavInspector.inspect(file))
        } finally {
            file.delete()
        }
    }

    private fun createWavWithJunkChunk(): File {
        val file = File.createTempFile("chunked-audio", ".wav")
        val pcm = byteArrayOf(0x10, 0x00, 0x20, 0x00)
        val junk = byteArrayOf(1, 2, 3) // odd-sized chunk must include one pad byte
        val fmtSize = 16
        val riffPayloadSize = 4 + (8 + junk.size + 1) + (8 + fmtSize) + (8 + pcm.size)
        val buffer = ByteBuffer.allocate(8 + riffPayloadSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(riffPayloadSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("JUNK".toByteArray(Charsets.US_ASCII))
        buffer.putInt(junk.size)
        buffer.put(junk)
        buffer.put(0)
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(fmtSize)
        buffer.putShort(1)
        buffer.putShort(1)
        buffer.putInt(44_100)
        buffer.putInt(88_200)
        buffer.putShort(2)
        buffer.putShort(16)
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(pcm.size)
        buffer.put(pcm)
        FileOutputStream(file).use { it.write(buffer.array()) }
        return file
    }
}
