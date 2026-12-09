package dev.heyshaquib.melodrift.data

import dev.heyshaquib.melodrift.data.library.LocalMadeForYou
import dev.heyshaquib.melodrift.data.model.HomeShelf
import dev.heyshaquib.melodrift.data.model.ShelfItem
import dev.heyshaquib.melodrift.data.model.ShelfLayout
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.TopPick
import dev.heyshaquib.melodrift.data.model.TopPickKind
import dev.heyshaquib.melodrift.data.model.TopPickMood
import dev.heyshaquib.melodrift.data.model.WatchTarget
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

/** Aggregated play-history snapshot for one track used to rank local Home shelves and Top Picks. */
data class LocalPlayedTrack(
    val trackKey: String,
    val title: String,
    val artist: String,
    val ms: Long,
    val plays: Int,
    val lastPlayedMs: Long,
    val lastDay: String?,
)

/** Result of building Melodrift's on-device Home feed, Top Picks row, and station queues. */
data class LocalHomeContent(
    val shelves: List<HomeShelf>,
    val topPicks: List<TopPick>,
    val topPickQueues: Map<String, List<Song>>,
)

/** Builds personalized on-device Home shelves and Top Picks from scanned tracks and listening stats. */
object LocalHomeFeed {

    private const val LIST_SHELF_LIMIT = 16
    private const val CARD_SHELF_LIMIT = 12
    private const val STATION_LIMIT = 25
    private const val FORGOTTEN_MIN_AGE_DAYS = 14L

    fun pickKey(pick: TopPick): String =
        pick.watch?.playlistId
            ?: pick.browseId
            ?: "${pick.kind.name}:${pick.title}:${pick.artistName.orEmpty()}:${pick.mood?.name.orEmpty()}"

