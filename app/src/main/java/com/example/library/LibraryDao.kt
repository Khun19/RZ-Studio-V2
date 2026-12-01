package com.example.library

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.TypeConverter
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

class LibraryTypeConverters {
    @TypeConverter
    fun fromTrackCategory(value: TrackCategory): String = value.name

    @TypeConverter
    fun toTrackCategory(value: String): TrackCategory =
        runCatching { TrackCategory.valueOf(value) }.getOrDefault(TrackCategory.FINAL_RECORDING)
}

@Dao
interface LibraryDao {

    @Query("SELECT * FROM tracks WHERE isTrashed = 0 ORDER BY createdAtEpochMs DESC")
    fun observeActiveTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isTrashed = 1 ORDER BY trashedAtEpochMs DESC")
    fun observeTrashedTracks(): Flow<List<TrackEntity>>

    /** Title-only search per Section 6 specification. */
    @Query("SELECT * FROM tracks WHERE isTrashed = 0 AND title LIKE '%' || :titleQuery || '%' ORDER BY createdAtEpochMs DESC")
    fun searchByTitleOnly(titleQuery: String): Flow<List<TrackEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrack(track: TrackEntity)

    @Update
    suspend fun updateTrack(track: TrackEntity)

    @Query("UPDATE tracks SET isTrashed = 1, trashedAtEpochMs = :now WHERE id = :trackId")
    suspend fun softDeleteTrack(trackId: String, now: Long = System.currentTimeMillis())

    @Query("UPDATE tracks SET isTrashed = 0, trashedAtEpochMs = NULL WHERE id = :trackId")
    suspend fun restoreTrack(trackId: String)

    @Query("DELETE FROM tracks WHERE id = :trackId")
    suspend fun permanentlyDeleteTrack(trackId: String)

    @Query("UPDATE tracks SET folderId = :folderId WHERE id = :trackId")
    suspend fun moveTrackToFolder(trackId: String, folderId: String?)

    @Query("SELECT * FROM folders ORDER BY createdAtEpochMs ASC")
    fun observeFolders(): Flow<List<FolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: FolderEntity)

    @Query("DELETE FROM folders WHERE id = :folderId")
    suspend fun deleteFolder(folderId: String)

    @Query("UPDATE tracks SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolderFromTracks(folderId: String)

    // AI Cover version history
    @Query("SELECT * FROM cover_versions ORDER BY createdAtEpochMs DESC")
    fun observeCoverVersions(): Flow<List<CoverVersionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCoverVersion(version: CoverVersionEntity)

    @Query("DELETE FROM cover_versions WHERE id = :versionId")
    suspend fun deleteCoverVersion(versionId: String)

    // Vocal coach scorecards
    @Query("SELECT * FROM scorecards ORDER BY timestampEpochMs DESC")
    fun observeScorecards(): Flow<List<ScorecardEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScorecard(scorecard: ScorecardEntity)
}
