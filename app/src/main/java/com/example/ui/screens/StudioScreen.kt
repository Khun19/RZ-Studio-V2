package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.audio.AudioRouteType
import com.example.lyrics.LyricViewMode
import com.example.lyrics.LyricsLookupPhase
import com.example.lyrics.MyanmarSyllableSegmenter
import com.example.privacy.AiOperationState
import com.example.recording.RecordingLifecycleState
import com.example.recording.RecordingInputMode
import com.example.recording.RecordingMode
import com.example.ui.StudioViewModel
import com.example.ui.components.ChromeGlassCard
import com.example.ui.components.LiveWaveformVisualizer
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.LocalStudioColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioScreen(
    viewModel: StudioViewModel,
    strings: StudioStrings,
    language: AppLanguage,
    isWideScreen: Boolean
) {
    val context = LocalContext.current
    val ext = LocalStudioColors.current
    val isBurmese = language == AppLanguage.BURMESE

    val songTitle by viewModel.selectedSongTitle.collectAsStateWithLifecycle()
    val artist by viewModel.selectedArtist.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val lyricsLookup by viewModel.lyricsLookupState.collectAsStateWithLifecycle()
    val lyricViewMode by viewModel.lyricViewMode.collectAsStateWithLifecycle()
    val lyricOffsetMs by viewModel.lyricOffsetMs.collectAsStateWithLifecycle()
    val lyricVerifyState by viewModel.lyricVerifyState.collectAsStateWithLifecycle()
    val routeStatus by viewModel.routeStatus.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val playbackPosMs by viewModel.playbackPositionMs.collectAsStateWithLifecycle()
    val playbackDurMs by viewModel.playbackDurationMs.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val sourceInfo by viewModel.sourceHardwareInfo.collectAsStateWithLifecycle()
    val recMode by viewModel.recordingMode.collectAsStateWithLifecycle()
    val recInputMode by viewModel.recordingInputMode.collectAsStateWithLifecycle()
    val recState by viewModel.recordingState.collectAsStateWithLifecycle()
    val recElapsedMs by viewModel.recordingElapsedMs.collectAsStateWithLifecycle()
    val takeNumber by viewModel.currentTakeNumber.collectAsStateWithLifecycle()
    val punchRange by viewModel.punchInRangeMs.collectAsStateWithLifecycle()
    val recoveredDraft by viewModel.pendingRecoveredDraft.collectAsStateWithLifecycle()

    var showLinkDialog by remember { mutableStateOf(false) }
    var linkUrlInput by remember { mutableStateOf("") }
    var permissionWarning by remember { mutableStateOf<String?>(null) }

    val audioFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            var displayName = "Selected Audio"
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIdx >= 0) {
                    displayName = cursor.getString(nameIdx) ?: displayName
                }
            }
            viewModel.loadLocalAudioFile(uri, displayName)
        }
    }

    val lyricsFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val displayName = context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIdx >= 0) cursor.getString(nameIdx) else null
            } ?: "lyrics.txt"
            val content = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()
            if (content.isNullOrBlank()) {
                permissionWarning = if (isBurmese) "စာသားဖိုင်ကို ဖတ်၍မရပါ။" else "Unable to read the selected lyrics file."
            } else {
                viewModel.importLyricsText(content, displayName, playbackDurMs)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val micGranted = grants[Manifest.permission.RECORD_AUDIO] == true
        if (micGranted) {
            permissionWarning = null
            viewModel.startRecording()
        } else {
            permissionWarning = if (isBurmese) {
                "အသံသွင်းရန် မိုက်ခရိုဖုန်း ခွင့်ပြုချက် လိုအပ်ပါသည်။"
            } else {
                "Microphone permission is required to record studio vocals."
            }
        }
    }

    fun requestRecordWithPermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed += Manifest.permission.RECORD_AUDIO
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (needed.isEmpty()) {
            permissionWarning = null
            viewModel.startRecording()
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    // Active synchronized lyric index
    val adjustedPos = (playbackPosMs + lyricOffsetMs).coerceAtLeast(0L)
    val activeIdx = remember(lyrics, adjustedPos) {
        val found = lyrics.indexOfLast { adjustedPos >= it.startMs }
        found.coerceIn(0, (lyrics.size - 1).coerceAtLeast(0))
    }

    var showEditLyricDialog by remember { mutableStateOf(false) }
    var editedLyricText by remember { mutableStateOf("") }
    var showClearLyricsCacheDialog by remember { mutableStateOf(false) }

    if (showEditLyricDialog) {
        AlertDialog(
            onDismissRequest = { showEditLyricDialog = false },
            title = { Text(if (isBurmese) "လက်ရှိစာသား ပြင်ဆင်ရန်" else "Correct current lyric") },
            text = {
                OutlinedTextField(
                    value = editedLyricText,
                    onValueChange = { editedLyricText = it },
                    modifier = Modifier.fillMaxWidth().testTag("lyric_correction_input"),
                    label = { Text(if (isBurmese) "သီချင်းစာသား" else "Lyric text") },
                    minLines = 2,
                    maxLines = 5
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateLyricLineText(activeIdx, editedLyricText)
                    showEditLyricDialog = false
                }, enabled = editedLyricText.isNotBlank()) {
                    Text(if (isBurmese) "သိမ်းမည်" else "Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditLyricDialog = false }) {
                    Text(if (isBurmese) "မလုပ်တော့ပါ" else "Cancel")
                }
            }
        )
    }

    if (showClearLyricsCacheDialog) {
        AlertDialog(
            onDismissRequest = { showClearLyricsCacheDialog = false },
            title = { Text(if (isBurmese) "Lyrics Cache ရှင်းမလား" else "Clear lyrics cache?") },
            text = {
                Text(
                    if (isBurmese) "ဒီဖုန်းထဲတွင် သိမ်းထားသော Lyrics metadata များကိုသာ ဖျက်ပါမည်။ သီချင်းဖိုင်နှင့် လက်ရှိစာသားများ မဖျက်ပါ။"
                    else "Only locally cached lyrics metadata will be removed. Audio files and the lyrics currently on screen will remain."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearLyricsCache()
                    showClearLyricsCacheDialog = false
                }) { Text(if (isBurmese) "ရှင်းလင်းမည်" else "Clear cache") }
            },
            dismissButton = {
                TextButton(onClick = { showClearLyricsCacheDialog = false }) {
                    Text(if (isBurmese) "မလုပ်တော့ပါ" else "Cancel")
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Draft Recovery Banner
        if (recoveredDraft != null) {
            item {
                ChromeGlassCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, tint = ext.warnAmber)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(strings.draftRecoveryTitle, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${recoveredDraft!!.songTitle} • Take #${recoveredDraft!!.takeNumber} (${recoveredDraft!!.elapsedMs / 1000}s)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.recoverPendingDraft() },
                            modifier = Modifier.testTag("recover_draft_button")
                        ) {
                            Text(strings.recoverDraft)
                        }
                        OutlinedButton(onClick = { viewModel.discardPendingDraft() }) {
                            Text(strings.discardDraft)
                        }
                    }
                }
            }
        }

        // 2. Phone Call / Interruption Banner (requires manual tap to resume)
        if (recState == RecordingLifecycleState.PAUSED_BY_CALL) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ext.warnAmber.copy(alpha = 0.16f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.PhoneInTalk, contentDescription = null, tint = ext.warnAmber)
                            Text(strings.callPausedBanner, style = MaterialTheme.typography.bodyMedium)
                        }
                        Button(
                            onClick = { viewModel.manualResumeRecording() },
                            modifier = Modifier.testTag("manual_resume_recording_button")
                        ) {
                            Text(strings.resumeRecording)
                        }
                    }
                }
            }
        }

        // 3. Hero Studio Deck & Transport
        item {
            ChromeGlassCard {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .clip(RoundedCornerShape(14.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_studio_hero),
                        contentDescription = "RZ AI Singing Studio Console",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0xD90A0F16), Color(0x880A0F16))
                                )
                            )
                            .padding(14.dp)
                    ) {
                        Column(
                            modifier = Modifier.align(Alignment.CenterStart),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = songTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$artist • ${sourceInfo.sourceFormatLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFBAE6FD)
                            )
                        }
                    }
                }

                // Playback Scrub & Transport
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = { viewModel.togglePlayPauseBacking() },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .testTag("play_pause_backing_button")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Slider(
                            value = playbackPosMs.toFloat(),
                            onValueChange = { viewModel.seekBacking(it.toLong()) },
                            valueRange = 0f..playbackDurMs.coerceAtLeast(1000L).toFloat()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(formatMmSs(playbackPosMs), style = MaterialTheme.typography.labelSmall)
                            Text(formatMmSs(playbackDurMs), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // 4. Music Sources (Built-in Offline + Local File Picker + Permitted Online Link)
        item {
            ChromeGlassCard {
                Text(strings.musicSources, style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    viewModel.demoSongs.forEach { song ->
                        val selected = song.title == songTitle
                        val resId = when (song.coverDrawableName) {
                            "img_cover_myanmar_classic" -> R.drawable.img_cover_myanmar_classic
                            "img_cover_acoustic" -> R.drawable.img_cover_acoustic
                            else -> R.drawable.img_cover_pop_studio
                        }
                        Surface(
                            onClick = { viewModel.selectDemoSong(song) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.width(176.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = resId),
                                    contentDescription = song.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Column {
                                    Text(
                                        text = song.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${song.bpm} BPM • ${song.musicalKey}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { audioFileLauncher.launch(arrayOf("audio/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pick_local_audio_button")
                    ) {
                        Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.pickLocalAudio, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { showLinkDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("permitted_link_button")
                    ) {
                        Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.permittedOnlineLink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // 5. Synchronized Lyrics Display (3-Line Sync vs Single Focus + Offset + AI Verification)
        item {
            ChromeGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(strings.lyricsSyncTitle, style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = lyricViewMode == LyricViewMode.THREE_LINE_SYNC,
                            onClick = { viewModel.setLyricViewMode(LyricViewMode.THREE_LINE_SYNC) },
                            label = { Text(strings.viewMode3Line, style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = lyricViewMode == LyricViewMode.SINGLE_LINE_FOCUS,
                            onClick = { viewModel.setLyricViewMode(LyricViewMode.SINGLE_LINE_FOCUS) },
                            label = { Text(strings.viewModeSingle, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                when (lyricsLookup.phase) {
                    LyricsLookupPhase.SEARCHING -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("lyrics_lookup_searching"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                if (isBurmese) "${lyricsLookup.searchedTitle ?: songTitle} အတွက် သီချင်းစာသား ရှာဖွေနေသည်..."
                                else "Finding lyrics for ${lyricsLookup.searchedTitle ?: songTitle}...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    LyricsLookupPhase.FOUND_SYNCED, LyricsLookupPhase.FOUND_UNSYNCED -> {
                        Text(
                            text = buildString {
                                append(if (lyricsLookup.phase == LyricsLookupPhase.FOUND_SYNCED) {
                                    if (isBurmese) "စာသားတွေ့ရှိပြီး • Timestamp ပါဝင်သည်" else "Lyrics found • timestamped"
                                } else {
                                    if (isBurmese) "စာသားတွေ့ရှိပြီး • Timing မအတည်ပြုရသေး" else "Lyrics found • timing not verified"
                                })
                                lyricsLookup.matchedArtist?.takeIf { it.isNotBlank() }?.let { append(" • ").append(it) }
                                lyricsLookup.provider?.let { append(" • ").append(it) }
                                if (lyricsLookup.fromCache) append(if (isBurmese) " • Cache" else " • cached")
                            },
                            modifier = Modifier.fillMaxWidth().testTag("lyrics_lookup_found"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LyricsLookupPhase.NOT_FOUND -> {
                        Text(
                            if (isBurmese) "အလိုအလျောက် စာသားမတွေ့ပါ။ LRC/TXT ကို ကိုယ်တိုင်ထည့်နိုင်ပါသည်။"
                            else "No matching lyrics found. You can import an LRC/TXT file.",
                            modifier = Modifier.fillMaxWidth().testTag("lyrics_lookup_not_found"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LyricsLookupPhase.ERROR -> {
                        Text(
                            if (isBurmese) "စာသားရှာဖွေရာတွင် ချိတ်ဆက်မှု သို့မဟုတ် ဖတ်ရှုမှု ပြဿနာရှိသည်။ LRC/TXT ကို ထည့်နိုင်ပါသည်။"
                            else "Lyrics lookup failed. Check the connection or import an LRC/TXT file.",
                            modifier = Modifier.fillMaxWidth().testTag("lyrics_lookup_error"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    LyricsLookupPhase.IDLE -> Unit
                }

                // Lyric Stage Box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.65f))
                        .padding(horizontal = 14.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (lyrics.isNotEmpty()) {
                        val currentLine = lyrics[activeIdx]
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (lyricViewMode == LyricViewMode.THREE_LINE_SYNC && activeIdx > 0) {
                                Text(
                                    text = MyanmarSyllableSegmenter.wrapTextSyllableSafe(lyrics[activeIdx - 1].text),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                    textAlign = TextAlign.Center
                                )
                            }

                            Text(
                                text = MyanmarSyllableSegmenter.wrapTextSyllableSafe(currentLine.text),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = ext.accentCyan,
                                textAlign = TextAlign.Center
                            )

                            // Confidence / Uncertainty word badges
                            val uncertainWords = currentLine.words.filter { it.isUncertain }
                            if (uncertainWords.isNotEmpty() || currentLine.verifiedByAi) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (currentLine.verifiedByAi) {
                                        AssistChip(
                                            onClick = {},
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.CheckCircle,
                                                    contentDescription = null,
                                                    tint = ext.safeEmerald,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            },
                                            label = { Text("AI Verified", style = MaterialTheme.typography.labelSmall) }
                                        )
                                    }
                                    uncertainWords.forEach { word ->
                                        AssistChip(
                                            onClick = {},
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.Warning,
                                                    contentDescription = null,
                                                    tint = ext.warnAmber,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            },
                                            label = {
                                                Text(
                                                    "${word.text} (${(word.confidence * 100).toInt()}%)",
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        )
                                    }
                                }
                            }

                            if (lyricViewMode == LyricViewMode.THREE_LINE_SYNC && activeIdx < lyrics.lastIndex) {
                                Text(
                                    text = MyanmarSyllableSegmenter.wrapTextSyllableSafe(lyrics[activeIdx + 1].text),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else if (lyricsLookup.phase != LyricsLookupPhase.SEARCHING) {
                        Text(
                            if (isBurmese) "သီချင်းစာသား မရှိသေးပါ" else "Lyrics will appear here when available",
                            modifier = Modifier.testTag("lyrics_empty_state"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                OutlinedButton(
                    onClick = { lyricsFileLauncher.launch(arrayOf("text/plain", "application/octet-stream")) },
                    modifier = Modifier.fillMaxWidth().testTag("import_lyrics_button")
                ) {
                    Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isBurmese) "LRC / TXT သီချင်းစာသား ထည့်သွင်းရန်" else "Import LRC / TXT Lyrics")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            editedLyricText = lyrics.getOrNull(activeIdx)?.text.orEmpty()
                            showEditLyricDialog = true
                        },
                        enabled = lyrics.isNotEmpty(),
                        modifier = Modifier.weight(1f).testTag("edit_current_lyric_button")
                    ) {
                        Text(if (isBurmese) "စာသားပြင်ရန်" else "Edit current line")
                    }
                    OutlinedButton(
                        onClick = { showClearLyricsCacheDialog = true },
                        modifier = Modifier.weight(1f).testTag("clear_lyrics_cache_button")
                    ) {
                        Text(if (isBurmese) "Cache ရှင်းရန်" else "Clear cache")
                    }
                }

                // Timing Offset Slider + AI Verify Button
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(strings.lyricOffsetMs, style = MaterialTheme.typography.bodyMedium)
                        Text("${lyricOffsetMs} ms", style = MaterialTheme.typography.labelSmall, color = ext.accentCyan)
                    }
                    Slider(
                        value = lyricOffsetMs.toFloat(),
                        onValueChange = { viewModel.setLyricOffsetMs(it.toLong()) },
                        valueRange = -3000f..3000f
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    OutlinedButton(
                        onClick = { viewModel.requestLyricVerificationWithConsent() },
                        modifier = Modifier.testTag("verify_lyrics_ai_button")
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.verifyLyricsAi)
                    }
                    when (val st = lyricVerifyState) {
                        is AiOperationState.Running -> LinearProgressIndicator(modifier = Modifier.width(100.dp))
                        is AiOperationState.Success -> Text(
                            text = st.data,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.safeEmerald,
                            modifier = Modifier.weight(1f).padding(start = 10.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        is AiOperationState.Error -> Text(
                            text = st.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.recordCrimson,
                            modifier = Modifier.weight(1f).padding(start = 10.dp),
                            maxLines = 2
                        )
                        else -> Unit
                    }
                }
            }
        }

        // 6. Smart Monitoring & Bluetooth Latency Compensation Card
        item {
            ChromeGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = when (routeStatus.routeType) {
                                AudioRouteType.BLUETOOTH_HEADPHONES -> Icons.Default.BluetoothAudio
                                AudioRouteType.INTERNAL_SPEAKER -> Icons.Default.VolumeOff
                                else -> Icons.Default.Headphones
                            },
                            contentDescription = null,
                            tint = if (routeStatus.bluetoothLatencyWarning) ext.warnAmber else ext.accentCyan
                        )
                        Column {
                            Text(routeStatus.deviceName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = when {
                                    routeStatus.feedbackGuardBlocked -> strings.speakerFeedbackGuard
                                    routeStatus.bluetoothLatencyWarning -> "Bluetooth latency detected (${routeStatus.bluetoothLatencyMs} ms comp)"
                                    else -> strings.wiredAutoMonOn
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (routeStatus.feedbackGuardBlocked || routeStatus.bluetoothLatencyWarning) {
                                    ext.warnAmber
                                } else ext.safeEmerald
                            )
                        }
                    }
                    Switch(
                        checked = routeStatus.liveMonitoringEnabled,
                        onCheckedChange = { viewModel.toggleLiveMonitoring(it) },
                        enabled = !routeStatus.feedbackGuardBlocked,
                        modifier = Modifier.testTag("live_monitoring_switch")
                    )
                }

                if (routeStatus.bluetoothLatencyWarning) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(strings.btCompensationLabel, style = MaterialTheme.typography.bodyMedium)
                            Text("${routeStatus.bluetoothLatencyMs} ms", style = MaterialTheme.typography.labelSmall)
                        }
                        Slider(
                            value = routeStatus.bluetoothLatencyMs.toFloat(),
                            onValueChange = { viewModel.setBluetoothLatencyMs(it.toInt()) },
                            valueRange = 0f..350f
                        )
                    }
                }
            }
        }

        // 7. Recording Controls (One-Take / Multi-Take / Punch-In + Low-Latency Waveform + FGS)
        item {
            ChromeGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.recordingControls, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Take #$takeNumber • ${formatMmSs(recElapsedMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (recState == RecordingLifecycleState.RECORDING) ext.recordCrimson else ext.accentCyan
                    )
                }

                // Mode chips
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RecordingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = recMode == mode,
                            onClick = { viewModel.setRecordingMode(mode) },
                            label = { Text(if (isBurmese) mode.labelMy else mode.labelEn) }
                        )
                    }
                }

                Text(
                    if (isBurmese) "မိုက်ခရိုဖုန်း အသံသွင်းပုံ" else "Microphone Recording Style",
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RecordingInputMode.entries.forEach { mode ->
                        FilterChip(
                            selected = recInputMode == mode,
                            onClick = { viewModel.setRecordingInputMode(mode) },
                            enabled = recState != RecordingLifecycleState.RECORDING,
                            label = { Text(if (isBurmese) mode.labelMy else mode.labelEn) }
                        )
                    }
                }
                Text(
                    if (isBurmese) {
                        if (recInputMode == RecordingInputMode.VOICE) "Device ပံ့ပိုးပါက Echo Cancellation နှင့် Noise Suppression ကို အသုံးပြုမည်။" else "မိုက်ခရိုဖုန်း၏ မူရင်းအသံကို ပိုမိုထိန်းသိမ်းမည်။"
                    } else {
                        if (recInputMode == RecordingInputMode.VOICE) "Uses Android voice input; echo/noise effects depend on device support." else "Uses the standard microphone input with fewer voice-processing effects."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (recMode == RecordingMode.PUNCH_IN) {
                    Column {
                        Text(
                            "Punch-In Window: ${formatMmSs(punchRange.first)} – ${formatMmSs(punchRange.second)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.accentCyan
                        )
                        Slider(
                            value = punchRange.first.toFloat(),
                            onValueChange = { start ->
                                viewModel.setPunchInRange(start.toLong(), (start.toLong() + 8000L).coerceAtMost(playbackDurMs))
                            },
                            valueRange = 0f..(playbackDurMs - 3000L).coerceAtLeast(1000L).toFloat()
                        )
                    }
                }

                LiveWaveformVisualizer(
                    samples = telemetry.waveformSamples,
                    isRecording = recState == RecordingLifecycleState.RECORDING,
                    isClipping = telemetry.clippingDetected
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "RMS ${String.format(Locale.US, "%.1f", telemetry.rmsDb)} dB",
                        style = MaterialTheme.typography.labelSmall
                    )
                    Text(
                        "Pitch ${telemetry.noteName} (${telemetry.centsOff.toInt()}c)",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.accentCyan
                    )
                }

                if (permissionWarning != null) {
                    Text(permissionWarning!!, style = MaterialTheme.typography.bodyMedium, color = ext.recordCrimson)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (recState) {
                        RecordingLifecycleState.IDLE, RecordingLifecycleState.RECOVERED_DRAFT -> {
                            Button(
                                onClick = { requestRecordWithPermissions() },
                                colors = ButtonDefaults.buttonColors(containerColor = ext.recordCrimson),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("start_recording_button")
                            ) {
                                Icon(Icons.Default.FiberManualRecord, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.startRecording)
                            }
                        }
                        RecordingLifecycleState.RECORDING -> {
                            OutlinedButton(
                                onClick = { viewModel.pauseRecordingByUser() },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("pause_recording_button")
                            ) {
                                Icon(Icons.Default.Pause, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.pauseRecording)
                            }
                            Button(
                                onClick = { viewModel.stopAndSaveRecording() },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("stop_save_recording_button")
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.stopAndSave)
                            }
                        }
                        RecordingLifecycleState.PAUSED_BY_USER, RecordingLifecycleState.PAUSED_BY_CALL -> {
                            Button(
                                onClick = { viewModel.manualResumeRecording() },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("resume_recording_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.resumeRecording)
                            }
                            OutlinedButton(
                                onClick = { viewModel.stopAndSaveRecording() },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("save_paused_recording_button")
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.stopAndSave)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLinkDialog) {
        AlertDialog(
            onDismissRequest = { showLinkDialog = false },
            title = { Text(strings.permittedOnlineLink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = strings.copyrightNotice,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.warnAmber
                    )
                    OutlinedTextField(
                        value = linkUrlInput,
                        onValueChange = { linkUrlInput = it },
                        label = { Text("https://...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.loadPermittedOnlineLink(linkUrlInput.trim())
                    showLinkDialog = false
                }) {
                    Text("Load Stream")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLinkDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

private fun formatMmSs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", min, sec)
}
