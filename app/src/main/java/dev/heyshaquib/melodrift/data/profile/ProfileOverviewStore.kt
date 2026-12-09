package dev.heyshaquib.melodrift.data.profile

import androidx.compose.runtime.Immutable
import dev.heyshaquib.melodrift.data.LocalGroups
import dev.heyshaquib.melodrift.data.OfflinePlaylists
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore.toSong
import dev.heyshaquib.melodrift.data.stats.ListeningRhythmStore
import dev.heyshaquib.melodrift.data.stats.ListeningStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Locale

@Immutable
data class ProfileSnapshot(
    val overview: ProfileOverview = ProfileOverview(),
    val rhythm: ProfileRhythm = ProfileRhythm(),
    val traits: List<ProfileTraitFact> = emptyList(),
)

/**
 * Computes and version-caches [ProfileSnapshot] off the main thread whenever listening buckets,
 * local library metadata, playlists, rhythm sessions, or the calendar day change.
 */
object ProfileOverviewStore {

    private data class CacheStamp(
        val listeningVersion: Long,
        val indexRevision: Long,
        val rhythmVersion: Long,
        val playlistHash: Int,
        val day: LocalDate,
        val snapshot: ProfileSnapshot,
    )

    @Volatile
    private var cached: CacheStamp? = null

    suspend fun load(
        listeningVersion: Long = ListeningStats.changeVersion.value,
        indexRevision: Long = LocalIndexStore.indexRevision.value,
        rhythmVersion: Long = ListeningRhythmStore.changeVersion.value,
        playlistHash: Int = OfflinePlaylists.playlists.value.hashCode(),
    ): ProfileSnapshot = withContext(Dispatchers.IO) {
        val today = LocalDate.now()
        cached?.takeIf {
            it.listeningVersion == listeningVersion &&
                it.indexRevision == indexRevision &&
                it.rhythmVersion == rhythmVersion &&
                it.playlistHash == playlistHash &&
                it.day == today
        }?.let { return@withContext it.snapshot }

        val buckets = ListeningStats.snapshotAll()
        val rhythmEntries = ListeningRhythmStore.snapshot()
        val rhythm = ProfileRhythm.of(rhythmEntries)

        val indexedEntities = LocalIndexStore.indexedTracks()
        val indexedSongs = indexedEntities.map { it.toSong() }
        val albums = LocalGroups.albumsOf("local:all", indexedSongs)
        val artists = LocalGroups.artistsOf("local:all", indexedSongs)
        val genres = HashSet<String>()

        val byTrackKeyPairs = ArrayList<Pair<String, TrackMeta>>(indexedEntities.size)
        val byMatchKeyPairs = ArrayList<Pair<String, TrackMeta>>(indexedEntities.size)
        val artistArt = HashMap<String, String>()
        val albumArt = HashMap<String, String>()

        for (entity in indexedEntities) {
            val analysis = LocalIndexStore.analysis(entity.trackKey)
            val genre = entity.genre?.takeIf { it.isNotBlank() } ?: analysis?.genreTag
            splitGenreNames(genre).forEach { genres.add(it.lowercase(Locale.ROOT)) }
            val meta = TrackMeta(
                year = entity.year,
                genre = genre,
                codecName = analysis?.codecName,
                mimeType = entity.mimeType,
                localPath = entity.localPath,
                bitDepth = analysis?.bitDepth,
                sampleRateHz = analysis?.sampleRateHz ?: entity.sampleRateHz,
                artworkUrl = entity.thumbnailUrl,
            )
            byTrackKeyPairs.add(entity.trackKey to meta)
            byMatchKeyPairs.add(profileMatchKey(entity.title, entity.artist) to meta)

            val art = entity.thumbnailUrl
            if (!art.isNullOrBlank()) {
                val lead = ListeningStats.primaryArtist(entity.artist)?.lowercase(Locale.ROOT)
                if (lead != null && !artistArt.containsKey(lead)) artistArt[lead] = art
                val alb = entity.albumName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
                if (alb != null && !albumArt.containsKey(alb)) albumArt[alb] = art
            }
        }

        val (byTrackKey, byMatchKey) = mergeTrackMetaLookup(byTrackKeyPairs, byMatchKeyPairs)
        val likedCount = OfflinePlaylists.liked.value.size
        val playlistCount = OfflinePlaylists.playlists.value.count { !it.isLiked }

        val collection = ProfileCollection(
            songCount = indexedSongs.size,
            albumCount = albums.size,
            genreCount = genres.size,
            likedCount = likedCount,
            playlistCount = playlistCount,
            artistCount = artists.size,
        )

        val overview = computeProfileOverview(
            buckets = buckets,
            metadataByTrackKey = byTrackKey,
            metadataByMatchKey = byMatchKey,
            albumArtByKey = albumArt,
            artistArtByKey = artistArt,
            collection = collection,
            today = today,
        )
        val traits = if (overview.hasListening) {
            computeProfileTraits(overview = overview, rhythm = rhythm, today = today)
        } else {
            emptyList()
        }

        val snapshot = ProfileSnapshot(overview = overview, rhythm = rhythm, traits = traits)
        cached = CacheStamp(
            listeningVersion = listeningVersion,
            indexRevision = indexRevision,
            rhythmVersion = rhythmVersion,
            playlistHash = playlistHash,
            day = today,
            snapshot = snapshot,
        )
        snapshot
    }
}
