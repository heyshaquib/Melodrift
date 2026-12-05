package dev.heyshaquib.melodrift.playback

import dev.heyshaquib.melodrift.data.LocalGroups
import dev.heyshaquib.melodrift.data.LocalMediaRepository
import dev.heyshaquib.melodrift.data.OfflinePlaylists
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore.toSong
import dev.heyshaquib.melodrift.data.model.QueueTier
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.durationMillis
import dev.heyshaquib.melodrift.data.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/** Most AutoPlay-suggested tracks kept queued ahead of the current one at once. */
const val MAX_QUEUED_AUTOPLAY = 10

/**
 * Whether AutoPlay should forget its last seed and try the current track again.
 */
fun autoplayQueueNeedsRefresh(
    enabled: Boolean,
    repeatAll: Boolean,
    currentIndex: Int,
    itemCount: Int,
    loadInProgress: Boolean,
): Boolean = enabled &&
    !repeatAll &&
    !loadInProgress &&
    currentIndex >= 0 &&
    currentIndex == itemCount - 1

data class AutoplayCandidate(
    val song: Song,
    val genre: String? = null,
    val bpm: Double? = null,
    val musicalKey: String? = null,
    val liked: Boolean = false,
    val eligibleMusic: Boolean = true,
)

/**
 * Recommends similar local library tracks when reaching the end of the queue.
 *
 * Ranks tracks by shared artist/collaborators, genre, BPM proximity (including
 * half/double time), Camelot harmonic key compatibility, same album affinity,
 * and library likes while preventing duplicate queue entries.
 */
suspend fun loadAutoplayTracks(
    existing: List<Song>,
    seedSong: Song,
    limit: Int = MAX_QUEUED_AUTOPLAY,
): Result<List<Song>> = withContext(Dispatchers.IO) {
    runCatching {
        if (limit <= 0) return@runCatching emptyList()
        val filterNonMusic = AppSettings.filterNonMusicAudio.value
        val indexed = LocalIndexStore.indexedTracks()
        if (indexed.isEmpty()) return@runCatching emptyList()

        val candidates = indexed.map { track ->
            val analysis = LocalIndexStore.analysis(track.trackKey)
            val song = track.toSong()
            val genre = track.genre?.takeIf { it.isNotBlank() } ?: analysis?.genreTag
            val eligible = !filterNonMusic || LocalMediaRepository.isEligibleLocalMusic(
                durationMs = track.durationMs.takeIf { it > 0L } ?: song.durationMillis(),
                displayName = track.displayName ?: track.title,
                path = track.localPath,
            )
            AutoplayCandidate(
                song = song,
                genre = genre,
                bpm = analysis?.bpm?.takeIf { it > 0.0 },
                musicalKey = analysis?.musicalKey?.takeIf { it.isNotBlank() },
                liked = OfflinePlaylists.isLiked(song),
                eligibleMusic = eligible,
            )
        }

        val seedKey = songIdentityKey(seedSong)
        val seedTrack = LocalIndexStore.track(seedKey) ?: LocalIndexStore.track(seedSong.videoId)
        val seedAnalysis = LocalIndexStore.analysis(seedKey) ?: LocalIndexStore.analysis(seedSong.videoId)
        val seedCandidate = AutoplayCandidate(
            song = seedSong,
            genre = seedTrack?.genre?.takeIf { it.isNotBlank() } ?: seedAnalysis?.genreTag,
            bpm = seedAnalysis?.bpm?.takeIf { it > 0.0 },
            musicalKey = seedAnalysis?.musicalKey?.takeIf { it.isNotBlank() },
            liked = OfflinePlaylists.isLiked(seedSong),
            eligibleMusic = true,
        )

        rankSimilarTracks(
            candidates = candidates,
            existing = existing,
            seed = seedCandidate,
            limit = limit,
        )
    }
}

