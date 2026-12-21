package com.example.ai_cover

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import com.example.recording.BackingTrackMixdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

/**
 * Local DSP & arrangement preview engine.
 * Processes PCM WAV vocal takes non-destructively (preserving original Source Takes)
 * and builds an authentic preview WAV before saving or exporting.
 */
class AiCoverAndMixEngine(private val context: Context) {

    private var previewPlayer: MediaPlayer? = null

    /** Backing peak after normalisation (~ -9 dBFS) before the balance slider is applied. */
    private val BACKING_PEAK = (32767 * 0.35f).toInt()

    suspend fun renderProcessedPreviewWav(
        sourceVocalFile: File?,
        vocalSettings: VocalEnhancementSettings,
        mixSettings: MixMasterSettings,
        acceptedIssuesCount: Int,
        instrumentalFile: File? = null,
        instrumentalUri: Uri? = null
    ): File = withContext(Dispatchers.IO) {
        val previewDir = File(context.cacheDir, "studio_preview").apply { mkdirs() }
        val outFile = File(previewDir, "mix_preview_${System.currentTimeMillis()}.wav")

        if (sourceVocalFile != null && sourceVocalFile.exists() && sourceVocalFile.length() > 44L) {
            processPcmWavFile(
                input = sourceVocalFile,
                output = outFile,
                vocal = vocalSettings,
                mix = mixSettings,
                acceptedFixes = acceptedIssuesCount,
                instrumental = loadInstrumentalPcm(instrumentalFile, instrumentalUri)
            )
        } else {
            // Render a short pleasant 4-second studio reference chord preview if no recording exists yet
            synthesizeDemoMixPreview(outFile, vocalSettings, mixSettings)
        }
        outFile
    }

