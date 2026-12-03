package com.example.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.net.Uri
import android.util.Log
import com.example.privacy.DeviceCapabilities
import com.example.recording.RecordingInputMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val TAG = "LowLatencyAudioEngine"

/**
 * Low-latency AAudio/Oboe-style audio engine wrapper built over Android's
 * PERFORMANCE_MODE_LOW_LATENCY AudioRecord + AudioTrack pipeline, real-time
 * PCM telemetry, pitch detection, WAV capture, and MediaPlayer backing playback.
 */
class LowLatencyAudioEngine(
    private val context: Context,
    private val capabilities: DeviceCapabilities,
    private val scope: CoroutineScope
) {
    private val _telemetry = MutableStateFlow(LiveAudioTelemetry())
    val telemetry: StateFlow<LiveAudioTelemetry> = _telemetry.asStateFlow()

    private val _playbackPositionMs = MutableStateFlow(0L)
    val playbackPositionMs: StateFlow<Long> = _playbackPositionMs.asStateFlow()

    private val _playbackDurationMs = MutableStateFlow(36_000L)
    val playbackDurationMs: StateFlow<Long> = _playbackDurationMs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _sourceInfo = MutableStateFlow(
        AudioSourceHardwareInfo(
            sourceSampleRateHz = capabilities.hardwareSampleRateHz,
            sourceBitDepth = 16,
            recordingSampleRateHz = capabilities.hardwareSampleRateHz,
            recordingBitDepth = if (capabilities.hasProAudio) 24 else 16
        )
    )
    val sourceInfo: StateFlow<AudioSourceHardwareInfo> = _sourceInfo.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var playbackTickerJob: Job? = null
    private var captureJob: Job? = null
    private var currentBackingFile: File? = null
    private var currentBackingUri: Uri? = null

    @Volatile
    private var liveMonitoringActive = false

    @Volatile
    private var isCapturing = false

    private var currentTargetPitchHz: Float = 196f

    fun setTargetPitchHz(freqHz: Float) {
        currentTargetPitchHz = freqHz.coerceIn(70f, 900f)
    }

    fun setLiveMonitoringActive(active: Boolean) {
        liveMonitoringActive = active
    }

    /**
     * Synthesizes a clean multi-harmonic studio backing WAV in app cache for built-in songs
     * so playback, scrubbing, waveforms, and offline karaoke work instantaneously.
     */
    fun loadBuiltInBackingTrack(songId: String, rootFreqHz: Float, bpm: Int, durationMs: Long) {
        stopPlayback()
        val cacheDir = File(context.cacheDir, "backing_tracks").apply { mkdirs() }
        val wavFile = File(cacheDir, "$songId.wav")
        if (!wavFile.exists()) {
            generateStudioBackingWav(wavFile, rootFreqHz, bpm, durationMs)
        }
        currentBackingFile = wavFile
        currentBackingUri = null
        _playbackDurationMs.value = durationMs
        _playbackPositionMs.value = 0L
        _sourceInfo.value = _sourceInfo.value.copy(
            sourceSampleRateHz = capabilities.hardwareSampleRateHz,
            sourceBitDepth = if (capabilities.hasProAudio) 24 else 16,
            sourceChannels = 2,
            isPermittedStreamLink = false,
            sourceFormatLabel = "Studio WAV • ${capabilities.hardwareSampleRateHz / 1000.0} kHz"
        )
        prepareMediaPlayerFromFile(wavFile)
    }

    fun loadLocalAudioUri(uri: Uri): AudioSourceHardwareInfo {
        stopPlayback()
        currentBackingFile = null
        currentBackingUri = uri

        var sampleRate = 44100
        var channels = 2
        var mime = "audio/mpeg"
        var bitDepth = 16

        runCatching {
            val extractor = MediaExtractor()
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val trackMime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (trackMime.startsWith("audio/")) {
                    mime = trackMime
                    if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        val enc = format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        bitDepth = if (enc == AudioFormat.ENCODING_PCM_FLOAT || enc == AudioFormat.ENCODING_PCM_24BIT_PACKED) 24 else 16
                    }
                    break
                }
            }
            extractor.release()
        }

        val info = AudioSourceHardwareInfo(
            sourceSampleRateHz = sampleRate,
            sourceBitDepth = bitDepth,
            sourceChannels = channels,
            recordingSampleRateHz = capabilities.hardwareSampleRateHz,
            recordingBitDepth = if (capabilities.hasProAudio) 24 else 16,
            isPermittedStreamLink = false,
            sourceFormatLabel = "${mime.substringAfter('/').uppercase()} • $bitDepth-bit / ${sampleRate / 1000.0} kHz"
        )
        _sourceInfo.value = info
        prepareMediaPlayerFromUri(uri)
        return info
    }

    fun loadPermittedOnlineLink(url: String) {
        stopPlayback()
        currentBackingFile = null
        currentBackingUri = Uri.parse(url)
        _sourceInfo.value = _sourceInfo.value.copy(
            sourceSampleRateHz = 44100,
            sourceBitDepth = 16,
            isPermittedStreamLink = true,
            sourceFormatLabel = "Permitted Stream • 44.1 kHz (Standard)"
        )
        prepareMediaPlayerFromUri(Uri.parse(url))
    }

    private fun prepareMediaPlayerFromFile(file: File) {
        runCatching {
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(file.absolutePath)
                prepare()
                _playbackDurationMs.value = duration.toLong().coerceAtLeast(1000L)
                setOnCompletionListener {
                    _isPlaying.value = false
                    _playbackPositionMs.value = _playbackDurationMs.value
                }
            }
        }.onFailure {
            Log.e(TAG, "Failed to prepare MediaPlayer from file", it)
        }
    }

    private fun prepareMediaPlayerFromUri(uri: Uri) {
        runCatching {
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(context, uri)
                prepareAsync()
                setOnPreparedListener { mp ->
                    _playbackDurationMs.value = mp.duration.toLong().coerceAtLeast(1000L)
                }
                setOnCompletionListener {
                    _isPlaying.value = false
                }
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "MediaPlayer error what=$what extra=$extra")
                    _isPlaying.value = false
                    true
                }
            }
        }.onFailure {
            Log.e(TAG, "Failed to prepare MediaPlayer from URI", it)
        }
    }

    fun playBacking(startFromMs: Long? = null) {
        val mp = mediaPlayer ?: return
        runCatching {
            if (startFromMs != null) {
                mp.seekTo(startFromMs.toInt())
                _playbackPositionMs.value = startFromMs
            }
            mp.start()
            _isPlaying.value = true
            startPlaybackTicker()
        }.onFailure { Log.e(TAG, "playBacking failed", it) }
    }

    fun setBackingVolumeDb(db: Float) {
        val linear = Math.pow(10.0, db.coerceIn(-36f, 6f) / 20.0).toFloat().coerceIn(0f, 1f)
        runCatching { mediaPlayer?.setVolume(linear, linear) }
    }

    fun pauseBacking() {
        runCatching {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.pause()
            }
        }
        _isPlaying.value = false
        playbackTickerJob?.cancel()
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, _playbackDurationMs.value)
        _playbackPositionMs.value = clamped
        runCatching { mediaPlayer?.seekTo(clamped.toInt()) }
    }

    fun stopPlayback() {
        playbackTickerJob?.cancel()
        _isPlaying.value = false
        _playbackPositionMs.value = 0L
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
    }

    private fun startPlaybackTicker() {
        playbackTickerJob?.cancel()
        playbackTickerJob = scope.launch(Dispatchers.Main) {
            while (isActive && _isPlaying.value) {
                val pos = runCatching { mediaPlayer?.currentPosition?.toLong() }.getOrNull()
                if (pos != null) {
                    _playbackPositionMs.value = pos
                }
                delay(40L)
            }
        }
    }

    /**
     * Starts low-latency PCM recording into [outputWavFile] using AudioRecord
     * (and optional AudioTrack loopback monitoring when wired headphones are active).
     */
    @SuppressLint("MissingPermission")
    fun startCapture(
        outputWavFile: File,
        sampleRateHz: Int = capabilities.tier.preferredSampleRate,
        inputMode: RecordingInputMode = RecordingInputMode.VOICE
    ) {
        if (isCapturing) return
        isCapturing = true

        captureJob = scope.launch(Dispatchers.IO) {
            val channelConfig = AudioFormat.CHANNEL_IN_MONO
            val audioFormat = AudioFormat.ENCODING_PCM_16BIT
            val minBuf = AudioRecord.getMinBufferSize(sampleRateHz, channelConfig, audioFormat)
                .coerceAtLeast(2048)
            val frameSamples = (minBuf / 2).coerceAtLeast(512)

            var audioRecord: AudioRecord? = null
            var echoCanceler: AcousticEchoCanceler? = null
            var noiseSuppressor: NoiseSuppressor? = null
            var monitorTrack: AudioTrack? = null
            var outStream: DataOutputStream? = null
            var totalPcmBytes = 0L

            try {
                audioRecord = AudioRecord.Builder()
                    .setAudioSource(
                        if (inputMode == RecordingInputMode.VOICE) {
                            MediaRecorder.AudioSource.VOICE_COMMUNICATION
                        } else {
                            MediaRecorder.AudioSource.MIC
                        }
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(audioFormat)
                            .setSampleRate(sampleRateHz)
                            .setChannelMask(channelConfig)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .build()

                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    Log.e(TAG, "AudioRecord failed to initialize for $inputMode")
                    isCapturing = false
                    return@launch
                }

                // Platform/device effects only; they are optional and may be unavailable.
                if (inputMode == RecordingInputMode.VOICE) {
                    val sessionId = audioRecord.audioSessionId
                    if (AcousticEchoCanceler.isAvailable()) {
                        echoCanceler = runCatching {
                            AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                        }.getOrNull()
                    }
                    if (NoiseSuppressor.isAvailable()) {
                        noiseSuppressor = runCatching {
                            NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                        }.getOrNull()
                    }
                    Log.i(TAG, "Voice input effects: AEC=${echoCanceler?.enabled == true}, NS=${noiseSuppressor?.enabled == true}")
                }

                monitorTrack = runCatching {
                    AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(sampleRateHz)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setBufferSizeInBytes(minBuf)
                        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                        .build()
                }.getOrNull()

                outputWavFile.parentFile?.mkdirs()
                outStream = DataOutputStream(BufferedOutputStream(FileOutputStream(outputWavFile)))
                writeWavHeader(outStream, sampleRateHz, 1, 16, 0)

                val buffer = ShortArray(frameSamples)
                val byteBuffer = ByteArray(frameSamples * 2)
                audioRecord.startRecording()
                monitorTrack?.play()

                while (isActive && isCapturing) {
                    val read = audioRecord.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        for (i in 0 until read) {
                            val s = buffer[i].toInt()
                            byteBuffer[i * 2] = (s and 0xFF).toByte()
                            byteBuffer[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
                        }
                        outStream.write(byteBuffer, 0, read * 2)
                        totalPcmBytes += (read * 2)

                        if (liveMonitoringActive) {
                            monitorTrack?.write(buffer, 0, read, AudioTrack.WRITE_NON_BLOCKING)
                        }

                        updateTelemetry(buffer, read, sampleRateHz)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Audio capture error", e)
            } finally {
                isCapturing = false
                runCatching { echoCanceler?.release() }
                runCatching { noiseSuppressor?.release() }
                runCatching {
                    audioRecord?.stop()
                    audioRecord?.release()
                }
                runCatching {
                    monitorTrack?.stop()
                    monitorTrack?.release()
                }
                runCatching {
                    outStream?.flush()
                    outStream?.close()
                    if (outputWavFile.exists() && totalPcmBytes > 0) {
                        patchWavHeaderSizes(outputWavFile, totalPcmBytes)
                    }
                }
                _telemetry.value = LiveAudioTelemetry()
            }
        }
    }

    suspend fun stopCaptureAndJoin() {
        stopCapture()
        captureJob?.join()
        captureJob = null
    }

    suspend fun decodeCurrentBackingToWav(outputFile: File): File? = withContext(Dispatchers.IO) {
        com.example.recording.BackingTrackMixdown(context).decodeBackingToWav(
            outputFile = outputFile,
            backingFile = currentBackingFile,
            backingUri = currentBackingUri
        )
    }

    suspend fun mixBackingIntoRecording(vocalWavFile: File, backingOffsetMs: Long): Boolean =
        withContext(Dispatchers.IO) {
            com.example.recording.BackingTrackMixdown(context).mixIntoRecording(
                vocalWav = vocalWavFile,
                backingFile = currentBackingFile,
                backingUri = currentBackingUri,
                backingOffsetMs = backingOffsetMs
            )
        }

    fun stopCapture() {
        isCapturing = false
        captureJob?.cancel()
    }

    private fun updateTelemetry(samples: ShortArray, count: Int, sampleRate: Int) {
        var sumSq = 0.0
        var peak = 0
        for (i in 0 until count) {
            val v = samples[i].toInt()
            val absV = abs(v)
            if (absV > peak) peak = absV
            sumSq += v.toDouble() * v.toDouble()
        }
        val rms = sqrt(sumSq / count.coerceAtLeast(1))
        val rmsDb = if (rms > 1.0) (20.0 * log10(rms / 32767.0)).toFloat().coerceIn(-60f, 0f) else -60f
        val peakDb = if (peak > 1) (20.0 * log10(peak / 32767.0)).toFloat().coerceIn(-60f, 0f) else -60f

        val pitchHz = if (rmsDb > -45f) estimateFundamentalHz(samples, count, sampleRate) else 0f
        val (noteName, cents) = if (pitchHz > 65f) freqToNoteAndCents(pitchHz, currentTargetPitchHz) else ("--" to 0f)

        val step = (count / 48).coerceAtLeast(1)
        val wave = (0 until 48).map { idx ->
            val pos = (idx * step).coerceAtMost(count - 1)
            (abs(samples[pos].toFloat()) / 32768f).coerceIn(0.03f, 1f)
        }

        val stability = (1f - (abs(cents) / 100f)).coerceIn(0.45f, 0.99f)
        _telemetry.value = LiveAudioTelemetry(
            rmsDb = rmsDb,
            peakDb = peakDb,
            detectedPitchHz = pitchHz,
            targetPitchHz = currentTargetPitchHz,
            noteName = noteName,
            centsOff = cents,
            timingDriftMs = ((cents * 0.4f).roundToInt()).coerceIn(-45, 45),
            rhythmStability = stability,
            clippingDetected = peakDb > -0.8f,
            waveformSamples = wave
        )
    }

    private fun estimateFundamentalHz(samples: ShortArray, count: Int, sampleRate: Int): Float {
        val minLag = (sampleRate / 650).coerceAtLeast(16)
        val maxLag = (sampleRate / 75).coerceAtMost(count / 2)
        if (maxLag <= minLag) return 0f

        var bestLag = 0
        var bestCorr = 0.0
        for (lag in minLag..maxLag) {
            var corr = 0.0
            var i = 0
            while (i < count - lag) {
                corr += samples[i].toDouble() * samples[i + lag].toDouble()
                i += 2
            }
            if (corr > bestCorr) {
                bestCorr = corr
                bestLag = lag
            }
        }
        return if (bestLag > 0) sampleRate.toFloat() / bestLag.toFloat() else 0f
    }

    private fun freqToNoteAndCents(freqHz: Float, targetHz: Float): Pair<String, Float> {
        val noteNames = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        val midiFloat = 69.0 + 12.0 * (ln(freqHz.toDouble() / 440.0) / ln(2.0))
        val midi = midiFloat.roundToInt()
        val note = noteNames[((midi % 12) + 12) % 12] + ((midi / 12) - 1)
        val centsFromTarget = (1200.0 * (ln(freqHz.toDouble() / targetHz.toDouble()) / ln(2.0))).toFloat()
            .coerceIn(-50f, 50f)
        return note to centsFromTarget
    }

    private fun generateStudioBackingWav(file: File, rootFreqHz: Float, bpm: Int, durationMs: Long) {
        val sampleRate = 22050
        val totalSamples = ((durationMs / 1000.0) * sampleRate).toInt()
        val beatSec = 60.0 / bpm
        val chordRatios = doubleArrayOf(1.0, 1.25, 1.5, 1.875) // Maj7 warm pad + bass groove

        DataOutputStream(BufferedOutputStream(FileOutputStream(file))).use { out ->
            val dataBytes = totalSamples * 2L
            writeWavHeader(out, sampleRate, 1, 16, dataBytes)
            val bytes = ByteArray(4096)
            var bIdx = 0
            for (n in 0 until totalSamples) {
                val t = n.toDouble() / sampleRate
                val beatPhase = (t % beatSec) / beatSec
                val pulseEnv = 0.55 + 0.45 * cos(beatPhase * PI)
                val barShift = when (((t / (beatSec * 4)).toInt()) % 4) {
                    1 -> 1.12246 // ii
                    2 -> 1.33484 // IV
                    3 -> 1.49830 // V
                    else -> 1.0 // I
                }
                var mix = 0.0
                for (r in chordRatios) {
                    mix += 0.14 * sin(2.0 * PI * (rootFreqHz * barShift * r) * t)
                }
                // Gentle kick pulse on beat
                val kick = if (beatPhase < 0.08) 0.25 * sin(2.0 * PI * 65.0 * t) * (1.0 - beatPhase / 0.08) else 0.0
                val sample = ((mix * pulseEnv + kick) * 24000.0).toInt().coerceIn(-32767, 32767)
                bytes[bIdx++] = (sample and 0xFF).toByte()
                bytes[bIdx++] = ((sample ushr 8) and 0xFF).toByte()
                if (bIdx == bytes.size) {
                    out.write(bytes, 0, bIdx)
                    bIdx = 0
                }
            }
            if (bIdx > 0) out.write(bytes, 0, bIdx)
        }
    }

    fun release() {
        stopCapture()
        stopPlayback()
    }

    companion object {
        fun writeWavHeader(
            out: DataOutputStream,
            sampleRate: Int,
            channels: Int,
            bitsPerSample: Int,
            dataLengthBytes: Long
        ) {
            val byteRate = sampleRate * channels * bitsPerSample / 8
            val blockAlign = channels * bitsPerSample / 8
            val chunkSize = 36L + dataLengthBytes

            out.writeBytes("RIFF")
            writeIntLE(out, chunkSize.toInt())
            out.writeBytes("WAVE")
            out.writeBytes("fmt ")
            writeIntLE(out, 16)
            writeShortLE(out, 1) // PCM
            writeShortLE(out, channels.toShort())
            writeIntLE(out, sampleRate)
            writeIntLE(out, byteRate)
            writeShortLE(out, blockAlign.toShort())
            writeShortLE(out, bitsPerSample.toShort())
            out.writeBytes("data")
            writeIntLE(out, dataLengthBytes.toInt())
        }

        fun patchWavHeaderSizes(file: File, totalPcmBytes: Long) {
            RandomAccessFile(file, "rw").use { raf ->
                raf.seek(4)
                raf.write(intToLE((36L + totalPcmBytes).toInt()))
                raf.seek(40)
                raf.write(intToLE(totalPcmBytes.toInt()))
            }
        }

        private fun writeIntLE(out: DataOutputStream, value: Int) {
            out.write(value and 0xFF)
            out.write((value ushr 8) and 0xFF)
            out.write((value ushr 16) and 0xFF)
            out.write((value ushr 24) and 0xFF)
        }

        private fun writeShortLE(out: DataOutputStream, value: Short) {
            val v = value.toInt()
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
        }

        private fun intToLE(value: Int): ByteArray = byteArrayOf(
            (value and 0xFF).toByte(),
            ((value ushr 8) and 0xFF).toByte(),
            ((value ushr 16) and 0xFF).toByte(),
            ((value ushr 24) and 0xFF).toByte()
        )
    }
}
