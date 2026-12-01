package com.example.coaching

data class LiveCoachMetrics(
    val pitchAccuracyPct: Int = 88,
    val timingAccuracyPct: Int = 86,
    val rhythmStabilityPct: Int = 90,
    val volumeControlPct: Int = 85,
    val activeCueEn: String = "Steady pitch center • Warm dynamics",
    val activeCueMy: String = "အသံတည်ငြိမ်မှု ကောင်းမွန်နေပါသည်"
)

data class PerformanceScorecard(
    val id: String,
    val trackTitle: String,
    val timestampEpochMs: Long,
    val overallScore: Int,
    val pitchScore: Int,
    val timingScore: Int,
    val rhythmScore: Int,
    val voiceQualityScore: Int,
    val tips: List<String>,
    val isAiGeneratedTips: Boolean = false
)
