package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.coaching.PerformanceScorecard
import com.example.privacy.AiOperationState
import com.example.ui.StudioViewModel
import com.example.ui.components.ChromeGlassCard
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.LocalStudioColors

@Composable
fun VocalCoachScreen(
    viewModel: StudioViewModel,
    strings: StudioStrings,
    language: AppLanguage
) {
    val ext = LocalStudioColors.current
    val isBurmese = language == AppLanguage.BURMESE

    val liveMetrics by viewModel.liveCoachMetrics.collectAsStateWithLifecycle()
    val scorecards by viewModel.scorecards.collectAsStateWithLifecycle()
    val insightState by viewModel.coachInsightState.collectAsStateWithLifecycle()

    val latestScorecard = scorecards.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Non-Intrusive Live Coach Meters
        item {
            ChromeGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.GraphicEq, contentDescription = null, tint = ext.accentCyan)
                    Text(strings.liveCoachTitle, style = MaterialTheme.typography.titleMedium)
                }

                Text(
                    text = if (isBurmese) liveMetrics.activeCueMy else liveMetrics.activeCueEn,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ext.accentCyan
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LiveMeterBar("Pitch", liveMetrics.pitchAccuracyPct, ext.accentCyan)
                    LiveMeterBar("Timing", liveMetrics.timingAccuracyPct, ext.safeEmerald)
                    LiveMeterBar("Rhythm", liveMetrics.rhythmStabilityPct, MaterialTheme.colorScheme.secondary)
                    LiveMeterBar("Volume", liveMetrics.volumeControlPct, ext.warnAmber)
                }
            }
        }

        // 2. Latest Performance Scorecard + Actionable Tips
        item {
            ChromeGlassCard {
                Text(strings.scorecardHistory, style = MaterialTheme.typography.titleMedium)

                if (latestScorecard == null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.TipsAndUpdates,
                            contentDescription = null,
                            tint = ext.accentCyan,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (isBurmese) {
                                "Studio Tab တွင် သီချင်းတစ်ပုဒ် သီဆိုသိမ်းဆည်းပြီးပါက သင့်အသံစွမ်းဆောင်ရည် ရမှတ်များ ဤနေရာတွင် ပေါ်လာပါမည်။"
                            } else {
                                "Record and save a take in the Studio tab to generate your detailed Performance Scorecard and trend chart."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    ScorecardSummaryCard(latestScorecard, isBurmese)

                    Spacer(Modifier.height(4.dp))

                    Button(
                        onClick = { viewModel.requestAiCoachTipsWithConsent(latestScorecard) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("request_ai_coach_tips_button")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.requestAiCoachTips)
                    }

                    when (val st = insightState) {
                        is AiOperationState.Running -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        is AiOperationState.Success -> {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "${st.data.first} (${if (st.usedCloud) "Gemini 4 Carbon" else "On-Device"})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = ext.accentCyan
                                    )
                                    st.data.second.forEach { tip ->
                                        Text("• $tip", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                        is AiOperationState.Error -> Text(st.message, color = ext.recordCrimson)
                        else -> Unit
                    }
                }
            }
        }

        // 3. Historical Performance Comparison Chart
        if (scorecards.isNotEmpty()) {
            item {
                ChromeGlassCard {
                    Text(
                        text = if (isBurmese) "ယခင်သီဆိုမှုများ နှိုင်းယှဉ်ဂရပ်" else "Historical Performance Comparison",
                        style = MaterialTheme.typography.titleMedium
                    )
                    HistoricalScoreTrendChart(
                        scorecards = scorecards.take(8).reversed(),
                        overallColor = ext.accentCyan,
                        pitchColor = ext.safeEmerald,
                        timingColor = ext.warnAmber
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        LegendDot("Overall", ext.accentCyan)
                        LegendDot("Pitch", ext.safeEmerald)
                        LegendDot("Timing", ext.warnAmber)
                    }

                    scorecards.take(6).forEach { sc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                sc.trackTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "Overall ${sc.overallScore} • P:${sc.pitchScore} T:${sc.timingScore} R:${sc.rhythmScore}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.accentCyan
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveMeterBar(label: String, pct: Int, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text("$pct%", style = MaterialTheme.typography.labelSmall, color = color)
        }
        LinearProgressIndicator(
            progress = { (pct / 100f).coerceIn(0f, 1f) },
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
        )
    }
}

@Composable
private fun ScorecardSummaryCard(sc: PerformanceScorecard, isBurmese: Boolean) {
    val ext = LocalStudioColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${sc.overallScore}",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = ext.accentCyan
                )
                Text("/100", style = MaterialTheme.typography.labelSmall)
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(sc.trackTitle, style = MaterialTheme.typography.titleMedium)
            Text(
                if (isBurmese) {
                    "Pitch ${sc.pitchScore}% • Timing ${sc.timingScore}% • Rhythm ${sc.rhythmScore}% • Quality ${sc.voiceQualityScore}%"
                } else {
                    "Pitch ${sc.pitchScore}% • Timing ${sc.timingScore}% • Rhythm ${sc.rhythmScore}% • Quality ${sc.voiceQualityScore}%"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    sc.tips.forEach { tip ->
        Text("• $tip", style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun HistoricalScoreTrendChart(
    scorecards: List<PerformanceScorecard>,
    overallColor: Color,
    pitchColor: Color,
    timingColor: Color
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f))
            .padding(12.dp)
    ) {
        if (scorecards.size == 1) {
            val s = scorecards.first()
            val yO = size.height * (1f - s.overallScore / 100f)
            drawCircle(overallColor, radius = 8f, center = Offset(size.width / 2f, yO))
            return@Canvas
        }

        fun drawSeries(values: List<Int>, color: Color) {
            val path = Path()
            val stepX = size.width / (values.size - 1).coerceAtLeast(1)
            values.forEachIndexed { i, v ->
                val x = i * stepX
                val y = size.height * (1f - (v.coerceIn(0, 100) / 100f))
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                drawCircle(color, radius = 5f, center = Offset(x, y))
            }
            drawPath(path, color = color, style = Stroke(width = 4f, cap = StrokeCap.Round))
        }

        drawSeries(scorecards.map { it.overallScore }, overallColor)
        drawSeries(scorecards.map { it.pitchScore }, pitchColor)
        drawSeries(scorecards.map { it.timingScore }, timingColor)
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
