package com.example.audio

import java.io.Closeable
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Oboe-backed full-duplex audio engine.
 *
 * PCM buffers passed to this class must be direct FloatBuffers. Playback is interleaved
 * stereo at the engine's actual sample rate; captured PCM is mono. Call PCM transfer
 * methods from worker/IO threads, never from the Android main thread.
 */
class AudioEngine : Closeable {
    private var handle: Long = nativeCreate()

    /**
     * Clears stale PCM state while stopped. Queue backing PCM after this call and
     * before start(); nativeStart preserves this prepared playback queue.
     */
    @Synchronized
    fun preparePlaybackSession(): Int = nativePreparePlaybackSession(requireHandle())

    /**
     * Starts audible playback only after the requested interleaved stereo
     * pre-buffer is available. The count is Float samples, not audio frames.
     */
    @Synchronized
    fun armPlayback(minimumBufferedSamples: Int): Boolean {
        require(minimumBufferedSamples > 0 && minimumBufferedSamples % 2 == 0) {
            "minimumBufferedSamples must be a positive number of stereo samples"
        }
        return nativeArmPlayback(requireHandle(), minimumBufferedSamples)
    }

    @Synchronized
    fun start(): Int = nativeStart(requireHandle())

    @Synchronized
    fun stop(): Int = if (handle == 0L) 0 else nativeStop(handle)

    @Synchronized
    fun setMonitoring(enabled: Boolean) {
        val current = requireHandle()
        nativeSetMonitoring(current, enabled)
    }

    @Synchronized
    fun setDiagnosticMode(enabled: Boolean) {
        nativeSetDiagnosticMode(requireHandle(), enabled)
    }

    @Synchronized
    fun readCapturedPcm(destination: FloatBuffer, maxSamples: Int = destination.remaining()): Int {
        requireDirectNativeBuffer(destination)
        require(maxSamples >= 0 && maxSamples <= destination.remaining())
        val window = destination.slice()
        val read = nativeReadCapturedPcm(requireHandle(), window, maxSamples)
        if (read > 0) destination.position(destination.position() + read)
        return read
    }

    @Synchronized
    fun queuePlaybackPcm(source: FloatBuffer, samples: Int = source.remaining()): Int {
        requireDirectNativeBuffer(source)
        require(samples >= 0 && samples <= source.remaining())
        require(samples % 2 == 0) {
            "playback PCM sample count must contain complete interleaved stereo frames"
        }
        val window = source.slice()
        val queued = nativeQueuePlaybackPcm(requireHandle(), window, samples)
        if (queued > 0) source.position(source.position() + queued)
        return queued
    }

    @Synchronized
    fun diagnostics(): String = nativeDiagnostics(requireHandle())

    @Synchronized
    override fun close() {
        if (handle != 0L) {
            nativeStop(handle)
            nativeDestroy(handle)
            handle = 0L
        }
    }

    private fun requireHandle(): Long {
        check(handle != 0L) { "AudioEngine is closed" }
        return handle
    }

    private fun requireDirectNativeBuffer(buffer: FloatBuffer) {
        require(buffer.isDirect) { "Audio PCM buffers must be direct" }
        require(buffer.order() == ByteOrder.nativeOrder()) {
            "Audio PCM buffers must use native byte order"
        }
    }

    private external fun nativeCreate(): Long
    private external fun nativePreparePlaybackSession(handle: Long): Int
    private external fun nativeArmPlayback(handle: Long, minimumBufferedSamples: Int): Boolean
    private external fun nativeStart(handle: Long): Int
    private external fun nativeStop(handle: Long): Int
    private external fun nativeSetMonitoring(handle: Long, enabled: Boolean)
    private external fun nativeSetDiagnosticMode(handle: Long, enabled: Boolean)
    private external fun nativeReadCapturedPcm(handle: Long, destination: FloatBuffer, maxSamples: Int): Int
    private external fun nativeQueuePlaybackPcm(handle: Long, source: FloatBuffer, samples: Int): Int
    private external fun nativeDiagnostics(handle: Long): String
    private external fun nativeDestroy(handle: Long)

    companion object {
        init {
            System.loadLibrary("rz_audio_engine")
        }
    }
}
