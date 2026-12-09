package dev.heyshaquib.melodrift.data.localdb

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface TrackDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Query("UPDATE tracks SET present = 0 WHERE lastSeenScanMs < :scanMs")
    suspend fun markMissingBefore(scanMs: Long)

    @Query("SELECT * FROM tracks WHERE present = 1 ORDER BY title COLLATE NOCASE ASC")
    suspend fun getAllPresent(): List<TrackEntity>

    @Query("SELECT * FROM tracks ORDER BY title COLLATE NOCASE ASC")
    suspend fun getAll(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE trackKey = :trackKey LIMIT 1")
    suspend fun getByKey(trackKey: String): TrackEntity?

    @Query("SELECT COUNT(*) FROM tracks WHERE present = 1")
    suspend fun countPresent(): Int

    @Query(
        "SELECT tracks.* FROM tracks " +
            "JOIN tracks_fts ON tracks.rowid = tracks_fts.rowid " +
            "WHERE tracks.present = 1 AND tracks_fts MATCH :ftsQuery " +
            "ORDER BY tracks.title COLLATE NOCASE ASC",
    )
    suspend fun searchFts(ftsQuery: String): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE present = 1 AND dateAddedSeconds IS NOT NULL ORDER BY dateAddedSeconds DESC LIMIT :limit")
    suspend fun getRecentlyAdded(limit: Int): List<TrackEntity>

    @Query("SELECT DISTINCT genre FROM tracks WHERE present = 1 AND genre IS NOT NULL AND genre != '' ORDER BY genre COLLATE NOCASE ASC")
    suspend fun getDistinctGenres(): List<String>

    @Query("UPDATE tracks SET present = 0 WHERE trackKey IN (:keys)")
    suspend fun markMissingKeys(keys: List<String>)

    @Transaction
    suspend fun syncScan(tracks: List<TrackEntity>, scanMs: Long) {
        if (tracks.isNotEmpty()) upsertAll(tracks)
        markMissingBefore(scanMs)
    }

    @Transaction
    suspend fun applyScanDiff(changed: List<TrackEntity>, missingKeys: List<String>) {
        if (changed.isNotEmpty()) upsertAll(changed)
        if (missingKeys.isNotEmpty()) {
            missingKeys.chunked(500).forEach { chunk -> markMissingKeys(chunk) }
        }
    }
}

@Dao
interface AnalysisDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: TrackAnalysisEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<TrackAnalysisEntity>)

    @Query("SELECT * FROM track_analysis WHERE trackKey = :trackKey LIMIT 1")
    suspend fun getByKey(trackKey: String): TrackAnalysisEntity?

    @Query("SELECT * FROM track_analysis")
    suspend fun getAll(): List<TrackAnalysisEntity>

    @Query("DELETE FROM track_analysis WHERE trackKey = :oldKey")
    suspend fun deleteByKey(oldKey: String)
}

@Dao
interface LyricsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: TrackLyricsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<TrackLyricsEntity>)

    @Query("SELECT * FROM track_lyrics WHERE trackKey = :trackKey LIMIT 1")
    suspend fun getByKey(trackKey: String): TrackLyricsEntity?

    @Query("SELECT * FROM track_lyrics")
    suspend fun getAll(): List<TrackLyricsEntity>

    @Query("DELETE FROM track_lyrics WHERE trackKey = :oldKey")
    suspend fun deleteByKey(oldKey: String)
}

@Dao
interface PlaylistDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTracks(tracks: List<PlaylistTrackEntity>)

    @Query("SELECT * FROM playlists ORDER BY sortOrder ASC, createdAtMs ASC")
    suspend fun getAllPlaylists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun getTracksForPlaylist(playlistId: String): List<PlaylistTrackEntity>

    @Query("SELECT * FROM playlist_tracks ORDER BY playlistId ASC, position ASC")
    suspend fun getAllPlaylistTracks(): List<PlaylistTrackEntity>

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Query("DELETE FROM playlists")
    suspend fun clearAllPlaylists()

    @Query("DELETE FROM playlist_tracks")
    suspend fun clearAllPlaylistTracks()

    @Query("SELECT COUNT(*) FROM playlists")
    suspend fun countPlaylists(): Int

    @Transaction
    suspend fun replaceAll(playlists: List<PlaylistEntity>, tracks: List<PlaylistTrackEntity>) {
        clearAllPlaylistTracks()
        clearAllPlaylists()
        playlists.forEach { upsertPlaylist(it) }
        if (tracks.isNotEmpty()) insertTracks(tracks)
    }

    @Transaction
    suspend fun replacePlaylistTracks(playlistId: String, tracks: List<PlaylistTrackEntity>) {
        clearPlaylistTracks(playlistId)
        if (tracks.isNotEmpty()) insertTracks(tracks)
    }
}
