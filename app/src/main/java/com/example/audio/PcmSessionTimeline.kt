package com.example.audio

/**
 * Converts monotonic session timestamps to a sample-frame timeline.
 *
 * This is timing-domain math only: it does not start audio streams or prove that
 * playback and capture endpoints share the same hardware clock.
 */
internal class PcmSessionTimeline(
    val sampleRateHz: Int,
    val sessionStartNanos: Long
) {
    init {
        require(sampleRateHz > 0) { "sampleRateHz must be positive" }
    }

    /**
     * Returns the number of sample frames elapsed since the common session origin.
     * Timestamps before the origin clamp to frame zero.
     */
    fun framesAt(timestampNanos: Long): Long {
        if (timestampNanos <= sessionStartNanos) return 0L
        val elapsedNanos = Math.subtractExact(timestampNanos, sessionStartNanos)
        val wholeSeconds = elapsedNanos / NANOS_PER_SECOND
        val remainingNanos = elapsedNanos % NANOS_PER_SECOND
        val wholeFrames = Math.multiplyExact(wholeSeconds, sampleRateHz.toLong())
        val fractionalFrames = remainingNanos * sampleRateHz.toLong() / NANOS_PER_SECOND
        return Math.addExact(wholeFrames, fractionalFrames)
    }

    /** Maps a timestamp to a track-local frame after its measured start offset. */
    fun trackFrameAt(timestampNanos: Long, trackStartOffsetFrames: Long): Long {
        require(trackStartOffsetFrames >= 0L) { "trackStartOffsetFrames must not be negative" }
        val sessionFrames = framesAt(timestampNanos)
        return if (trackStartOffsetFrames >= sessionFrames) 0L else sessionFrames - trackStartOffsetFrames
    }

    companion object {
        private const val NANOS_PER_SECOND = 1_000_000_000L
    }
}
