package com.example

import android.content.Context
import com.example.lyrics.LyricsCache
import com.example.lyrics.LyricsSearchRequest
import com.example.lyrics.LyricsSearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LyricsCacheTests {
    private lateinit var cache: LyricsCache

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("rz_lyrics_cache", Context.MODE_PRIVATE)
            .edit().clear().commit()
        cache = LyricsCache(context)
    }

    @Test
    fun storesLyricsWithProviderAttributionAndReturnsThem() {
        val request = LyricsSearchRequest("Sample Song", "Sample Artist", 180)
        val result = LyricsSearchResult(
            title = "Sample Song",
            artist = "Sample Artist",
            durationSeconds = 180,
            syncedLyrics = "[00:01.00]Hello",
            plainLyrics = "Hello"
        )

        cache.put(request, result, source = "LRCLIB", nowEpochMs = 1_000_000L)
        val cached = cache.get(request, nowEpochMs = 1_000_001L)

        assertNotNull(cached)
        assertEquals("LRCLIB", cached?.source)
        assertEquals(result.syncedLyrics, cached?.result?.syncedLyrics)
        assertEquals(1_000_000L, cached?.cachedAtEpochMs)
    }

    @Test
    fun clearAllRemovesCachedLyricsEntries() {
        val first = LyricsSearchRequest("First Song", "Artist", 180)
        val second = LyricsSearchRequest("Second Song", "Artist", 210)
        cache.put(first, LyricsSearchResult("First Song", "Artist", 180, "[00:01.00]One", null))
        cache.put(second, LyricsSearchResult("Second Song", "Artist", 210, "[00:01.00]Two", null))

        assertEquals(2, cache.clearAll())
        assertNull(cache.get(first))
        assertNull(cache.get(second))
    }

    @Test
    fun expiredCacheEntryIsNotReturned() {
        val request = LyricsSearchRequest("Old Song", "Artist", 200)
        val result = LyricsSearchResult(
            title = "Old Song",
            artist = "Artist",
            durationSeconds = 200,
            syncedLyrics = "[00:01.00]Old",
            plainLyrics = null
        )

        cache.put(request, result, nowEpochMs = 1_000L)
        assertNull(cache.get(request, nowEpochMs = 1_000L + 30L * 24 * 60 * 60 * 1000 + 1L))
    }
}
