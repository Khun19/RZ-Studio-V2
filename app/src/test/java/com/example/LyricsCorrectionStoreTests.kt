package com.example

import android.content.Context
import com.example.lyrics.LyricFileParser
import com.example.lyrics.LyricsCorrectionStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LyricsCorrectionStoreTests {
    private lateinit var store: LyricsCorrectionStore

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("rz_lyrics_corrections", Context.MODE_PRIVATE)
            .edit().clear().commit()
        store = LyricsCorrectionStore(context)
    }

    @Test
    fun correctionPersistsAndKeepsOriginalTimestamp() {
        val original = LyricFileParser.parse(
            "[00:01.20]မူရင်းစာသား\n[00:03.40]နောက်စာသား",
            8_000L
        ).lines
        store.saveLine("Sample Track", "Sample Artist", original[0].startMs, "ပြင်ဆင်ထားသောစာသား")

        // Re-parse as if the track was loaded again after an app restart.
        val restored = store.apply(
            " sample-track ",
            "SAMPLE ARTIST",
            LyricFileParser.parse(
                "[00:01.20]မူရင်းစာသား\n[00:03.40]နောက်စာသား",
                8_000L
            ).lines
        )

        assertEquals("ပြင်ဆင်ထားသောစာသား", restored[0].text)
        assertEquals(original[0].startMs, restored[0].startMs)
        assertEquals(original[0].endMs, restored[0].endMs)
        assertFalse(restored[0].verifiedByAi)
        assertEquals("နောက်စာသား", restored[1].text)
    }

    @Test
    fun correctionsAreScopedToTrackIdentity() {
        val lines = LyricFileParser.parse("[00:02.00]Original", 5_000L).lines
        store.saveLine("Track A", "Artist", lines[0].startMs, "Corrected")

        val otherTrack = store.apply("Track B", "Artist", lines)
        assertEquals("Original", otherTrack[0].text)
    }
}
