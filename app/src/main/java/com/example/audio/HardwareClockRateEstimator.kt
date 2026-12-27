package com.example.audio

/**
 * Estimates an endpoint's hardware frame rate from multiple CLOCK_MONOTONIC
 * timestamp observations using least-squares regression.
 *
 * A bounded instance measures a recent window; an unbounded instance measures
 * cumulative session rate. This reduces sensitivity to one timestamp pair while
 * retaining a separate cumulative check for sustained clock divergence.
 */
internal class HardwareClockRateEstimator(
    private val maxSamples: Int = 0
) {
    private data class Sample(val framePosition: Long, val timestampNanos: Long)
    private val samples = ArrayDeque<Sample>()

    init {
        require(maxSamples >= 0) { "maxSamples must not be negative" }
    }

    fun add(framePosition: Long, timestampNanos: Long) {
        require(framePosition >= 0L) { "framePosition must not be negative" }
        require(timestampNanos >= 0L) { "timestampNanos must not be negative" }
        val previous = samples.lastOrNull()
        if (previous != null) {
            require(framePosition > previous.framePosition) {
                "Hardware frame position must increase"
            }
            require(timestampNanos > previous.timestampNanos) {
                "Hardware timestamp must increase"
            }
        }
        samples.addLast(Sample(framePosition, timestampNanos))
        if (maxSamples > 0) {
            while (samples.size > maxSamples) samples.removeFirst()
        }
    }

    fun sampleCount(): Int = samples.size

    /** Returns the least-squares frame rate, or null with fewer than two samples. */
    fun rateHz(): Double? {
        if (samples.size < 2) return null
        val origin = samples.first().timestampNanos
        var meanX = 0.0
        var meanY = 0.0
        val points = samples.map {
            ((it.timestampNanos - origin).toDouble() / NANOS_PER_SECOND) to
                it.framePosition.toDouble()
        }
        points.forEach {
            meanX += it.first
            meanY += it.second
        }
        meanX /= points.size
        meanY /= points.size

        var covariance = 0.0
        var variance = 0.0
        points.forEach {
            val dx = it.first - meanX
            covariance += dx * (it.second - meanY)
            variance += dx * dx
        }
        if (variance <= 0.0) return null
        return covariance / variance
    }

    companion object {
        private const val NANOS_PER_SECOND = 1_000_000_000.0

        fun driftPpm(firstRateHz: Double, secondRateHz: Double): Double {
            require(firstRateHz > 0.0 && secondRateHz > 0.0)
            return kotlin.math.abs(firstRateHz - secondRateHz) /
                ((firstRateHz + secondRateHz) / 2.0) * 1_000_000.0
        }
    }
}