    fun build(
        songs: List<Song>,
        playedStats: List<LocalPlayedTrack>,
        playlists: List<OfflinePlaylist>,
        likedKeys: Set<String>,
        genresByKey: Map<String, String> = emptyMap(),
        bpmByKey: Map<String, Double> = emptyMap(),
        hourOfDay: Int = 12,
        today: LocalDate = LocalDate.now(),
    ): LocalHomeContent {
        if (songs.isEmpty()) {
            return LocalHomeContent(emptyList(), emptyList(), emptyMap())
        }

        val songByKey = LinkedHashMap<String, Song>(songs.size)
        val songByName = LinkedHashMap<String, Song>(songs.size)
        songs.forEach { song ->
            val key = songKey(song)
            songByKey.putIfAbsent(key, song)
            if (song.videoId != key) songByKey.putIfAbsent(song.videoId, song)
            songByName.putIfAbsent(nameKey(song.title, song.artist), song)
        }

        fun resolveStatSong(stat: LocalPlayedTrack): Song? =
            songByKey[stat.trackKey] ?: songByName[nameKey(stat.title, stat.artist)]

        val resolvedStats = playedStats.mapNotNull { stat ->
            val song = resolveStatSong(stat) ?: return@mapNotNull null
            stat to song
        }

        val recents = resolvedStats
            .sortedWith(
                compareByDescending<Pair<LocalPlayedTrack, Song>> { it.first.lastPlayedMs }
                    .thenByDescending { it.first.lastDay.orEmpty() }
                    .thenByDescending { it.first.ms },
            )
            .map { it.second }
            .distinctBy(::songKey)
            .take(LIST_SHELF_LIMIT)

        val recentKeys = recents.take(4).mapTo(HashSet(), ::songKey)

        val recentlyAdded = songs
            .sortedWith(
                compareByDescending<Song> { maxOf(it.localDateAddedSeconds ?: 0L, it.localDateModifiedSeconds ?: 0L) }
                    .thenBy { it.title.lowercase(Locale.ROOT) },
            )
            .distinctBy(::songKey)
            .take(LIST_SHELF_LIMIT)

        val listenAgain = resolvedStats
            .filter { (stat, _) -> stat.plays > 0 || stat.ms >= 30_000L }
            .sortedWith(
                compareByDescending<Pair<LocalPlayedTrack, Song>> { it.first.plays }
                    .thenByDescending { it.first.ms },
            )
            .map { it.second }
            .distinctBy(::songKey)
            .take(LIST_SHELF_LIMIT)

        val cutoffDate = today.minusDays(FORGOTTEN_MIN_AGE_DAYS)
        val forgottenFavorites = buildList {
            val playedCandidates = resolvedStats
                .filter { (stat, song) ->
                    val key = songKey(song)
                    val lastPlayedDate = stat.lastDay?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    val isOldPlay = lastPlayedDate != null && !lastPlayedDate.isAfter(cutoffDate)
                    isOldPlay && (key in likedKeys || stat.plays >= 1 || stat.ms >= 60_000L)
                }
                .sortedWith(
                    compareByDescending<Pair<LocalPlayedTrack, Song>> { songKey(it.second) in likedKeys }
                        .thenByDescending { it.first.plays }
                        .thenByDescending { it.first.ms },
                )
                .map { it.second }
            addAll(playedCandidates)

            val statKeys = resolvedStats.mapTo(HashSet()) { songKey(it.second) }
            val staleLiked = songs.filter { song ->
                val key = songKey(song)
                key in likedKeys && key !in statKeys && key !in recentKeys
            }
            addAll(staleLiked)
        }
            .distinctBy(::songKey)
            .take(LIST_SHELF_LIMIT)

        val albums = LocalGroups.albumsOf("local:all", songs)
        val artists = LocalGroups.artistsOf("local:all", songs)

        val libraryItems = buildList {
            playlists
                .filter { it.songs.isNotEmpty() }
                .take(4)
                .forEach { playlist ->
                    val firstArt = playlist.songs.firstNotNullOfOrNull { it.thumbnailUrl }
                    val count = playlist.songs.size
                    add(
                        ShelfItem(
                            title = playlist.title,
                            subtitle = if (count == 1) "1 song" else "$count songs",
                            thumbnailUrl = firstArt,
                            videoId = null,
                            browseId = playlist.browseId,
                        ),
                    )
                }
            albums.take(6).forEach { album ->
                add(
                    ShelfItem(
                        title = album.title,
                        subtitle = album.subtitle,
                        thumbnailUrl = album.thumbnailUrl,
                        videoId = null,
                        browseId = album.browseId,
                    ),
                )
            }
            artists.take(4).forEach { artist ->
                add(
                    ShelfItem(
                        title = artist.title,
                        subtitle = artist.subtitle,
                        thumbnailUrl = artist.thumbnailUrl,
                        videoId = null,
                        browseId = artist.browseId,
                    ),
                )
            }
        }
            .distinctBy { it.browseId ?: it.title }
            .take(CARD_SHELF_LIMIT)

        val shelves = buildList {
            if (recents.isNotEmpty()) {
                add(
                    HomeShelf(
                        title = "Recents",
                        items = recents.map(::toSongShelfItem),
                        layout = ShelfLayout.LIST,
                    ),
                )
            }
            if (recentlyAdded.isNotEmpty()) {
                add(
                    HomeShelf(
                        title = "Recently added",
                        items = recentlyAdded.map(::toSongShelfItem),
                        layout = ShelfLayout.LIST,
                    ),
                )
            }
            if (listenAgain.isNotEmpty()) {
                add(
                    HomeShelf(
                        title = "Listen again",
                        items = listenAgain.map(::toSongShelfItem),
                        layout = ShelfLayout.LIST,
                    ),
                )
            }
            if (forgottenFavorites.isNotEmpty()) {
                add(
                    HomeShelf(
                        title = "Forgotten favorites",
                        items = forgottenFavorites.map(::toSongShelfItem),
                        layout = ShelfLayout.LIST,
                    ),
                )
            }
            if (libraryItems.isNotEmpty()) {
                add(
                    HomeShelf(
                        title = "From your library",
                        items = libraryItems,
                        layout = ShelfLayout.CARDS,
                    ),
                )
            }
        }

        val (topPicks, queues) = buildTopPicks(
            songs = songs,
            resolvedStats = resolvedStats,
            albums = albums,
            artists = artists,
            likedKeys = likedKeys,
            genresByKey = genresByKey,
            bpmByKey = bpmByKey,
            hourOfDay = hourOfDay,
            today = today,
        )

        return LocalHomeContent(
            shelves = shelves,
            topPicks = topPicks,
            topPickQueues = queues,
        )
    }

