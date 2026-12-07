package com.example.audio

import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Long-running callback-frame continuity test.
 *
 * Diagnostic mode deliberately bypasses the bounded PCM queues so this test
 * measures stream frame counters over time instead of testing queue capacity.
 * It does not claim hardware timestamp correlation or replace physical-device
 * clock-drift acceptance.
 */
@RunWith(AndroidJUnit4::class)
class LongDurationPcmSynchronizationTest {
    @get:Rule
    val recordAudioPermission: GrantPermissionRule =
        GrantPermissionRule.grant(android.Manifest.permission.RECORD_AUDIO)

    @Test
    fun inputAndOutputFrameTimelinesRemainContinuousForFiveMinutes() {
        AudioEngine().use { engine ->
            engine.setDiagnosticMode(true)
            assertEquals(0, engine.start())

            try {
                val warmupDeadline = SystemClock.elapsedRealtime() + 10_000
                var start = JSONObject(engine.diagnostics())
                while (start.getLong("callbacks") == 0L &&
                    SystemClock.elapsedRealtime() < warmupDeadline
                ) {
                    SystemClock.sleep(100)
                    start = JSONObject(engine.diagnostics())
                }
                assertTrue("Full-duplex callbacks did not start", start.getLong("callbacks") > 0L)

                val inputRate = start.getInt("inputSampleRate")
                val outputRate = start.getInt("sampleRate")
                assertTrue("Input sample rate must be negotiated", inputRate > 0)
                assertTrue("Output sample rate must be negotiated", outputRate > 0)

                val startNanos = SystemClock.elapsedRealtimeNanos()
                val startCaptured = start.getLong("capturedFrames")
                val startPlayed = start.getLong("playedFrames")
                val startCallbacks = start.getLong("callbacks")
                val samples = mutableListOf<JSONObject>()

                repeat(DURATION_SECONDS / SAMPLE_INTERVAL_SECONDS) {
                    SystemClock.sleep(SAMPLE_INTERVAL_SECONDS * 1_000L)
                    val snapshot = JSONObject(engine.diagnostics())
                    samples += snapshot
                    assertTrue("Engine stopped during long-duration run", snapshot.getBoolean("running"))
                    assertEquals("Native audio engine reported an error", 0, snapshot.getInt("lastError"))
                    assertTrue(
                        "Capture frame counter moved backwards",
                        snapshot.getLong("capturedFrames") >= startCaptured
                    )
                    assertTrue(
                        "Playback frame counter moved backwards",
                        snapshot.getLong("playedFrames") >= startPlayed
                    )
                    assertTrue(
                        "Callback counter did not advance",
                        snapshot.getLong("callbacks") > startCallbacks
                    )
                }

                val endNanos = SystemClock.elapsedRealtimeNanos()
                val end = JSONObject(engine.diagnostics())
                val elapsedSeconds = (endNanos - startNanos).toDouble() / 1_000_000_000.0
                val capturedDelta = end.getLong("capturedFrames") - startCaptured
                val playedDelta = end.getLong("playedFrames") - startPlayed
                val callbackDelta = end.getLong("callbacks") - startCallbacks
                val captureTimelineSeconds = capturedDelta.toDouble() / inputRate
                val playbackTimelineSeconds = playedDelta.toDouble() / outputRate
                val relativeDriftPpm = abs(captureTimelineSeconds - playbackTimelineSeconds) /
                    elapsedSeconds * 1_000_000.0

                val evidence = JSONObject()
                    .put("test", "inputAndOutputFrameTimelinesRemainContinuousForFiveMinutes")
                    .put("durationSeconds", elapsedSeconds)
                    .put("inputSampleRate", inputRate)
                    .put("outputSampleRate", outputRate)
                    .put("capturedFrames", capturedDelta)
                    .put("playedFrames", playedDelta)
                    .put("callbacks", callbackDelta)
                    .put("captureTimelineSeconds", captureTimelineSeconds)
                    .put("playbackTimelineSeconds", playbackTimelineSeconds)
                    .put("relativeDriftPpm", relativeDriftPpm)
                    .put("outputXRunSupported", end.getBoolean("outputXRunSupported"))
                    .put("outputXRunCount", end.opt("outputXRunCount"))
                    .put("inputXRunSupported", end.getBoolean("inputXRunSupported"))
                    .put("inputXRunCount", end.opt("inputXRunCount"))
                    .put("lastError", end.getInt("lastError"))
                    .put("sampleCount", samples.size)
                Log.i(TAG, "KARA002_LONG_DURATION_PCM_SYNC $evidence")

                assertTrue("Capture timeline did not advance sufficiently", capturedDelta >= inputRate * DURATION_SECONDS * 9L / 10L)
                assertTrue("Playback timeline did not advance sufficiently", playedDelta >= outputRate * DURATION_SECONDS * 9L / 10L)
                assertTrue("Relative input/output frame-time drift exceeded 2.5%: ${relativeDriftPpm} ppm", relativeDriftPpm <= MAX_RELATIVE_DRIFT_PPM)
                assertTrue("No callbacks were observed during the test", callbackDelta > 0L)
            } finally {
                engine.stop()
            }
        }
    }

    companion object {
        private const val TAG = "LongDurationPcmSync"
        private const val DURATION_SECONDS = 300
        private const val SAMPLE_INTERVAL_SECONDS = 30
        private const val MAX_RELATIVE_DRIFT_PPM = 25_000.0
    }
}
