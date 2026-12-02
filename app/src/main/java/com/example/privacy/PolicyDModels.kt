package com.example.privacy

enum class DeviceCapabilityTier(
    val labelEn: String,
    val labelMy: String,
    val maxFftBins: Int,
    val preferredSampleRate: Int,
    val maxPolyphonyLayers: Int,
    val supportsRealtimeReverb: Boolean
) {
    HIGH_PERFORMANCE(
        labelEn = "Pro DSP Tier (High RAM)",
        labelMy = "စွမ်းဆောင်ရည်မြင့် DSP အဆင့်",
        maxFftBins = 2048,
        preferredSampleRate = 48000,
        maxPolyphonyLayers = 8,
        supportsRealtimeReverb = true
    ),
    BALANCED(
        labelEn = "Balanced Studio Tier",
        labelMy = "မျှတသော စတူဒီယို အဆင့်",
        maxFftBins = 1024,
        preferredSampleRate = 48000,
        maxPolyphonyLayers = 5,
        supportsRealtimeReverb = true
    ),
    LOW_RAM_LITE(
        labelEn = "Low-RAM Safe Mode",
        labelMy = "RAM နည်း စက်များအတွက် သက်သာမုဒ်",
        maxFftBins = 512,
        preferredSampleRate = 44100,
        maxPolyphonyLayers = 3,
        supportsRealtimeReverb = false
    )
}

data class DeviceCapabilities(
    val tier: DeviceCapabilityTier,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val hasLowLatencyAudio: Boolean,
    val hasProAudio: Boolean,
    val hardwareSampleRateHz: Int
)

enum class CloudAiTaskType(
    val titleEn: String,
    val titleMy: String,
    val dataUploadedEn: String,
    val dataUploadedMy: String,
    val estimatedCostEn: String,
    val estimatedCostMy: String
) {
    LYRIC_VERIFICATION(
        titleEn = "AI Lyric Verification & Myanmar/English Word Confidence",
        titleMy = "AI စာသားစစ်ဆေးခြင်းနှင့် မြန်မာ/အင်္ဂလိပ် စကားလုံးတိကျမှု စစ်ဆေးခြင်း",
        dataUploadedEn = "Current lyric lines, song title, and timing markers (no raw microphone audio uploaded).",
        dataUploadedMy = "လက်ရှိသီချင်းစာသားများ၊ ခေါင်းစဉ်နှင့် အချိန်မှတ်တမ်းများ (အသံဖိုင်မပါဝင်ပါ)။",
        estimatedCostEn = "~1,200 tokens via Gemini 4 Carbon (High Thinking) • Standard mobile data (~18 KB).",
        estimatedCostMy = "Gemini 4 Carbon (High Thinking) ဖြင့် ~1,200 tokens • အင်တာနက်ဒေတာ ~18 KB ခန့်။"
    ),
    COVER_ARRANGEMENT(
        titleEn = "AI Cover Arrangement & Key/Tempo Recommendation",
        titleMy = "AI Cover တေးသွားဖွဲ့စည်းမှုနှင့် Key/Tempo အကြံပြုချက်",
        dataUploadedEn = "Song title, selected instruments, style, melody preservation mode, and vocal range stats.",
        dataUploadedMy = "သီချင်းခေါင်းစဉ်၊ ရွေးချယ်ထားသော တူရိယာများ၊ စတိုင်နှင့် အသံအတက်အကျ အချက်အလက်များ။",
        estimatedCostEn = "~1,800 tokens via Gemini 4 Carbon (High Thinking) • Standard mobile data (~24 KB).",
        estimatedCostMy = "Gemini 4 Carbon (High Thinking) ဖြင့် ~1,800 tokens • အင်တာနက်ဒေတာ ~24 KB ခန့်။"
    ),
    VOCAL_ERROR_DETECTION(
        titleEn = "AI Post-Recording Vocal Error Detection",
        titleMy = "အသံသွင်းပြီးနောက် AI အသံအမှား ရှာဖွေပြင်ဆင်မှု",
        dataUploadedEn = "Anonymized pitch/timing/dB contour summary and lyric timestamps (raw voice file stays local).",
        dataUploadedMy = "Pitch/Timing/dB ဂရပ်အချက်အလက် အနှစ်ချုပ်များသာ (မူရင်းအသံဖိုင် ဖုန်းထဲတွင်သာ ကျန်ရှိမည်)။",
        estimatedCostEn = "~1,600 tokens via Gemini 4 Carbon (High Thinking) • Standard mobile data (~22 KB).",
        estimatedCostMy = "Gemini 4 Carbon (High Thinking) ဖြင့် ~1,600 tokens • အင်တာနက်ဒေတာ ~22 KB ခန့်။"
    ),
    COACH_INSIGHTS(
        titleEn = "AI Vocal Coach Deep Performance Insights",
        titleMy = "AI အသံနည်းပြ၏ အသေးစိတ် တိုးတက်မှု အကြံပြုချက်များ",
        dataUploadedEn = "Pitch, Timing, Rhythm, Voice Quality scores and recent session trend summary.",
        dataUploadedMy = "Pitch, Timing, Rhythm, Voice Quality ရမှတ်များနှင့် ယခင်မှတ်တမ်း အနှစ်ချုပ်များ။",
        estimatedCostEn = "~1,100 tokens via Gemini 4 Carbon (High Thinking) • Standard mobile data (~15 KB).",
        estimatedCostMy = "Gemini 4 Carbon (High Thinking) ဖြင့် ~1,100 tokens • အင်တာနက်ဒေတာ ~15 KB ခန့်။"
    )
}

data class CloudAiConsentRequest(
    val taskType: CloudAiTaskType,
    val retentionPolicyEn: String = "Zero cloud retention: Temporary session payloads are discarded immediately after processing and never stored or used for training.",
    val retentionPolicyMy: String = "Cloud တွင် သိမ်းဆည်းခြင်းမရှိပါ - လုပ်ဆောင်ပြီးသည်နှင့် ယာယီဖိုင်များကို ချက်ချင်းဖျက်ပစ်မည်ဖြစ်ပြီး AI လေ့ကျင့်ရေးအတွက် အသုံးမပြုပါ။",
    val onApproveCloud: () -> Unit,
    val onUseOnDeviceFallback: () -> Unit
)

sealed interface AiOperationState<out T> {
    data object Idle : AiOperationState<Nothing>
    data class Running(val message: String, val isCloud: Boolean) : AiOperationState<Nothing>
    data class Success<T>(val data: T, val usedCloud: Boolean) : AiOperationState<T>
    data class Error(val message: String) : AiOperationState<Nothing>
}