    private fun buildTopPicks(
        songs: List<Song>,
        resolvedStats: List<Pair<LocalPlayedTrack, Song>>,
        albums: List<LocalGroup>,
        artists: List<LocalGroup>,
        likedKeys: Set<String>,
        genresByKey: Map<String, String>,
        bpmByKey: Map<String, Double>,
        hourOfDay: Int,
        today: LocalDate,
    ): Pair<List<TopPick>, Map<String, List<Song>>> {
        val picks = ArrayList<TopPick>()
        val queues = LinkedHashMap<String, List<Song>>()
        val statByKey = resolvedStats.associate { (stat, song) -> songKey(song) to stat }
        val daySeed = today.toEpochDay()

        // 1. Your Station (weighted mix of liked + played + genre matches)
        val favoriteGenres = resolvedStats
            .mapNotNull { (_, song) -> genresByKey[songKey(song)]?.lowercase(Locale.ROOT) }
            .groupingBy { it }
            .eachCount()
        val personalQueue = songs
            .sortedWith(
                compareByDescending<Song> { song ->
                    val key = songKey(song)
                    var score = 0.0
                    if (key in likedKeys) score += 45.0
                    val stat = statByKey[key]
                    if (stat != null) score += minOf(stat.plays, 25) * 3.0 + stat.ms / 60_000.0
                    val genre = genresByKey[key]?.lowercase(Locale.ROOT)
                    if (genre != null) score += (favoriteGenres[genre] ?: 0) * 4.0
                    score
                }.thenBy { pseudoShuffleKey(songKey(it), daySeed + 1) },
            )
            .take(STATION_LIMIT)
        if (personalQueue.isNotEmpty()) {
            val id = "local-pick:personal"
            val pick = TopPick(
                kind = TopPickKind.PERSONAL_STATION,
                images = personalQueue.mapNotNull { it.thumbnailUrl }.distinct().take(3),
                browseId = LocalMadeForYou.MIX_PERSONAL_STATION,
                watch = WatchTarget(playlistId = id),
            )
            picks += pick
            queues[id] = personalQueue
        }

        // 2. Mood station tuned to time of day + BPM/genre tags
        val mood = moodForHour(hourOfDay)
        val moodQueue = selectMoodTracks(songs, mood, genresByKey, bpmByKey, daySeed + 2)
        if (moodQueue.isNotEmpty()) {
            val id = "local-pick:mood:${mood.name.lowercase(Locale.ROOT)}"
            val pick = TopPick(
                kind = TopPickKind.MOOD,
                mood = mood,
                images = moodQueue.mapNotNull { it.thumbnailUrl }.distinct().take(3),
                browseId = LocalMadeForYou.moodMixId(mood),
                watch = WatchTarget(playlistId = id),
            )
            picks += pick
            queues[id] = moodQueue
        }

        // 3. Discovery Station (tracks never or rarely played)
        val unplayedOrLowPlay = songs
            .sortedWith(
                compareBy<Song> { statByKey[songKey(it)]?.plays ?: 0 }
                    .thenBy { statByKey[songKey(it)]?.ms ?: 0L }
                    .thenBy { pseudoShuffleKey(songKey(it), daySeed + 3) },
            )
            .take(STATION_LIMIT)
        if (unplayedOrLowPlay.size >= 2) {
            val id = "local-pick:discovery"
            val pick = TopPick(
                kind = TopPickKind.DISCOVERY_STATION,
                images = unplayedOrLowPlay.mapNotNull { it.thumbnailUrl }.distinct().take(3),
                browseId = LocalMadeForYou.MIX_DISCOVERY_STATION,
                watch = WatchTarget(playlistId = id),
            )
            picks += pick
            queues[id] = unplayedOrLowPlay
        }

        // 4. Artist & Similar Artists
        val artistScores = HashMap<String, Double>()
        artists.forEach { group ->
            val playBonus = group.songs.sumOf { song ->
                val stat = statByKey[songKey(song)]
                (stat?.plays ?: 0) * 5.0 + (stat?.ms ?: 0L) / 60_000.0 + if (songKey(song) in likedKeys) 6.0 else 0.0
            }
            artistScores[group.title] = playBonus + group.songs.size * 1.5
        }
        val rankedArtists = artists.sortedByDescending { artistScores[it.title] ?: 0.0 }
        val topArtist = rankedArtists.firstOrNull { it.songs.isNotEmpty() }
        if (topArtist != null) {
            val topGenres = topArtist.songs.mapNotNullTo(HashSet()) {
                genresByKey[songKey(it)]?.lowercase(Locale.ROOT)
            }
            val topKeys = topArtist.songs.mapTo(HashSet(), ::songKey)
            val similarSongs = songs
                .filter { songKey(it) !in topKeys }
                .sortedWith(
                    compareByDescending<Song> {
                        val g = genresByKey[songKey(it)]?.lowercase(Locale.ROOT)
                        if (g != null && g in topGenres) 1 else 0
                    }.thenBy { pseudoShuffleKey(songKey(it), daySeed + 4) },
                )
                .take(12)
            val mixQueue = (topArtist.songs + similarSongs).distinctBy(::songKey).take(STATION_LIMIT)
            val collageImages = buildList {
                topArtist.thumbnailUrl?.let(::add)
                similarSongs.mapNotNull { it.thumbnailUrl }.distinct().forEach {
                    if (it !in this && size < 3) add(it)
                }
            }
            val id = "local-pick:artist-mix:${topArtist.browseId}"
            val pick = TopPick(
                kind = TopPickKind.ARTIST_AND_SIMILAR,
                title = topArtist.title,
                artistName = topArtist.title,
                artistBrowseId = topArtist.browseId,
                images = collageImages,
                browseId = LocalMadeForYou.artistMixId(topArtist.title),
                watch = WatchTarget(playlistId = id),
            )
            picks += pick
            queues[id] = mixQueue
        }

        // 5. Latest release / newest album in library
        val latestAlbum = albums
            .filter { it.songs.isNotEmpty() }
            .maxByOrNull { group ->
                group.songs.maxOf { maxOf(it.localDateAddedSeconds ?: 0L, it.localDateModifiedSeconds ?: 0L) }
            }
        if (latestAlbum != null) {
            val pick = TopPick(
                kind = TopPickKind.LATEST_RELEASE,
                title = latestAlbum.title,
                subtitle = latestAlbum.subtitle,
                artistName = latestAlbum.songs.firstOrNull()?.artist,
                images = listOfNotNull(latestAlbum.thumbnailUrl),
                browseId = latestAlbum.browseId,
            )
            picks += pick
            queues[pickKey(pick)] = latestAlbum.songs
        }

        // 6. Featured Artist (second top artist, or first if unique)
        val featuredArtist = rankedArtists.drop(1).firstOrNull { it.songs.size >= 2 }
            ?: rankedArtists.firstOrNull { it.songs.size >= 2 }
        if (featuredArtist != null && featuredArtist.title != topArtist?.title) {
            val id = "local-pick:featured:${featuredArtist.browseId}"
            val pick = TopPick(
                kind = TopPickKind.FEATURED_ARTIST,
                title = featuredArtist.title,
                subtitle = featuredArtist.subtitle,
                artistName = featuredArtist.title,
                artistBrowseId = featuredArtist.browseId,
                images = featuredArtist.songs.mapNotNull { it.thumbnailUrl }.distinct().take(3),
                browseId = featuredArtist.browseId,
                watch = WatchTarget(playlistId = id),
            )
            picks += pick
            queues[id] = featuredArtist.songs
        }

        return picks to queues
    }