internal fun rankSimilarTracks(
    candidates: List<AutoplayCandidate>,
    existing: List<Song>,
    seed: AutoplayCandidate,
    limit: Int = MAX_QUEUED_AUTOPLAY,
): List<Song> {
    if (limit <= 0 || candidates.isEmpty()) return emptyList()

    val existingIds = existing.mapTo(HashSet(), ::songIdentityKey)
    val existingNames = existing.mapTo(HashSet()) { normalizedNameArtist(it.title, it.artist) }
    existingIds += songIdentityKey(seed.song)
    existingNames += normalizedNameArtist(seed.song.title, seed.song.artist)

    val seedArtists = artistTokens(seed.song)
    val seedGenres = genreTokens(seed.genre)
    val seedCamelot = parseCamelotKey(seed.musicalKey)
    val seedBpm = seed.bpm?.takeIf { it > 0.0 }
    val seedAlbum = seed.song.albumName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

    val scored = candidates.asSequence()
        .filter { it.eligibleMusic }
        .filter { candidate ->
            val key = songIdentityKey(candidate.song)
            val name = normalizedNameArtist(candidate.song.title, candidate.song.artist)
            key !in existingIds && name !in existingNames
        }
        .map { candidate ->
            var score = 0.0
            val candArtists = artistTokens(candidate.song)
            val sharedArtists = seedArtists.intersect(candArtists)
            if (sharedArtists.isNotEmpty()) {
                score += 32.0 + minOf(sharedArtists.size - 1, 2) * 8.0
            }

            val candGenres = genreTokens(candidate.genre)
            if (seedGenres.isNotEmpty() && candGenres.isNotEmpty()) {
                val exactOverlap = seedGenres.intersect(candGenres)
                if (exactOverlap.isNotEmpty()) {
                    score += 30.0
                } else if (seedGenres.any { s -> candGenres.any { c -> s in c || c in s } }) {
                    score += 18.0
                }
            }

            val candBpm = candidate.bpm?.takeIf { it > 0.0 }
            if (seedBpm != null && candBpm != null) {
                score += bpmAffinityScore(seedBpm, candBpm)
            }

            val candCamelot = parseCamelotKey(candidate.musicalKey)
            if (seedCamelot != null && candCamelot != null) {
                score += harmonicAffinityScore(seedCamelot, candCamelot)
            }

            val candAlbum = candidate.song.albumName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
            if (seedAlbum != null && candAlbum == seedAlbum) {
                score += 8.0
            }

            if (candidate.liked) {
                score += 6.0
            }

            candidate to score
        }
        .sortedWith(
            compareByDescending<Pair<AutoplayCandidate, Double>> { it.second }
                .thenBy { it.first.song.title.lowercase(Locale.ROOT) },
        )
        .toMutableList()

    if (scored.isEmpty()) return emptyList()

    // Light artist-variety spacing: avoid stacking more than 2 consecutive tracks
    // by the exact same lead artist when diverse options exist.
    val picked = ArrayList<Song>(minOf(limit, scored.size))
    val seenNames = HashSet<String>()
    while (picked.size < limit && scored.isNotEmpty()) {
        val lastTwoArtists = picked.takeLast(2).mapNotNull { it.artist.trim().lowercase(Locale.ROOT).takeIf(String::isNotEmpty) }
        val overRepeated = lastTwoArtists.size == 2 && lastTwoArtists[0] == lastTwoArtists[1]
        val nextIndex = if (overRepeated) {
            scored.indexOfFirst { (cand, _) ->
                cand.song.artist.trim().lowercase(Locale.ROOT) != lastTwoArtists[0]
            }.takeIf { it >= 0 } ?: 0
        } else {
            0
        }
        val chosen = scored.removeAt(nextIndex).first.song
        val nameKey = normalizedNameArtist(chosen.title, chosen.artist)
        if (seenNames.add(nameKey)) {
            picked += chosen.copy(queueTier = QueueTier.AUTOPLAY)
        }
    }
    return picked
}

