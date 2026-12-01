package com.example.coaching

import com.example.audio.LiveAudioTelemetry
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Computes real-time non-intrusive feedback meters during singing
 * and builds Performance Scorecards (no separate curriculum/exercise module).
 */
class VocalCoachEngine {

    private var pitchAccSum = 0.0
    private var timingAccSum = 0.0
    private var rhythmSum = 0.0
    private var qualitySum = 0.0
    private var frameCount = 0

    fun resetSessionAccumulators() {
        pitchAccSum = 0.0
        timingAccSum = 0.0
        rhythmSum = 0.0
        qualitySum = 0.0
        frameCount = 0
    }

    fun evaluateLiveFrame(telemetry: LiveAudioTelemetry): LiveCoachMetrics {
        if (telemetry.rmsDb < -48f) {
            return LiveCoachMetrics(
                pitchAccuracyPct = 0,
                timingAccuracyPct = 0,
                rhythmStabilityPct = 0,
                volumeControlPct = 20,
                activeCueEn = "Listening for vocal phrase...",
                activeCueMy = "သီဆိုသံကို စောင့်ဆိုင်းနေပါသည်..."
            )
        }

        val pitchPct = (100f - abs(telemetry.centsOff) * 1.6f).roundToInt().coerceIn(40, 99)
        val timingPct = (100 - abs(telemetry.timingDriftMs) * 1.1f).roundToInt().coerceIn(45, 99)
        val rhythmPct = (telemetry.rhythmStability * 100f).roundToInt().coerceIn(50, 99)
        val volPct = when {
            telemetry.clippingDetected -> 58
            telemetry.rmsDb in -24f..-8f -> 95
            telemetry.rmsDb in -34f..-24f -> 82
            else -> 68
        }

        frameCount++
        pitchAccSum += pitchPct
        timingAccSum += timingPct
        rhythmSum += rhythmPct
        qualitySum += volPct

        val (cueEn, cueMy) = when {
            telemetry.clippingDetected ->
                "Pull back slightly from mic on loud peaks" to "အသံအရမ်းမြင့်ချိန် မိုက်ခရိုဖုန်းနှင့် အနည်းငယ်ခွာဆိုပါ"
            telemetry.centsOff > 15f ->
                "Slightly sharp (+${telemetry.centsOff.toInt()}c) • Relax throat" to "အသံအနည်းငယ်မြင့်နေပါသည် (+${telemetry.centsOff.toInt()}c)"
            telemetry.centsOff < -15f ->
                "Slightly flat (${telemetry.centsOff.toInt()}c) • Support breath" to "အသံအနည်းငယ်နိမ့်နေပါသည် (${telemetry.centsOff.toInt()}c)"
            else ->
                "Locked on pitch & groove!" to "သံစဉ်နှင့် စည်းချက် တိကျကောင်းမွန်ပါသည်!"
        }

        return LiveCoachMetrics(
            pitchAccuracyPct = pitchPct,
            timingAccuracyPct = timingPct,
            rhythmStabilityPct = rhythmPct,
            volumeControlPct = volPct,
            activeCueEn = cueEn,
            activeCueMy = cueMy
        )
    }

    fun finalizeScorecard(trackTitle: String, isBurmeseUi: Boolean): PerformanceScorecard {
        val count = frameCount.coerceAtLeast(1)
        val pitch = if (frameCount > 0) (pitchAccSum / count).roundToInt().coerceIn(55, 98) else 86
        val timing = if (frameCount > 0) (timingAccSum / count).roundToInt().coerceIn(55, 98) else 84
        val rhythm = if (frameCount > 0) (rhythmSum / count).roundToInt().coerceIn(55, 98) else 89
        val voiceQ = if (frameCount > 0) (qualitySum / count).roundToInt().coerceIn(55, 98) else 88
        val overall = ((pitch * 0.30) + (timing * 0.25) + (rhythm * 0.20) + (voiceQ * 0.25)).roundToInt()

        val tips = if (isBurmeseUi) {
            listOf(
                "အသံတည်ငြိမ်မှု ($pitch%) ကောင်းမွန်သော်လည်း စာပိုဒ်အဆုံးသတ်များတွင် လေထိန်းအား ပိုပေးပါ။",
                "စည်းချက်လိုက်နိုင်မှု ($rhythm%) ကို ထိန်းသိမ်းရန် ဒရမ်နှင့် ဘေ့စ်သံကို အာရုံစိုက်ပါ။"
            )
        } else {
            listOf(
                "Maintain steady breath support on phrase endings to raise pitch stability ($pitch%).",
                "Keep mic distance consistent during chorus peaks for cleaner dynamic control ($voiceQ%)."
            )
        }

        return PerformanceScorecard(
            id = "sc_${System.currentTimeMillis()}",
            trackTitle = trackTitle,
            timestampEpochMs = System.currentTimeMillis(),
            overallScore = overall,
            pitchScore = pitch,
            timingScore = timing,
            rhythmScore = rhythm,
            voiceQualityScore = voiceQ,
            tips = tips,
            isAiGeneratedTips = false
        )
    }
}