    private fun processPcmWavFile(
        input: File,
        output: File,
        vocal: VocalEnhancementSettings,
        mix: MixMasterSettings,
        acceptedFixes: Int,
        instrumental: InstrumentalPcm?
    ) {
        DataInputStream(BufferedInputStream(FileInputStream(input))).use { dis ->
            val header = ByteArray(44)
            val readHeader = dis.read(header)
            if (readHeader < 44) {
                input.copyTo(output, overwrite = true)
                return
            }

            val totalBytes = input.length() - 44L
            val numSamples = (totalBytes / 2L).toInt().coerceAtLeast(1)
            val samples = ShortArray(numSamples)
            for (i in 0 until numSamples) {
                val lo = dis.read()
                val hi = dis.read()
                if (lo == -1 || hi == -1) break
                samples[i] = ((hi shl 8) or (lo and 0xFF)).toShort()
            }

            // Simple real-time style DSP chain:
            // 1. Noise gate
            val gateThreshold = vocal.noiseReduction * 750f
            // 2. Gain & auto-level normalization
            val maxPeak = samples.maxOfOrNull { abs(it.toInt()) }?.coerceAtLeast(1) ?: 1
            val autoGain = if (vocal.autoLevelControl) (22000f / maxPeak.toFloat()).coerceIn(0.6f, 3.2f) else 1.0f
            val linearVocalGain = autoGain * Math.pow(10.0, mix.vocalGainDb / 20.0).toFloat()
            val compRatio = 1f + vocal.dynamicCompression * 2.5f
            val ceiling = (32767f * Math.pow(10.0, mix.peakCeilingDb / 20.0)).toFloat()
            val echoDelaySamples = 4800 // ~110ms soft studio slapback
            val echoMix = vocal.softEchoAmount * 0.35f + vocal.reverbAmount * 0.25f

            val processed = ShortArray(numSamples)
            var prevSample = 0f
            for (i in 0 until numSamples) {
                var s = samples[i].toFloat()
                if (abs(s) < gateThreshold) {
                    s *= 0.25f
                }
                // Simple 1-pole high-shelf clarity boost
                val highDelta = s - prevSample
                prevSample = s
                s += highDelta * (vocal.clarityBoost * 0.45f + (vocal.eqHighDb * 0.04f))

                // Apply gain + restrained compression
                s *= linearVocalGain
                if (abs(s) > 16000f) {
                    val excess = abs(s) - 16000f
                    val sign = if (s >= 0f) 1f else -1f
                    s = sign * (16000f + excess / compRatio)
                }

                // Soft echo / room tail
                if (i >= echoDelaySamples && echoMix > 0.01f) {
                    s += processed[i - echoDelaySamples] * echoMix
                }

                // Gentle saturation & peak limiter ceiling (plus extra stability if fixes accepted)
                val limitScale = if (acceptedFixes > 0) 0.96f else 1.0f
                val normalized = (s * limitScale) / 32767f
                val limited = tanh(normalized.toDouble()).toFloat() * ceiling
                processed[i] = limited.toInt().coerceIn(-32767, 32767).toShort()
            }

            val vocalSampleRate = ByteBuffer.wrap(header, 24, 4)
                .order(ByteOrder.LITTLE_ENDIAN).int.coerceIn(8000, 192000)
            val finalSamples = if (instrumental != null) {
                MixDsp.mixInstrumental(
                    vocal = processed,
                    vocalSampleRate = vocalSampleRate,
                    instrumental = instrumental.samples,
                    instrumentalSampleRate = instrumental.sampleRate,
                    instrumentalGainDb = mix.instrumentalGainDb
                )
            } else {
                processed
            }

            DataOutputStream(BufferedOutputStream(FileOutputStream(output))).use { dos ->
                dos.write(header)
                val outBuf = ByteArray(finalSamples.size * 2)
                for (i in finalSamples.indices) {
                    val v = finalSamples[i].toInt()
                    outBuf[i * 2] = (v and 0xFF).toByte()
                    outBuf[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
                }
                dos.write(outBuf)
            }
        }
    }

    private fun synthesizeDemoMixPreview(
        outFile: File,
        vocal: VocalEnhancementSettings,
        mix: MixMasterSettings
    ) {
        val sampleRate = 22050
        val totalSamples = sampleRate * 4
        DataOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { out ->
            com.example.audio.LowLatencyAudioEngine.writeWavHeader(out, sampleRate, 1, 16, totalSamples * 2L)
            val gain = Math.pow(10.0, mix.vocalGainDb / 20.0).toFloat().coerceIn(0.4f, 1.5f)
            val shimmer = 1.0 + vocal.reverbAmount * 0.25
            for (n in 0 until totalSamples) {
                val t = n.toDouble() / sampleRate
                val env = min(1.0, t * 4.0) * max(0.0, 1.0 - (t / 4.0) * 0.35)
                val tone = kotlin.math.sin(2.0 * Math.PI * 220.0 * t) * 0.4 +
                    kotlin.math.sin(2.0 * Math.PI * 277.18 * t) * 0.3 +
                    kotlin.math.sin(2.0 * Math.PI * 329.63 * t) * 0.25 * shimmer
                val s = (tone * env * gain * 18000.0).toInt().coerceIn(-32767, 32767)
                out.write(s and 0xFF)
                out.write((s ushr 8) and 0xFF)
            }
        }
    }

    private data class InstrumentalPcm(val samples: ShortArray, val sampleRate: Int)

    private var instrumentalKey: String? = null
    private var instrumentalPcm: InstrumentalPcm? = null

    /**
     * Decodes the current instrumental track (built-in synthesized backing WAV or a
     * user-selected local file) to PCM so the instrumental balance can be applied
     * when the preview is rendered. The decoded track is cached per source.
     */
    private fun loadInstrumentalPcm(file: File?, uri: Uri?): InstrumentalPcm? {
        if (file == null && uri == null) return null
        val key = file?.let { "${it.absolutePath}:${it.lastModified()}" } ?: uri.toString()
        instrumentalPcm?.let { if (instrumentalKey == key) return it }

        val decoded = runCatching {
            val pcm = if (file != null && file.isFile && file.extension.equals("wav", ignoreCase = true)) {
                readPcm16Wav(file)
            } else {
                val decodeDir = File(context.cacheDir, "instrumental").apply { mkdirs() }
                val decodedWav = File(decodeDir, "instrumental_decode.wav")
                BackingTrackMixdown(context).decodeBackingToWav(decodedWav, file, uri)?.let { readPcm16Wav(it) }
            }
            pcm?.let { normalizeInstrumental(it) }
        }.getOrNull()

        instrumentalKey = key
        instrumentalPcm = decoded
        return decoded
    }

    /**
     * Brings any backing track (synthesized pad or a user's own file) to the same
     * headroom, so the balance slider means the same thing for every source and the
     * backing sits under the vocal instead of pushing the mix into the limiter.
     */
    private fun normalizeInstrumental(pcm: InstrumentalPcm): InstrumentalPcm {
        val peak = pcm.samples.maxOfOrNull { abs(it.toInt()) } ?: 0
        if (peak <= 0) return pcm
        val scale = BACKING_PEAK / peak.toFloat()
        val scaled = ShortArray(pcm.samples.size) { i ->
            (pcm.samples[i] * scale).toInt().coerceIn(-32767, 32767).toShort()
        }
        return InstrumentalPcm(scaled, pcm.sampleRate)
    }

    private fun readPcm16Wav(file: File): InstrumentalPcm? = runCatching {
        DataInputStream(BufferedInputStream(FileInputStream(file))).use { dis ->
            val header = ByteArray(44)
            try {
                dis.readFully(header)
            } catch (e: java.io.EOFException) {
                return@use null
            }
            val view = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            val channels = (view.getShort(22).toInt() and 0xFFFF).coerceAtLeast(1)
            val sampleRate = view.getInt(24)
            val bits = view.getShort(34).toInt() and 0xFFFF
            if (bits != 16 || sampleRate <= 0) return@use null
            val available = (file.length() - 44L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val usable = available - available % 2
            if (usable < 2) return@use null
            val raw = ByteArray(usable)
            dis.readFully(raw)
            val interleaved = ShortArray(usable / 2)
            ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(interleaved)
            val mono = if (channels == 1) {
                interleaved
            } else {
                ShortArray(interleaved.size / channels) { frame ->
                    var sum = 0
                    for (ch in 0 until channels) sum += interleaved[frame * channels + ch]
                    (sum / channels).toShort()
                }
            }
            InstrumentalPcm(mono, sampleRate)
        }
    }.getOrNull()

    fun playPreview(file: File, onComplete: () -> Unit) {
        stopPreview()
        runCatching {
            previewPlayer = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                start()
                setOnCompletionListener { onComplete() }
            }
        }
    }

    fun stopPreview() {
        runCatching {
            previewPlayer?.stop()
            previewPlayer?.release()
        }
        previewPlayer = null
    }
}
