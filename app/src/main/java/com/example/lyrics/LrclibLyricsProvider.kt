package com.example.lyrics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.util.Locale
import kotlin.math.abs

/**
 * Public LRCLIB integration. It only retrieves lyrics; it does not claim that
 * plain lyrics have verified timestamps or that provider text is authoritative.
 */
data class LyricsSearchRequest(
    val title: String,
    val artist: String? = null,
    val durationSeconds: Int? = null
)

data class LyricsSearchResult(
    val title: String,
    val artist: String,
    val durationSeconds: Int?,
    val syncedLyrics: String?,
    val plainLyrics: String?
) {
    val hasSyncedLyrics: Boolean get() = !syncedLyrics.isNullOrBlank()
    val hasAnyLyrics: Boolean get() = hasSyncedLyrics || !plainLyrics.isNullOrBlank()
}

interface LyricsProvider {
    suspend fun search(request: LyricsSearchRequest): LyricsSearchResult?
}

class LrclibLyricsProvider(
    private val connectTimeoutMs: Int = 7_000,
    private val readTimeoutMs: Int = 7_000
) : LyricsProvider {

    override suspend fun search(request: LyricsSearchRequest): LyricsSearchResult? =
        withContext(Dispatchers.IO) {
            val title = request.title.trim()
            if (title.isBlank()) return@withContext null

            val query = buildString {
                append("track_name=").append(encode(title))
                request.artist?.trim()?.takeIf { it.isNotEmpty() }?.let {
                    append("&artist_name=").append(encode(it))
                }
            }
            val connection = (URL("https://lrclib.net/api/search?$query").openConnection() as HttpURLConnection)
            try {
                connection.requestMethod = "GET"
                connection.connectTimeout = connectTimeoutMs
                connection.readTimeout = readTimeoutMs
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("User-Agent", "RZ-Studio-V2/1.0 (Android lyrics lookup)")
                if (connection.responseCode !in 200..299) return@withContext null
                val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val results = JSONArray(body)
                val candidates = (0 until results.length()).mapNotNull { index ->
                    runCatching { results.getJSONObject(index).toLyricsResult() }.getOrNull()
                }.filter { it.hasAnyLyrics }
                candidates
                    .map { it to scoreCandidate(it, request) }
                    .filter { it.second >= MIN_MATCH_SCORE }
                    .maxByOrNull { it.second }
                    ?.first
            } finally {
                connection.disconnect()
            }
        }

    internal fun scoreCandidate(candidate: LyricsSearchResult, request: LyricsSearchRequest): Int {
        val wantedTitle = normalize(request.title)
        val actualTitle = normalize(candidate.title)
        if (wantedTitle.isBlank() || actualTitle.isBlank()) return 0
        var score = when {
            wantedTitle == actualTitle -> 70
            actualTitle.contains(wantedTitle) || wantedTitle.contains(actualTitle) -> 45
            else -> 0
        }
        val wantedArtist = request.artist?.let(::normalize).orEmpty()
        val actualArtist = normalize(candidate.artist)
        if (wantedArtist.isNotBlank() && actualArtist.isNotBlank()) {
            score += when {
                wantedArtist == actualArtist -> 20
                actualArtist.contains(wantedArtist) || wantedArtist.contains(actualArtist) -> 10
                else -> -15
            }
        }
        val wantedDuration = request.durationSeconds
        val actualDuration = candidate.durationSeconds
        if (wantedDuration != null && wantedDuration > 0 && actualDuration != null && actualDuration > 0) {
            val difference = abs(wantedDuration - actualDuration).toDouble() / wantedDuration
            // A large duration mismatch is usually a different recording, remix, or live version.
            // Do not let a strong title/artist match override this hard mismatch.
            if (difference > MAX_DURATION_DIFFERENCE) return 0
            score += when {
                difference <= 0.03 -> 10
                difference <= 0.08 -> 5
                else -> 0
            }
        }
        return score
    }

    private fun org.json.JSONObject.toLyricsResult() = LyricsSearchResult(
        title = optString("trackName"),
        artist = optString("artistName"),
        durationSeconds = if (isNull("duration")) null else optDouble("duration").toInt(),
        syncedLyrics = optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" },
        plainLyrics = optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
    )

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun normalize(value: String): String = value
        .lowercase(Locale.ROOT)
        .replace(Regex("""\([^)]*\)"""), " ")
        .replace(Regex("""\[[^]]*]"""), " ")
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()
        .replace(Regex("""\s+"""), " ")

    companion object {
        private const val MIN_MATCH_SCORE = 60
        private const val MAX_DURATION_DIFFERENCE = 0.20
    }
}


/** UI-visible state for the import -> automatic lyrics discovery flow. */
enum class LyricsLookupPhase {
    IDLE,
    SEARCHING,
    FOUND_SYNCED,
    FOUND_UNSYNCED,
    NOT_FOUND,
    ERROR
}

data class LyricsLookupState(
    val phase: LyricsLookupPhase = LyricsLookupPhase.IDLE,
    val searchedTitle: String? = null,
    val matchedTitle: String? = null,
    val matchedArtist: String? = null,
    val provider: String? = null,
    val fromCache: Boolean = false,
    val detail: String? = null
)
