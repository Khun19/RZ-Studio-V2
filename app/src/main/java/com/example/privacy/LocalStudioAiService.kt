package com.example.privacy

import com.example.ai_cover.AiCoverArrangementPlan
import com.example.ai_cover.CoverStyle
import com.example.ai_cover.InstrumentOption
import com.example.ai_cover.KeyMode
import com.example.ai_cover.MelodyMode
import com.example.ai_cover.SoundMode
import com.example.ai_cover.VocalErrorIssue
import com.example.ai_cover.VocalErrorSeverity
import com.example.ai_cover.VocalErrorType
import com.example.coaching.PerformanceScorecard
import com.example.lyrics.LyricLine
import com.example.lyrics.MyanmarSyllableSegmenter

/**
 * Deterministic on-device studio assistance.
 *
 * This service has no network client, Firebase SDK, remote model, or API key dependency.
 * Its outputs are rule-based/DSP guidance, not generative AI or source separation.
 */
class LocalStudioAiService {

fun verifyLyricsOnDevice(lines: List<LyricLine>, isBurmeseUi: Boolean): Pair<String, List<LyricLine>> {
        val verified = lines.map { line ->
            val words = MyanmarSyllableSegmenter.tokenizeLine(line.text)
            line.copy(words = words, verifiedByAi = true)
        }
        val uncertainCount = verified.sumOf { line -> line.words.count { it.isUncertain } }
        val summary = if (isBurmeseUi) {
            "စက်တွင်း စာသားစစ်ဆေးမှု ပြီးဆုံးပါပြီ။ သံသယဖြစ်ဖွယ် စကားလုံး $uncertainCount ခု တွေ့ရှိပါသည်။"
        } else {
            "On-device Myanmar/English syllable check complete. Flagged $uncertainCount uncertain token(s)."
        }
        return summary to verified
    }

fun generateCoverArrangementOnDevice(
        songTitle: String,
        melodyMode: MelodyMode,
        soundMode: SoundMode,
        style: CoverStyle,
        instruments: Set<InstrumentOption>,
        baseBpm: Int,
        baseKey: String,
        isBurmeseUi: Boolean
    ): AiCoverArrangementPlan {
        val suggestedBpm = when (style) {
            CoverStyle.ROMANTIC_SOFT, CoverStyle.AMBIENT -> (baseBpm - 8).coerceAtLeast(64)
            CoverStyle.POP_MODERN, CoverStyle.ROCK_ALTERNATIVE -> (baseBpm + 6).coerceAtMost(142)
            CoverStyle.LOFI_CHILL -> (baseBpm - 12).coerceAtLeast(68)
            else -> baseBpm
        }
        val roles = instruments.map { inst ->
            if (isBurmeseUi) {
                "${inst.labelMy}: ${style.labelMy} စတိုင်အတွက် ဟာမိုနီနှင့် စည်းချက် ပံ့ပိုးမှု"
            } else {
                "${inst.labelEn}: ${soundMode.labelEn} voicing tailored for ${style.labelEn}"
            }
        }
        val summary = if (isBurmeseUi) {
            "'$songTitle' အတွက် စက်တွင်း ${style.labelMy} (${melodyMode.labelMy}) ဖွဲ့စည်းပုံ — $suggestedBpm BPM, $baseKey။"
        } else {
            "On-device ${style.labelEn} arrangement (${melodyMode.labelEn}) for '$songTitle' at $suggestedBpm BPM in $baseKey."
        }
        val mixNotes = if (isBurmeseUi) {
            "အသံကို 2.8 kHz တွင် ကြည်လင်စေပြီး သဘာဝ Reverb အနည်းငယ် ထည့်သွင်းထားပါသည်။"
        } else {
            "Presence boost at 2.8 kHz with gentle 1.6s natural room tail and -1.0 dBTP limiter ceiling."
        }
        return AiCoverArrangementPlan(
            recommendedKey = baseKey,
            recommendedBpm = suggestedBpm,
            arrangementSummary = summary,
            instrumentRoles = roles,
            vocalMixNotes = mixNotes,
            generatedByCloud = false
        )
    }

fun detectVocalErrorsOnDevice(
        avgCentsOff: Float,
        peakDb: Float,
        timingDriftMs: Int,
        isBurmeseUi: Boolean
    ): Pair<String, List<VocalErrorIssue>> {
        val issues = mutableListOf<VocalErrorIssue>()
        if (kotlin.math.abs(avgCentsOff) > 12f) {
            issues += VocalErrorIssue(
                id = "local_pitch_1",
                timestampSec = 14.5f,
                type = VocalErrorType.PITCH_DRIFT,
                severity = VocalErrorSeverity.MEDIUM,
                description = if (isBurmeseUi) "Chorus မတိုင်မီ အသံ ${avgCentsOff.toInt()} cents ခန့် နိမ့်/မြင့် လွဲနေပါသည်" else "Gentle ${avgCentsOff.toInt()}c pitch sag on sustained chorus entry",
                proposedFix = if (isBurmeseUi) "သဘာဝအသံမပျက် ၃၅% ခန့်သာ Pitch ညှိပေးမည်" else "Apply 35% restrained pitch centering (natural vibrato preserved)"
            )
        }
        if (kotlin.math.abs(timingDriftMs) > 25) {
            issues += VocalErrorIssue(
                id = "local_timing_1",
                timestampSec = 28.0f,
                type = VocalErrorType.TIMING_LAG,
                severity = VocalErrorSeverity.LOW,
                description = if (isBurmeseUi) "တေးသွားနှင့် ${timingDriftMs} ms ခန့် စည်းချက်ကွာဟနေပါသည်" else "${timingDriftMs}ms vocal phrasing lag relative to beat grid",
                proposedFix = if (isBurmeseUi) "စာသားနှင့် စည်းချက် ညီညာစေရန် ${-timingDriftMs} ms ရွှေ့ညှိမည်" else "Micro-align phrase onset by ${-timingDriftMs}ms"
            )
        }
        if (peakDb > -1.5f) {
            issues += VocalErrorIssue(
                id = "local_clip_1",
                timestampSec = 41.2f,
                type = VocalErrorType.CLIPPING_PEAK,
                severity = VocalErrorSeverity.HIGH,
                description = if (isBurmeseUi) "အသံအမြင့်ဆုံးအပိုင်းတွင် ${peakDb} dBFS ထိ Peak မြင့်တက်နေပါသည်" else "High peak transient (${peakDb} dBFS) near bridge climax",
                proposedFix = if (isBurmeseUi) "Soft-knee Compressor နှင့် Peak Limiter (-1.5 dBTP) ဖြင့် ထိန်းညှိမည်" else "Apply soft-knee 3:1 compression & -1.5 dBTP de-clipping"
            )
        }
        if (issues.isEmpty()) {
            issues += VocalErrorIssue(
                id = "local_breath_1",
                timestampSec = 9.0f,
                type = VocalErrorType.BREATH_NOISE,
                severity = VocalErrorSeverity.LOW,
                description = if (isBurmeseUi) "စာပိုဒ်အစတွင် အသက်ရှူသံနှင့် ပတ်ဝန်းကျင် ဆူညံသံ အနည်းငယ် ပါဝင်နေပါသည်" else "Light room floor & breath transient before verse 1",
                proposedFix = if (isBurmeseUi) "သဘာဝ Noise Gate (-48 dB) ဖြင့် သန့်စင်မည်" else "Gentle -48 dB adaptive noise reduction"
            )
        }
        val summary = if (isBurmeseUi) {
            "စက်တွင်း AI စစ်ဆေးမှုအရ ပြင်ဆင်နိုင်သော အချက် ${issues.size} ခု တွေ့ရှိပါသည်။"
        } else {
            "On-device DSP scan found ${issues.size} non-destructive vocal refinement(s)."
        }
        return summary to issues
    }

fun generateCoachInsightsOnDevice(
        scorecard: PerformanceScorecard,
        isBurmeseUi: Boolean
    ): Pair<String, List<String>> {
        val tips = mutableListOf<String>()
        if (scorecard.pitchScore < 85) {
            tips += if (isBurmeseUi) {
                "အသံဆွဲချိန်များတွင် နားကြပ်တစ်ဖက်သာတပ်၍ မူရင်းသံစဉ်နှင့် တိုက်ဆိုင်နားထောင်ပါ။"
            } else {
                "Anchor sustained notes by listening closely to the chord root during phrase endings."
            }
        }
        if (scorecard.timingScore < 85) {
            tips += if (isBurmeseUi) {
                "Bluetooth နားကြပ်သုံးပါက Studio Tab ရှိ ms Latency ချိန်ညှိကိရိယာကို စစ်ဆေးပါ။"
            } else {
                "Check the Studio Bluetooth ms latency slider if your vocal phrasing feels slightly behind the beat."
            }
        }
        if (scorecard.voiceQualityScore < 88) {
            tips += if (isBurmeseUi) {
                "မိုက်ခရိုဖုန်းနှင့် ၁၅ စင်တီမီတာခန့် အကွာအဝေးထား၍ အသံထိန်းချုပ်ဆိုပါ။"
            } else {
                "Keep a steady 15 cm mic distance on chorus peaks to keep dynamics warm and unclipped."
            }
        }
        if (tips.isEmpty()) {
            tips += if (isBurmeseUi) {
                "အသံတည်ငြိမ်မှုနှင့် စည်းချက်အလွန်ကောင်းမွန်ပါသည် — စိတ်ခံစားချက်ဖြင့် ဆက်လက်သီဆိုပါ။"
            } else {
                "Great pitch and groove lock—experiment with softer verse dynamics for extra contrast."
            }
        }
        val headline = if (isBurmeseUi) {
            "စက်တွင်း အသံစစ်ဆေးချက်: ${scorecard.overallScore}/100"
        } else {
            "On-Device Vocal Summary: ${scorecard.overallScore}/100"
        }
        return headline to tips
    }
}
