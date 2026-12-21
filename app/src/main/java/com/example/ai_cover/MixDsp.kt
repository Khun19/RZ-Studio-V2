package com.example.ai_cover

import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure PCM mixing math for the local arrangement preview, kept free of Android
 * APIs so the mix balance can be unit tested on the JVM.
 */
object MixDsp {

    /** Converts a decibel offset to a linear gain factor. */
    fun gainFactor(db: Float): Float = 10.0.pow(db / 20.0).toFloat()

    /**
     * Mixes the instrumental track under the processed vocal, applying the
     * instrumental balance and resampling the instrumental to the vocal rate.
     */
    fun mixInstrumental(
        vocal: ShortArray,
        vocalSampleRate: Int,
        instrumental: ShortArray,
        instrumentalSampleRate: Int,
        instrumentalGainDb: Float
    ): ShortArray {
        if (instrumental.isEmpty() || vocalSampleRate <= 0 || instrumentalSampleRate <= 0) return vocal
        val gain = gainFactor(instrumentalGainDb)
        val ratio = instrumentalSampleRate.toDouble() / vocalSampleRate
        val mixed = ShortArray(vocal.size)
        for (i in vocal.indices) {
            val position = i * ratio
            val lower = floor(position).toInt()
            val backing = if (lower >= instrumental.size) {
                0.0
            } else {
                val upper = (lower + 1).coerceAtMost(instrumental.lastIndex)
                val fraction = position - lower
                instrumental[lower] * (1.0 - fraction) + instrumental[upper] * fraction
            }
            mixed[i] = (vocal[i] + backing * gain).roundToInt()
                .coerceIn(-32767, 32767)
                .toShort()
        }
        return mixed
    }
}
