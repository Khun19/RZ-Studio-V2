package com.example

import com.example.ai_cover.MixDsp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The instrumental balance slider must actually change the rendered mix.
 */
class MixDspTest {

    private fun constant(value: Short, size: Int) = ShortArray(size) { value }

    @Test
    fun instrumentalBalanceChangesTheMixedLevel() {
        val vocal = constant(1000, 512)
        val instrumental = constant(4000, 512)

        val quiet = MixDsp.mixInstrumental(vocal, 44100, instrumental, 44100, instrumentalGainDb = -12f)
        val loud = MixDsp.mixInstrumental(vocal, 44100, instrumental, 44100, instrumentalGainDb = 0f)

        assertTrue("0 dB must sit above -12 dB", loud[0] > quiet[0])
        // 0 dB keeps the full instrumental, -12 dB is roughly a quarter of it.
        assertEquals(5000, loud[0].toInt())
        assertTrue("expected ~2000, was ${quiet[0]}", abs(quiet[0].toInt() - 2000) < 60)
    }

    @Test
    fun aSilentInstrumentalLeavesTheVocalUntouched() {
        val vocal = shortArrayOf(120, -300, 900)
        val mixed = MixDsp.mixInstrumental(vocal, 44100, constant(0, 3), 44100, instrumentalGainDb = 6f)
        assertTrue(vocal.contentEquals(mixed))
    }

    @Test
    fun instrumentalIsResampledToTheVocalRate() {
        val vocal = constant(0, 1000)
        val instrumental = constant(1000, 100)
        val mixed = MixDsp.mixInstrumental(vocal, 44100, instrumental, 22050, instrumentalGainDb = 0f)

        assertEquals(1000, mixed.size)
        assertEquals(1000, mixed[0].toInt())
        assertEquals(1000, mixed[198].toInt()) // half rate: vocal frame 198 is still inside the track
        // Past the end of the instrumental only the vocal remains.
        assertEquals(0, mixed[200].toInt())
    }

    @Test
    fun mixNeverExceedsThe16BitRange() {
        val vocal = constant(32000, 16)
        val instrumental = constant(32000, 16)
        val mixed = MixDsp.mixInstrumental(vocal, 44100, instrumental, 44100, instrumentalGainDb = 6f)

        assertTrue(mixed.all { it >= -32767 && it <= 32767 })
    }
}