private fun bpmAffinityScore(seedBpm: Double, candBpm: Double): Double {
    val candidates = doubleArrayOf(candBpm, candBpm * 2.0, candBpm / 2.0)
    val minRelDiff = candidates.minOf { effective -> abs(effective - seedBpm) / seedBpm }
    return when {
        minRelDiff <= 0.04 -> 24.0
        minRelDiff <= 0.08 -> 18.0
        minRelDiff <= 0.14 -> 10.0
        minRelDiff <= 0.22 -> 4.0
        else -> 0.0
    }
}

private fun harmonicAffinityScore(a: CamelotKey, b: CamelotKey): Double {
    if (a == b) return 16.0
    if (a.number == b.number && a.letter != b.letter) return 13.0 // relative major/minor
    val ringDiff = abs(a.number - b.number).let { minOf(it, 12 - it) }
    if (a.letter == b.letter && ringDiff == 1) return 11.0 // adjacent on circle of fifths
    return 0.0
}

internal data class CamelotKey(val number: Int, val letter: Char)

private val CAMELOT_REGEX = Regex("""^(1[0-2]|[1-9])([AB])$""", RegexOption.IGNORE_CASE)

internal fun parseCamelotKey(raw: String?): CamelotKey? {
    val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    CAMELOT_REGEX.matchEntire(trimmed)?.let { m ->
        return CamelotKey(m.groupValues[1].toInt(), m.groupValues[2][0].uppercaseChar())
    }
    val lower = trimmed.lowercase(Locale.ROOT)
    return STANDARD_KEY_TO_CAMELOT[lower]
}

private val STANDARD_KEY_TO_CAMELOT = mapOf(
    "b major" to CamelotKey(1, 'B'), "cb major" to CamelotKey(1, 'B'),
    "f# major" to CamelotKey(2, 'B'), "gb major" to CamelotKey(2, 'B'),
    "db major" to CamelotKey(3, 'B'), "c# major" to CamelotKey(3, 'B'),
    "ab major" to CamelotKey(4, 'B'), "g# major" to CamelotKey(4, 'B'),
    "eb major" to CamelotKey(5, 'B'), "d# major" to CamelotKey(5, 'B'),
    "bb major" to CamelotKey(6, 'B'), "a# major" to CamelotKey(6, 'B'),
    "f major" to CamelotKey(7, 'B'),
    "c major" to CamelotKey(8, 'B'),
    "g major" to CamelotKey(9, 'B'),
    "d major" to CamelotKey(10, 'B'),
    "a major" to CamelotKey(11, 'B'),
    "e major" to CamelotKey(12, 'B'),
    "g# minor" to CamelotKey(1, 'A'), "ab minor" to CamelotKey(1, 'A'),
    "eb minor" to CamelotKey(2, 'A'), "d# minor" to CamelotKey(2, 'A'),
    "bb minor" to CamelotKey(3, 'A'), "a# minor" to CamelotKey(3, 'A'),
    "f minor" to CamelotKey(4, 'A'),
    "c minor" to CamelotKey(5, 'A'),
    "g minor" to CamelotKey(6, 'A'),
    "d minor" to CamelotKey(7, 'A'),
    "a minor" to CamelotKey(8, 'A'),
    "e minor" to CamelotKey(9, 'A'),
    "b minor" to CamelotKey(10, 'A'),
    "f# minor" to CamelotKey(11, 'A'), "gb minor" to CamelotKey(11, 'A'),
    "c# minor" to CamelotKey(12, 'A'), "db minor" to CamelotKey(12, 'A'),
)

private fun artistTokens(song: Song): Set<String> =
    (song.artists.map { it.name } + LocalGroups.splitArtistNames(song.artist))
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotEmpty() }
        .toSet()

private fun genreTokens(raw: String?): Set<String> =
    raw.orEmpty()
        .split(',', ';', '/', '&')
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotEmpty() }
        .toSet()

private fun songIdentityKey(song: Song): String = song.localUri ?: song.videoId

private fun normalizedNameArtist(title: String, artist: String): String =
    "${title.trim().lowercase(Locale.ROOT)}|${artist.trim().lowercase(Locale.ROOT)}"
