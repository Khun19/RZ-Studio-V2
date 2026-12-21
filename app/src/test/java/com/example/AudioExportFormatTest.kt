package com.example

import com.example.library.ExportAudioFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Only formats the platform can genuinely encode may be offered for export.
 * Android ships no MP3 encoder, so a .mp3 file could only ever hold PCM data.
 */
class AudioExportFormatTest {

    @Test
    fun noExportFormatAdvertisesAnEncoderThePlatformDoesNotHave() {
        val names = ExportAudioFormat.entries.map { it.name }
        assertEquals(listOf("WAV", "AAC"), names)
        assertTrue(ExportAudioFormat.entries.none { it.ext == "mp3" })
        assertTrue(ExportAudioFormat.entries.none { it.mime == "audio/mpeg" })
    }

    @Test
    fun everyFormatHasADistinctExtensionAndMimeType() {
        val extensions = ExportAudioFormat.entries.map { it.ext }
        assertEquals(extensions.size, extensions.toSet().size)
        assertTrue(ExportAudioFormat.entries.all { it.mime.isNotBlank() })
        assertEquals("wav", ExportAudioFormat.WAV.ext)
        assertEquals("m4a", ExportAudioFormat.AAC.ext)
    }
}
