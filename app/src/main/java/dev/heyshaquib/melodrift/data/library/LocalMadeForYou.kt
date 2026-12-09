package dev.heyshaquib.melodrift.data.library

import dev.heyshaquib.melodrift.data.LocalHomeContent
import dev.heyshaquib.melodrift.data.LocalHomeFeed
import dev.heyshaquib.melodrift.data.LocalPlayedTrack
import dev.heyshaquib.melodrift.data.OfflinePlaylist
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.TopPickKind
import dev.heyshaquib.melodrift.data.model.TopPickMood
import dev.heyshaquib.melodrift.data.stats.ListeningStats
import dev.heyshaquib.melodrift.data.stats.ReplayPeriod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

sealed interface MadeForYouArtKind {
    data object ReplayAllTime : MadeForYouArtKind
    data class ReplayYear(val year: Int) : MadeForYouArtKind
    data class Station(
        val badge: String,
        val images: List<String>,
        val paletteIndex: Int,
        val mood: TopPickMood? = null,
    ) : MadeForYouArtKind
}

data class MadeForYouEntry(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val artworkKind: MadeForYouArtKind,
    val songs: List<Song>,
    val isReplay: Boolean = false,
) {
    val firstArtworkUrl: String?
        get() = when (artworkKind) {
            is MadeForYouArtKind.Station -> artworkKind.images.firstOrNull()
            else -> songs.firstNotNullOfOrNull { it.thumbnailUrl }
        }
}

/**
 * Builds and resolves Melodrift's strictly-offline "Made For You" and Replay playlist mixes
 * using [ListeningStats] and [LocalHomeFeed].
 */
object LocalMadeForYou {

    const val PREFIX = "local:mix:"
    const val MIX_REPLAY_ALL = "local:mix:replay:all"
    private const val MIX_REPLAY_YEAR_PREFIX = "local:mix:replay:year:"
    private const val MIX_STATION_PREFIX = "local:mix:station:"
    const val MIX_PERSONAL_STATION = "${MIX_STATION_PREFIX}personal"
    const val MIX_MOOD_PREFIX = "${MIX_STATION_PREFIX}mood:"
    const val MIX_DISCOVERY_STATION = "${MIX_STATION_PREFIX}discovery"
    const val MIX_ARTIST_PREFIX = "${MIX_STATION_PREFIX}artist:"
    const val MIX_LISTEN_AGAIN = "local:mix:station:listen-again"
    const val MIX_FORGOTTEN = "local:mix:station:forgotten"

    fun isMadeForYouMix(browseId: String?): Boolean = browseId?.startsWith(PREFIX) == true

    fun replayYearId(year: Int): String = "$MIX_REPLAY_YEAR_PREFIX$year"

    fun moodMixId(mood: TopPickMood): String = "$MIX_MOOD_PREFIX${mood.name.lowercase(Locale.ROOT)}"

    fun artistMixId(artistName: String): String = "$MIX_ARTIST_PREFIX$artistName"

    fun replayShortYearLabel(year: Int): String = "'%02d".format(Locale.ROOT, year % 100)

