package com.example.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class HardwareClockRateEstimatorTest {
    @Test
    fun regressionEstimatesStableNominalRateDespiteOneTimestampOutlier() {
        val estimator = HardwareClockRateEstimator()
        val framesPerSecond = 48_000.0
        for (second in 0L..10L) {
            val jitterNanos = if (second == 5L) 1_500_000L else 0L
            estimator.add(
                framePosition = second * 48_000L,
                timestampNanos = second * 1_000_000_000L + jitterNanos
            )
        }
        val rate = estimator.rateHz()
        assertNotNull(rate)
        assertEquals(framesPerSecond, rate!!, 1.0)
    }

    @Test
    fun cumulativeEstimatorTracksSustainedClockDifference() {
        val input = HardwareClockRateEstimator()
        val output = HardwareClockRateEstimator()
        for (second in 0L..30L) {
            input.add(second * 48_000L, second * 1_000_000_000L)
            output.add(second * 47_900L, second * 1_000_000_000L)
        }
        val drift = HardwareClockRateEstimator.driftPpm(
            input.rateHz()!!, output.rateHz()!!
        )
        // The estimator uses the mean of both measured rates as its denominator.
        assertEquals(2_085.5, drift, 0.1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsRegressingHardwareFramePosition() {
        val estimator = HardwareClockRateEstimator()
        estimator.add(100L, 1_000_000L)
        estimator.add(99L, 2_000_000L)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsRegressingHardwareTimestamp() {
        val estimator = HardwareClockRateEstimator()
        estimator.add(100L, 2_000_000L)
        estimator.add(200L, 1_000_000L)
    }
}
