package dev.heyshaquib.melodrift.data.localdb

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "tracks",
    indices = [
        Index(value = ["metadataHash"]),
        Index(value = ["localPath"]),
        Index(value = ["present"]),
        Index(value = ["dateAddedSeconds"]),
    ],
)
data class TrackEntity(
    @PrimaryKey val trackKey: String,
    val mediaStoreId: Long?,
    val localUri: String,
    val localPath: String?,
    val displayName: String?,
    val fileSizeBytes: Long?,
    val title: String,
    val artist: String,
    val albumName: String?,
    val genre: String?,
    val durationMs: Long,
    val durationText: String?,
    val trackNumber: Int?,
    val year: Int?,
    val mimeType: String?,
    val bitrateBps: Int?,
    val sampleRateHz: Int?,
    val channelCount: Int?,
    val dateAddedSeconds: Long?,
    val dateModifiedSeconds: Long?,
    val thumbnailUrl: String?,
    val metadataHash: String,
    val lastSeenScanMs: Long,
    val present: Boolean,
)

@Fts4(contentEntity = TrackEntity::class)
@Entity(tableName = "tracks_fts")
data class TrackFtsEntity(
    val title: String,
    val artist: String,
    val albumName: String?,
    val genre: String?,
)

@Entity(tableName = "track_analysis")
data class TrackAnalysisEntity(
    @PrimaryKey val trackKey: String,
    val replayGainTrackDb: Float? = null,
    val replayGainAlbumDb: Float? = null,
    val replayGainPeak: Float? = null,
    val r128TrackGainDb: Float? = null,
    val iTunNormDb: Float? = null,
    val measuredLufs: Float? = null,
    val measuredPeakLinear: Float? = null,
    val recommendedGainDb: Float? = null,
    val bpm: Double? = null,
    val musicalKey: String? = null,
    val genreTag: String? = null,
    val bitrateBps: Int? = null,
    val sampleRateHz: Int? = null,
    val channelCount: Int? = null,
    val codecName: String? = null,
    val bitDepth: Int? = null,
    val scannedModifiedSeconds: Long? = null,
    val scannedAtMs: Long = 0L,
)

@Entity(tableName = "track_lyrics")
data class TrackLyricsEntity(
    @PrimaryKey val trackKey: String,
    val importedFormat: String? = null,
    val importedRaw: String? = null,
    val importedLabel: String? = null,
    val importedAtMs: Long? = null,
    val lyricOffsetMs: Int? = null,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val title: String,
    val sortOrder: Int,
    val createdAtMs: Long,
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "position"],
    indices = [Index(value = ["trackKey"])],
)
data class PlaylistTrackEntity(
    val playlistId: String,
    val position: Int,
    val trackKey: String,
    val title: String,
    val artist: String,
    val albumName: String?,
    val durationText: String?,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val localPath: String?,
    val displayName: String?,
    val fileSizeBytes: Long?,
    val dateAddedSeconds: Long?,
    val dateModifiedSeconds: Long?,
    val trackNumber: Int?,
    val metadataHash: String?,
    val addedAtMs: Long,
)
