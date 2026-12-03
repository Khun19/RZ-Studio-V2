package com.example.lyrics

/**
 * Parses user-supplied LRC or plain-text lyrics.
 *
 * LRC timestamps are preserved exactly (including centisecond/millisecond precision).
 * Plain text is only provisionally distributed across the known audio duration; it is
 * explicitly marked untimed so the UI must not present those estimates as verified sync.
 */
data class ParsedLyrics(
    val lines: List<LyricLine>,
    private val timestamp = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""(?im)^\s*\[offset:([+-]?\d+)]\s*$""")
    private val metadataTag = Regex("""(?im)^\s*\[(?:ar|al|ti|au|by|re|ve|length|la|kana):[^]]*]\s*$""")

object LyricFileParser {
    private val timestamp = Regex("""\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]""")
    private val offsetTag = Regex("""(?im)^\\s*\\[offset:([+-]?\\d+)]\\s*$""")
    private val metadataTag = Regex("""(?im)^\\s*\\[(?:ar|al|ti|au|by|re|ve|length|la|kana):[^]]*]\\s*$""")

    fun parse(content: String, durationMs: Long = 0L): ParsedLyrics {
        val normalized = content.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        require(normalized.isNotBlank()) { "Lyrics file is empty." }

        val offsetMs = offsetTag.find(normalized)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val lyricLines = normalized.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filterNot { metadataTag.matches(it) || offsetTag.matches(it) }
            .toList()

        val timed = mutableListOf<Pair<Long, String>>()
        lyricLines.forEach { line ->
            val matches = timestamp.findAll(line).toList()
            if (matches.isEmpty()) return@forEach
            val lyricText = line.substring(matches.last().range.last + 1).trim()
            if (lyricText.isBlank()) return@forEach
            matches.forEach { match ->
                val minutes = match.groupValues[1].toLong()
                val seconds = match.groupValues[2].toLong()
                val fractionText = match.groupValues[3]
                val fractionMs = when (fractionText.length) {
                    1 -> fractionText.toLong() * 100L
                    2 -> fractionText.toLong() * 10L
                    3 -> fractionText.toLong()
                    else -> 0L
                }
                val start = (minutes * 60_000L + seconds * 1_000L + fractionMs + offsetMs).coerceAtLeast(0L)
                timed += start to lyricText
            }
        }

        if (timed.isNotEmpty()) {
            val sorted = timed.sortedWith(compareBy<Pair<Long, String>> { it.first }.thenBy { it.second })
            val unique = sorted.distinctBy { it.first to it.second }
            val lines = unique.mapIndexed { index, (start, text) ->
                val nextStart = unique.getOrNull(index + 1)?.first
                val fallbackEnd = if (durationMs > start) durationMs else start + 4_000L
                val end = (nextStart ?: fallbackEnd).coerceAtLeast(start + 1L)
                LyricLine(
                    id = index,
                    startMs = start,
                    endMs = end,
                    text = text,
                    words = MyanmarSyllableSegmenter.tokenizeLine(text),
                    verifiedByAi = false
                )
            }
            return ParsedLyrics(lines, isTimestamped = true)
        }

        val plainLines = lyricLines
            .map { it.replace(Regex("""^\\[[^]]+\\]"""), "").trim() }
            .filter { it.isNotBlank() }
        require(plainLines.isNotEmpty()) { "No lyric text was found in the selected file." }
        val segmentDuration = if (durationMs > 0L) {
            (durationMs / plainLines.size).coerceAtLeast(1_000L)
        } else {
            4_000L
        }
        val lines = plainLines.mapIndexed { index, text ->
            val start = index * segmentDuration
            LyricLine(
                id = index,
                startMs = start,
                endMs = start + segmentDuration,
                text = text,
                words = MyanmarSyllableSegmenter.tokenizeLine(text),
                verifiedByAi = false
            )
        }
        return ParsedLyrics(
            lines = lines,
            isTimestamped = false,
            warnings = listOf("Plain-text lyrics have estimated timing. Adjust synchronization before singing.")
        )
    }
}
