package com.example.library

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class TrackCategory {
    DRAFT,
    SOURCE_TAKE,
    FINAL_RECORDING
}

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val category: TrackCategory,
    val folderId: String? = null,
    val title: String,
    val artist: String,
    val album: String,
    val dateIso: String,
    val genre: String,
    val recordingType: String,
    val coverStyle: String,
    val aiStyle: String,
    val instrumentsCsv: String,
    val tempoBpm: Int,
    val musicalKey: String,
    val qualityLabel: String,
    val formatExt: String,
    val sampleRateHz: Int,
    val bitDepth: Int,
    val channels: Int,
    val bitrateKbps: Int,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val filePath: String,
    val artworkUri: String? = null,
    val drawableResName: String? = null,
    val isTrashed: Boolean = false,
    val trashedAtEpochMs: Long? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "cover_versions")
data class CoverVersionEntity(
    @PrimaryKey val id: String,
    val songTitle: String,
    val melodyMode: String,
    val soundMode: String,
    val coverStyle: String,
    val instrumentsCsv: String,
    val tempoMode: String,
    val bpm: Int,
    val keyMode: String,
    val musicalKey: String,
    val quality: String,
    val arrangementSummary: String,
    val vocalMixNotes: String,
    val previewFilePath: String,
    val generatedByCloud: Boolean,
    val createdAtEpochMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "scorecards")
data class ScorecardEntity(
    @PrimaryKey val id: String,
    val trackTitle: String,
    val overallScore: Int,
    val pitchScore: Int,
    val timingScore: Int,
    val rhythmScore: Int,
    val voiceQualityScore: Int,
    val tipsJoined: String,
    val isAiGeneratedTips: Boolean,
    val timestampEpochMs: Long = System.currentTimeMillis()
)