    suspend fun buildCatalog(
        librarySongs: List<Song>,
        playlists: List<OfflinePlaylist>,
        likedKeys: Set<String>,
        ownerName: String? = null,
        replayAllTimeTitle: String = "Replay All Time",
        replayYearTitle: (Int) -> String = { year -> "Replay $year" },
        replaySubtitle: String = "Melodrift Replay",
        yourStationTitle: String = "Your Station",
        discoveryTitle: String = "Discovery Station",
        listenAgainTitle: String = "Listen Again",
        forgottenFavoritesTitle: String = "Forgotten Favorites",
        artistMixTitle: (String) -> String = { artist -> "$artist & Similar" },
        moodTitle: (TopPickMood) -> String = ::defaultMoodTitle,
        updatedTodayLabel: String = "Updated today",
        playedStatsOverride: List<LocalPlayedTrack>? = null,
        genresByKeyOverride: Map<String, String>? = null,
        bpmByKeyOverride: Map<String, Double>? = null,
        homeOverride: LocalHomeContent? = null,
    ): List<MadeForYouEntry> = withContext(Dispatchers.IO) {
        val items = ArrayList<MadeForYouEntry>()
        val byKey = HashMap<String, Song>(librarySongs.size * 2)
        librarySongs.forEach { song ->
            byKey.putIfAbsent(LocalLibraryCatalog.songKey(song), song)
            byKey.putIfAbsent(song.videoId, song)
        }
        fun resolveSong(song: Song): Song =
            byKey[song.localUri ?: song.videoId] ?: byKey[song.videoId] ?: song

        val resolvedOwnerSubtitle = ownerName?.takeIf { it.isNotBlank() }?.let { "Melodrift for $it" }
            ?: replaySubtitle

        // 1. Replay mixes (matching Apple Music's Replay All Time + Replay 'YY)
        val months = ListeningStats.allMonths()
        if (months.isNotEmpty()) {
            val allTime = ListeningStats.summary(ReplayPeriod.ALL_TIME)
            val allSongs = allTime.songs.map { resolveSong(it.song) }.distinctBy(LocalLibraryCatalog::songKey)
            if (allSongs.isNotEmpty()) {
                items += MadeForYouEntry(
                    browseId = MIX_REPLAY_ALL,
                    title = replayAllTimeTitle,
                    subtitle = updatedTodayLabel,
                    artworkKind = MadeForYouArtKind.ReplayAllTime,
                    songs = allSongs,
                    isReplay = true,
                )
            }
            months.map { it.year }
                .distinct()
                .sortedDescending()
                .forEach { year ->
                    val data = ListeningStats.year(year)
                    val yearSongs = data.summary.songs.map { resolveSong(it.song) }
                        .distinctBy(LocalLibraryCatalog::songKey)
                    if (yearSongs.isNotEmpty()) {
                        items += MadeForYouEntry(
                            browseId = replayYearId(year),
                            title = replayYearTitle(year),
                            subtitle = resolvedOwnerSubtitle,
                            artworkKind = MadeForYouArtKind.ReplayYear(year),
                            songs = yearSongs,
                            isReplay = true,
                        )
                    }
                }
        }

        // 2. Personalized offline mixes & stations from LocalHomeFeed
        if (librarySongs.isNotEmpty()) {
            val home = homeOverride ?: run {
                val playedStats = playedStatsOverride ?: ListeningStats.recentTrackStats(limit = 200)
                LocalHomeFeed.build(
                    songs = librarySongs,
                    playedStats = playedStats,
                    playlists = playlists,
                    likedKeys = likedKeys,
                    genresByKey = genresByKeyOverride ?: LocalIndexStore.allGenresByKey(),
                    bpmByKey = bpmByKeyOverride ?: LocalIndexStore.allBpmByKey(),
                    hourOfDay = LocalTime.now().hour,
                    today = LocalDate.now(),
                )
            }
            home.topPicks.forEach { pick ->
                val queue = home.topPickQueues[LocalHomeFeed.pickKey(pick)].orEmpty()
                if (queue.isEmpty()) return@forEach
                when (pick.kind) {
                    TopPickKind.PERSONAL_STATION -> items += MadeForYouEntry(
                        browseId = MIX_PERSONAL_STATION,
                        title = yourStationTitle,
                        subtitle = updatedTodayLabel,
                        artworkKind = MadeForYouArtKind.Station(
                            badge = yourStationTitle,
                            images = pick.images,
                            paletteIndex = 0,
                        ),
                        songs = queue,
                    )
                    TopPickKind.MOOD -> {
                        val mood = pick.mood ?: TopPickMood.CHILL
                        items += MadeForYouEntry(
                            browseId = moodMixId(mood),
                            title = moodTitle(mood),
                            subtitle = updatedTodayLabel,
                            artworkKind = MadeForYouArtKind.Station(
                                badge = moodTitle(mood),
                                images = pick.images,
                                paletteIndex = 1,
                                mood = mood,
                            ),
                            songs = queue,
                        )
                    }
                    TopPickKind.DISCOVERY_STATION -> items += MadeForYouEntry(
                        browseId = MIX_DISCOVERY_STATION,
                        title = discoveryTitle,
                        subtitle = updatedTodayLabel,
                        artworkKind = MadeForYouArtKind.Station(
                            badge = discoveryTitle,
                            images = pick.images,
                            paletteIndex = 2,
                        ),
                        songs = queue,
                    )
                    TopPickKind.ARTIST_AND_SIMILAR -> {
                        val artist = pick.artistName ?: pick.title.takeIf { it.isNotBlank() } ?: return@forEach
                        items += MadeForYouEntry(
                            browseId = artistMixId(artist),
                            title = artistMixTitle(artist),
                            subtitle = resolvedOwnerSubtitle,
                            artworkKind = MadeForYouArtKind.Station(
                                badge = artist,
                                images = pick.images,
                                paletteIndex = 3,
                            ),
                            songs = queue,
                        )
                    }
                    else -> Unit
                }
            }

            addShelfMixIfPresent(
                home = home,
                shelfTitle = "Listen again",
                browseId = MIX_LISTEN_AGAIN,
                displayTitle = listenAgainTitle,
                subtitle = resolvedOwnerSubtitle,
                byKey = byKey,
                paletteIndex = 4,
                out = items,
            )
            addShelfMixIfPresent(
                home = home,
                shelfTitle = "Forgotten favorites",
                browseId = MIX_FORGOTTEN,
                displayTitle = forgottenFavoritesTitle,
                subtitle = resolvedOwnerSubtitle,
                byKey = byKey,
                paletteIndex = 5,
                out = items,
            )
        }

        items
    }

