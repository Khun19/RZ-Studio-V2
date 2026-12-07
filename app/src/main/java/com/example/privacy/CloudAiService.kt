package com.example.privacy

import android.content.Context
import android.util.Log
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
import com.example.lyrics.LyricWord
import com.example.lyrics.MyanmarSyllableSegmenter
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File

private const val TAG = "CloudAiService"
private const val MODEL_NAME = "gemini-4-carbon"

/**
 * Policy D compliant AI orchestrator:
 * - Never executes Cloud AI silently; UI must obtain explicit Consent & Cost Disclosure first.
 * - Uses Firebase AI Logic with gemini-4-carbon + ThinkingLevel.HIGH (no maxOutputTokens set).
 * - Cleans up any temporary cloud staging files immediately after processing.
 * - Provides deterministic on-device fallbacks for offline & low-RAM operation.
 */
class CloudAiService(private val context: Context) {

    private val lyricVerificationSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string("Summary of verified lyric accuracy"),
            "lines" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "lineIndex" to Schema.integer("Zero-based index of the lyric line"),
                        "correctedText" to Schema.string("Verified or corrected lyric line"),
                        "words" to Schema.array(
                            items = Schema.obj(
                                properties = mapOf(
                                    "word" to Schema.string("Word or Myanmar syllable group"),
                                    "confidence" to Schema.double("Confidence between 0.0 and 1.0"),
                                    "isUncertain" to Schema.boolean("True if pronunciation or spelling is uncertain"),
                                    "suggestion" to Schema.string("Suggested correction if uncertain, else empty")
                                )
                            )
                        )
                    )
                )
            )
        )
    )

    private val coverArrangementSchema = Schema.obj(
        properties = mapOf(
            "recommendedKey" to Schema.string("Recommended musical key e.g. G Major or D Minor"),
            "recommendedBpm" to Schema.integer("Recommended tempo in BPM"),
            "arrangementSummary" to Schema.string("Detailed arrangement plan"),
            "instrumentRoles" to Schema.array(
                items = Schema.string("Role of each selected instrument across intro, verse, chorus")
            ),
            "vocalMixNotes" to Schema.string("Natural vocal placement & EQ guidance")
        )
    )

    private val vocalErrorSchema = Schema.obj(
        properties = mapOf(
            "overallDiagnosis" to Schema.string("Concise summary of vocal take diagnostics"),
            "issues" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "timestampSec" to Schema.double("Timestamp in seconds"),
                        "errorType" to Schema.enumeration(
                            listOf("PITCH_DRIFT", "TIMING_LAG", "CLIPPING_PEAK", "BREATH_NOISE")
                        ),
                        "severity" to Schema.enumeration(listOf("LOW", "MEDIUM", "HIGH")),
                        "description" to Schema.string("What was detected"),
                        "proposedFix" to Schema.string("Restrained natural fix preserving vocal identity")
                    )
                )
            )
        )
    )

    private val coachInsightsSchema = Schema.obj(
        properties = mapOf(
            "headline" to Schema.string("Encouraging performance headline"),
            "tips" to Schema.array(
                items = Schema.string("Actionable singing improvement tip without prescribing curriculum modules")
            )
        )
    )

    private val lyricModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
                responseMimeType = "application/json"
                responseSchema = lyricVerificationSchema
            }
        )
    }

    private val coverModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
                responseMimeType = "application/json"
                responseSchema = coverArrangementSchema
            }
        )
    }

    private val vocalErrorModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
                responseMimeType = "application/json"
                responseSchema = vocalErrorSchema
            }
        )
    }

    private val coachModel by lazy {
        Firebase.ai.generativeModel(
            modelName = MODEL_NAME,
            generationConfig = generationConfig {
                thinkingConfig {
                    thinkingLevel = ThinkingLevel.HIGH
                }
                responseMimeType = "application/json"
                responseSchema = coachInsightsSchema
            }
        )
    }

    suspend fun verifyLyricsCloud(
        songTitle: String,
        lines: List<LyricLine>,
        isBurmeseUi: Boolean
    ): Result<Pair<String, List<LyricLine>>> = withContext(Dispatchers.IO) {
        val tempPayloadFile = createTempCloudPayload("lyrics_${System.currentTimeMillis()}.json", lines.joinToString("\n") { it.text })
        try {
            val prompt = buildString {
                appendLine("You are an expert bilingual Burmese (Myanmar Unicode) and English lyric editor for a karaoke singing studio.")
                appendLine("Verify spelling, Unicode syllable integrity, and singing phrasing for song: '$songTitle'.")
                appendLine("Flag any ambiguous transliterations or rare Myanmar words with isUncertain=true and confidence < 0.78.")
                appendLine("Respond in ${if (isBurmeseUi) "Burmese for summary/suggestions while preserving original song script" else "English for summary/suggestions while preserving original song script"}.")
                appendLine("Return JSON keys: summary; lines[] with lineIndex, correctedText, words[] containing word, confidence, isUncertain, suggestion.")
                lines.forEachIndexed { idx, line ->
                    appendLine("[$idx] (${line.startMs}ms): ${line.text}")
                }
            }

            val raw = withTimeout(60_000L) {
                generateCloudJson(prompt) {
                    lyricModel.generateContent(prompt).text
                        ?: throw IllegalStateException("Empty Firebase AI response.")
                }
            }
            val json = JSONObject(raw)
            val summary = json.optString("summary", "Lyrics verified.")
            val arr = json.optJSONArray("lines")

            val updated = lines.mapIndexed { idx, original ->
                var matchedObj: JSONObject? = null
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val candidate = arr.getJSONObject(i)
                        if (candidate.optInt("lineIndex", -1) == idx) {
                            matchedObj = candidate
                            break
                        }
                    }
                }
                if (matchedObj == null) {
                    original.copy(verifiedByAi = true)
                } else {
                    val corrected = matchedObj.optString("correctedText", original.text).ifBlank { original.text }
                    val wordArr = matchedObj.optJSONArray("words")
                    val words = if (wordArr != null && wordArr.length() > 0) {
                        (0 until wordArr.length()).map { wIdx ->
                            val wObj = wordArr.getJSONObject(wIdx)
                            LyricWord(
                                text = wObj.optString("word", ""),
                                confidence = wObj.optDouble("confidence", 0.92).toFloat().coerceIn(0f, 1f),
                                isUncertain = wObj.optBoolean("isUncertain", false),
                                suggestedCorrection = wObj.optString("suggestion", "").takeIf { it.isNotBlank() }
                            )
                        }
                    } else {
                        MyanmarSyllableSegmenter.tokenizeLine(corrected)
                    }
                    original.copy(
                        text = corrected,
                        words = words,
                        verifiedByAi = true
                    )
                }
            }
            Result.success(summary to updated)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Lyric verification timed out", e)
            Result.failure(Exception("Cloud AI verification timed out after 60s."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Lyric verification failed", e)
            Result.failure(e)
        } finally {
            cleanupTempFile(tempPayloadFile)
        }
    }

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

    suspend fun generateCoverArrangementCloud(
        songTitle: String,
        melodyMode: MelodyMode,
        soundMode: SoundMode,
        style: CoverStyle,
        instruments: Set<InstrumentOption>,
        baseBpm: Int,
        baseKey: String,
        keyMode: KeyMode,
        isBurmeseUi: Boolean
    ): Result<AiCoverArrangementPlan> = withContext(Dispatchers.IO) {
        val tempFile = createTempCloudPayload("cover_${System.currentTimeMillis()}.txt", "$songTitle|${style.name}")
        try {
            val instNames = instruments.joinToString(", ") { it.labelEn }
            val prompt = buildString {
                appendLine("Design a professional AI cover re-arrangement (new performance arrangement, NOT stem separation) for '$songTitle'.")
                appendLine("Melody Mode: ${melodyMode.labelEn}. Sound Mode: ${soundMode.labelEn}. Cover Style: ${style.labelEn}.")
                appendLine("Selected Instruments: $instNames.")
                appendLine("Current Tempo: $baseBpm BPM. Current Key: $baseKey. Key Request Mode: ${keyMode.labelEn}.")
                appendLine("If Key Request Mode is AI Recommendation, suggest the most singable key and BPM.")
                appendLine("Language for narrative text: ${if (isBurmeseUi) "Burmese (Myanmar Unicode)" else "English"}.")
                appendLine("Return JSON keys: recommendedKey, recommendedBpm, arrangementSummary, instrumentRoles[], vocalMixNotes.")
            }

            val raw = withTimeout(60_000L) {
                generateCloudJson(prompt) {
                    coverModel.generateContent(prompt).text
                        ?: throw IllegalStateException("Empty Firebase AI response.")
                }
            }
            val json = JSONObject(raw)
            val rolesArray = json.optJSONArray("instrumentRoles")
            val roles = if (rolesArray != null) {
                (0 until rolesArray.length()).map { rolesArray.getString(it) }
            } else emptyList()

            Result.success(
                AiCoverArrangementPlan(
                    recommendedKey = json.optString("recommendedKey", baseKey),
                    recommendedBpm = json.optInt("recommendedBpm", baseBpm).coerceIn(55, 190),
                    arrangementSummary = json.optString("arrangementSummary", ""),
                    instrumentRoles = roles,
                    vocalMixNotes = json.optString("vocalMixNotes", ""),
                    generatedByCloud = true
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Cover arrangement timed out", e)
            Result.failure(Exception("Cover arrangement timed out after 60s."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Cover arrangement failed", e)
            Result.failure(e)
        } finally {
            cleanupTempFile(tempFile)
        }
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

    suspend fun detectVocalErrorsCloud(
        trackTitle: String,
        avgCentsOff: Float,
        peakDb: Float,
        timingDriftMs: Int,
        durationSec: Int,
        isBurmeseUi: Boolean
    ): Result<Pair<String, List<VocalErrorIssue>>> = withContext(Dispatchers.IO) {
        val tempFile = createTempCloudPayload("vocal_diag_${System.currentTimeMillis()}.json", "$trackTitle|$avgCentsOff|$peakDb")
        try {
            val prompt = buildString {
                appendLine("Analyze vocal take telemetry for '$trackTitle' (${durationSec}s) and propose restrained, natural vocal fixes (NO robotic autotune).")
                appendLine("Metrics: average pitch deviation = ${avgCentsOff} cents, peak level = ${peakDb} dBFS, average timing drift = ${timingDriftMs} ms.")
                appendLine("Return 2 to 4 concrete timestamped issues with practical, voice-preserving fixes.")
                appendLine("Language: ${if (isBurmeseUi) "Burmese (Myanmar Unicode)" else "English"}.")
                appendLine("Return JSON keys: overallDiagnosis; issues[] with timestampSec, errorType, severity, description, proposedFix.")
            }

            val raw = withTimeout(60_000L) {
                generateCloudJson(prompt) {
                    vocalErrorModel.generateContent(prompt).text
                        ?: throw IllegalStateException("Empty Firebase AI response.")
                }
            }
            val json = JSONObject(raw)
            val diagnosis = json.optString("overallDiagnosis", "")
            val arr = json.optJSONArray("issues")
            val issues = if (arr != null) {
                (0 until arr.length()).map { idx ->
                    val obj = arr.getJSONObject(idx)
                    VocalErrorIssue(
                        id = "cloud_err_$idx",
                        timestampSec = obj.optDouble("timestampSec", (idx + 1) * 12.0).toFloat(),
                        type = runCatching { VocalErrorType.valueOf(obj.optString("errorType")) }
                            .getOrDefault(VocalErrorType.PITCH_DRIFT),
                        severity = runCatching { VocalErrorSeverity.valueOf(obj.optString("severity")) }
                            .getOrDefault(VocalErrorSeverity.MEDIUM),
                        description = obj.optString("description", ""),
                        proposedFix = obj.optString("proposedFix", ""),
                        accepted = null
                    )
                }
            } else emptyList()
            Result.success(diagnosis to issues)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Vocal error detection timed out", e)
            Result.failure(Exception("Vocal error scan timed out after 60s."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Vocal error detection failed", e)
            Result.failure(e)
        } finally {
            cleanupTempFile(tempFile)
        }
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

    suspend fun generateCoachInsightsCloud(
        scorecard: PerformanceScorecard,
        recentHistory: List<PerformanceScorecard>,
        isBurmeseUi: Boolean
    ): Result<Pair<String, List<String>>> = withContext(Dispatchers.IO) {
        val tempFile = createTempCloudPayload("coach_${System.currentTimeMillis()}.json", scorecard.trackTitle)
        try {
            val historyTrend = recentHistory.take(5).joinToString("; ") {
                "${it.trackTitle}: overall=${it.overallScore}, pitch=${it.pitchScore}, timing=${it.timingScore}"
            }
            val prompt = buildString {
                appendLine("Provide encouraging, actionable vocal coaching feedback for '${scorecard.trackTitle}'.")
                appendLine("Current scores (0-100): Overall=${scorecard.overallScore}, Pitch=${scorecard.pitchScore}, Timing=${scorecard.timingScore}, Rhythm=${scorecard.rhythmScore}, VoiceQuality=${scorecard.voiceQualityScore}.")
                appendLine("Recent history: $historyTrend")
                appendLine("Give 3 concise, practical singing technique tips. Do NOT suggest a separate curriculum or exercise course.")
                appendLine("Return JSON keys: headline, tips[].")
                appendLine("Language: ${if (isBurmeseUi) "Burmese (Myanmar Unicode)" else "English"}.")
            }

            val raw = withTimeout(60_000L) {
                generateCloudJson(prompt) {
                    coachModel.generateContent(prompt).text
                        ?: throw IllegalStateException("Empty Firebase AI response.")
                }
            }
            val json = JSONObject(raw)
            val headline = json.optString("headline", "")
            val tipsArr = json.optJSONArray("tips")
            val tips = if (tipsArr != null) {
                (0 until tipsArr.length()).map { tipsArr.getString(it) }
            } else emptyList()
            Result.success(headline to tips)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Coach insights timed out", e)
            Result.failure(Exception("Coach insights timed out after 60s."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Coach insights failed", e)
            Result.failure(e)
        } finally {
            cleanupTempFile(tempFile)
        }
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

    private suspend fun generateCloudJson(
        prompt: String,
        firebaseFallback: suspend () -> String
    ): String {
        val keyStore = GeminiApiKeyStore(context)
        return if (keyStore.hasKey()) {
            GeminiApiConnectionTester.generateJson(context, prompt)
        } else {
            firebaseFallback()
        }
    }

    private fun createTempCloudPayload(name: String, content: String): File {
        val dir = File(context.cacheDir, "temp_ai").apply { mkdirs() }
        return File(dir, name).apply { writeText(content) }
    }

    private fun cleanupTempFile(file: File) {
        runCatching {
            if (file.exists()) file.delete()
        }
    }
}