    private fun moodForHour(hourOfDay: Int): TopPickMood = when (hourOfDay) {
        in 5..10 -> TopPickMood.MORNING
        in 11..15 -> TopPickMood.ENERGY
        in 16..18 -> TopPickMood.FEEL_GOOD
        in 19..21 -> TopPickMood.EVENING
        in 22..23 -> TopPickMood.AFTER_HOURS
        else -> TopPickMood.CHILL
    }

    internal fun selectMoodTracks(
        songs: List<Song>,
        mood: TopPickMood,
        genresByKey: Map<String, String>,
        bpmByKey: Map<String, Double>,
        seed: Long,
    ): List<Song> {
        fun score(song: Song): Int {
            val key = songKey(song)
            val genre = genresByKey[key].orEmpty().lowercase(Locale.ROOT)
            val title = song.title.lowercase(Locale.ROOT)
            val bpm = bpmByKey[key]
            var pts = 0
            when (mood) {
                TopPickMood.ENERGY, TopPickMood.FITNESS, TopPickMood.SPORTS, TopPickMood.PARTY -> {
                    if (bpm != null && bpm >= 116.0) pts += 20
                    if (listOf("dance", "edm", "electronic", "hip", "rap", "rock", "pop", "punk", "metal", "workout").any { it in genre || it in title }) pts += 15
                }
                TopPickMood.MORNING, TopPickMood.FEEL_GOOD, TopPickMood.WEEKEND, TopPickMood.SUMMERTIME -> {
                    if (bpm != null && bpm in 95.0..130.0) pts += 15
                    if (listOf("pop", "indie", "funk", "disco", "soul", "happy", "sun").any { it in genre || it in title }) pts += 15
                }
                TopPickMood.EVENING, TopPickMood.CHILL, TopPickMood.RELAX, TopPickMood.AFTER_HOURS, TopPickMood.SLEEP -> {
                    if (bpm != null && bpm in 55.0..108.0) pts += 20
                    if (listOf("ambient", "chill", "jazz", "acoustic", "lo-fi", "lofi", "classical", "piano", "r&b", "soul", "folk").any { it in genre || it in title }) pts += 15
                }
                else -> {
                    if (bpm != null && abs(bpm - 105.0) < 25.0) pts += 10
                }
            }
            return pts
        }

        return songs
            .sortedWith(
                compareByDescending<Song> { score(it) }
                    .thenBy { pseudoShuffleKey(songKey(it), seed) },
            )
            .take(STATION_LIMIT)
    }

    private fun toSongShelfItem(song: Song): ShelfItem = ShelfItem(
        title = song.title,
        subtitle = song.artist,
        thumbnailUrl = song.thumbnailUrl,
        videoId = songKey(song),
        browseId = null,
        isVideo = song.isVideo,
    )

    private fun songKey(song: Song): String = song.localUri ?: song.videoId

    private fun nameKey(title: String, artist: String): String =
        "${title.trim().lowercase(Locale.ROOT)}|${artist.trim().lowercase(Locale.ROOT)}"

    private fun pseudoShuffleKey(value: String, seed: Long): Int =
        (value.hashCode().toLong() * 1103515245L + seed * 12345L).hashCode()
}
