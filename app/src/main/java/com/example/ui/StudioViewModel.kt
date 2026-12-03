package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.media.MediaMetadataRetriever
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai_cover.AiCoverAndMixEngine
import com.example.ai_cover.AiCoverArrangementPlan
import com.example.ai_cover.CoverStyle
import com.example.ai_cover.CoverQuality
import com.example.ai_cover.ErrorFixWorkflow
import com.example.ai_cover.InstrumentOption
import com.example.ai_cover.KeyMode
import com.example.ai_cover.MelodyMode
import com.example.ai_cover.MixMasterSettings
import com.example.ai_cover.SoundMode
import com.example.ai_cover.TempoMode
import com.example.ai_cover.VocalEnhancementSettings
import com.example.ai_cover.VocalErrorIssue
import com.example.audio.AudioFocusAndCallMonitor
import com.example.audio.AudioRouteStatus
import com.example.audio.AudioSourceHardwareInfo
import com.example.audio.BluetoothCompensationManager
import com.example.audio.LiveAudioTelemetry
import com.example.audio.LowLatencyAudioEngine
import com.example.coaching.LiveCoachMetrics
import com.example.coaching.PerformanceScorecard
import com.example.coaching.VocalCoachEngine
import com.example.library.AppDatabase
import com.example.library.AudioExporter
import com.example.library.AudioMetadataPayload
import com.example.library.CoverVersionEntity
import com.example.library.ExportAudioFormat
import com.example.library.ExportResult
import com.example.library.ExportSettings
import com.example.library.FolderEntity
import com.example.library.LibraryRepository
import com.example.library.MetadataArtworkManager
import com.example.library.StorageHygieneManager
import com.example.library.StorageStats
import com.example.library.TrackCategory
import com.example.library.TrackEntity
import com.example.lyrics.BuiltInStudioSong
import com.example.lyrics.LyricFileParser
import com.example.lyrics.LyricLine
import com.example.lyrics.LyricsSearchRequest
import com.example.lyrics.LrclibLyricsProvider
import com.example.lyrics.LyricsCache
import com.example.lyrics.LyricsCorrectionStore
import com.example.lyrics.LyricViewMode
import com.example.lyrics.LyricsLookupPhase
import com.example.lyrics.LyricsLookupState
import com.example.lyrics.MyanmarSyllableSegmenter
import com.example.privacy.AiOperationState
import com.example.privacy.LocalStudioAiService
import com.example.privacy.DeviceCapabilities
import com.example.privacy.DeviceCapabilityDetector
import com.example.recording.DraftCheckpoint
import com.example.recording.RecordingForegroundService
import com.example.recording.RecordingLifecycleState
import com.example.recording.RecordingInputMode
import com.example.recording.RecordingMode
import com.example.recording.RecordingSessionManager
import com.example.ui.i18n.AppLanguage
import com.example.ui.theme.StudioThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val Context.studioPrefs by preferencesDataStore(name = "rz_studio_prefs")

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val capabilityDetector = DeviceCapabilityDetector(appContext)
    val capabilities: DeviceCapabilities = capabilityDetector.detect()

    private val localAiService = LocalStudioAiService()
    private val btManager = BluetoothCompensationManager(appContext)
    private val audioEngine = LowLatencyAudioEngine(appContext, capabilities, viewModelScope)
    private val sessionManager = RecordingSessionManager(appContext)
    private val aiCoverMixEngine = AiCoverAndMixEngine(appContext)
    private val coachEngine = VocalCoachEngine()
    private val db = AppDatabase.getInstance(appContext)
    private val libraryRepo = LibraryRepository(db.libraryDao())
    private val audioExporter = AudioExporter(appContext)
    private val storageHygiene = StorageHygieneManager(appContext)
    private val lyricsProvider = LrclibLyricsProvider()
    private val lyricsCache = LyricsCache(appContext)
    private val lyricsCorrectionStore = LyricsCorrectionStore(appContext)
    private var lyricsLookupJob: Job? = null
    private var lyricsLookupGeneration = 0L

    private val callMonitor = AudioFocusAndCallMonitor(appContext) { reason ->
        viewModelScope.launch {
            handleIncomingCallInterruption(reason)
        }
    }

    // Theme, Language, Orientation Lock
    private val _themeMode = MutableStateFlow(StudioThemeMode.SILVER_CHROME)
    val themeMode: StateFlow<StudioThemeMode> = _themeMode.asStateFlow()

    private val _language = MutableStateFlow(AppLanguage.ENGLISH)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _orientationLocked = MutableStateFlow(false)
    val orientationLocked: StateFlow<Boolean> = _orientationLocked.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    // Studio Tab State
    val demoSongs: List<BuiltInStudioSong> = MyanmarSyllableSegmenter.builtInDemoSongs()
    private val _selectedSongTitle = MutableStateFlow(demoSongs.first().title)
    val selectedSongTitle: StateFlow<String> = _selectedSongTitle.asStateFlow()

    private val _selectedArtist = MutableStateFlow(demoSongs.first().artist)
    val selectedArtist: StateFlow<String> = _selectedArtist.asStateFlow()

    private val _selectedGenre = MutableStateFlow(demoSongs.first().genre)
    val selectedGenre: StateFlow<String> = _selectedGenre.asStateFlow()

    private val _selectedCoverDrawableName = MutableStateFlow(demoSongs.first().coverDrawableName)
    val selectedCoverDrawableName: StateFlow<String> = _selectedCoverDrawableName.asStateFlow()

    private val _lyrics = MutableStateFlow(demoSongs.first().lyrics)
    val lyrics: StateFlow<List<LyricLine>> = _lyrics.asStateFlow()

    private val _lyricsLookupState = MutableStateFlow(LyricsLookupState())
    val lyricsLookupState: StateFlow<LyricsLookupState> = _lyricsLookupState.asStateFlow()

    private val _lyricViewMode = MutableStateFlow(LyricViewMode.THREE_LINE_SYNC)
    val lyricViewMode: StateFlow<LyricViewMode> = _lyricViewMode.asStateFlow()

    private val _lyricOffsetMs = MutableStateFlow(0L)
    val lyricOffsetMs: StateFlow<Long> = _lyricOffsetMs.asStateFlow()

    private val _lyricVerifyState = MutableStateFlow<AiOperationState<String>>(AiOperationState.Idle)
    val lyricVerifyState: StateFlow<AiOperationState<String>> = _lyricVerifyState.asStateFlow()

    val routeStatus: StateFlow<AudioRouteStatus> = btManager.routeStatus
    val telemetry: StateFlow<LiveAudioTelemetry> = audioEngine.telemetry
    val playbackPositionMs: StateFlow<Long> = audioEngine.playbackPositionMs
    val playbackDurationMs: StateFlow<Long> = audioEngine.playbackDurationMs
    val isPlaying: StateFlow<Boolean> = audioEngine.isPlaying
    val sourceHardwareInfo: StateFlow<AudioSourceHardwareInfo> = audioEngine.sourceInfo

    // Recording Engine State
    private val _recordingMode = MutableStateFlow(RecordingMode.ONE_TAKE)
    val recordingMode: StateFlow<RecordingMode> = _recordingMode.asStateFlow()

    private val _recordingInputMode = MutableStateFlow(RecordingInputMode.VOICE)
    val recordingInputMode: StateFlow<RecordingInputMode> = _recordingInputMode.asStateFlow()

    private val _recordingState = MutableStateFlow(RecordingLifecycleState.IDLE)
    val recordingState: StateFlow<RecordingLifecycleState> = _recordingState.asStateFlow()

    private val _recordingElapsedMs = MutableStateFlow(0L)
    val recordingElapsedMs: StateFlow<Long> = _recordingElapsedMs.asStateFlow()

    private val _currentTakeNumber = MutableStateFlow(1)
    val currentTakeNumber: StateFlow<Int> = _currentTakeNumber.asStateFlow()

    private val _punchInRangeMs = MutableStateFlow(4500L to 14500L)
    val punchInRangeMs: StateFlow<Pair<Long, Long>> = _punchInRangeMs.asStateFlow()

    private val _pendingRecoveredDraft = MutableStateFlow<DraftCheckpoint?>(null)
    val pendingRecoveredDraft: StateFlow<DraftCheckpoint?> = _pendingRecoveredDraft.asStateFlow()

    private val _latestRecordedWavFile = MutableStateFlow<File?>(null)
    val latestRecordedWavFile: StateFlow<File?> = _latestRecordedWavFile.asStateFlow()

    private var activeDraftFile: File? = null
    private var activeBackingOffsetMs: Long = 0L
    private var recordingTickerJob: Job? = null

    // AI Cover & Mix Tab State
    private val _melodyMode = MutableStateFlow(MelodyMode.ORIGINAL_MELODY_PRESERVATION)
    val melodyMode: StateFlow<MelodyMode> = _melodyMode.asStateFlow()

    private val _soundMode = MutableStateFlow(SoundMode.NATURAL_INSTRUMENT)
    val soundMode: StateFlow<SoundMode> = _soundMode.asStateFlow()

    private val _selectedInstruments = MutableStateFlow(setOf(InstrumentOption.ACOUSTIC_GUITAR, InstrumentOption.PIANO_KEYBOARD))
    val selectedInstruments: StateFlow<Set<InstrumentOption>> = _selectedInstruments.asStateFlow()

    private val _coverStyle = MutableStateFlow(CoverStyle.ACOUSTIC_UNPLUGGED)
    val coverStyle: StateFlow<CoverStyle> = _coverStyle.asStateFlow()

    private val _customStyleName = MutableStateFlow("")
    val customStyleName: StateFlow<String> = _customStyleName.asStateFlow()

    private val _tempoMode = MutableStateFlow(TempoMode.ORIGINAL)
    val tempoMode: StateFlow<TempoMode> = _tempoMode.asStateFlow()

    private val _manualBpm = MutableStateFlow(92)
    val manualBpm: StateFlow<Int> = _manualBpm.asStateFlow()

    private val _keyMode = MutableStateFlow(KeyMode.ORIGINAL)
    val keyMode: StateFlow<KeyMode> = _keyMode.asStateFlow()

    private val _selectedKey = MutableStateFlow("G Major")
    val selectedKey: StateFlow<String> = _selectedKey.asStateFlow()

    private val _coverQuality = MutableStateFlow(CoverQuality.HIGH)
    val coverQuality: StateFlow<CoverQuality> = _coverQuality.asStateFlow()

    private val _coverPlanState = MutableStateFlow<AiOperationState<AiCoverArrangementPlan>>(AiOperationState.Idle)
    val coverPlanState: StateFlow<AiOperationState<AiCoverArrangementPlan>> = _coverPlanState.asStateFlow()

    private val _vocalSettings = MutableStateFlow(VocalEnhancementSettings())
    val vocalSettings: StateFlow<VocalEnhancementSettings> = _vocalSettings.asStateFlow()

    private val _errorWorkflow = MutableStateFlow(ErrorFixWorkflow.PER_CHANGE_REVIEW)
    val errorWorkflow: StateFlow<ErrorFixWorkflow> = _errorWorkflow.asStateFlow()

    private val _errorScanState = MutableStateFlow<AiOperationState<String>>(AiOperationState.Idle)
    val errorScanState: StateFlow<AiOperationState<String>> = _errorScanState.asStateFlow()

    private val _vocalIssues = MutableStateFlow<List<VocalErrorIssue>>(emptyList())
    val vocalIssues: StateFlow<List<VocalErrorIssue>> = _vocalIssues.asStateFlow()

    private val issueUndoStack = ArrayDeque<List<VocalErrorIssue>>()
    private val issueRedoStack = ArrayDeque<List<VocalErrorIssue>>()

    private val _abCompareProcessed = MutableStateFlow(true)
    val abCompareProcessed: StateFlow<Boolean> = _abCompareProcessed.asStateFlow()

    private val _mixSettings = MutableStateFlow(MixMasterSettings())
    val mixSettings: StateFlow<MixMasterSettings> = _mixSettings.asStateFlow()

    private var currentPreviewWavFile: File? = null
    private val _isPreviewPlaying = MutableStateFlow(false)
    val isPreviewPlaying: StateFlow<Boolean> = _isPreviewPlaying.asStateFlow()

    // Vocal Coach Tab State
    private val _liveCoachMetrics = MutableStateFlow(LiveCoachMetrics())
    val liveCoachMetrics: StateFlow<LiveCoachMetrics> = _liveCoachMetrics.asStateFlow()

    private val _coachInsightState = MutableStateFlow<AiOperationState<Pair<String, List<String>>>>(AiOperationState.Idle)
    val coachInsightState: StateFlow<AiOperationState<Pair<String, List<String>>>> = _coachInsightState.asStateFlow()

    // Library Tab State
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val activeTracks: StateFlow<List<TrackEntity>> = _searchQuery
        .flatMapLatest { q -> libraryRepo.searchTracksByTitle(q) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashedTracks: StateFlow<List<TrackEntity>> = libraryRepo.trashedTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folders: StateFlow<List<FolderEntity>> = libraryRepo.folders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val coverVersions: StateFlow<List<CoverVersionEntity>> = libraryRepo.coverVersions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val scorecards: StateFlow<List<PerformanceScorecard>> = libraryRepo.scorecards
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _storageStats = MutableStateFlow(storageHygiene.inspectStorage())
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _lastExportResult = MutableStateFlow<ExportResult?>(null)
    val lastExportResult: StateFlow<ExportResult?> = _lastExportResult.asStateFlow()

    init {
        viewModelScope.launch {
            loadPersistedPreferences()
            selectDemoSong(demoSongs.first())
            _pendingRecoveredDraft.value = sessionManager.checkPendingCrashDraft()
            refreshStorageStats()
        }
        viewModelScope.launch {
            audioEngine.telemetry.collect { live ->
                _liveCoachMetrics.value = coachEngine.evaluateLiveFrame(live)
            }
        }
        viewModelScope.launch {
            btManager.routeStatus.collect { status ->
                audioEngine.setLiveMonitoringActive(status.liveMonitoringEnabled)
            }
        }
    }

    private suspend fun loadPersistedPreferences() {
        appContext.studioPrefs.data.collect { prefs ->
            prefs[KEY_THEME]?.let { name ->
                runCatching { StudioThemeMode.valueOf(name) }.getOrNull()?.let { _themeMode.value = it }
            }
            prefs[KEY_LANG]?.let { name ->
                runCatching { AppLanguage.valueOf(name) }.getOrNull()?.let { _language.value = it }
            }
            prefs[KEY_ORIENTATION_LOCK]?.let { _orientationLocked.value = it }
        }
    }

    fun selectTheme(mode: StudioThemeMode) {
        _themeMode.value = mode
        viewModelScope.launch {
            appContext.studioPrefs.edit { it[KEY_THEME] = mode.name }
        }
    }

    fun toggleLanguage() {
        val next = if (_language.value == AppLanguage.ENGLISH) AppLanguage.BURMESE else AppLanguage.ENGLISH
        _language.value = next
        viewModelScope.launch {
            appContext.studioPrefs.edit { it[KEY_LANG] = next.name }
        }
    }

    fun toggleOrientationLock() {
        val next = !_orientationLocked.value
        _orientationLocked.value = next
        viewModelScope.launch {
            appContext.studioPrefs.edit { it[KEY_ORIENTATION_LOCK] = next }
        }
    }

    fun clearStatusToast() {
        _statusToast.value = null
    }

    // --- Studio Playback & Sources ---
    fun selectDemoSong(song: BuiltInStudioSong) {
        invalidateLyricsLookup()
        _selectedSongTitle.value = song.title
        _selectedArtist.value = song.artist
        _selectedGenre.value = song.genre
        _selectedCoverDrawableName.value = song.coverDrawableName
        _lyrics.value = lyricsCorrectionStore.apply(song.title, song.artist, song.lyrics)
        _lyricsLookupState.value = LyricsLookupState(phase = LyricsLookupPhase.IDLE)
        _manualBpm.value = song.bpm
        _selectedKey.value = song.musicalKey
        audioEngine.setTargetPitchHz(song.rootFreqHz)
        audioEngine.loadBuiltInBackingTrack(song.id, song.rootFreqHz, song.bpm, song.durationMs)
    }

    fun loadLocalAudioFile(uri: Uri, displayName: String) {
        val cleanName = displayName.substringBeforeLast('.').ifBlank { "Local Studio Track" }
        _selectedSongTitle.value = cleanName
        _selectedArtist.value = "Local Source"
        _selectedGenre.value = "Imported Audio"
        // Never display fabricated/demo lyric text for an imported song.
        // The lyrics panel remains in an explicit searching/empty state until a match is found.
        _lyrics.value = emptyList()
        _lyricsLookupState.value = LyricsLookupState(
            phase = LyricsLookupPhase.SEARCHING,
            searchedTitle = cleanName
        )
        audioEngine.loadLocalAudioUri(uri)
        _statusToast.value = "Loaded local source: $displayName. Searching for matching lyrics..."
        findLyricsAutomatically(uri, cleanName)
    }

    /**
     * Extracts embedded track metadata and searches for matching lyrics in the background.
     * Timestamped lyrics are preferred. Plain lyrics are provisional, never verified sync.
     */
    private fun invalidateLyricsLookup() {
        lyricsLookupGeneration += 1L
        lyricsLookupJob?.cancel()
        lyricsLookupJob = null
    }

    private fun findLyricsAutomatically(uri: Uri, fallbackTitle: String) {
        invalidateLyricsLookup()
        val lookupGeneration = lyricsLookupGeneration
        lyricsLookupJob = viewModelScope.launch {
            val metadata = withContext(Dispatchers.IO) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(appContext, uri)
                    val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                    Triple(title?.takeIf { it.isNotBlank() } ?: fallbackTitle, artist, durationMs)
                } catch (_: Exception) {
                    Triple(fallbackTitle, null, null)
                } finally {
                    runCatching { retriever.release() }
                }
            }
            currentCoroutineContext().ensureActive()
            if (lookupGeneration != lyricsLookupGeneration || _selectedSongTitle.value != fallbackTitle) return@launch
            val request = LyricsSearchRequest(
                title = metadata.first,
                artist = metadata.second,
                durationSeconds = metadata.third?.div(1000L)?.toInt()
            )
            _lyricsLookupState.value = LyricsLookupState(
                phase = LyricsLookupPhase.SEARCHING,
                searchedTitle = metadata.first
            )
            val cached = lyricsCache.get(request)
            val result = cached?.result ?: try {
                lyricsProvider.search(request)?.also { lyricsCache.put(request, it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (lookupGeneration == lyricsLookupGeneration && _selectedSongTitle.value == fallbackTitle) {
                    _lyricsLookupState.value = LyricsLookupState(
                        phase = LyricsLookupPhase.ERROR,
                        searchedTitle = metadata.first,
                        detail = error.message
                    )
                }
                return@launch
            }
            currentCoroutineContext().ensureActive()
            if (lookupGeneration != lyricsLookupGeneration || _selectedSongTitle.value != fallbackTitle) return@launch
            if (result == null) {
                _lyricsLookupState.value = LyricsLookupState(
                    phase = LyricsLookupPhase.NOT_FOUND,
                    searchedTitle = metadata.first
                )
                _statusToast.value = "No matching lyrics found for ${metadata.first}. Manual import remains available."
                return@launch
            }
            val content = result.syncedLyrics ?: result.plainLyrics
            if (content.isNullOrBlank()) {
                _lyricsLookupState.value = LyricsLookupState(
                    phase = LyricsLookupPhase.NOT_FOUND,
                    searchedTitle = metadata.first
                )
                _statusToast.value = "A matching track was found, but no lyrics are available."
                return@launch
            }
            runCatching { LyricFileParser.parse(content, metadata.third ?: 0L) }
                .onSuccess { parsed ->
                    _lyrics.value = lyricsCorrectionStore.apply(fallbackTitle, _selectedArtist.value, parsed.lines)
                    _lyricsLookupState.value = LyricsLookupState(
                        phase = if (parsed.isTimestamped) LyricsLookupPhase.FOUND_SYNCED else LyricsLookupPhase.FOUND_UNSYNCED,
                        searchedTitle = metadata.first,
                        matchedTitle = result.title,
                        matchedArtist = result.artist,
                        provider = cached?.source ?: LyricsCache.SOURCE_LRCLIB,
                        fromCache = cached != null
                    )
                    _lyricOffsetMs.value = 0L
                    _lyricVerifyState.value = AiOperationState.Idle
                    val sourceLabel = cached?.source ?: LyricsCache.SOURCE_LRCLIB
                    _statusToast.value = if (parsed.isTimestamped) {
                        "Synced lyrics found for ${result.title} — ${result.artist} ($sourceLabel${if (cached != null) ", cached" else ""})."
                    } else {
                        "Lyrics found for ${result.title}, but timestamps are unavailable. Timing is provisional, not verified ($sourceLabel${if (cached != null) ", cached" else ""})."
                    }
                }
                .onFailure { error ->
                    _lyricsLookupState.value = LyricsLookupState(
                        phase = LyricsLookupPhase.ERROR,
                        searchedTitle = metadata.first,
                        detail = error.message
                    )
                    _statusToast.value = "Lyrics were found, but could not be parsed. Manual import remains available."
                }
        }
    }

    fun loadPermittedOnlineLink(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            _statusToast.value = "Enter a valid http(s) audio stream URL."
            return
        }
        invalidateLyricsLookup()
        _lyricsLookupState.value = LyricsLookupState(phase = LyricsLookupPhase.IDLE)
        _selectedSongTitle.value = "Permitted Stream Track"
        _selectedArtist.value = "Licensed Stream"
        audioEngine.loadPermittedOnlineLink(url)
        _statusToast.value = "Loaded permitted link for playback."
    }

    fun togglePlayPauseBacking() {
        if (audioEngine.isPlaying.value) audioEngine.pauseBacking() else audioEngine.playBacking()
    }

    fun seekBacking(positionMs: Long) {
        audioEngine.seekTo(positionMs)
    }

    fun setLyricViewMode(mode: LyricViewMode) {
        _lyricViewMode.value = mode
    }

    fun importLyricsText(content: String, fileName: String, durationMs: Long) {
        runCatching { LyricFileParser.parse(content, durationMs) }
            .onSuccess { parsed ->
                invalidateLyricsLookup()
                _lyrics.value = lyricsCorrectionStore.apply(_selectedSongTitle.value, _selectedArtist.value, parsed.lines)
                _lyricsLookupState.value = LyricsLookupState(phase = LyricsLookupPhase.IDLE)
                _lyricOffsetMs.value = 0L
                _lyricVerifyState.value = AiOperationState.Idle
                _statusToast.value = if (parsed.isTimestamped) {
                    "Imported ${parsed.lines.size} timestamped lyric lines from $fileName."
                } else {
                    "Imported ${parsed.lines.size} lines from $fileName. Timing is estimated; sync the lyrics before recording."
                }
            }
            .onFailure { error ->
                _statusToast.value = "Lyrics import failed: ${error.message ?: "invalid file"}"
            }
    }

    fun setLyricOffsetMs(offsetMs: Long) {
        _lyricOffsetMs.value = offsetMs.coerceIn(-3000L, 3000L)
    }

    /** Applies a user correction to one lyric line without claiming timing verification. */
    fun updateLyricLineText(index: Int, correctedText: String) {
        val cleanText = correctedText.trim()
        val currentLines = _lyrics.value
        if (cleanText.isBlank() || index !in currentLines.indices) {
            _statusToast.value = "Enter valid lyric text before saving."
            return
        }
        val original = currentLines[index]
        lyricsCorrectionStore.saveLine(
            title = _selectedSongTitle.value,
            artist = _selectedArtist.value,
            startMs = original.startMs,
            correctedText = cleanText
        )
        _lyrics.value = currentLines.mapIndexed { lineIndex, line ->
            if (lineIndex == index) {
                line.copy(
                    text = cleanText,
                    words = MyanmarSyllableSegmenter.tokenizeLine(cleanText),
                    verifiedByAi = false
                )
            } else line
        }
        _statusToast.value = "Lyric line " + (index + 1) + " corrected and saved on this device. Timing was not changed."
    }

    fun clearLyricsCache() {
        val removed = lyricsCache.clearAll()
        _statusToast.value = "Cleared " + removed + " cached lyrics entries from this device."
    }

    fun requestLyricVerificationWithConsent() {
        runLyricVerificationOnDevice()
    }

    private fun runLyricVerificationOnDevice() {
        _lyricVerifyState.value = AiOperationState.Running("Checking lyrics locally...", isCloud = false)
        val isMy = _language.value == AppLanguage.BURMESE
        val (summary, updatedLines) = localAiService.verifyLyricsOnDevice(_lyrics.value, isMy)
        _lyrics.value = updatedLines
        _lyricVerifyState.value = AiOperationState.Success(summary, usedCloud = false)
    }

    // --- Headphone / Bluetooth / Monitoring ---
    fun toggleLiveMonitoring(enabled: Boolean) {
        val ok = btManager.setLiveMonitoring(enabled)
        if (!ok) {
            _statusToast.value = "Connect wired or Bluetooth headphones to enable monitoring."
        }
    }

    fun setBluetoothLatencyMs(ms: Int) {
        btManager.setBluetoothLatencyCompensationMs(ms)
    }

    // --- Recording Lifecycle ---
    fun setRecordingMode(mode: RecordingMode) {
        _recordingMode.value = mode
    }

    fun setRecordingInputMode(mode: RecordingInputMode) {
        if (_recordingState.value == RecordingLifecycleState.RECORDING) return
        _recordingInputMode.value = mode
    }

    fun setPunchInRange(startMs: Long, endMs: Long) {
        _punchInRangeMs.value = startMs.coerceAtLeast(0L) to endMs.coerceAtLeast(startMs + 2000L)
    }

    fun startRecording() {
        if (_recordingState.value == RecordingLifecycleState.RECORDING) return
        val draftFile = sessionManager.createDraftFile(_selectedSongTitle.value, _currentTakeNumber.value)
        activeDraftFile = draftFile
        activeBackingOffsetMs = audioEngine.playbackPositionMs.value.coerceAtLeast(0L)
        _recordingElapsedMs.value = 0L
        coachEngine.resetSessionAccumulators()

        val startPos = if (_recordingMode.value == RecordingMode.PUNCH_IN) _punchInRangeMs.value.first else 0L
        activeBackingOffsetMs = startPos
        audioEngine.playBacking(startFromMs = startPos)
        audioEngine.startCapture(draftFile, capabilities.tier.preferredSampleRate, _recordingInputMode.value)
        callMonitor.startMonitoring()
        RecordingForegroundService.start(appContext, _selectedSongTitle.value)
        _recordingState.value = RecordingLifecycleState.RECORDING
        startRecordingTicker()
    }

    fun pauseRecordingByUser() {
        if (_recordingState.value != RecordingLifecycleState.RECORDING) return
        audioEngine.pauseBacking()
        audioEngine.stopCapture()
        recordingTickerJob?.cancel()
        RecordingForegroundService.markPaused(appContext, _selectedSongTitle.value)
        _recordingState.value = RecordingLifecycleState.PAUSED_BY_USER
        persistCurrentDraftCheckpoint()
    }

    private suspend fun handleIncomingCallInterruption(reason: String) {
        if (_recordingState.value != RecordingLifecycleState.RECORDING) return
        audioEngine.pauseBacking()
        audioEngine.stopCapture()
        recordingTickerJob?.cancel()
        RecordingForegroundService.markPaused(appContext, _selectedSongTitle.value)
        _recordingState.value = RecordingLifecycleState.PAUSED_BY_CALL
        persistCurrentDraftCheckpoint()
        _statusToast.value = "$reason — segment saved. Tap Resume manually when ready."
    }

    fun manualResumeRecording() {
        val state = _recordingState.value
        if (state != RecordingLifecycleState.PAUSED_BY_CALL && state != RecordingLifecycleState.PAUSED_BY_USER) return
        val nextFile = sessionManager.createDraftFile(_selectedSongTitle.value, _currentTakeNumber.value)
        activeDraftFile = nextFile
        activeBackingOffsetMs = audioEngine.playbackPositionMs.value
        audioEngine.playBacking()
        audioEngine.startCapture(nextFile, capabilities.tier.preferredSampleRate, _recordingInputMode.value)
        callMonitor.startMonitoring()
        RecordingForegroundService.start(appContext, _selectedSongTitle.value)
        _recordingState.value = RecordingLifecycleState.RECORDING
        startRecordingTicker()
    }

    fun stopAndSaveRecording() {
        recordingTickerJob?.cancel()
        audioEngine.stopCapture()
        audioEngine.pauseBacking()
        callMonitor.stopMonitoring()
        RecordingForegroundService.stop(appContext)
        _recordingState.value = RecordingLifecycleState.IDLE

        val draft = activeDraftFile
        val elapsed = _recordingElapsedMs.value.coerceAtLeast(1000L)
        val takeNum = _currentTakeNumber.value

        viewModelScope.launch {
            audioEngine.stopCaptureAndJoin()
            if (draft != null && draft.exists()) {
                // Keep the dry vocal source for AI processing and save a separate backing mix.
                val sourceTakeFile = sessionManager.promoteDraftToSourceTake(draft, _selectedSongTitle.value)
                _latestRecordedWavFile.value = sourceTakeFile

                val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val takeTrack = TrackEntity(
                    id = "take_${UUID.randomUUID()}",
                    category = TrackCategory.SOURCE_TAKE,
                    title = "${_selectedSongTitle.value} (Take #$takeNum)",
                    artist = _selectedArtist.value,
                    album = "Studio Source Takes",
                    dateIso = today,
                    genre = _selectedGenre.value,
                    recordingType = _recordingMode.value.labelEn,
                    coverStyle = _coverStyle.value.labelEn,
                    aiStyle = _coverStyle.value.labelEn,
                    instrumentsCsv = _selectedInstruments.value.joinToString(", ") { it.labelEn },
                    tempoBpm = _manualBpm.value,
                    musicalKey = _selectedKey.value,
                    qualityLabel = "${capabilities.tier.preferredSampleRate / 1000.0}kHz / 16-bit",
                    formatExt = "WAV",
                    sampleRateHz = capabilities.tier.preferredSampleRate,
                    bitDepth = 16,
                    channels = 1,
                    bitrateKbps = 705,
                    durationMs = elapsed,
                    fileSizeBytes = sourceTakeFile.length(),
                    filePath = sourceTakeFile.absolutePath,
                    drawableResName = _selectedCoverDrawableName.value
                )
                libraryRepo.saveTrack(takeTrack)

                val backingMixFile = File(
                    sessionManager.sourceTakesDir,
                    sourceTakeFile.nameWithoutExtension + "_backing_mix.wav"
                )
                val mixed = runCatching {
                    sourceTakeFile.copyTo(backingMixFile, overwrite = true)
                    audioEngine.mixBackingIntoRecording(backingMixFile, activeBackingOffsetMs)
                }.getOrDefault(false)
                if (mixed) {
                    libraryRepo.saveTrack(
                        takeTrack.copy(
                            id = "take_mix_${UUID.randomUUID()}",
                            title = "${_selectedSongTitle.value} (Take #$takeNum • Backing Mix)",
                            recordingType = "Vocal + Backing Mix",
                            filePath = backingMixFile.absolutePath,
                            fileSizeBytes = backingMixFile.length()
                        )
                    )
                    _statusToast.value = "Vocal take and backing-mixed recording saved."
                } else {
                    backingMixFile.delete()
                    _statusToast.value = "Vocal take saved; backing mixdown unavailable for this source."
                }
            }

            // Record Vocal Coach Scorecard
            val scorecard = coachEngine.finalizeScorecard(
                trackTitle = _selectedSongTitle.value,
                isBurmeseUi = _language.value == AppLanguage.BURMESE
            )
            libraryRepo.saveScorecard(scorecard)

            if (_recordingMode.value == RecordingMode.MULTI_TAKE) {
                _currentTakeNumber.value = takeNum + 1
            }
            sessionManager.clearCheckpoint()
            refreshStorageStats()
            _statusToast.value = "Saved Source Take #$takeNum & Vocal Coach Scorecard!"
        }
    }

    fun recoverPendingDraft() {
        val draft = _pendingRecoveredDraft.value ?: return
        viewModelScope.launch {
            val file = File(draft.filePath)
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val draftEntity = TrackEntity(
                id = draft.draftId,
                category = TrackCategory.DRAFT,
                title = "${draft.songTitle} (Recovered Draft)",
                artist = _selectedArtist.value,
                album = "Recovered Drafts",
                dateIso = today,
                genre = _selectedGenre.value,
                recordingType = draft.mode.labelEn,
                coverStyle = "Original",
                aiStyle = "Draft",
                instrumentsCsv = "Vocals",
                tempoBpm = _manualBpm.value,
                musicalKey = _selectedKey.value,
                qualityLabel = "Draft WAV",
                formatExt = "WAV",
                sampleRateHz = capabilities.tier.preferredSampleRate,
                bitDepth = 16,
                channels = 1,
                bitrateKbps = 705,
                durationMs = draft.elapsedMs.coerceAtLeast(1000L),
                fileSizeBytes = file.length(),
                filePath = file.absolutePath,
                drawableResName = _selectedCoverDrawableName.value
            )
            libraryRepo.saveTrack(draftEntity)
            _latestRecordedWavFile.value = file
            _pendingRecoveredDraft.value = null
            sessionManager.clearCheckpoint()
            refreshStorageStats()
            _statusToast.value = "Recovered draft moved to Local Library -> Drafts."
        }
    }

    fun discardPendingDraft() {
        val draft = _pendingRecoveredDraft.value ?: return
        viewModelScope.launch {
            runCatching { File(draft.filePath).delete() }
            sessionManager.clearCheckpoint()
            _pendingRecoveredDraft.value = null
            refreshStorageStats()
        }
    }

    private fun startRecordingTicker() {
        recordingTickerJob?.cancel()
        recordingTickerJob = viewModelScope.launch {
            var checkpointCounter = 0
            while (isActive && _recordingState.value == RecordingLifecycleState.RECORDING) {
                delay(250L)
                _recordingElapsedMs.value += 250L
                checkpointCounter++
                if (checkpointCounter % 20 == 0) { // Every 5 seconds
                    persistCurrentDraftCheckpoint()
                }
                if (_recordingMode.value == RecordingMode.PUNCH_IN &&
                    audioEngine.playbackPositionMs.value >= _punchInRangeMs.value.second
                ) {
                    stopAndSaveRecording()
                    break
                }
            }
        }
    }

    private fun persistCurrentDraftCheckpoint() {
        val file = activeDraftFile ?: return
        viewModelScope.launch {
            sessionManager.saveAutoCheckpoint(
                DraftCheckpoint(
                    draftId = "draft_${System.currentTimeMillis()}",
                    songTitle = _selectedSongTitle.value,
                    takeNumber = _currentTakeNumber.value,
                    mode = _recordingMode.value,
                    elapsedMs = _recordingElapsedMs.value,
                    filePath = file.absolutePath,
                    bluetoothCompensationMs = btManager.routeStatus.value.bluetoothLatencyMs,
                    savedAtEpochMs = System.currentTimeMillis()
                )
            )
        }
    }

    // --- AI Cover & Mix Tab ---
    fun setMelodyMode(mode: MelodyMode) { _melodyMode.value = mode }
    fun setSoundMode(mode: SoundMode) { _soundMode.value = mode }
    fun toggleInstrument(inst: InstrumentOption) {
        val current = _selectedInstruments.value.toMutableSet()
        if (current.contains(inst) && current.size > 1) current.remove(inst) else current.add(inst)
        _selectedInstruments.value = current
    }
    fun setCoverStyle(style: CoverStyle) { _coverStyle.value = style }
    fun setCustomStyleName(name: String) { _customStyleName.value = name }
    fun setTempoMode(mode: TempoMode) {
        _tempoMode.value = mode
        when (mode) {
            TempoMode.SLOW -> _manualBpm.value = (_manualBpm.value * 0.85f).toInt().coerceAtLeast(55)
            TempoMode.FAST -> _manualBpm.value = (_manualBpm.value * 1.15f).toInt().coerceAtMost(175)
            TempoMode.NORMAL -> _manualBpm.value = 100
            else -> Unit
        }
    }
    fun setManualBpm(bpm: Int) { _manualBpm.value = bpm.coerceIn(50, 190) }
    fun setKeyMode(mode: KeyMode) { _keyMode.value = mode }
    fun setSelectedKey(key: String) { _selectedKey.value = key }
    fun setCoverQuality(quality: CoverQuality) { _coverQuality.value = quality }

    fun requestGenerateCoverWithConsent() {
        generateCoverOnDevice()
    }

    private fun generateCoverOnDevice() {
        viewModelScope.launch {
            _coverPlanState.value = AiOperationState.Running("Preparing local cover arrangement...", isCloud = false)
            val isMy = _language.value == AppLanguage.BURMESE
            val plan = localAiService.generateCoverArrangementOnDevice(
                songTitle = _selectedSongTitle.value,
                melodyMode = _melodyMode.value,
                soundMode = _soundMode.value,
                style = _coverStyle.value,
                instruments = _selectedInstruments.value,
                baseBpm = _manualBpm.value,
                baseKey = _selectedKey.value,
                isBurmeseUi = isMy
            )
            applyAndSaveCoverPlan(plan, usedCloud = false)
        }
    }

    private suspend fun applyAndSaveCoverPlan(plan: AiCoverArrangementPlan, usedCloud: Boolean) {
        if (_keyMode.value == KeyMode.AI_RECOMMENDATION) {
            _selectedKey.value = plan.recommendedKey
        }
        _manualBpm.value = plan.recommendedBpm
        val previewFile = aiCoverMixEngine.renderProcessedPreviewWav(
            sourceVocalFile = _latestRecordedWavFile.value,
            vocalSettings = _vocalSettings.value,
            mixSettings = _mixSettings.value,
            acceptedIssuesCount = _vocalIssues.value.count { it.accepted == true }
        )
        currentPreviewWavFile = previewFile
        _mixSettings.value = _mixSettings.value.copy(previewReady = true)
        _coverPlanState.value = AiOperationState.Success(plan, usedCloud)

        val styleLabel = if (_coverStyle.value == CoverStyle.CUSTOM && _customStyleName.value.isNotBlank()) {
            _customStyleName.value
        } else _coverStyle.value.labelEn

        libraryRepo.saveCoverVersion(
            CoverVersionEntity(
                id = "ver_${System.currentTimeMillis()}",
                songTitle = _selectedSongTitle.value,
                melodyMode = _melodyMode.value.labelEn,
                soundMode = _soundMode.value.labelEn,
                coverStyle = styleLabel,
                instrumentsCsv = _selectedInstruments.value.joinToString(", ") { it.labelEn },
                tempoMode = _tempoMode.value.labelEn,
                bpm = plan.recommendedBpm,
                keyMode = _keyMode.value.labelEn,
                musicalKey = plan.recommendedKey,
                quality = _coverQuality.value.labelEn,
                arrangementSummary = plan.arrangementSummary,
                vocalMixNotes = plan.vocalMixNotes,
                previewFilePath = previewFile.absolutePath,
                generatedByCloud = usedCloud
            )
        )
    }

    fun restoreCoverVersion(version: CoverVersionEntity) {
        invalidateLyricsLookup()
        _selectedSongTitle.value = version.songTitle
        _manualBpm.value = version.bpm
        _selectedKey.value = version.musicalKey
        CoverStyle.entries.find { it.labelEn == version.coverStyle }?.let { _coverStyle.value = it }
        MelodyMode.entries.find { it.labelEn == version.melodyMode }?.let { _melodyMode.value = it }
        SoundMode.entries.find { it.labelEn == version.soundMode }?.let { _soundMode.value = it }
        currentPreviewWavFile = File(version.previewFilePath).takeIf { it.exists() }
        _statusToast.value = "Restored arrangement settings (${version.coverStyle} • ${version.bpm} BPM)"
    }

    fun playCoverVersionPreview(version: CoverVersionEntity) {
        val file = File(version.previewFilePath)
        if (!file.exists()) {
            _statusToast.value = "Preview file no longer cached; regenerate to audition."
            return
        }
        _isPreviewPlaying.value = true
        aiCoverMixEngine.playPreview(file) { _isPreviewPlaying.value = false }
    }

    fun deleteCoverVersion(versionId: String) {
        viewModelScope.launch { libraryRepo.deleteCoverVersion(versionId) }
    }

    // --- Vocal Enhancement & Post-Recording AI Error Detection ---
    fun updateVocalSettings(transform: (VocalEnhancementSettings) -> VocalEnhancementSettings) {
        val updated = transform(_vocalSettings.value)
        // Enforce natural restrained pitch correction ceiling (<= 0.55f, no robotic autotune).
        _vocalSettings.value = updated.copy(
            naturalPitchCorrection = updated.naturalPitchCorrection.coerceIn(0f, 0.55f)
        )
        currentPreviewWavFile = null
        _mixSettings.value = _mixSettings.value.copy(previewReady = false, previewListened = false)
    }

    fun setErrorWorkflow(wf: ErrorFixWorkflow) { _errorWorkflow.value = wf }
    fun setAbCompareProcessed(processed: Boolean) { _abCompareProcessed.value = processed }

    fun requestVocalErrorScanWithConsent() {
        runVocalErrorScanOnDevice()
    }

    private fun runVocalErrorScanOnDevice() {
        _errorScanState.value = AiOperationState.Running("Analyzing vocal take locally...", isCloud = false)
        val t = audioEngine.telemetry.value
        val isMy = _language.value == AppLanguage.BURMESE
        val (diagnosis, issues) = localAiService.detectVocalErrorsOnDevice(
            avgCentsOff = t.centsOff.takeIf { it != 0f } ?: -15f,
            peakDb = t.peakDb.takeIf { it > -55f } ?: -1.2f,
            timingDriftMs = t.timingDriftMs.takeIf { it != 0 } ?: 28,
            isBurmeseUi = isMy
        )
        pushUndoSnapshot(_vocalIssues.value)
        _vocalIssues.value = if (_errorWorkflow.value == ErrorFixWorkflow.AUTO_FIX_AB) {
            issues.map { it.copy(accepted = true) }
        } else issues
        _errorScanState.value = AiOperationState.Success(diagnosis, usedCloud = false)
    }

    fun decideVocalIssue(issueId: String, accept: Boolean) {
        pushUndoSnapshot(_vocalIssues.value)
        _vocalIssues.value = _vocalIssues.value.map { issue ->
            if (issue.id == issueId) issue.copy(accepted = accept) else issue
        }
    }

    fun undoVocalIssueChange() {
        val prev = issueUndoStack.removeLastOrNull() ?: return
        issueRedoStack.addLast(_vocalIssues.value)
        _vocalIssues.value = prev
    }

    fun redoVocalIssueChange() {
        val next = issueRedoStack.removeLastOrNull() ?: return
        issueUndoStack.addLast(_vocalIssues.value)
        _vocalIssues.value = next
    }

    val canUndoIssues: Boolean get() = issueUndoStack.isNotEmpty()
    val canRedoIssues: Boolean get() = issueRedoStack.isNotEmpty()

    private fun pushUndoSnapshot(snapshot: List<VocalErrorIssue>) {
        if (snapshot.isNotEmpty()) {
            issueUndoStack.addLast(snapshot)
            issueRedoStack.clear()
        }
    }

    // --- Auto Mix, Auto Mastering & Mandatory Preview ---
    fun updateMixSettings(transform: (MixMasterSettings) -> MixMasterSettings) {
        val updated = transform(_mixSettings.value)
        _mixSettings.value = updated
        audioEngine.setBackingVolumeDb(updated.instrumentalGainDb)
        currentPreviewWavFile = null
        _mixSettings.value = updated.copy(
            autoMixApplied = false,
            autoMasterApplied = false,
            previewReady = false,
            previewListened = false
        )
    }

    fun runAiAutoMixAndMaster() {
        viewModelScope.launch {
            val vocalFile = _latestRecordedWavFile.value
            if (vocalFile == null || !vocalFile.isFile) {
                _statusToast.value = "Record a vocal take before using AUTO PRODUCE."
                return@launch
            }
            _mixSettings.value = _mixSettings.value.copy(
                autoMixApplied = false,
                autoMasterApplied = false,
                previewReady = false,
                previewListened = false
            )
            _statusToast.value = "AUTO PRODUCE: analyzing vocal and backing audio..."
            val stamp = System.currentTimeMillis()
            val backingFile = File(appContext.cacheDir, "auto_production_backing_" + stamp + ".wav")
            val outputFile = File(appContext.cacheDir, "studio_preview/auto_produce_" + stamp + ".wav")
            try {
                val decodedBacking = audioEngine.decodeCurrentBackingToWav(backingFile)
                if (decodedBacking == null) {
                    _statusToast.value = "AUTO PRODUCE stopped: backing source could not be decoded."
                    return@launch
                }
                outputFile.parentFile?.mkdirs()
                val result = withContext(Dispatchers.IO) {
                    com.example.audio.AutoProductionMixRenderer.renderWavFiles(
                        vocalFile = vocalFile,
                        backingFile = decodedBacking,
                        outputFile = outputFile,
                        backingOffsetMs = activeBackingOffsetMs,
                        vocalTrimDb = _mixSettings.value.vocalGainDb.toDouble(),
                        backingTrimDb = _mixSettings.value.instrumentalGainDb.toDouble()
                    )
                }
                if (result == null || !outputFile.isFile || outputFile.length() <= 44L) {
                    outputFile.delete()
                    _statusToast.value = "AUTO PRODUCE failed: unsupported or invalid PCM WAV source."
                    return@launch
                }
                currentPreviewWavFile = outputFile
                val effectiveVocalGainDb = 20.0 * kotlin.math.log10(result.gainPlan.vocalGain) +
                    _mixSettings.value.vocalGainDb.toDouble()
                val effectiveBackingGainDb = 20.0 * kotlin.math.log10(result.gainPlan.backingGain) +
                    _mixSettings.value.instrumentalGainDb.toDouble()
                _mixSettings.value = _mixSettings.value.copy(
                    timingAlignMs = activeBackingOffsetMs.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(),
                    peakCeilingDb = -1.0f,
                    autoMixApplied = true,
                    autoMasterApplied = false,
                    previewReady = true,
                    previewListened = false
                )
                _statusToast.value = "AUTO PRODUCE ready. Vocal " +
                    String.format(Locale.US, "%.1f dB", effectiveVocalGainDb) +
                    " • Backing " + String.format(Locale.US, "%.1f dB", effectiveBackingGainDb) +
                    ". Listen before saving."
            } catch (cancelled: CancellationException) {
                outputFile.delete()
                throw cancelled
            } catch (error: Exception) {
                outputFile.delete()
                _statusToast.value = "AUTO PRODUCE failed: " + (error.message ?: "audio processing error")
            } finally {
                backingFile.delete()
            }
        }
    }

    fun toggleMandatoryPreviewPlay() {
        if (_isPreviewPlaying.value) {
            aiCoverMixEngine.stopPreview()
            _isPreviewPlaying.value = false
            return
        }
        viewModelScope.launch {
            val file = currentPreviewWavFile ?: aiCoverMixEngine.renderProcessedPreviewWav(
                sourceVocalFile = _latestRecordedWavFile.value,
                vocalSettings = _vocalSettings.value,
                mixSettings = _mixSettings.value,
                acceptedIssuesCount = _vocalIssues.value.count { it.accepted == true }
            ).also { currentPreviewWavFile = it }

            val playTarget = if (!_abCompareProcessed.value && _latestRecordedWavFile.value?.exists() == true) {
                _latestRecordedWavFile.value!!
            } else file

            _mixSettings.value = _mixSettings.value.copy(previewReady = true, previewListened = true)
            _isPreviewPlaying.value = true
            aiCoverMixEngine.playPreview(playTarget) {
                _isPreviewPlaying.value = false
            }
        }
    }

    fun saveFinalMasteredMix() {
        if (!_mixSettings.value.previewListened) {
            _statusToast.value = "Please listen to the Mandatory Preview first before saving final mix."
            return
        }
        viewModelScope.launch {
            val preview = currentPreviewWavFile ?: aiCoverMixEngine.renderProcessedPreviewWav(
                sourceVocalFile = _latestRecordedWavFile.value,
                vocalSettings = _vocalSettings.value,
                mixSettings = _mixSettings.value,
                acceptedIssuesCount = _vocalIssues.value.count { it.accepted == true }
            )
            val wavInfo = com.example.audio.PcmWavInspector.inspect(preview)
            if (wavInfo == null) {
                _statusToast.value = "Final export stopped: preview WAV format could not be validated."
                return@launch
            }
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val finalFile = sessionManager.createFinalOutputFile(
                "Final_${_selectedSongTitle.value.replace(Regex("[^a-zA-Z0-9]"), "_").take(20)}_${System.currentTimeMillis()}.wav"
            )
            preview.copyTo(finalFile, overwrite = true)

            val entity = TrackEntity(
                id = "final_${UUID.randomUUID()}",
                category = TrackCategory.FINAL_RECORDING,
                title = "${_selectedSongTitle.value} (${_coverStyle.value.labelEn})",
                artist = _selectedArtist.value,
                album = "RZ Studio Finals",
                dateIso = today,
                genre = _selectedGenre.value,
                recordingType = "AUTO PRODUCE Mix",
                coverStyle = _coverStyle.value.labelEn,
                aiStyle = _coverStyle.value.labelEn,
                instrumentsCsv = _selectedInstruments.value.joinToString(", ") { it.labelEn },
                tempoBpm = _manualBpm.value,
                musicalKey = _selectedKey.value,
                qualityLabel = _coverQuality.value.labelEn,
                formatExt = "WAV",
                sampleRateHz = wavInfo.sampleRateHz,
                bitDepth = wavInfo.bitsPerSample,
                channels = wavInfo.channels,
                bitrateKbps = (wavInfo.sampleRateHz * wavInfo.channels * wavInfo.bitsPerSample) / 1000,
                durationMs = wavInfo.durationMs,
                fileSizeBytes = finalFile.length(),
                filePath = finalFile.absolutePath,
                drawableResName = _selectedCoverDrawableName.value
            )
            libraryRepo.saveTrack(entity)
            refreshStorageStats()
            _statusToast.value = "Final Mix saved to Local Library -> Finals!"
        }
    }

    // --- Vocal Coach Tab ---
    fun requestAiCoachTipsWithConsent(latestScorecard: PerformanceScorecard) {
        _coachInsightState.value = AiOperationState.Running("Preparing local vocal coaching tips...", isCloud = false)
        runCoachInsightsOnDevice(latestScorecard)
    }

    private fun runCoachInsightsOnDevice(latestScorecard: PerformanceScorecard) {
        val isMy = _language.value == AppLanguage.BURMESE
        val pair = localAiService.generateCoachInsightsOnDevice(latestScorecard, isMy)
        _coachInsightState.value = AiOperationState.Success(pair, usedCloud = false)
    }

    // --- Local Library & Export ---
    fun setSearchQuery(q: String) { _searchQuery.value = q }

    fun createFolder(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { libraryRepo.createFolder(name) }
    }

    fun moveTrackToFolder(trackId: String, folderId: String?) {
        viewModelScope.launch { libraryRepo.moveTrackToFolder(trackId, folderId) }
    }

    fun renameTrack(track: TrackEntity, newTitle: String) {
        viewModelScope.launch { libraryRepo.renameTrack(track, newTitle) }
    }

    fun duplicateTrack(track: TrackEntity) {
        viewModelScope.launch {
            libraryRepo.duplicateTrack(track)
            refreshStorageStats()
        }
    }

    fun trimTrack(track: TrackEntity, startFraction: Float, endFraction: Float) {
        viewModelScope.launch {
            libraryRepo.trimWavTrack(track, startFraction, endFraction)
            refreshStorageStats()
            _statusToast.value = "Trimmed track non-destructively."
        }
    }

    fun softDeleteTrack(trackId: String) {
        viewModelScope.launch { libraryRepo.softDeleteTrack(trackId) }
    }

    fun restoreTrack(trackId: String) {
        viewModelScope.launch { libraryRepo.restoreTrack(trackId) }
    }

    fun permanentlyDeleteTrack(track: TrackEntity) {
        viewModelScope.launch {
            libraryRepo.permanentlyDeleteTrack(track)
            refreshStorageStats()
        }
    }

    fun updateTrackMetadataAndArtwork(
        track: TrackEntity,
        meta: AudioMetadataPayload,
        artworkUri: Uri?,
        drawableResId: Int?,
        cropZoom: Float,
        cropRotation: Float
    ) {
        viewModelScope.launch {
            val cropped = MetadataArtworkManager.cropAndSaveArtwork(
                context = appContext,
                sourceUri = artworkUri,
                drawableResId = drawableResId,
                zoom = cropZoom,
                rotationDegrees = cropRotation
            )
            val updated = track.copy(
                title = meta.title.ifBlank { track.title },
                artist = meta.artist.ifBlank { track.artist },
                album = meta.album,
                dateIso = meta.dateIso,
                genre = meta.genre,
                aiStyle = meta.aiStyle,
                instrumentsCsv = meta.instrumentsCsv,
                tempoBpm = meta.tempoBpm,
                musicalKey = meta.musicalKey,
                qualityLabel = meta.qualityLabel,
                artworkUri = cropped?.first?.toString() ?: track.artworkUri
            )
            libraryRepo.updateTrack(updated)
            _statusToast.value = "Updated metadata & artwork for ${updated.title}."
        }
    }

    fun exportTrackAudio(
        track: TrackEntity,
        settings: ExportSettings,
        artworkBytes: ByteArray?
    ) {
        viewModelScope.launch {
            val meta = AudioMetadataPayload(
                title = track.title,
                artist = track.artist,
                album = track.album,
                dateIso = track.dateIso,
                genre = track.genre,
                aiStyle = track.aiStyle,
                instrumentsCsv = track.instrumentsCsv,
                tempoBpm = track.tempoBpm,
                musicalKey = track.musicalKey,
                qualityLabel = track.qualityLabel
            )
            val res = audioExporter.exportAudio(
                sourceWavFile = File(track.filePath),
                settings = settings,
                hardwareInfo = sourceHardwareInfo.value,
                metadata = meta,
                artworkBytes = artworkBytes,
                outputDir = sessionManager.finalsDir
            )
            _lastExportResult.value = res
            val exportedEntity = track.copy(
                id = "exp_${UUID.randomUUID()}",
                category = TrackCategory.FINAL_RECORDING,
                title = "${track.title} [${res.format.name}]",
                formatExt = res.format.name,
                sampleRateHz = res.actualSampleRateHz,
                bitDepth = res.actualBitDepth,
                channels = res.actualChannels,
                filePath = res.outputFile.absolutePath,
                fileSizeBytes = res.outputFile.length(),
                createdAtEpochMs = System.currentTimeMillis()
            )
            libraryRepo.saveTrack(exportedEntity)
            refreshStorageStats()
            _statusToast.value = "Exported ${res.outputFile.name} (${res.actualBitDepth}-bit / ${res.actualSampleRateHz} Hz)"
        }
    }

    fun playLibraryTrack(track: TrackEntity) {
        val file = File(track.filePath)
        if (!file.exists()) {
            _statusToast.value = "Audio file missing on device."
            return
        }
        _isPreviewPlaying.value = true
        aiCoverMixEngine.playPreview(file) { _isPreviewPlaying.value = false }
    }

    fun stopLibraryPlayback() {
        aiCoverMixEngine.stopPreview()
        _isPreviewPlaying.value = false
    }

    fun cleanDisposableTempStorage() {
        val reclaimed = storageHygiene.cleanDisposableTempFiles()
        refreshStorageStats()
        _statusToast.value = "Cleaned ${reclaimed / 1024} KB of disposable temp files."
    }

    fun refreshStorageStats() {
        _storageStats.value = storageHygiene.inspectStorage()
    }

    override fun onCleared() {
        lyricsLookupGeneration += 1L
        lyricsLookupJob?.cancel()
        super.onCleared()
        btManager.release()
        callMonitor.release()
        audioEngine.release()
        aiCoverMixEngine.stopPreview()
    }

    companion object {
        private val KEY_THEME = stringPreferencesKey("theme_mode")
        private val KEY_LANG = stringPreferencesKey("app_language")
        private val KEY_ORIENTATION_LOCK = booleanPreferencesKey("orientation_locked")
    }
}
