package com.example.lyrics

import android.content.Context
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Small metadata-only lyrics cache. Entries retain provider attribution and expiry.
 * Audio bytes are never stored or uploaded by this cache.
 */
data class CachedLyrics(
    val result: LyricsSearchResult,
    val source: String,
    val cachedAtEpochMs: Long
)

class LyricsCache(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "rz_lyrics_cache",
        Context.MODE_PRIVATE
    )

    fun get(request: LyricsSearchRequest, nowEpochMs: Long = System.currentTimeMillis()): CachedLyrics? {
        val key = cacheKey(request)
        val raw = preferences.getString(key, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val cachedAt = json.getLong("cachedAt")
            if (nowEpochMs - cachedAt !in 0..TTL_MS) {
                preferences.edit().remove(key).apply()
                return null
            }
            val resultJson = json.getJSONObject("result")
            CachedLyrics(
                result = LyricsSearchResult(
                    title = resultJson.optString("title"),
                    artist = resultJson.optString("artist"),
                    durationSeconds = if (resultJson.isNull("duration")) null else resultJson.optInt("duration"),
                    syncedLyrics = resultJson.optString("synced").takeIf { it.isNotBlank() && it != "null" },
                    plainLyrics = resultJson.optString("plain").takeIf { it.isNotBlank() && it != "null" }
                ),
                source = json.optString("source", SOURCE_LRCLIB),
                cachedAtEpochMs = cachedAt
            )
        }.getOrNull()
    }

    fun put(
        request: LyricsSearchRequest,
        result: LyricsSearchResult,
        source: String = SOURCE_LRCLIB,
        nowEpochMs: Long = System.currentTimeMillis()
    ) {
        if (!result.hasAnyLyrics) return
        val resultJson = JSONObject()
            .put("title", result.title)
            .put("artist", result.artist)
            .put("duration", result.durationSeconds ?: JSONObject.NULL)
            .put("synced", result.syncedLyrics ?: JSONObject.NULL)
            .put("plain", result.plainLyrics ?: JSONObject.NULL)
        val entry = JSONObject()
            .put("cachedAt", nowEpochMs)
            .put("source", source)
            .put("result", resultJson)
        preferences.edit().putString(cacheKey(request), entry.toString()).apply()
    }

    /** Removes all locally cached lyrics metadata. Returns the number of entries removed. */
    fun clearAll(): Int {
        val count = preferences.all.size
        preferences.edit().clear().commit()
        return count
    }

    private fun cacheKey(request: LyricsSearchRequest): String {
        val identity = listOf(
            normalize(request.title),
            normalize(request.artist.orEmpty()),
            request.durationSeconds?.let { (it / DURATION_BUCKET_SECONDS).toString() }.orEmpty()
        ).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "lyrics_$digest"
    }

    private fun normalize(value: String): String =
        value.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().replace(Regex("\\s+"), " ")

    companion object {
        const val SOURCE_LRCLIB = "LRCLIB"
        private const val TTL_MS = 30L * 24 * 60 * 60 * 1000
        private const val DURATION_BUCKET_SECONDS = 10
    }
}
