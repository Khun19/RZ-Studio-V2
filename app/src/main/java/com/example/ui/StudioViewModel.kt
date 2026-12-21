package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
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
import com.example.coaching.VocalErrorReporter
import com.example.coaching.VocalTakeAnalysis
import com.example.coaching.VocalTakeAnalyzer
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
import com.example.lyrics.LyricLine
import com.example.lyrics.LyricViewMode
import com.example.lyrics.MyanmarSyllableSegmenter
import com.example.privacy.AiModeRouter
import com.example.privacy.AiOperationState
import com.example.privacy.AiOperatingMode
import com.example.privacy.AiRouteDecision
import com.example.privacy.CloudAiConsentRequest
import com.example.privacy.CloudAiService
import com.example.privacy.CloudAiTaskType
import com.example.privacy.DeviceCapabilities
import com.example.privacy.DeviceCapabilityDetector
import com.example.recording.DraftCheckpoint
import com.example.recording.RecordingForegroundService
import com.example.recording.RecordingLifecycleState
import com.example.recording.RecordingMode
import com.example.recording.RecordingSessionManager
import com.example.ui.i18n.AppLanguage
import com.example.ui.theme.StudioThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    private val cloudAiService = CloudAiService(appContext)
    private val btManager = BluetoothCompensationManager(appContext)
    private val audioEngine = LowLatencyAudioEngine(appContext, capabilities, viewModelScope)
    private val sessionManager = RecordingSessionManager(appContext)
    private val aiCoverMixEngine = AiCoverAndMixEngine(appContext)
    private val coachEngine = VocalCoachEngine()
    private val db = AppDatabase.getInstance(appContext)
    private val libraryRepo = LibraryRepository(db.libraryDao())
    private val audioExporter = AudioExporter(appContext)
    private val storageHygiene = StorageHygieneManager(appContext)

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

    // AI Operating Mode (Auto / Cloud AI / Local Only)
    private val _aiOperatingMode = MutableStateFlow(AiOperatingMode.AUTO)
    val aiOperatingMode: StateFlow<AiOperatingMode> = _aiOperatingMode.asStateFlow()

    // Policy D Consent Modal
    private val _pendingConsentRequest = MutableStateFlow<CloudAiConsentRequest?>(null)
    val pendingConsentRequest: StateFlow<CloudAiConsentRequest?> = _pendingConsentRequest.asStateFlow()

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
            prefs[KEY_AI_MODE]?.let { name ->
                runCatching { AiOperatingMode.valueOf(name) }.getOrNull()?.let { _aiOperatingMode.value = it }
            }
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

    fun setAiOperatingMode(mode: AiOperatingMode) {
        _aiOperatingMode.value = mode
        viewModelScope.launch {
            appContext.studioPrefs.edit { it[KEY_AI_MODE] = mode.name }
        }
    }

    fun clearStatusToast() {
        _statusToast.value = null
    }

    fun dismissConsentModal() {
        _pendingConsentRequest.value = null
    }

    // --- Studio Playback & Sources ---
    fun selectDemoSong(song: BuiltInStudioSong) {
        _selectedSongTitle.value = song.title
        _selectedArtist.value = song.artist
        _selectedGenre.value = song.genre
        _selectedCoverDrawableName.value = song.coverDrawableName
        _lyrics.value = song.lyrics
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
        _lyrics.value = listOf(
            LyricLine(0, 0L, 6000L, "$cleanName — Vocal Ready", MyanmarSyllableSegmenter.tokenizeLine("$cleanName — Vocal Ready")),
            LyricLine(1, 6000L, 14000L, "Sing along with low-latency monitoring", MyanmarSyllableSegmenter.tokenizeLine("Sing along with low-latency monitoring"))
        )
        audioEngine.loadLocalAudioUri(uri)
        _statusToast.value = "Loaded local source: $displayName"
    }

    fun loadPermittedOnlineLink(url: String) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            _statusToast.value = "Enter a valid http(s) audio stream URL."
            return
        }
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

    fun setLyricOffsetMs(offsetMs: Long) {
        _lyricOffsetMs.value = offsetMs.coerceIn(-3000L, 3000L)
    }

    /**
     * Applies the user's AI operating mode before any AI task. Cloud runs still require
     * explicit per-task consent; Local Only never shows the cloud consent dialog.
     */
    private fun dispatchAiTask(
        taskType: CloudAiTaskType,
        onDevice: () -> Unit,
        onCloud: () -> Unit,
        onUnavailable: (String) -> Unit
    ) {
        val decision = AiModeRouter.resolve(
            mode = _aiOperatingMode.value,
            cloudConfigured = cloudAiService.isCloudConfigured(),
            networkAvailable = cloudAiService.isNetworkAvailable()
        )
        when (decision) {
            AiRouteDecision.OnDevice -> onDevice()
            AiRouteDecision.CloudWithConsent -> _pendingConsentRequest.value = CloudAiConsentRequest(
                taskType = taskType,
                onApproveCloud = onCloud,
                onUseOnDeviceFallback = onDevice
            )
            AiRouteDecision.CloudUnavailable -> onUnavailable(
                AiModeRouter.cloudUnavailableMessage(_language.value == AppLanguage.BURMESE)
            )
        }
    }

    fun requestLyricVerificationWithConsent() {
        dispatchAiTask(
            taskType = CloudAiTaskType.LYRIC_VERIFICATION,
            onDevice = { runLyricVerificationOnDevice() },
            onCloud = { runLyricVerificationCloud() },
            onUnavailable = { message -> _lyricVerifyState.value = AiOperationState.Error(message) }
        )
    }

    private fun runLyricVerificationCloud() {
        viewModelScope.launch {
            _lyricVerifyState.value = AiOperationState.Running("Verifying lyrics via Gemini 4 Carbon...", isCloud = true)
            val isMy = _language.value == AppLanguage.BURMESE
            val res = cloudAiService.verifyLyricsCloud(_selectedSongTitle.value, _lyrics.value, isMy)
            res.onSuccess { (summary, updatedLines) ->
                _lyrics.value = updatedLines
                _lyricVerifyState.value = AiOperationState.Success(summary, usedCloud = true)
            }.onFailure { err ->
                _lyricVerifyState.value = AiOperationState.Error(err.localizedMessage ?: "Cloud verification failed.")
            }
        }
    }

    private fun runLyricVerificationOnDevice() {
        val isMy = _language.value == AppLanguage.BURMESE
        val (summary, updatedLines) = cloudAiService.verifyLyricsOnDevice(_lyrics.value, isMy)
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

    fun setPunchInRange(startMs: Long, endMs: Long) {
        _punchInRangeMs.value = startMs.coerceAtLeast(0L) to endMs.coerceAtLeast(startMs + 2000L)
    }

    fun startRecording() {
        if (_recordingState.value == RecordingLifecycleState.RECORDING) return
        val draftFile = sessionManager.createDraftFile(_selectedSongTitle.value, _currentTakeNumber.value)
        activeDraftFile = draftFile
        _recordingElapsedMs.value = 0L
        coachEngine.resetSessionAccumulators()

        val startPos = if (_recordingMode.value == RecordingMode.PUNCH_IN) _punchInRangeMs.value.first else 0L
        audioEngine.playBacking(startFromMs = startPos)
        audioEngine.startCapture(draftFile, capabilities.tier.preferredSampleRate)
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
        audioEngine.playBacking()
        audioEngine.startCapture(nextFile, capabilities.tier.preferredSampleRate)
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
            if (draft != null && draft.exists()) {
                // Save as Draft AND Source Take (strictly separated from Final Recordings)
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
        dispatchAiTask(
            taskType = CloudAiTaskType.COVER_ARRANGEMENT,
            onDevice = { generateCoverOnDevice() },
            onCloud = { generateCoverCloud() },
            onUnavailable = { message -> _coverPlanState.value = AiOperationState.Error(message) }
        )
    }

    private fun generateCoverCloud() {
        viewModelScope.launch {
            _coverPlanState.value = AiOperationState.Running("Composing AI Cover via Gemini 4 Carbon...", isCloud = true)
            val isMy = _language.value == AppLanguage.BURMESE
            val res = cloudAiService.generateCoverArrangementCloud(
                songTitle = _selectedSongTitle.value,
                melodyMode = _melodyMode.value,
                soundMode = _soundMode.value,
                style = _coverStyle.value,
                instruments = _selectedInstruments.value,
                baseBpm = _manualBpm.value,
                baseKey = _selectedKey.value,
                keyMode = _keyMode.value,
                isBurmeseUi = isMy
            )
            res.onSuccess { plan ->
                applyAndSaveCoverPlan(plan, usedCloud = true)
            }.onFailure { err ->
                _coverPlanState.value = AiOperationState.Error(err.localizedMessage ?: "AI Cover generation failed.")
            }
        }
    }

    private fun generateCoverOnDevice() {
        viewModelScope.launch {
            val isMy = _language.value == AppLanguage.BURMESE
            val plan = cloudAiService.generateCoverArrangementOnDevice(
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
            acceptedIssuesCount = _vocalIssues.value.count { it.accepted == true },
            instrumentalFile = audioEngine.backingSourceFile,
            instrumentalUri = audioEngine.backingSourceUri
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
        // Enforce natural restrained pitch correction ceiling (<= 0.55f, no robotic autotune)
        _vocalSettings.value = updated.copy(
            naturalPitchCorrection = updated.naturalPitchCorrection.coerceIn(0f, 0.55f)
        )
    }

    fun setErrorWorkflow(wf: ErrorFixWorkflow) { _errorWorkflow.value = wf }
    fun setAbCompareProcessed(processed: Boolean) { _abCompareProcessed.value = processed }

    fun requestVocalErrorScanWithConsent() {
        dispatchAiTask(
            taskType = CloudAiTaskType.VOCAL_ERROR_DETECTION,
            onDevice = { runVocalErrorScanOnDevice() },
            onCloud = { runVocalErrorScanCloud() },
            onUnavailable = { message -> _errorScanState.value = AiOperationState.Error(message) }
        )
    }

    private fun runVocalErrorScanCloud() {
        viewModelScope.launch {
            _errorScanState.value = AiOperationState.Running("Scanning vocal take with Gemini 4 Carbon...", isCloud = true)
            val isMy = _language.value == AppLanguage.BURMESE
            val analysis = analyzeRecordedTake()
            if (analysis == null) {
                _errorScanState.value = AiOperationState.Error(noTakeMessage(isMy))
                return@launch
            }
            val res = cloudAiService.detectVocalErrorsCloud(
                trackTitle = _selectedSongTitle.value,
                avgCentsOff = analysis.avgCentsOff,
                peakDb = analysis.peakDb,
                timingDriftMs = analysis.timingDriftMs,
                durationSec = analysis.durationSec,
                isBurmeseUi = isMy
            )
            res.onSuccess { (diagnosis, issues) ->
                pushUndoSnapshot(_vocalIssues.value)
                _vocalIssues.value = if (_errorWorkflow.value == ErrorFixWorkflow.AUTO_FIX_AB) {
                    issues.map { it.copy(accepted = true) }
                } else issues
                _errorScanState.value = AiOperationState.Success(diagnosis, usedCloud = true)
            }.onFailure { err ->
                _errorScanState.value = AiOperationState.Error(err.localizedMessage ?: "Vocal error scan failed.")
            }
        }
    }

    private fun runVocalErrorScanOnDevice() {
        viewModelScope.launch {
            val isMy = _language.value == AppLanguage.BURMESE
            _errorScanState.value = AiOperationState.Running("Scanning recorded take on device...", isCloud = false)
            val analysis = analyzeRecordedTake()
            if (analysis == null) {
                _errorScanState.value = AiOperationState.Error(noTakeMessage(isMy))
                return@launch
            }
            val (diagnosis, issues) = VocalErrorReporter.build(analysis, isMy)
            pushUndoSnapshot(_vocalIssues.value)
            _vocalIssues.value = if (_errorWorkflow.value == ErrorFixWorkflow.AUTO_FIX_AB) {
                issues.map { it.copy(accepted = true) }
            } else issues
            _errorScanState.value = AiOperationState.Success(diagnosis, usedCloud = false)
        }
    }

    /** Measures the recorded take itself; null when there is no take to analyse yet. */
    private suspend fun analyzeRecordedTake(): VocalTakeAnalysis? = withContext(Dispatchers.IO) {
        VocalTakeAnalyzer.analyzeWav(
            file = _latestRecordedWavFile.value,
            targetRootHz = audioEngine.targetPitchHz,
            bpm = _manualBpm.value
        )
    }

    private fun noTakeMessage(isBurmeseUi: Boolean): String = if (isBurmeseUi) {
        "အသံသွင်းထားသော take မရှိသေးပါ။ အရင်ဆုံး အသံသွင်းပါ။"
    } else {
        "No recorded take to scan yet. Record a vocal take first."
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
        // A changed balance invalidates the rendered preview: drop it and require a fresh listen.
        _mixSettings.value = transform(_mixSettings.value).copy(previewReady = false, previewListened = false)
        currentPreviewWavFile = null
    }

    fun runAiAutoMixAndMaster() {
        viewModelScope.launch {
            val btAlign = -btManager.routeStatus.value.bluetoothLatencyMs
            val updated = _mixSettings.value.copy(
                vocalGainDb = 1.2f,
                instrumentalGainDb = -2.5f,
                timingAlignMs = btAlign,
                peakCeilingDb = -1.0f,
                autoMixApplied = true,
                autoMasterApplied = true,
                previewReady = true,
                previewListened = false
            )
            _mixSettings.value = updated
            val file = aiCoverMixEngine.renderProcessedPreviewWav(
                sourceVocalFile = _latestRecordedWavFile.value,
                vocalSettings = _vocalSettings.value,
                mixSettings = updated,
                acceptedIssuesCount = _vocalIssues.value.count { it.accepted == true },
                instrumentalFile = audioEngine.backingSourceFile,
                instrumentalUri = audioEngine.backingSourceUri
            )
            currentPreviewWavFile = file
            _statusToast.value = "Auto Mix & Mastering ready. Listen to Mandatory Preview before saving!"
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
                acceptedIssuesCount = _vocalIssues.value.count { it.accepted == true },
                instrumentalFile = audioEngine.backingSourceFile,
                instrumentalUri = audioEngine.backingSourceUri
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
                acceptedIssuesCount = _vocalIssues.value.count { it.accepted == true },
                instrumentalFile = audioEngine.backingSourceFile,
                instrumentalUri = audioEngine.backingSourceUri
            )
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
                recordingType = "Mastered Cover Mix",
                coverStyle = _coverStyle.value.labelEn,
                aiStyle = _coverStyle.value.labelEn,
                instrumentsCsv = _selectedInstruments.value.joinToString(", ") { it.labelEn },
                tempoBpm = _manualBpm.value,
                musicalKey = _selectedKey.value,
                qualityLabel = _coverQuality.value.labelEn,
                formatExt = "WAV",
                sampleRateHz = _coverQuality.value.sampleRateHz,
                bitDepth = if (sourceHardwareInfo.value.supportsGenuine24Bit48kStudio) 24 else 16,
                channels = 2,
                bitrateKbps = 1411,
                durationMs = _recordingElapsedMs.value.coerceAtLeast(4000L),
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
        dispatchAiTask(
            taskType = CloudAiTaskType.COACH_INSIGHTS,
            onDevice = { runCoachInsightsOnDevice(latestScorecard) },
            onCloud = { runCoachInsightsCloud(latestScorecard) },
            onUnavailable = { message -> _coachInsightState.value = AiOperationState.Error(message) }
        )
    }

    private fun runCoachInsightsCloud(latestScorecard: PerformanceScorecard) {
        viewModelScope.launch {
            _coachInsightState.value = AiOperationState.Running("Generating AI Vocal Coach insights...", isCloud = true)
            val isMy = _language.value == AppLanguage.BURMESE
            val res = cloudAiService.generateCoachInsightsCloud(latestScorecard, scorecards.value, isMy)
            res.onSuccess { pair ->
                _coachInsightState.value = AiOperationState.Success(pair, usedCloud = true)
            }.onFailure { err ->
                _coachInsightState.value = AiOperationState.Error(err.localizedMessage ?: "Coach insight error.")
            }
        }
    }

    private fun runCoachInsightsOnDevice(latestScorecard: PerformanceScorecard) {
        val isMy = _language.value == AppLanguage.BURMESE
        val pair = cloudAiService.generateCoachInsightsOnDevice(latestScorecard, isMy)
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
        settings: ExportSettings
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
        private val KEY_AI_MODE = stringPreferencesKey("ai_operating_mode")
    }
}
