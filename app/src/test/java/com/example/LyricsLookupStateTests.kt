package com.example

import com.example.lyrics.LyricsLookupPhase
import com.example.lyrics.LyricsLookupState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsLookupStateTests {
    @Test
    fun defaultStateIsIdle() {
        assertEquals(LyricsLookupPhase.IDLE, LyricsLookupState().phase)
    }

    @Test
    fun syncedAndUnsyncedResultsAreExplicitlyDifferent() {
        val synced = LyricsLookupState(
            phase = LyricsLookupPhase.FOUND_SYNCED,
            matchedTitle = "Track",
            provider = "LRCLIB"
        )
        val unsynced = LyricsLookupState(
            phase = LyricsLookupPhase.FOUND_UNSYNCED,
            matchedTitle = "Track",
            provider = "LRCLIB"
        )

        assertTrue(synced.phase == LyricsLookupPhase.FOUND_SYNCED)
        assertFalse(unsynced.phase == LyricsLookupPhase.FOUND_SYNCED)
    }

    @Test
    fun noMatchAndErrorAreDistinctStates() {
        val noMatch = LyricsLookupState(phase = LyricsLookupPhase.NOT_FOUND)
        val error = LyricsLookupState(phase = LyricsLookupPhase.ERROR)

        assertFalse(noMatch.phase == error.phase)
    }
}
