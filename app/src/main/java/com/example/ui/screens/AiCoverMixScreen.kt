package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ai_cover.CoverQuality
import com.example.ai_cover.CoverStyle
import com.example.ai_cover.ErrorFixWorkflow
import com.example.ai_cover.InstrumentOption
import com.example.ai_cover.KeyMode
import com.example.ai_cover.MelodyMode
import com.example.ai_cover.SoundMode
import com.example.ai_cover.TempoMode
import com.example.privacy.AiOperationState
import com.example.ui.StudioViewModel
import com.example.ui.components.ChromeGlassCard
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.LocalStudioColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiCoverMixScreen(
    viewModel: StudioViewModel,
    strings: StudioStrings,
    language: AppLanguage
) {
    val ext = LocalStudioColors.current
    val isBurmese = language == AppLanguage.BURMESE

    val melodyMode by viewModel.melodyMode.collectAsStateWithLifecycle()
    val soundMode by viewModel.soundMode.collectAsStateWithLifecycle()
    val selectedInstruments by viewModel.selectedInstruments.collectAsStateWithLifecycle()
    val coverStyle by viewModel.coverStyle.collectAsStateWithLifecycle()
    val customStyleName by viewModel.customStyleName.collectAsStateWithLifecycle()
    val tempoMode by viewModel.tempoMode.collectAsStateWithLifecycle()
    val manualBpm by viewModel.manualBpm.collectAsStateWithLifecycle()
    val keyMode by viewModel.keyMode.collectAsStateWithLifecycle()
    val selectedKey by viewModel.selectedKey.collectAsStateWithLifecycle()
    val coverQuality by viewModel.coverQuality.collectAsStateWithLifecycle()
    val coverPlanState by viewModel.coverPlanState.collectAsStateWithLifecycle()
    val coverVersions by viewModel.coverVersions.collectAsStateWithLifecycle()

    val vocalSettings by viewModel.vocalSettings.collectAsStateWithLifecycle()
    val errorWorkflow by viewModel.errorWorkflow.collectAsStateWithLifecycle()
    val errorScanState by viewModel.errorScanState.collectAsStateWithLifecycle()
    val vocalIssues by viewModel.vocalIssues.collectAsStateWithLifecycle()
    val abProcessed by viewModel.abCompareProcessed.collectAsStateWithLifecycle()
    val mixSettings by viewModel.mixSettings.collectAsStateWithLifecycle()
    val isPreviewPlaying by viewModel.isPreviewPlaying.collectAsStateWithLifecycle()

    var advancedMixing by remember { mutableStateOf(false) }

    val availableKeys = listOf("C Major", "D Major", "E Minor", "G Major", "A Minor", "Bb Major")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. AI Cover Arrangement (New Re-performance, distinct from stem separation)
        item {
            ChromeGlassCard {
                Text(strings.aiCoverTitle, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = if (isBurmese) {
                        "တေးသံခွဲထုတ်ခြင်း (Stem Separation) မဟုတ်ဘဲ တူရိယာအသစ်များဖြင့် Cover ပြန်လည်ဖွဲ့စည်းခြင်းဖြစ်သည်။"
                    } else {
                        "Full musical re-arrangement & re-performance (not stem separation)."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Melody Mode & Sound Mode
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MelodyMode.entries.forEach { m ->
                        FilterChip(
                            selected = melodyMode == m,
                            onClick = { viewModel.setMelodyMode(m) },
                            label = { Text(if (isBurmese) m.labelMy else m.labelEn) }
                        )
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoundMode.entries.forEach { s ->
                        FilterChip(
                            selected = soundMode == s,
                            onClick = { viewModel.setSoundMode(s) },
                            label = { Text(if (isBurmese) s.labelMy else s.labelEn) }
                        )
                    }
                }

                // Multi-select Instrument Picker (including Traditional Myanmar)
                Text(
                    if (isBurmese) "တူရိယာများ (တစ်ခုထက်ပိုရွေးနိုင်သည်)" else "Instruments (Multi-Select)",
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    InstrumentOption.entries.forEach { inst ->
                        FilterChip(
                            selected = selectedInstruments.contains(inst),
                            onClick = { viewModel.toggleInstrument(inst) },
                            label = { Text(if (isBurmese) inst.labelMy else inst.labelEn) }
                        )
                    }
                }

                // 12 Cover Styles
                Text(
                    if (isBurmese) "Cover စတိုင် (၁၂ မျိုး)" else "Cover Styles",
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CoverStyle.entries.forEach { style ->
                        FilterChip(
                            selected = coverStyle == style,
                            onClick = { viewModel.setCoverStyle(style) },
                            label = { Text(if (isBurmese) style.labelMy else style.labelEn) }
                        )
                    }
                }
                if (coverStyle == CoverStyle.CUSTOM) {
                    OutlinedTextField(
                        value = customStyleName,
                        onValueChange = { viewModel.setCustomStyleName(it) },
                        label = { Text(if (isBurmese) "စိတ်ကြိုက်စတိုင်အမည်" else "Custom Cover Style") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Tempo & Key Controls
                Text(if (isBurmese) "Tempo နှင့် Key ချိန်ညှိမှု" else "Tempo & Key / Pitch", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TempoMode.entries.forEach { tm ->
                        FilterChip(
                            selected = tempoMode == tm,
                            onClick = { viewModel.setTempoMode(tm) },
                            label = { Text(if (isBurmese) tm.labelMy else tm.labelEn) }
                        )
                    }
                }
                if (tempoMode == TempoMode.MANUAL_BPM) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$manualBpm BPM", style = MaterialTheme.typography.labelSmall, color = ext.accentCyan)
                        Spacer(Modifier.width(10.dp))
                        Slider(
                            value = manualBpm.toFloat(),
                            onValueChange = { viewModel.setManualBpm(it.toInt()) },
                            valueRange = 55f..180f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    KeyMode.entries.forEach { km ->
                        FilterChip(
                            selected = keyMode == km,
                            onClick = { viewModel.setKeyMode(km) },
                            label = { Text(if (isBurmese) km.labelMy else km.labelEn) }
                        )
                    }
                }
                if (keyMode == KeyMode.MANUAL_KEY) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        availableKeys.forEach { k ->
                            FilterChip(
                                selected = selectedKey == k,
                                onClick = { viewModel.setSelectedKey(k) },
                                label = { Text(k) }
                            )
                        }
                    }
                }

                // Quality Selector
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CoverQuality.entries.forEach { q ->
                        FilterChip(
                            selected = coverQuality == q,
                            onClick = { viewModel.setCoverQuality(q) },
                            label = { Text(if (isBurmese) q.labelMy else q.labelEn) }
                        )
                    }
                }

                Button(
                    onClick = { viewModel.requestGenerateCoverWithConsent() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("generate_cover_button")
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.generateFullCover)
                }

                when (val st = coverPlanState) {
                    is AiOperationState.Running -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    is AiOperationState.Success -> {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "${st.data.recommendedKey} • ${st.data.recommendedBpm} BPM (${if (st.usedCloud) "Gemini 4 Carbon" else "On-Device"})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ext.accentCyan
                                )
                                Text(st.data.arrangementSummary, style = MaterialTheme.typography.bodyMedium)
                                st.data.instrumentRoles.forEach { role ->
                                    Text("• $role", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                    is AiOperationState.Error -> Text(st.message, color = ext.recordCrimson)
                    else -> Unit
                }
            }
        }

        // 2. Local Cover Version History
        item {
            ChromeGlassCard {
                Text(strings.versionHistory, style = MaterialTheme.typography.titleMedium)
                if (coverVersions.isEmpty()) {
                    Text(
                        if (isBurmese) "သိမ်းဆည်းထားသော Cover ဗားရှင်း မရှိသေးပါ။" else "Generate a cover arrangement to track local versions here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    coverVersions.forEach { ver ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${ver.coverStyle} • ${ver.bpm} BPM • ${ver.musicalKey}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    ver.arrangementSummary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                            IconButton(onClick = { viewModel.playCoverVersionPreview(ver) }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play Version")
                            }
                            IconButton(onClick = { viewModel.restoreCoverVersion(ver) }) {
                                Icon(Icons.Default.Restore, contentDescription = "Restore Version")
                            }
                            IconButton(onClick = { viewModel.deleteCoverVersion(ver.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Version", tint = ext.recordCrimson)
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                    }
                }
            }
        }

        // 3. Easy and Advanced Mixing
        item {
            ChromeGlassCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, tint = ext.accentCyan)
                    Text(if (isBurmese) "အသံရောစပ်ခြင်း" else "Mixing Controls", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    if (isBurmese) "ပုံမှန်အသုံးပြုသူများအတွက် Easy Mode ကို အရင်အသုံးပြုပါ။" else "Start with Easy Mode. Advanced controls are optional.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !advancedMixing,
                        onClick = { advancedMixing = false },
                        label = { Text(if (isBurmese) "လွယ်ကူသော Mode" else "Easy Mode") }
                    )
                    FilterChip(
                        selected = advancedMixing,
                        onClick = { advancedMixing = true },
                        label = { Text(if (isBurmese) "အသေးစိတ် Mode" else "Advanced Mode") }
                    )
                }

                Text(if (isBurmese) "အသံပုံစံရွေးချယ်ရန်" else "Quick Presets", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val presets = listOf(
                        "Natural" to listOf(0.18f, 0.25f, 0.08f, 0.02f, 0.25f, 0f, -2.5f),
                        "Studio" to listOf(0.28f, 0.55f, 0.35f, 0.10f, 0.45f, 1f, -3.5f),
                        "Karaoke" to listOf(0.42f, 0.40f, 0.15f, 0.06f, 0.35f, 1.5f, -4f),
                        "Concert" to listOf(0.20f, 0.35f, 0.60f, 0.24f, 0.40f, 1f, -2f),
                        "Soft" to listOf(0.30f, 0.25f, 0.20f, 0.03f, 0.20f, -1f, -3f),
                        "Powerful" to listOf(0.24f, 0.62f, 0.18f, 0.08f, 0.68f, 2f, -5f)
                    )
                    presets.forEach { (name, values) ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                viewModel.updateVocalSettings {
                                    it.copy(
                                        noiseReduction = values[0],
                                        clarityBoost = values[1],
                                        reverbAmount = values[2],
                                        softEchoAmount = values[3],
                                        dynamicCompression = values[4]
                                    )
                                }
                                viewModel.updateMixSettings {
                                    it.copy(vocalGainDb = values[5], instrumentalGainDb = values[6])
                                }
                            },
                            label = { Text(name) }
                        )
                    }
                }

                Text(if (isBurmese) "အဓိက ချိန်ညှိမှုများ" else "Easy Controls", style = MaterialTheme.typography.labelLarge)
                DbSlider(
                    label = if (isBurmese) "Vocal Volume" else "Vocal Volume",
                    value = mixSettings.vocalGainDb,
                    range = -12f..6f,
                    suffix = "dB"
                ) { value ->
                    viewModel.updateMixSettings { it.copy(vocalGainDb = value) }
                }
                DbSlider(
                    label = if (isBurmese) "နောက်ခံတေးဂီတ အသံ (Playback)" else "Backing Music Level (Playback)",
                    value = mixSettings.instrumentalGainDb,
                    range = -24f..0f,
                    suffix = "dB"
                ) { value ->
                    viewModel.updateMixSettings { it.copy(instrumentalGainDb = value) }
                }
                LabeledSlider("Noise Reduction", vocalSettings.noiseReduction, 0f..1f) { value ->
                    viewModel.updateVocalSettings { it.copy(noiseReduction = value) }
                }
                LabeledSlider("Vocal Clarity", vocalSettings.clarityBoost, 0f..1f) { value ->
                    viewModel.updateVocalSettings { it.copy(clarityBoost = value) }
                }
                LabeledSlider("Echo", vocalSettings.softEchoAmount, 0f..0.8f) { value ->
                    viewModel.updateVocalSettings { it.copy(softEchoAmount = value) }
                }
                LabeledSlider("Reverb", vocalSettings.reverbAmount, 0f..1f) { value ->
                    viewModel.updateVocalSettings { it.copy(reverbAmount = value) }
                }

                if (advancedMixing) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                    Text(if (isBurmese) "အသေးစိတ် အသံညှိမှု" else "Advanced DSP", style = MaterialTheme.typography.labelLarge)
                    LabeledSlider("High EQ / Clarity", vocalSettings.eqHighDb, -6f..6f) { value ->
                        viewModel.updateVocalSettings { it.copy(eqHighDb = value) }
                    }
                    LabeledSlider("Dynamic Compression", vocalSettings.dynamicCompression, 0f..1f) { value ->
                        viewModel.updateVocalSettings { it.copy(dynamicCompression = value) }
                    }
                    LabeledSlider(
                        "Natural Pitch Centering",
                        vocalSettings.naturalPitchCorrection,
                        0f..0.55f
                    ) { value ->
                        viewModel.updateVocalSettings { it.copy(naturalPitchCorrection = value) }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Auto-Level Control", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = vocalSettings.autoLevelControl,
                            onCheckedChange = { enabled ->
                                viewModel.updateVocalSettings { it.copy(autoLevelControl = enabled) }
                            }
                        )
                    }
                }

                Text(
                    if (isBurmese) {
                        "မှတ်ချက် — Backing Music Level သည် လက်ရှိ Playback အသံကိုသာ ညှိပေးသည်။ Final Export တွင် Vocal နှင့် Instrumental ကို အပြည့်အဝ ရောစပ်ခြင်းကို သီးခြားအတည်ပြုစမ်းသပ်ရန် လိုအပ်သည်။"
                    } else {
                        "Note: Backing Music Level currently adjusts playback only. Full vocal + instrumental rendering in the final export still requires separate implementation and verification."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 4. Post-Recording AI Error Detection (3 Workflows + Undo/Redo + A/B Compare)
        item {
            ChromeGlassCard {
                Text(strings.errorDetectionTitle, style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ErrorFixWorkflow.entries.forEach { wf ->
                        FilterChip(
                            selected = errorWorkflow == wf,
                            onClick = { viewModel.setErrorWorkflow(wf) },
                            label = { Text(if (isBurmese) wf.labelMy else wf.labelEn) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { viewModel.requestVocalErrorScanWithConsent() },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("scan_vocal_errors_button")
                    ) {
                        Text(if (isBurmese) "အသံအမှား စစ်ဆေးမည်" else "Scan Vocal Take")
                    }
                    IconButton(
                        onClick = { viewModel.undoVocalIssueChange() },
                        enabled = viewModel.canUndoIssues
                    ) {
                        Icon(Icons.Default.Undo, contentDescription = "Undo")
                    }
                    IconButton(
                        onClick = { viewModel.redoVocalIssueChange() },
                        enabled = viewModel.canRedoIssues
                    ) {
                        Icon(Icons.Default.Redo, contentDescription = "Redo")
                    }
                }

                if (errorWorkflow == ErrorFixWorkflow.AUTO_FIX_AB) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("A/B Compare: ${if (abProcessed) "Processed (Auto-Fixed)" else "Original Unmodified Take"}", style = MaterialTheme.typography.labelLarge)
                        Switch(
                            checked = abProcessed,
                            onCheckedChange = { viewModel.setAbCompareProcessed(it) }
                        )
                    }
                }

                when (val st = errorScanState) {
                    is AiOperationState.Running -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    is AiOperationState.Success -> Text(st.data, style = MaterialTheme.typography.bodyMedium, color = ext.safeEmerald)
                    is AiOperationState.Error -> Text(st.message, style = MaterialTheme.typography.bodyMedium, color = ext.recordCrimson)
                    else -> Unit
                }

                vocalIssues.forEach { issue ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${String.format(Locale.US, "%.1fs", issue.timestampSec)} • ${issue.type.name} (${issue.severity.name})",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.warnAmber
                            )
                            Text(issue.description, style = MaterialTheme.typography.bodyMedium)
                            Text("Fix: ${issue.proposedFix}", style = MaterialTheme.typography.bodyMedium, color = ext.accentCyan)

                            if (errorWorkflow == ErrorFixWorkflow.PER_CHANGE_REVIEW) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = issue.accepted == true,
                                        onClick = { viewModel.decideVocalIssue(issue.id, true) },
                                        leadingIcon = { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                        label = { Text("Accept") }
                                    )
                                    FilterChip(
                                        selected = issue.accepted == false,
                                        onClick = { viewModel.decideVocalIssue(issue.id, false) },
                                        leadingIcon = { Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                        label = { Text("Reject") }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. AI Auto Mix & Auto Mastering with Mandatory Preview Player
        item {
            ChromeGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.GraphicEq, contentDescription = null, tint = ext.accentCyan)
                    Text(if (isBurmese) "အလိုအလျောက် သီချင်းထုတ်လုပ်မှု" else "AUTO PRODUCE", style = MaterialTheme.typography.titleMedium)
                }

                LabeledSlider("Vocal Gain (${String.format(Locale.US, "%.1f", mixSettings.vocalGainDb)} dB)", (mixSettings.vocalGainDb + 6f) / 12f, 0f..1f) { norm ->
                    viewModel.updateMixSettings { it.copy(vocalGainDb = norm * 12f - 6f) }
                }
                LabeledSlider("Instrumental Balance (${String.format(Locale.US, "%.1f", mixSettings.instrumentalGainDb)} dB)", (mixSettings.instrumentalGainDb + 12f) / 18f, 0f..1f) { norm ->
                    viewModel.updateMixSettings { it.copy(instrumentalGainDb = norm * 18f - 12f) }
                }

                OutlinedButton(
                    onClick = { viewModel.runAiAutoMixAndMaster() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("run_auto_mix_button")
                ) {
                    Text(if (isBurmese) "AUTO PRODUCE စတင်မည်" else "AUTO PRODUCE")
                }

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(strings.mandatoryPreviewLabel, style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { viewModel.toggleMandatoryPreviewPlay() },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("mandatory_preview_play_button")
                            ) {
                                Icon(
                                    if (isPreviewPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = null
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(if (isPreviewPlaying) "Stop Preview" else "Play Preview")
                            }
                            Button(
                                onClick = { viewModel.saveFinalMasteredMix() },
                                enabled = mixSettings.previewListened,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("save_final_mix_button")
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.saveFinalMix)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(String.format(Locale.US, "%.0f%%", ((value - range.start) / (range.endInclusive - range.start)) * 100f), style = MaterialTheme.typography.labelSmall)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
    }
}

@Composable
private fun DbSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    suffix: String,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(String.format(Locale.US, "%.1f %s", value, suffix), style = MaterialTheme.typography.labelSmall)
        }
        Slider(value = value.coerceIn(range), onValueChange = onValueChange, valueRange = range)
    }
}

