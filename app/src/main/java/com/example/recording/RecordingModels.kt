package com.example.recording

enum class RecordingMode(val labelEn: String, val labelMy: String) {
    ONE_TAKE("One-Take", "တစ်ကြိမ်တည်း အစအဆုံး"),
    MULTI_TAKE("Multi-Take", "အပိုင်းလိုက် အကြိမ်များစွာ"),
    PUNCH_IN("Punch-In", "အပိုင်းဖြတ် ပြန်သွင်း")
}

enum class RecordingLifecycleState {
    IDLE,
    RECORDING,
    PAUSED_BY_USER,
    PAUSED_BY_CALL,
    RECOVERED_DRAFT
}

data class DraftCheckpoint(
    val draftId: String,
    val songTitle: String,
    val takeNumber: Int,
    val mode: RecordingMode,
    val elapsedMs: Long,
    val filePath: String,
    val bluetoothCompensationMs: Int,
    val savedAtEpochMs: Long
)
