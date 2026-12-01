package com.example.lyrics

enum class LyricViewMode {
    THREE_LINE_SYNC,
    SINGLE_LINE_FOCUS
}

data class LyricWord(
    val text: String,
    val confidence: Float = 0.96f,
    val isUncertain: Boolean = false,
    val suggestedCorrection: String? = null
)

data class LyricLine(
    val id: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<LyricWord>,
    val languageTag: String = "my-EN",
    val verifiedByAi: Boolean = false
)

data class BuiltInStudioSong(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String,
    val bpm: Int,
    val musicalKey: String,
    val durationMs: Long,
    val coverDrawableName: String,
    val lyrics: List<LyricLine>,
    val rootFreqHz: Float
)
