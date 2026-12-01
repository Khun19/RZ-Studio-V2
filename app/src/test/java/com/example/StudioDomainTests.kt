package com.example

import com.example.audio.AudioSourceHardwareInfo
import com.example.lyrics.MyanmarSyllableSegmenter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioDomainTests {

    @Test
    fun myanmarSyllableSegmenter_preservesStackedConsonantsAndDiacritics() {
        val line = "မင်္ဂလာပါ ရန်ကုန်ညချမ်း"
        val syllables = MyanmarSyllableSegmenter.segmentSyllables(line)
        // Must never leave a lone virama or vowel mark orphaned
        assertTrue(syllables.isNotEmpty())
        assertFalse(syllables.any { it.length == 1 && it[0] in '\u102B'..'\u103E' })
        val wrapped = MyanmarSyllableSegmenter.wrapTextSyllableSafe(line, maxCharsPerLine = 12)
        assertTrue(wrapped.contains("\n"))
    }

    @Test
    fun honestQualityRule_locks24Bit48kWhenSourceOrCaptureIsStandard() {
        val standardSource = AudioSourceHardwareInfo(
            sourceSampleRateHz = 44100,
            sourceBitDepth = 16,
            recordingSampleRateHz = 48000,
            recordingBitDepth = 24
        )
        assertFalse(standardSource.supportsGenuine24Bit48kStudio)

        val genuinePro = AudioSourceHardwareInfo(
            sourceSampleRateHz = 48000,
            sourceBitDepth = 24,
            recordingSampleRateHz = 48000,
            recordingBitDepth = 24
        )
        assertTrue(genuinePro.supportsGenuine24Bit48kStudio)
        assertEquals(48000, genuinePro.sourceSampleRateHz)
    }
}
