package com.example.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class PcmSessionTimelineTest {
    @Test
    fun convertsWholeSecondsToFrames() {
        val timeline = PcmSessionTimeline(sampleRateHz = 48_000, sessionStartNanos = 10_000_000_000L)

        assertEquals(48_000L, timeline.framesAt(11_000_000_000L))
        assertEquals(96_000L, timeline.framesAt(12_000_000_000L))
    }

    @Test
    fun convertsFractionalSecondsWithoutFloatingPointDrift() {
        val timeline = PcmSessionTimeline(sampleRateHz = 48_000, sessionStartNanos = 0L)

        assertEquals(24_000L, timeline.framesAt(500_000_000L))
        assertEquals(12_000L, timeline.framesAt(250_000_000L))
        assertEquals(47_999L, timeline.framesAt(999_999_999L))
    }

    @Test
    fun timestampsBeforeSessionOriginClampToZero() {
        val timeline = PcmSessionTimeline(sampleRateHz = 44_100, sessionStartNanos = 5_000_000_000L)

        assertEquals(0L, timeline.framesAt(4_000_000_000L))
        assertEquals(0L, timeline.framesAt(5_000_000_000L))
    }

    @Test
    fun appliesMeasuredTrackStartOffset() {
        val timeline = PcmSessionTimeline(sampleRateHz = 48_000, sessionStartNanos = 0L)

        assertEquals(0L, timeline.trackFrameAt(500_000_000L, 24_000L))
        assertEquals(24_000L, timeline.trackFrameAt(1_000_000_000L, 24_000L))
        assertEquals(0L, timeline.trackFrameAt(1_000_000_000L, 60_000L))
        assertEquals(0L, timeline.trackFrameAt(1_000_000_000L, Long.MAX_VALUE))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidSampleRate() {
        PcmSessionTimeline(sampleRateHz = 0, sessionStartNanos = 0L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeTrackOffset() {
        PcmSessionTimeline(sampleRateHz = 48_000, sessionStartNanos = 0L)
            .trackFrameAt(1_000_000_000L, -1L)
    }
}
