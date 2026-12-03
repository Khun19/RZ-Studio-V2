package com.example

import com.example.lyrics.LrclibLyricsProvider
import com.example.lyrics.LyricsSearchRequest
import com.example.lyrics.LyricsSearchResult
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class LrclibLyricsProviderTests {
    private val provider = LrclibLyricsProvider()

    @Test
    fun exactTitleAndArtistMatchGetsHighConfidenceScore() {
        val candidate = LyricsSearchResult(
            title = "Sample Song",
            artist = "Sample Artist",
            durationSeconds = 180,
            syncedLyrics = "[00:01.00]Hello",
            plainLyrics = null
        )
        val score = provider.scoreCandidate(
            candidate,
            LyricsSearchRequest("Sample Song", "Sample Artist", 181)
        )
        assertTrue(score >= 90)
    }

    @Test
    fun unrelatedTitleIsRejectedByMatchScore() {
        val candidate = LyricsSearchResult(
            title = "Completely Different Track",
            artist = "Another Artist",
            durationSeconds = 240,
            syncedLyrics = "[00:01.00]Hello",
            plainLyrics = null
        )
        val score = provider.scoreCandidate(candidate, LyricsSearchRequest("Sample Song"))
        assertFalse(score >= 60)
    }

    @Test
    fun durationMismatchReducesCandidateScore() {
        val candidate = LyricsSearchResult(
            title = "Sample Song",
            artist = "Sample Artist",
            durationSeconds = 260,
            syncedLyrics = "[00:01.00]Hello",
            plainLyrics = null
        )
        val score = provider.scoreCandidate(
            candidate,
            LyricsSearchRequest("Sample Song", "Sample Artist", 180)
        )
        assertTrue(score < 90)
    }

    @Test
    fun rejectsDifferentRecordingWhenDurationDiffersByMoreThanTwentyPercent() {
        val candidate = LyricsSearchResult(
            title = "Sample Song",
            artist = "Sample Artist",
            durationSeconds = 240,
            syncedLyrics = "[00:01.00]Hello",
            plainLyrics = null
        )
        val score = provider.scoreCandidate(
            candidate,
            LyricsSearchRequest("Sample Song", "Sample Artist", 180)
        )
        assertTrue(score < 60)
    }
}