    suspend fun resolveMix(
        browseId: String,
        librarySongs: List<Song>,
        playlists: List<OfflinePlaylist>,
        likedKeys: Set<String>,
        ownerName: String? = null,
        playedStatsOverride: List<LocalPlayedTrack>? = null,
        genresByKeyOverride: Map<String, String>? = null,
        bpmByKeyOverride: Map<String, Double>? = null,
    ): MadeForYouEntry? {
        val genres = genresByKeyOverride ?: LocalIndexStore.allGenresByKey()
        val bpm = bpmByKeyOverride ?: LocalIndexStore.allBpmByKey()
        val catalog = buildCatalog(
            librarySongs = librarySongs,
            playlists = playlists,
            likedKeys = likedKeys,
            ownerName = ownerName,
            playedStatsOverride = playedStatsOverride,
            genresByKeyOverride = genres,
            bpmByKeyOverride = bpm,
        )
        return catalog.firstOrNull { it.browseId == browseId }
            ?: resolveFallbackMoodOrReplay(browseId, librarySongs, genres, bpm)
    }

    private suspend fun resolveFallbackMoodOrReplay(
        browseId: String,
        librarySongs: List<Song>,
        genresByKey: Map<String, String>,
        bpmByKey: Map<String, Double>,
    ): MadeForYouEntry? {
        if (browseId.startsWith(MIX_REPLAY_YEAR_PREFIX)) {
            val year = browseId.removePrefix(MIX_REPLAY_YEAR_PREFIX).toIntOrNull() ?: return null
            val summary = ListeningStats.year(year).summary
            val songs = summary.songs.map { it.song }
            return MadeForYouEntry(
                browseId = browseId,
                title = "Replay $year",
                subtitle = "Melodrift Replay",
                artworkKind = MadeForYouArtKind.ReplayYear(year),
                songs = songs,
                isReplay = true,
            )
        }
        if (browseId.startsWith(MIX_MOOD_PREFIX)) {
            val moodName = browseId.removePrefix(MIX_MOOD_PREFIX)
            val mood = TopPickMood.entries.firstOrNull { it.name.equals(moodName, ignoreCase = true) }
                ?: return null
            val moodSongs = LocalHomeFeed.selectMoodTracks(
                songs = librarySongs,
                mood = mood,
                genresByKey = genresByKey,
                bpmByKey = bpmByKey,
                seed = LocalDate.now().toEpochDay() + 2,
            )
            if (moodSongs.isEmpty()) return null
            val title = defaultMoodTitle(mood)
            return MadeForYouEntry(
                browseId = browseId,
                title = title,
                subtitle = "Updated today",
                artworkKind = MadeForYouArtKind.Station(
                    badge = title,
                    images = moodSongs.mapNotNull { it.thumbnailUrl }.distinct().take(3),
                    paletteIndex = 1,
                    mood = mood,
                ),
                songs = moodSongs,
            )
        }
        return null
    }

    private fun addShelfMixIfPresent(
        home: dev.heyshaquib.melodrift.data.LocalHomeContent,
        shelfTitle: String,
        browseId: String,
        displayTitle: String,
        subtitle: String,
        byKey: Map<String, Song>,
        paletteIndex: Int,
        out: MutableList<MadeForYouEntry>,
    ) {
        val shelf = home.shelves.firstOrNull { it.title == shelfTitle } ?: return
        val songs = shelf.items.mapNotNull { item -> item.videoId?.let { byKey[it] } }
            .distinctBy(LocalLibraryCatalog::songKey)
        if (songs.isEmpty()) return
        out += MadeForYouEntry(
            browseId = browseId,
            title = displayTitle,
            subtitle = subtitle,
            artworkKind = MadeForYouArtKind.Station(
                badge = displayTitle,
                images = songs.mapNotNull { it.thumbnailUrl }.distinct().take(4),
                paletteIndex = paletteIndex,
            ),
            songs = songs,
        )
    }

    private fun defaultMoodTitle(mood: TopPickMood): String = when (mood) {
        TopPickMood.MORNING -> "Morning Mix"
        TopPickMood.ENERGY -> "Energy Mix"
        TopPickMood.FEEL_GOOD -> "Feel Good Mix"
        TopPickMood.EVENING -> "Evening Mix"
        TopPickMood.AFTER_HOURS -> "After Hours Mix"
        TopPickMood.CHILL -> "Chill Mix"
        else -> "Mood Mix"
    }
}
