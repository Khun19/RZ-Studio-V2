package com.example.audio

import android.Manifest
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import org.json.JSONObject
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioEngineNativeSmokeTest {
    @get:Rule
    val recordAudioPermission: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.RECORD_AUDIO)

    @Test
    fun nativeLibraryLoadsAndReportsClosedEngine() {
        AudioEngine().use { engine ->
            val diagnostics = engine.diagnostics()
            assertTrue(diagnostics.contains("\"running\":false"))
            assertTrue(diagnostics.contains("\"actualBackend\":\"CLOSED\""))
            assertTrue(diagnostics.contains("\"callbackDurationBuckets\":[0,0,0,0,0,0,0,0]"))
            assertTrue(diagnostics.contains("\"callbackDurationMaxUs\":0"))
            assertTrue(diagnostics.contains("\"callbackDurationPercentilesApproxUs\""))
        }
    }

    @Test
    fun preparePlaybackSessionClearsStaleQueueAndAllowsFreshPrebuffer() {
        AudioEngine().use { engine ->
            val stale = directPcm(64)
            repeat(64) { stale.put(0.1f) }
            stale.flip()
            assertEquals(64, engine.queuePlaybackPcm(stale))

            assertEquals(0, engine.preparePlaybackSession())
            assertTrue(engine.diagnostics().contains("\"playbackQueueSamples\":0"))

            val fresh = directPcm(96)
            repeat(96) { fresh.put(0.2f) }
            fresh.flip()
            assertEquals(96, engine.queuePlaybackPcm(fresh))
            assertTrue(engine.diagnostics().contains("\"playbackQueueSamples\":96"))
            assertTrue(engine.diagnostics().contains("\"playbackStartCaptureFrame\":-1"))
            assertTrue(!engine.armPlayback(96))
        }
    }

    @Test
    fun preparedStereoQueueSurvivesStartAndArmsOnlyAtThresholdThenCapturesCallbackFrame() {
        AudioEngine().use { engine ->
            assertEquals(0, engine.preparePlaybackSession())

            // 2 seconds of stereo PCM at 48 kHz. This gives the instrumentation
            // thread enough time to capture a callback snapshot before the queue drains.
            val prebufferSamples = 192_000
            val prebuffer = directPcm(prebufferSamples)
            repeat(prebufferSamples) { prebuffer.put(0.05f) }
            prebuffer.flip()
            assertEquals(prebufferSamples, engine.queuePlaybackPcm(prebuffer))

            assertEquals(0, engine.start())
            try {
                val afterStart = JSONObject(engine.diagnostics())
                assertEquals(
                    "Prepared PCM must survive Engine Start",
                    prebufferSamples,
                    afterStart.getInt("playbackQueueSamples")
                )
                assertFalse(engine.armPlayback(prebufferSamples + 2))
                assertFalse(JSONObject(engine.diagnostics()).getBoolean("playbackArmed"))

                assertTrue(engine.armPlayback(prebufferSamples))
                val deadline = SystemClock.elapsedRealtime() + 5_000
                var diagnostics = JSONObject(engine.diagnostics())
                while (diagnostics.getLong("playbackStartCaptureFrame") < 0L &&
                    SystemClock.elapsedRealtime() < deadline
                ) {
                    SystemClock.sleep(10)
                    diagnostics = JSONObject(engine.diagnostics())
                }

                // Persist the actual native callback snapshot in the test log so
                // CI's uploaded logcat artifact contains inspectable evidence.
                Log.i("AudioEngineNativeSmokeTest", "KARA001_CALLBACK_EVIDENCE $diagnostics")

                assertTrue(
                    "A real Oboe callback must record the first playback capture frame",
                    diagnostics.getLong("playbackStartCaptureFrame") >= 0L
                )
                assertTrue("Callback must have run", diagnostics.getLong("callbacks") > 0L)
                assertTrue(
                    "Capture frame counter must advance beyond the recorded start boundary",
                    diagnostics.getLong("capturedFrames") >
                        diagnostics.getLong("playbackStartCaptureFrame")
                )
                assertTrue(
                    "Playback callback must consume queued PCM samples",
                    diagnostics.getInt("playbackQueueSamples") < prebufferSamples
                )
                assertTrue(
                    "Playback callback must report output frames",
                    diagnostics.getLong("playedFrames") > 0L
                )
            } finally {
                engine.stop()
            }

            // stop() snapshots negotiated stream properties and endpoint XRun
            // counters before closing streams. Persist this second snapshot too.
            val stopped = JSONObject(engine.diagnostics())
            Log.i("AudioEngineNativeSmokeTest", "KARA001_STOPPED_EVIDENCE $stopped")
            assertEquals(0L, stopped.getLong("captureDroppedFrames"))
            assertEquals(0L, stopped.getLong("playbackUnderrunSamples"))
            if (stopped.getBoolean("outputXRunSupported")) {
                assertEquals(0L, stopped.getLong("outputXRunCount"))
            }
            if (stopped.getBoolean("inputXRunSupported")) {
                assertEquals(0L, stopped.getLong("inputXRunCount"))
            }
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun playbackArmRequiresCompleteStereoSamplePairs() {
        AudioEngine().use { engine ->
            engine.armPlayback(3)
        }
    }

    @Test
    fun playbackPcmQueueAcceptsDirectFloatBuffer() {
        AudioEngine().use { engine ->
            val pcm = ByteBuffer.allocateDirect(256 * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            repeat(64) { pcm.put(0.125f) }
            pcm.flip()
            assertEquals(64, engine.queuePlaybackPcm(pcm))
        }
    }

    @Test
    fun playbackPcmQueueRejectsOddSampleCountWithoutAdvancingSource() {
        AudioEngine().use { engine ->
            val pcm = directPcm(4)
            repeat(4) { pcm.put(0.25f) }
            pcm.flip()

            var rejected = false
            try {
                engine.queuePlaybackPcm(pcm, 3)
            } catch (_: IllegalArgumentException) {
                rejected = true
            }

            assertTrue("Odd stereo sample count must be rejected", rejected)
            assertEquals("Rejected queue must not consume source samples", 0, pcm.position())
        }
    }

    @Test
    fun playbackQueueHonorsBufferPositionAndLimit() {
        AudioEngine().use { engine ->
            val pcm = ByteBuffer.allocateDirect(256 * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            repeat(32) { pcm.put(0.25f) }
            pcm.position(7)
            pcm.limit(23)

            assertEquals(16, engine.queuePlaybackPcm(pcm))
            assertEquals(23, pcm.position())
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun playbackPcmQueueRejectsHeapBuffer() {
        AudioEngine().use { engine ->
            engine.queuePlaybackPcm(FloatBufferFactory.heap(16))
        }
    }

    private fun directPcm(samples: Int) =
        ByteBuffer.allocateDirect(samples * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()

    private object FloatBufferFactory {
        fun heap(size: Int) = java.nio.FloatBuffer.allocate(size)
    }
}
