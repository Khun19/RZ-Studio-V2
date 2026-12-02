package com.example.recording

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.UUID

private val Context.draftRecoveryStore by preferencesDataStore(name = "rz_draft_recovery")

/**
 * Handles directory separation between Drafts, Source Takes, and Final Recordings,
 * plus periodic auto-save checkpoints for crash recovery.
 */
class RecordingSessionManager(private val context: Context) {

    val draftsDir: File
        get() = File(context.filesDir, "studio/drafts").apply { mkdirs() }

    val sourceTakesDir: File
        get() = File(context.filesDir, "studio/source_takes").apply { mkdirs() }

    val finalsDir: File
        get() = File(context.filesDir, "studio/finals").apply { mkdirs() }

    val tempDir: File
        get() = File(context.cacheDir, "studio_temp").apply { mkdirs() }

    fun createDraftFile(songSlug: String, takeNumber: Int): File {
        val safe = songSlug.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "take" }
        return File(draftsDir, "${safe}_take${takeNumber}_${System.currentTimeMillis()}.wav")
    }

    fun promoteDraftToSourceTake(draftFile: File, titleSlug: String): File {
        val safe = titleSlug.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(28).ifBlank { "vocal" }
        val target = File(sourceTakesDir, "${safe}_source_${System.currentTimeMillis()}.wav")
        if (draftFile.exists()) {
            draftFile.copyTo(target, overwrite = true)
        }
        return target
    }

    fun createFinalOutputFile(fileNameWithExt: String): File {
        return File(finalsDir, fileNameWithExt)
    }

    suspend fun saveAutoCheckpoint(checkpoint: DraftCheckpoint) {
        context.draftRecoveryStore.edit { prefs ->
            prefs[KEY_DRAFT_ID] = checkpoint.draftId
            prefs[KEY_SONG_TITLE] = checkpoint.songTitle
            prefs[KEY_TAKE_NUM] = checkpoint.takeNumber
            prefs[KEY_MODE] = checkpoint.mode.name
            prefs[KEY_ELAPSED_MS] = checkpoint.elapsedMs
            prefs[KEY_FILE_PATH] = checkpoint.filePath
            prefs[KEY_BT_OFFSET] = checkpoint.bluetoothCompensationMs
            prefs[KEY_SAVED_AT] = checkpoint.savedAtEpochMs
        }
    }

    suspend fun checkPendingCrashDraft(): DraftCheckpoint? {
        val prefs = context.draftRecoveryStore.data.first()
        val path = prefs[KEY_FILE_PATH] ?: return null
        val file = File(path)
        if (!file.exists() || file.length() <= 44L) {
            clearCheckpoint()
            return null
        }
        return DraftCheckpoint(
            draftId = prefs[KEY_DRAFT_ID] ?: UUID.randomUUID().toString(),
            songTitle = prefs[KEY_SONG_TITLE] ?: "Recovered Vocal Draft",
            takeNumber = prefs[KEY_TAKE_NUM] ?: 1,
            mode = runCatching { RecordingMode.valueOf(prefs[KEY_MODE] ?: "") }
                .getOrDefault(RecordingMode.ONE_TAKE),
            elapsedMs = prefs[KEY_ELAPSED_MS] ?: 0L,
            filePath = path,
            bluetoothCompensationMs = prefs[KEY_BT_OFFSET] ?: 0,
            savedAtEpochMs = prefs[KEY_SAVED_AT] ?: System.currentTimeMillis()
        )
    }

    suspend fun clearCheckpoint() {
        context.draftRecoveryStore.edit { it.clear() }
    }

    companion object {
        private val KEY_DRAFT_ID = stringPreferencesKey("draft_id")
        private val KEY_SONG_TITLE = stringPreferencesKey("song_title")
        private val KEY_TAKE_NUM = intPreferencesKey("take_num")
        private val KEY_MODE = stringPreferencesKey("mode")
        private val KEY_ELAPSED_MS = longPreferencesKey("elapsed_ms")
        private val KEY_FILE_PATH = stringPreferencesKey("file_path")
        private val KEY_BT_OFFSET = intPreferencesKey("bt_offset")
        private val KEY_SAVED_AT = longPreferencesKey("saved_at")
    }
}
