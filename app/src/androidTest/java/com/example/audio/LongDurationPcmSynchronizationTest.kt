package com.example.audio

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Full-duplex long-duration test using the real bounded PCM queues.
 *
 * Diagnostic bypass stays disabled. The instrumentation thread continuously
 * replenishes playback PCM and drains captured PCM while sampling both Oboe
 * hardware timelines against CLOCK_MONOTONIC.
 */
@RunWith(AndroidJUnit4::class)
class LongDurationPcmSynchronizationTest {
    @get:Rule
    val recordAudioPermission: GrantPermissionRule =
        GrantPermissionRule.grant(android.Manifest.permission.RECORD_AUDIO)

    @Test
    fun realPcmQueuesAndHardwareClocksRemainSynchronized() {
        val durationSeconds = androidx.test.platform.app.InstrumentationRegistry
            .getArguments().getString("durationSeconds")?.toIntOrNull()
            ?: DEFAULT_DURATION_SECONDS
        require(durationSeconds >= SAMPLE_INTERVAL_SECONDS &&
            durationSeconds % SAMPLE_INTERVAL_SECONDS == 0) {
            "durationSeconds must be a multiple of $SAMPLE_INTERVAL_SECONDS and at least $SAMPLE_INTERVAL_SECONDS"
        }

        AudioEngine().use { engine ->
            engine.setDiagnosticMode(false)
            assertEquals("Prepare PCM session", 0, engine.preparePlaybackSession())

            val prebufferSamples = PREBUFFER_FRAMES * OUTPUT_CHANNELS
            val prebuffer = directPcm(prebufferSamples)
            fillPcm(prebuffer, prebufferSamples)
            prebuffer.flip()
            assertEquals(prebufferSamples, engine.queuePlaybackPcm(prebuffer))

            assertEquals("Start full-duplex Oboe streams", 0, engine.start())
            try {
                val afterStart = JSONObject(engine.diagnostics())
                assertEquals(prebufferSamples, afterStart.getInt("playbackQueueSamples"))
                assertTrue("Prepared stereo prebuffer must arm", engine.armPlayback(prebufferSamples))

                val captureDrain = directPcm(CAPTURE_DRAIN_SAMPLES)
                val playbackRefill = directPcm(PLAYBACK_REFILL_SAMPLES)
                val samples = JSONArray()
                val initialSnapshot = awaitTimestampedSnapshot(engine)
                val startElapsedNs = SystemClock.elapsedRealtimeNanos()
                val endElapsedNs = startElapsedNs + durationSeconds * NANOS_PER_SECOND
                var nextSampleNs = startElapsedNs + SAMPLE_INTERVAL_SECONDS * NANOS_PER_SECOND
                var previousElapsedNs = startElapsedNs
                var previousCaptured = initialSnapshot.getLong("capturedFrames")
                var previousPlayed = initialSnapshot.getLong("playedFrames")
                var previousCallbacks = initialSnapshot.getLong("callbacks")
                var previousInputPosition = initialSnapshot.getLong("inputHardwareFramePosition")
                var previousOutputPosition = initialSnapshot.getLong("outputHardwareFramePosition")
                var previousInputTimestamp = initialSnapshot.getLong("inputHardwareTimestampMonotonicNs")
                var previousOutputTimestamp = initialSnapshot.getLong("outputHardwareTimestampMonotonicNs")
                var maxIntervalDriftPpm = 0.0
                var maxQueueSamples = afterStart.getInt("playbackQueueSamples")
                var observedQueueConsumption = false

                // Keep servicing the final scheduled boundary after the nominal end.
                // The old duration-only condition exited just before the 300s sample
                // could be recorded, producing 9/10 intervals and a false API 35 failure.
                val expectedIntervalCount = durationSeconds / SAMPLE_INTERVAL_SECONDS
                val completionDeadlineNs = endElapsedNs +
                    SAMPLE_COMPLETION_GRACE_SECONDS * NANOS_PER_SECOND
                while (samples.length() < expectedIntervalCount &&
                    SystemClock.elapsedRealtimeNanos() < completionDeadlineNs
                ) {
                    var current = JSONObject(engine.diagnostics())
                    assertTrue("Engine stopped during real-queue run", current.getBoolean("running"))
                    assertEquals("Native engine error", 0, current.getInt("lastError"))
                    assertEquals("Diagnostic bypass must remain disabled", false, current.getBoolean("diagnosticMode"))
                    assertTrue("Playback must remain armed", current.getBoolean("playbackArmed"))
                    if (current.getInt("playbackQueueSamples") < prebufferSamples) {
                        observedQueueConsumption = true
                    }

                    // Refill below 500 ms of queued stereo audio; keep a 100 ms
                    // chunk ready so the callback consumes actual PCM continuously.
                    if (current.getInt("playbackQueueSamples") < REFILL_LOW_WATER_SAMPLES) {
                        playbackRefill.clear()
                        fillPcm(playbackRefill, PLAYBACK_REFILL_SAMPLES)
                        playbackRefill.flip()
                        val queued = engine.queuePlaybackPcm(playbackRefill)
                        assertEquals("Playback refill must enqueue the complete chunk",
                            PLAYBACK_REFILL_SAMPLES, queued)
                    }

                    captureDrain.clear()
                    val captured = engine.readCapturedPcm(captureDrain, CAPTURE_DRAIN_SAMPLES)
                    assertTrue("Capture queue read failed", captured >= 0)
                    current = JSONObject(engine.diagnostics())
                    maxQueueSamples = maxOf(maxQueueSamples, current.getInt("playbackQueueSamples"))

                    val nowNs = SystemClock.elapsedRealtimeNanos()
                    if (nowNs >= nextSampleNs || nowNs >= endElapsedNs) {
                        val snapshot = awaitTimestampedSnapshot(engine)
                        val capturedFrames = snapshot.getLong("capturedFrames")
                        val playedFrames = snapshot.getLong("playedFrames")
                        val callbacks = snapshot.getLong("callbacks")
                        assertTrue("Capture frame counter regressed", capturedFrames >= previousCaptured)
                        assertTrue("Playback frame counter regressed", playedFrames >= previousPlayed)
                        assertTrue("Callback counter regressed", callbacks >= previousCallbacks)

                        val inputPosition = snapshot.getLong("inputHardwareFramePosition")
                        val outputPosition = snapshot.getLong("outputHardwareFramePosition")
                        val inputTimestamp = snapshot.getLong("inputHardwareTimestampMonotonicNs")
                        val outputTimestamp = snapshot.getLong("outputHardwareTimestampMonotonicNs")
                        assertTrue("Input hardware frame position regressed", inputPosition > previousInputPosition)
                        assertTrue("Output hardware frame position regressed", outputPosition > previousOutputPosition)
                        assertTrue("Input hardware timestamp did not advance", inputTimestamp > previousInputTimestamp)
                        assertTrue("Output hardware timestamp did not advance", outputTimestamp > previousOutputTimestamp)

                        val inputRateHz = (inputPosition - previousInputPosition).toDouble() *
                            NANOS_PER_SECOND / (inputTimestamp - previousInputTimestamp)
                        val outputRateHz = (outputPosition - previousOutputPosition).toDouble() *
                            NANOS_PER_SECOND / (outputTimestamp - previousOutputTimestamp)
                        val intervalDriftPpm = abs(inputRateHz - outputRateHz) /
                            ((inputRateHz + outputRateHz) / 2.0) * 1_000_000.0
                        maxIntervalDriftPpm = maxOf(maxIntervalDriftPpm, intervalDriftPpm)

                        val intervalElapsedSeconds = (nowNs - previousElapsedNs).toDouble() /
                            NANOS_PER_SECOND
                        val interval = JSONObject()
                            .put("elapsedSeconds", intervalElapsedSeconds)
                            .put("captureFrameDelta", capturedFrames - previousCaptured)
                            .put("playbackFrameDelta", playedFrames - previousPlayed)
                            .put("callbackDelta", callbacks - previousCallbacks)
                            .put("inputHardwareFrameDelta", inputPosition - previousInputPosition)
                            .put("outputHardwareFrameDelta", outputPosition - previousOutputPosition)
                            .put("inputHardwareRateHz", inputRateHz)
                            .put("outputHardwareRateHz", outputRateHz)
                            .put("driftPpm", intervalDriftPpm)
                            .put("captureDroppedFrames", snapshot.getLong("captureDroppedFrames"))
                            .put("playbackUnderrunSamples", snapshot.getLong("playbackUnderrunSamples"))
                            .put("playbackQueueSamples", snapshot.getInt("playbackQueueSamples"))
                            .put("captureQueueSamples", snapshot.getInt("captureQueueSamples"))
                        samples.put(interval)
                        Log.i(TAG, "KARA003_PCM_SYNC_INTERVAL $interval")

                        assertTrue("Capture frame delta must be positive", capturedFrames > previousCaptured)
                        assertTrue("Playback frame delta must be positive", playedFrames > previousPlayed)
                        assertTrue("Callbacks must advance in every interval", callbacks > previousCallbacks)
                        assertEquals("Capture PCM queue overflow/drop detected", 0L,
                            snapshot.getLong("captureDroppedFrames"))
                        assertEquals("Playback PCM queue underrun detected", 0L,
                            snapshot.getLong("playbackUnderrunSamples"))
                        assertTrue("Input/output hardware clock drift exceeded 1,000 ppm: $intervalDriftPpm",
                            intervalDriftPpm <= MAX_DRIFT_PPM)

                        previousCaptured = capturedFrames
                        previousPlayed = playedFrames
                        previousCallbacks = callbacks
                        previousInputPosition = inputPosition
                        previousOutputPosition = outputPosition
                        previousInputTimestamp = inputTimestamp
                        previousOutputTimestamp = outputTimestamp
                        previousElapsedNs = nowNs
                        nextSampleNs += SAMPLE_INTERVAL_SECONDS * NANOS_PER_SECOND
                    }
                    SystemClock.sleep(10)
                }

                val end = awaitTimestampedSnapshot(engine)
                val totalElapsedSeconds = (SystemClock.elapsedRealtimeNanos() - startElapsedNs).toDouble() /
                    NANOS_PER_SECOND
                val evidence = JSONObject()
                    .put("test", "realPcmQueuesAndHardwareClocksRemainSynchronized")
                    .put("durationSeconds", totalElapsedSeconds)
                    .put("requestedDurationSeconds", durationSeconds)
                    .put("diagnosticMode", false)
                    .put("hardwareClock", "CLOCK_MONOTONIC")
                    .put("inputSampleRate", end.getInt("inputSampleRate"))
                    .put("outputSampleRate", end.getInt("sampleRate"))
                    .put("inputHardwareTimestampAvailable", end.getBoolean("inputHardwareTimestampAvailable"))
                    .put("outputHardwareTimestampAvailable", end.getBoolean("outputHardwareTimestampAvailable"))
                    .put("intervalCount", samples.length())
                    .put("maxIntervalDriftPpm", maxIntervalDriftPpm)
                    .put("maxPlaybackQueueSamples", maxQueueSamples)
                    .put("captureDroppedFrames", end.getLong("captureDroppedFrames"))
                    .put("playbackUnderrunSamples", end.getLong("playbackUnderrunSamples"))
                    .put("outputXRunSupported", end.getBoolean("outputXRunSupported"))
                    .put("outputXRunCount", end.opt("outputXRunCount"))
                    .put("inputXRunSupported", end.getBoolean("inputXRunSupported"))
                    .put("inputXRunCount", end.opt("inputXRunCount"))
                    .put("lastError", end.getInt("lastError"))
                    .put("intervals", samples)
                Log.i(TAG, "KARA003_REAL_PCM_QUEUE_HARDWARE_SYNC $evidence")

                assertEquals("All 30-second intervals must be recorded",
                    durationSeconds / SAMPLE_INTERVAL_SECONDS, samples.length())
                assertTrue("Oboe callback did not consume the prepared PCM prebuffer",
                    observedQueueConsumption)
                assertEquals(0L, end.getLong("captureDroppedFrames"))
                assertEquals(0L, end.getLong("playbackUnderrunSamples"))
                assertTrue("Maximum interval drift exceeded 1,000 ppm: $maxIntervalDriftPpm",
                    maxIntervalDriftPpm <= MAX_DRIFT_PPM)
                if (end.getBoolean("outputXRunSupported")) {
                    assertEquals(0L, end.getLong("outputXRunCount"))
                }
                if (end.getBoolean("inputXRunSupported")) {
                    assertEquals(0L, end.getLong("inputXRunCount"))
                }
            } finally {
                engine.stop()
            }

            val stopped = JSONObject(engine.diagnostics())
            Log.i(TAG, "KARA003_STOPPED_EVIDENCE $stopped")
        }
    }

