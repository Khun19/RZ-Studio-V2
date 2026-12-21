package com.example.coaching

import com.example.ai_cover.VocalErrorIssue
import com.example.ai_cover.VocalErrorSeverity
import com.example.ai_cover.VocalErrorType
import kotlin.math.abs

/**
 * Turns a [VocalTakeAnalysis] into the reviewable issue list shown in the
 * AI Cover & Mix screen. Only problems that were actually measured in the take
 * are reported, each at its own timestamp in the recording.
 */
object VocalErrorReporter {

    fun build(analysis: VocalTakeAnalysis, isBurmeseUi: Boolean): Pair<String, List<VocalErrorIssue>> {
        val issues = mutableListOf<VocalErrorIssue>()

        analysis.clippingAtSec?.let { at ->
            issues += VocalErrorIssue(
                id = "local_clip_${(at * 10).toInt()}",
                timestampSec = at,
                type = VocalErrorType.CLIPPING_PEAK,
                severity = VocalErrorSeverity.HIGH,
                description = if (isBurmeseUi) {
                    "အသံအမြင့်ဆုံးအပိုင်းတွင် ${formatDb(analysis.peakDb)} dBFS ထိ Peak မြင့်တက်နေပါသည်"
                } else {
                    "High peak transient (${formatDb(analysis.peakDb)} dBFS) clipped at this point"
                },
                proposedFix = if (isBurmeseUi) {
                    "Soft-knee Compressor နှင့် Peak Limiter (-1.5 dBTP) ဖြင့် ထိန်းညှိမည်"
                } else {
                    "Apply soft-knee 3:1 compression & -1.5 dBTP de-clipping"
                }
            )
        }

        analysis.pitchDriftAtSec?.let { at ->
            val cents = abs(analysis.avgCentsOff).toInt()
            val directionEn = if (analysis.avgCentsOff < 0) "flat" else "sharp"
            issues += VocalErrorIssue(
                id = "local_pitch_${(at * 10).toInt()}",
                timestampSec = at,
                type = VocalErrorType.PITCH_DRIFT,
                severity = if (abs(analysis.avgCentsOff) > 25f) VocalErrorSeverity.HIGH else VocalErrorSeverity.MEDIUM,
                description = if (isBurmeseUi) {
                    "ဤအပိုင်းတွင် အသံ $cents cents ခန့် နိမ့်/မြင့် လွဲနေပါသည်"
                } else {
                    "Pitch sits about $cents cents $directionEn of the song root through this passage"
                },
                proposedFix = if (isBurmeseUi) {
                    "သဘာဝအသံမပျက် ၃၅% ခန့်သာ Pitch ညှိပေးမည်"
                } else {
                    "Apply 35% restrained pitch centering (natural vibrato preserved)"
                }
            )
        }

        if (abs(analysis.timingDriftMs) > 25) {
            issues += VocalErrorIssue(
                id = "local_timing_${abs(analysis.timingDriftMs)}",
                timestampSec = analysis.onsetSec,
                type = VocalErrorType.TIMING_LAG,
                severity = if (abs(analysis.timingDriftMs) > 90) VocalErrorSeverity.MEDIUM else VocalErrorSeverity.LOW,
                description = if (isBurmeseUi) {
                    "တေးသွားစတင်ချိန်သည် စည်းချက်နှင့် ${abs(analysis.timingDriftMs)} ms ကွာဟနေပါသည်"
                } else {
                    "Phrase onset lands ${abs(analysis.timingDriftMs)}ms off the beat grid"
                },
                proposedFix = if (isBurmeseUi) {
                    "စာသားနှင့် စည်းချက် ညီညာစေရန် ${-analysis.timingDriftMs} ms ရွှေ့ညှိမည်"
                } else {
                    "Micro-align phrase onset by ${-analysis.timingDriftMs}ms"
                }
            )
        }

        analysis.breathNoiseAtSec?.let { at ->
            issues += VocalErrorIssue(
                id = "local_breath_${(at * 10).toInt()}",
                timestampSec = at,
                type = VocalErrorType.BREATH_NOISE,
                severity = VocalErrorSeverity.LOW,
                description = if (isBurmeseUi) {
                    "စာပိုဒ်အစတွင် အသက်ရှူသံနှင့် ပတ်ဝန်းကျင် ဆူညံသံ အနည်းငယ် ပါဝင်နေပါသည်"
                } else {
                    "Audible room floor & breath transient before the first phrase"
                },
                proposedFix = if (isBurmeseUi) {
                    "သဘာဝ Noise Gate (-48 dB) ဖြင့် သန့်စင်မည်"
                } else {
                    "Gentle -48 dB adaptive noise reduction"
                }
            )
        }

        val summary = when {
            issues.isEmpty() && isBurmeseUi ->
                "စက်တွင်း စစ်ဆေးမှုအရ ပြင်ဆင်ရန် လိုအပ်သော အချက် မတွေ့ပါ။"
            issues.isEmpty() ->
                "On-device scan found no correctable issues in this take."
            isBurmeseUi ->
                "စက်တွင်း စစ်ဆေးမှုအရ ပြင်ဆင်နိုင်သော အချက် ${issues.size} ခု တွေ့ရှိပါသည်။"
            else ->
                "On-device DSP scan found ${issues.size} non-destructive vocal refinement(s)."
        }
        return summary to issues
    }

    private fun formatDb(value: Float): String = String.format(java.util.Locale.US, "%.1f", value)
}
