package com.example.library

import com.example.coaching.PerformanceScorecard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

class LibraryRepository(private val dao: LibraryDao) {

    val activeTracks: Flow<List<TrackEntity>> = dao.observeActiveTracks()
    val trashedTracks: Flow<List<TrackEntity>> = dao.observeTrashedTracks()
    val folders: Flow<List<FolderEntity>> = dao.observeFolders()
    val coverVersions: Flow<List<CoverVersionEntity>> = dao.observeCoverVersions()

    val scorecards: Flow<List<PerformanceScorecard>> = dao.observeScorecards().map { list ->
        list.map { entity ->
            PerformanceScorecard(
                id = entity.id,
                trackTitle = entity.trackTitle,
                timestampEpochMs = entity.timestampEpochMs,
                overallScore = entity.overallScore,
                pitchScore = entity.pitchScore,
                timingScore = entity.timingScore,
                rhythmScore = entity.rhythmScore,
                voiceQualityScore = entity.voiceQualityScore,
                tips = entity.tipsJoined.split("||").filter { it.isNotBlank() },
                isAiGeneratedTips = entity.isAiGeneratedTips
            )
        }
    }

    fun searchTracksByTitle(query: String): Flow<List<TrackEntity>> =
        if (query.isBlank()) activeTracks else dao.searchByTitleOnly(query.trim())

    suspend fun saveTrack(track: TrackEntity) = dao.insertTrack(track)

    suspend fun updateTrack(track: TrackEntity) = dao.updateTrack(track)

    suspend fun renameTrack(track: TrackEntity, newTitle: String) {
        val clean = newTitle.trim().ifBlank { return }
        dao.updateTrack(track.copy(title = clean))
    }

    suspend fun duplicateTrack(track: TrackEntity): TrackEntity = withContext(Dispatchers.IO) {
        val src = File(track.filePath)
        val ext = track.formatExt.lowercase().ifBlank { "wav" }
        val dupFile = File(src.parentFile, "${track.id}_copy_${System.currentTimeMillis()}.$ext")
        if (src.exists()) {
            src.copyTo(dupFile, overwrite = true)
        }
        val copy = track.copy(
            id = UUID.randomUUID().toString(),
            title = "${track.title} (Copy)",
            filePath = dupFile.absolutePath,
            fileSizeBytes = dupFile.length(),
            createdAtEpochMs = System.currentTimeMillis()
        )
        dao.insertTrack(copy)
        copy
    }

    /**
     * Non-destructively trims a WAV file to [startFraction..endFraction] into a trimmed file
     * and updates the track duration & file path.
     */
    suspend fun trimWavTrack(
        track: TrackEntity,
        startFraction: Float,
        endFraction: Float
    ): TrackEntity = withContext(Dispatchers.IO) {
        val src = File(track.filePath)
        if (!src.exists() || !track.formatExt.equals("WAV", ignoreCase = true) || src.length() <= 44L) {
            return@withContext track
        }
        val safeStart = startFraction.coerceIn(0f, 0.9f)
        val safeEnd = endFraction.coerceIn(safeStart + 0.05f, 1f)
        val pcmBytes = src.length() - 44L
        val frameAlign = (track.channels * (track.bitDepth / 8)).coerceAtLeast(2)
        val startByte = (((pcmBytes * safeStart).toLong()) / frameAlign) * frameAlign
        val endByte = (((pcmBytes * safeEnd).toLong()) / frameAlign) * frameAlign
        val newPcmLen = (endByte - startByte).coerceAtLeast(frameAlign.toLong())

        val trimmedFile = File(src.parentFile, "${track.id}_trim_${System.currentTimeMillis()}.wav")
        DataInputStream(BufferedInputStream(FileInputStream(src))).use { dis ->
            val header = ByteArray(44)
            dis.readFully(header)
            dis.skipBytes(startByte.toInt())
            DataOutputStream(BufferedOutputStream(FileOutputStream(trimmedFile))).use { dos ->
                dos.write(header)
                val buf = ByteArray(4096)
                var remaining = newPcmLen
                while (remaining > 0) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val r = dis.read(buf, 0, toRead)
                    if (r <= 0) break
                    dos.write(buf, 0, r)
                    remaining -= r
                }
            }
        }
        com.example.audio.LowLatencyAudioEngine.patchWavHeaderSizes(trimmedFile, newPcmLen)

        val newDurationMs = (track.durationMs * (safeEnd - safeStart)).toLong().coerceAtLeast(500L)
        val updated = track.copy(
            filePath = trimmedFile.absolutePath,
            fileSizeBytes = trimmedFile.length(),
            durationMs = newDurationMs
        )
        dao.updateTrack(updated)
        updated
    }

    suspend fun softDeleteTrack(trackId: String) = dao.softDeleteTrack(trackId)

    suspend fun restoreTrack(trackId: String) = dao.restoreTrack(trackId)

    suspend fun permanentlyDeleteTrack(track: TrackEntity) = withContext(Dispatchers.IO) {
        runCatching { File(track.filePath).delete() }
        dao.permanentlyDeleteTrack(track.id)
    }

    suspend fun createFolder(name: String): FolderEntity {
        val folder = FolderEntity(id = "fld_${System.currentTimeMillis()}", name = name.trim())
        dao.insertFolder(folder)
        return folder
    }

    suspend fun deleteFolder(folderId: String) {
        dao.clearFolderFromTracks(folderId)
        dao.deleteFolder(folderId)
    }

    suspend fun moveTrackToFolder(trackId: String, folderId: String?) =
        dao.moveTrackToFolder(trackId, folderId)

    suspend fun saveCoverVersion(version: CoverVersionEntity) = dao.insertCoverVersion(version)

    suspend fun deleteCoverVersion(versionId: String) = dao.deleteCoverVersion(versionId)

    suspend fun saveScorecard(scorecard: PerformanceScorecard) {
        dao.insertScorecard(
            ScorecardEntity(
                id = scorecard.id,
                trackTitle = scorecard.trackTitle,
                overallScore = scorecard.overallScore,
                pitchScore = scorecard.pitchScore,
                timingScore = scorecard.timingScore,
                rhythmScore = scorecard.rhythmScore,
                voiceQualityScore = scorecard.voiceQualityScore,
                tipsJoined = scorecard.tips.joinToString("||"),
                isAiGeneratedTips = scorecard.isAiGeneratedTips,
                timestampEpochMs = scorecard.timestampEpochMs
            )
        )
    }
}