    private fun awaitTimestampedSnapshot(engine: AudioEngine): JSONObject {
        val deadline = SystemClock.elapsedRealtime() + TIMESTAMP_WARMUP_TIMEOUT_MS
        var snapshot = JSONObject(engine.diagnostics())
        while ((!snapshot.optBoolean("inputHardwareTimestampAvailable") ||
                !snapshot.optBoolean("outputHardwareTimestampAvailable")) &&
            SystemClock.elapsedRealtime() < deadline
        ) {
            SystemClock.sleep(100)
            snapshot = JSONObject(engine.diagnostics())
        }
        assertTrue("Input Oboe hardware timestamp unavailable: $snapshot",
            snapshot.optBoolean("inputHardwareTimestampAvailable"))
        assertTrue("Output Oboe hardware timestamp unavailable: $snapshot",
            snapshot.optBoolean("outputHardwareTimestampAvailable"))
        return snapshot
    }

    private fun directPcm(samples: Int): FloatBuffer =
        ByteBuffer.allocateDirect(samples * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()

    private fun fillPcm(buffer: FloatBuffer, samples: Int) {
        repeat(samples) { buffer.put(0.01f) }
    }

    companion object {
        private const val TAG = "LongDurationPcmSync"
        private const val DEFAULT_DURATION_SECONDS = 300
        private const val SAMPLE_INTERVAL_SECONDS = 30
        private const val MAX_DRIFT_PPM = 1_000.0
        private const val OUTPUT_CHANNELS = 2
        private const val PREBUFFER_FRAMES = 24_000
        private const val PLAYBACK_REFILL_SAMPLES = 9_600
        private const val REFILL_LOW_WATER_SAMPLES = 48_000
        private const val CAPTURE_DRAIN_SAMPLES = 4_096
        private const val TIMESTAMP_WARMUP_TIMEOUT_MS = 10_000L
        private const val SAMPLE_COMPLETION_GRACE_SECONDS = 15.0
        private const val NANOS_PER_SECOND = 1_000_000_000.0
    }
}
