package com.example.ai_cover

enum class MelodyMode(val labelEn: String, val labelMy: String) {
    ORIGINAL_MELODY_PRESERVATION("Original Melody Preservation", "မူရင်းတေးသွား ထိန်းသိမ်းမှု"),
    AI_CREATIVE_COVER("AI Creative Cover", "AI ဖန်တီးမှု Cover")
}

enum class SoundMode(val labelEn: String, val labelMy: String) {
    NATURAL_INSTRUMENT("Natural Instrument", "သဘာဝ တူရိယာသံ"),
    POLISHED_STUDIO("Polished Studio", "စတူဒီယို အချောသတ်အသံ")
}

enum class InstrumentOption(val labelEn: String, val labelMy: String, val isTraditionalMyanmar: Boolean = false) {
    ACOUSTIC_GUITAR("Acoustic Guitar", "Acoustic ဂစ်တာ"),
    CLASSICAL_GUITAR("Classical Guitar", "Classical ဂစ်တာ"),
    ELECTRIC_GUITAR("Electric Guitar", "Electric ဂစ်တာ"),
    PIANO_KEYBOARD("Piano / Keyboard", "စန္ဒရား / ကီးဘုတ်"),
    STRINGS("Strings Ensemble", "တယော / ကြိုးတပ်တူရိယာ"),
    DRUMS_PERCUSSION("Drums / Percussion", "ဒရမ် / စည်းဝါး"),
    BASS("Bass", "ဘေ့စ်ဂစ်တာ"),
    FLUTE_SAX("Flute / Saxophone", "ပလွေ / ဆက်ဆိုဖုန်း"),
    MYANMAR_SAUNG("Saung (စောင်း)", "စောင်း", true),
    MYANMAR_PATTALA("Pattala (ပတ္တလား)", "ပတ္တလား", true),
    MYANMAR_HSAING("Hsaing Waing (ဆိုင်းဝိုင်း)", "ဆိုင်းဝိုင်း", true)
}

enum class CoverStyle(val labelEn: String, val labelMy: String) {
    ORIGINAL("Original", "မူရင်းစတိုင်"),
    ACOUSTIC_UNPLUGGED("Acoustic / Unplugged", "Acoustic / Unplugged"),
    ROMANTIC_SOFT("Romantic / Soft", "ချိုမြိန်နူးညံ့"),
    POP_MODERN("Pop / Modern", "ခေတ်ပေါ် Pop"),
    ROCK_ALTERNATIVE("Rock / Alternative", "Rock / Alternative"),
    JAZZ_BLUES("Jazz / Blues", "Jazz / Blues"),
    CLASSICAL("Classical", "Classical"),
    CINEMATIC_ORCHESTRAL("Cinematic / Orchestral", "ရုပ်ရှင်ဆန် သံစုံတီးဝိုင်း"),
    LOFI_CHILL("Lo-fi / Chill", "Lo-fi / Chill"),
    AMBIENT("Ambient", "Ambient"),
    TRADITIONAL_MYANMAR("Traditional Myanmar", "မြန်မာ့ရိုးရာ"),
    CUSTOM("Custom", "စိတ်ကြိုက်ပုံစံ")
}

enum class TempoMode(val labelEn: String, val labelMy: String) {
    ORIGINAL("Original", "မူရင်းအမြန်နှုန်း"),
    SLOW("Slow (-15%)", "နှေး (-15%)"),
    NORMAL("Normal", "ပုံမှန်"),
    FAST("Fast (+15%)", "မြန် (+15%)"),
    MANUAL_BPM("Manual BPM", "BPM ကိုယ်တိုင်သတ်မှတ်")
}

enum class KeyMode(val labelEn: String, val labelMy: String) {
    ORIGINAL("Original Key", "မူရင်း Key"),
    MANUAL_KEY("Manual Key", "Key ကိုယ်တိုင်ရွေး"),
    AI_RECOMMENDATION("AI Recommendation", "AI အကြံပြု Key")
}

enum class CoverQuality(
    val labelEn: String,
    val labelMy: String,
    val sampleRateHz: Int,
    val bitDepth: Int
) {
    STANDARD("Standard (16-bit / 44.1 kHz)", "ပုံမှန် (16-bit / 44.1 kHz)", 44100, 16),
    HIGH("High (24-bit / 44.1 kHz)", "အဆင့်မြင့် (24-bit / 44.1 kHz)", 44100, 24),
    STUDIO("Studio Master (24-bit / 48 kHz)", "စတူဒီယို (24-bit / 48 kHz)", 48000, 24)
}

data class AiCoverArrangementPlan(
    val recommendedKey: String,
    val recommendedBpm: Int,
    val arrangementSummary: String,
    val instrumentRoles: List<String>,
    val vocalMixNotes: String,
    val generatedByCloud: Boolean
)

data class VocalEnhancementSettings(
    val noiseReduction: Float = 0.45f,
    val autoLevelControl: Boolean = true,
    val clarityBoost: Float = 0.35f,
    /** Restrained natural pitch correction capped <= 0.55f to preserve vocal identity (no robotic autotune). */
    val naturalPitchCorrection: Float = 0.25f,
    val reverbAmount: Float = 0.28f,
    val softEchoAmount: Float = 0.14f,
    val eqLowDb: Float = 1.0f,
    val eqMidDb: Float = 1.5f,
    val eqHighDb: Float = 2.0f,
    val dynamicCompression: Float = 0.40f
)

enum class ErrorFixWorkflow(val labelEn: String, val labelMy: String) {
    SUGGESTION_ONLY("Suggestion-Only", "အကြံပြုချက်သာပြ"),
    AUTO_FIX_AB("Auto-Fix + A/B Compare", "အလိုအလျောက်ပြင် + A/B နှိုင်းယှဉ်"),
    PER_CHANGE_REVIEW("Per-Change Accept/Reject", "တစ်ခုချင်း လက်ခံ/ပယ်ချ")
}

enum class VocalErrorType {
    PITCH_DRIFT,
    TIMING_LAG,
    CLIPPING_PEAK,
    BREATH_NOISE
}

enum class VocalErrorSeverity {
    LOW,
    MEDIUM,
    HIGH
}

data class VocalErrorIssue(
    val id: String,
    val timestampSec: Float,
    val type: VocalErrorType,
    val severity: VocalErrorSeverity,
    val description: String,
    val proposedFix: String,
    val accepted: Boolean? = null
)

data class MixMasterSettings(
    val vocalGainDb: Float = 0.5f,
    val instrumentalGainDb: Float = -2.0f,
    val timingAlignMs: Int = 0,
    val peakCeilingDb: Float = -1.0f,
    val autoMixApplied: Boolean = false,
    val autoMasterApplied: Boolean = false,
    val previewReady: Boolean = false,
    val previewListened: Boolean = false
)
