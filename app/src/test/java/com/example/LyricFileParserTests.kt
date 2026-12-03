package com.example

import com.example.lyrics.LyricFileParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricFileParserTests {
    @Test
    fun parsesLrcTimestampsAndMetadata() {
        val result = LyricFileParser.parse(
            "[ti:Demo]\n[ar:Artist]\n[offset:250]\n[00:01.20]မင်္ဂလာပါ\n[00:03.5]Hello",
            durationMs = 8_000L
        )
        assertTrue(result.isTimestamped)
        assertEquals(2, result.lines.size)
        assertEquals(1_450L, result.lines[0].startMs)
        assertEquals(3_750L, result.lines[1].startMs)
        assertEquals("မင်္ဂလာပါ", result.lines[0].text)
        assertEquals(8_000L, result.lines[1].endMs)
    }

    @Test
    fun expandsMultipleTimestampsOnOneLrcLine() {
        val result = LyricFileParser.parse("[00:01.00][00:02.00]Repeat")
        assertEquals(listOf(1_000L, 2_000L), result.lines.map { it.startMs })
        assertTrue(result.lines.all { it.text == "Repeat" })
    }

    @Test
    fun plainTextIsImportedButMarkedAsUntimed() {
        val result = LyricFileParser.parse("ပထမစာကြောင်း\nဒုတိယစာကြောင်း", durationMs = 10_000L)
        assertFalse(result.isTimestamped)
        assertEquals(listOf(0L, 5_000L), result.lines.map { it.startMs })
        assertTrue(result.warnings.isNotEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsEmptyLyrics() {
        LyricFileParser.parse("  \n ")
    }

    @Test
    fun malformedLrcSecondsAreNotAcceptedAsVerifiedTimestamps() {
        val result = LyricFileParser.parse("[00:75.00]ဒီစာသား")
        assertFalse(result.isTimestamped)
        assertEquals("ဒီစာသား", result.lines.single().text)
        assertTrue(result.warnings.isNotEmpty())
    }
}
