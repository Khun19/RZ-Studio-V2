package com.example.recording

/**
 * Voice mode requests Android's communication input path and optional platform
 * echo/noise processing. Studio mode requests the raw microphone source.
 */
enum class RecordingInputMode(val labelEn: String, val labelMy: String) {
    VOICE("Voice (Telegram-style)", "Voice Mode (Telegram ပုံစံ)"),
    STUDIO("Studio (Natural Mic)", "Studio Mode (မူရင်းမိုက်)")
}
