package com.example.lyrics

import android.content.Context
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Persists user-corrected lyric text locally, scoped to a normalized track identity.
 * Timestamp keys preserve the existing LRC timing; this store never claims alignment verification.
 */
class LyricsCorrectionStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        "rz_lyrics_corrections",
        Context.MODE_PRIVATE
    )

    fun saveLine(title: String, artist: String, startMs: Long, correctedText: String) {
        val clean = correctedText.trim()
        if (clean.isBlank()) return
        val key = trackKey(title, artist)
        val current = runCatching {
            JSONObject(preferences.getString(key, null) ?: "{}")
        }.getOrDefault(JSONObject())
        current.put(startMs.toString(), clean)
        preferences.edit().putString(key, current.toString()).apply()
    }

    fun apply(title: String, artist: String, lines: List<LyricLine>): List<LyricLine> {
        if (lines.isEmpty()) return lines
        val corrections = runCatching {
            JSONObject(preferences.getString(trackKey(title, artist), null) ?: "{}")
        }.getOrNull() ?: return lines
        return lines.map { line ->
            val corrected = corrections.optString(line.startMs.toString()).takeIf { it.isNotBlank() }
                ?: return@map line
            line.copy(
                text = corrected,
                words = MyanmarSyllableSegmenter.tokenizeLine(corrected),
                verifiedByAi = false
            )
        }
    }

    fun clearAll(): Int {
        val count = preferences.all.size
        preferences.edit().clear().commit()
        return count
    }

    private fun trackKey(title: String, artist: String): String {
        val identity = listOf(normalize(title), normalize(artist)).joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "track_$digest"
    }

    private fun normalize(value: String): String =
        value.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim().replace(Regex("\\s+"), " ")
}
