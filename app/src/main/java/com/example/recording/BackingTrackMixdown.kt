package com.example.recording

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Offline mixdown for the recorder's two independent paths:
 * microphone PCM captured by AudioRecord and backing audio played by MediaPlayer.
 *
 * The vocal source is retained as the original mono take only after the backing PCM
 * has been decoded and mixed into a new WAV. This avoids relying on acoustic
 * headphone-to-microphone bleed or Android system playback capture permissions.
 */
class BackingTrackMixdown(private val context: Context) {

    fun mixIntoRecording(
        vocalWav: File,
        backingFile: File?,
        backingUri: Uri?,
        backingOffsetMs: Long,
        backingGain: Float = 0.38f,
        vocalGain: Float = 1.0f
    ): Boolean {
        if (!vocalWav.isFile || vocalWav.length() <= WAV_HEADER_BYTES) return false
        if (backingFile == null && backingUri == null) return false

        val vocal = readMonoWav(vocalWav) ?: return false
        val backing = decodeBacking(backingFile, backingUri) ?: return false
        if (backing.samples.isEmpty() || backing.sampleRate <= 0) return false

        val mixed = ShortArray(vocal.samples.size)
        val sourceOffset = (backingOffsetMs.coerceAtLeast(0L) * backing.sampleRate / 1000L)
            .coerceAtMost(backing.samples.size.toLong()).toInt()
        val sourceFramesPerTarget = backing.sampleRate.toDouble() / vocal.sampleRate

        for (i in vocal.samples.indices) {
            val sourcePosition = sourceOffset + i * sourceFramesPerTarget
            val lower = floor(sourcePosition).toInt()
            val backingSample = if (lower >= backing.samples.size) {
                0.0
            } else {
                val upper = (lower + 1).coerceAtMost(backing.samples.lastIndex)
                val fraction = sourcePosition - lower
                backing.samples[lower] * (1.0 - fraction) + backing.samples[upper] * fraction
            }
            val value = vocal.samples[i] * vocalGain + backingSample * backingGain
            mixed[i] = value.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        val temp = File(vocalWav.parentFile, vocalWav.nameWithoutExtension + ".mixing.tmp")
        writeMonoWav(temp, mixed, vocal.sampleRate)
        if (!temp.isFile || temp.length() <= WAV_HEADER_BYTES) {
            temp.delete()
            return false
        }
        val replaced = runCatching {
            Files.move(
                temp.toPath(),
                vocalWav.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        }.recoverCatching {
            Files.move(temp.toPath(), vocalWav.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }.isSuccess
        if (!replaced) {
            temp.delete()
            return false
        }
        return true
    }

    private data class Pcm(val samples: ShortArray, val sampleRate: Int)

    private fun readMonoWav(file: File): Pcm? = runCatching {
        DataInputStream(FileInputStream(file)).use { input ->
            val header = ByteArray(WAV_HEADER_BYTES)
            input.readFully(header)
            val view = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            require(String(header, 0, 4, Charsets.US_ASCII) == "RIFF")
            require(String(header, 8, 4, Charsets.US_ASCII) == "WAVE")
            val channels = view.getShort(22).toInt() and 0xffff
            val sampleRate = view.getInt(24)
            val bits = view.getShort(34).toInt() and 0xffff
            require(channels == 1 && bits == 16 && sampleRate in 8000..96000)
            val byteCount = (file.length() - WAV_HEADER_BYTES).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val bytes = ByteArray(byteCount - byteCount % 2)
            input.readFully(bytes)
            val shorts = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            Pcm(shorts, sampleRate)
        }
    }.getOrNull()

    private fun decodeBacking(file: File?, uri: Uri?): Pcm? = runCatching {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var decoderStarted = false
        var sampleRate = 44100
        var channels = 2
        try {
            if (file != null) extractor.setDataSource(file.absolutePath)
            else extractor.setDataSource(context, requireNotNull(uri), null)

            var track = -1
            var format: MediaFormat? = null
            for (index in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(index)
                if (candidate.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    track = index
                    format = candidate
                    break
                }
            }
            require(track >= 0 && format != null)
            extractor.selectTrack(track)
            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

            val activeCodec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
            decoder = activeCodec
            activeCodec.configure(format, null, null, 0)
            activeCodec.start()
            decoderStarted = true

            val pcm = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var outputChannels = channels
            var outputEncoding = 2

            while (!outputDone) {
                if (!inputDone) {
                    val inputIndex = activeCodec.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val inputBuffer = activeCodec.getInputBuffer(inputIndex)
                            ?: throw IllegalStateException("Decoder input buffer unavailable.")
                        val size = extractor.readSampleData(inputBuffer, 0)
                        if (size < 0) {
                            activeCodec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            activeCodec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                when (val outputIndex = activeCodec.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outputFormat = activeCodec.outputFormat
                        sampleRate = outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        outputChannels = outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        if (outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            outputEncoding = outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                    else -> if (outputIndex >= 0) {
                        if (info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            val buffer = activeCodec.getOutputBuffer(outputIndex)
                                ?: throw IllegalStateException("Decoder output buffer unavailable.")
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val chunk = ByteArray(info.size)
                            buffer.get(chunk)
                            pcm.write(chunk)
                        }
                        activeCodec.releaseOutputBuffer(outputIndex, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    }
                }
            }

            activeCodec.stop()
            decoderStarted = false
            activeCodec.release()
            decoder = null
            extractor.release()

            require(outputChannels in 1..2 && sampleRate in 8_000..96_000)
            val bytes = pcm.toByteArray()
            val samples = when (outputEncoding) {
                4 -> {
                    val floats = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                    require(floats.remaining() % outputChannels == 0)
                    ShortArray(floats.remaining() / outputChannels) {
                        var sum = 0.0
                        repeat(outputChannels) { sum += floats.get().coerceIn(-1f, 1f) * 32767.0 }
                        (sum / outputChannels).roundToInt().coerceIn(-32768, 32767).toShort()
                    }
                }
                else -> {
                    val shorts = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    require(shorts.remaining() % outputChannels == 0)
                    ShortArray(shorts.remaining() / outputChannels) {
                        var sum = 0
                        repeat(outputChannels) { sum += shorts.get().toInt() }
                        (sum / outputChannels).coerceIn(-32768, 32767).toShort()
                    }
                }
            }
            Pcm(samples, sampleRate)
        } catch (error: Throwable) {
            runCatching { if (decoderStarted) decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { extractor.release() }
            throw error
        }
    }.getOrNull()

    private fun writeMonoWav(file: File, samples: ShortArray, sampleRate: Int) {
        val dataBytes = samples.size * 2L
        DataOutputStream(FileOutputStream(file)).use { out ->
            out.writeBytes("RIFF")
            writeLeInt(out, (36L + dataBytes).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            out.writeBytes("WAVEfmt ")
            writeLeInt(out, 16)
            writeLeShort(out, 1)
            writeLeShort(out, 1)
            writeLeInt(out, sampleRate)
            writeLeInt(out, sampleRate * 2)
            writeLeShort(out, 2)
            writeLeShort(out, 16)
            out.writeBytes("data")
            writeLeInt(out, dataBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            val buffer = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
            for (sample in samples) {
                if (buffer.remaining() < 2) {
                    out.write(buffer.array(), 0, buffer.position())
                    buffer.clear()
                }
                buffer.putShort(sample)
            }
            if (buffer.position() > 0) out.write(buffer.array(), 0, buffer.position())
        }
    }

    private fun writeLeInt(out: DataOutputStream, value: Int) {
        out.write(value and 0xff)
        out.write((value ushr 8) and 0xff)
        out.write((value ushr 16) and 0xff)
        out.write((value ushr 24) and 0xff)
    }

    private fun writeLeShort(out: DataOutputStream, value: Int) {
        out.write(value and 0xff)
        out.write((value ushr 8) and 0xff)
    }

    companion object {
        private const val WAV_HEADER_BYTES = 44
    }
}
