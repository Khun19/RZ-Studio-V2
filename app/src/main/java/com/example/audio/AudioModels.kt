package com.example.audio

enum class AudioRouteType {
    WIRED_HEADSET,
    USB_AUDIO,
    BLUETOOTH_HEADPHONES,
    INTERNAL_SPEAKER
}

data class AudioRouteStatus(
    val routeType: AudioRouteType = AudioRouteType.INTERNAL_SPEAKER,
    val deviceName: String = "Internal Speaker",
    val liveMonitoringEnabled: Boolean = false,
    val feedbackGuardBlocked: Boolean = true,
    val bluetoothLatencyWarning: Boolean = false,
    val bluetoothLatencyMs: Int = 0
)

data class LiveAudioTelemetry(
    val rmsDb: Float = -60f,
    val peakDb: Float = -60f,
    val detectedPitchHz: Float = 0f,
    val targetPitchHz: Float = 196f,
    val noteName: String = "--",
    val centsOff: Float = 0f,
    val timingDriftMs: Int = 0,
    val rhythmStability: Float = 0.88f,
    val clippingDetected: Boolean = false,
    val waveformSamples: List<Float> = List(48) { 0.05f }
)

data class AudioSourceHardwareInfo(
    val sourceSampleRateHz: Int = 44100,
    val sourceBitDepth: Int = 16,
    val sourceChannels: Int = 2,
    val recordingSampleRateHz: Int = 44100,
    val recordingBitDepth: Int = 16,
    val isPermittedStreamLink: Boolean = false,
    val sourceFormatLabel: String = "WAV 16-bit / 44.1 kHz"
) {
    /**
     * Honest quality rule: unlock 24-bit/48kHz Studio export ONLY when both
     * source and recording paths genuinely capture/support >= 48kHz and 24-bit.
     */
    val supportsGenuine24Bit48kStudio: Boolean
        get() = sourceSampleRateHz >= 48000 &&
            recordingSampleRateHz >= 48000 &&
            sourceBitDepth >= 24 &&
            recordingBitDepth >= 24
}
