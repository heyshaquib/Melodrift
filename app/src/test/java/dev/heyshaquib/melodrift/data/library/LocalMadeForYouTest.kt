package dev.heyshaquib.melodrift.data.library

import dev.heyshaquib.melodrift.data.LocalGroups
import dev.heyshaquib.melodrift.data.LocalHomeFeed
import dev.heyshaquib.melodrift.data.LocalPlayedTrack
import dev.heyshaquib.melodrift.data.model.BrowseType
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.TopPickKind
import dev.heyshaquib.melodrift.data.model.TopPickMood
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalMadeForYouTest {

    private fun makeSong(idx: Int, artist: String, genre: String): Song = Song(
        videoId = "id-$idx",
        title = "Track $idx",
        artist = artist,
        thumbnailUrl = "content://media/external/audio/media/$idx/albumart",
        albumName = "Album $idx",
        localUri = "content://media/external/audio/media/$idx",
        localPath = "/storage/emulated/0/Music/track_$idx.flac",
        localDateAddedSeconds = 1_700_000_000L + idx,
    )

    @Test
    fun buildCatalog_buildsOfflineStationsAndResolvesById() = runTest {
        val songs = (1..12).map { i ->
            makeSong(
                idx = i,
                artist = if (i <= 6) "Tame Impala" else "Daft Punk",
                genre = if (i % 2 == 0) "Electronic" else "Psychedelic Rock",
            )
        }
        val genres = songs.associate {
            LocalLibraryCatalog.songKey(it) to if (it.artist == "Daft Punk") "Electronic" else "Psychedelic Rock"
        }
        val nowMs = System.currentTimeMillis()
        val stats = listOf(
            LocalPlayedTrack(
                trackKey = songs[0].localUri!!,
                title = songs[0].title,
                artist = songs[0].artist,
                ms = 420_000L,
                plays = 8,
                lastPlayedMs = nowMs - 60_000L,
                lastDay = null,
            ),
            LocalPlayedTrack(
                trackKey = songs[6].localUri!!,
                title = songs[6].title,
                artist = songs[6].artist,
                ms = 240_000L,
                plays = 5,
                lastPlayedMs = nowMs - 40L * 86_400_000L,
                lastDay = null,
            ),
        )
        val liked = setOf(songs[0].localUri!!, songs[2].localUri!!)

        val catalog = LocalMadeForYou.buildCatalog(
            librarySongs = songs,
            playlists = emptyList(),
            likedKeys = liked,
            ownerName = "Shaquib",
            playedStatsOverride = stats,
            genresByKeyOverride = genres,
            bpmByKeyOverride = emptyMap(),
        )

        assertTrue(catalog.isNotEmpty())
        assertTrue(catalog.all { LocalMadeForYou.isMadeForYouMix(it.browseId) })
        assertTrue(catalog.none { it.songs.isEmpty() })

        val personal = catalog.firstOrNull { it.artworkKind is MadeForYouArtKind.Station }
        assertNotNull(personal)
        assertFalse(personal!!.browseId.isBlank())

        val resolved = LocalMadeForYou.resolveMix(
            browseId = personal.browseId,
            librarySongs = songs,
            playlists = emptyList(),
            likedKeys = liked,
            ownerName = "Shaquib",
            playedStatsOverride = stats,
            genresByKeyOverride = genres,
            bpmByKeyOverride = emptyMap(),
        )
        assertNotNull(resolved)
        assertTrue(resolved!!.songs.isNotEmpty())

        // Cross-hour mood mix fallback also resolves reliably
        val crossHourMood = LocalMadeForYou.resolveMix(
            browseId = LocalMadeForYou.moodMixId(TopPickMood.CHILL),
            librarySongs = songs,
            playlists = emptyList(),
            likedKeys = liked,
            ownerName = "Shaquib",
            playedStatsOverride = stats,
            genresByKeyOverride = genres,
            bpmByKeyOverride = emptyMap(),
        )
        assertNotNull(crossHourMood)
        assertTrue(crossHourMood!!.songs.isNotEmpty())
    }

    @Test
    fun localHomeFeed_topPicksExposeResolvableBrowseIds() = runTest {
        val songs = (1..12).map { i ->
            makeSong(
                idx = i,
                artist = if (i <= 6) "Tame Impala" else "Daft Punk",
                genre = if (i % 2 == 0) "Electronic" else "Psychedelic Rock",
            )
        }
        val genres = songs.associate {
            LocalLibraryCatalog.songKey(it) to if (it.artist == "Daft Punk") "Electronic" else "Psychedelic Rock"
        }
        val home = LocalHomeFeed.build(
            songs = songs,
            playedStats = emptyList(),
            playlists = emptyList(),
            likedKeys = setOf(songs[0].localUri!!),
            genresByKey = genres,
            bpmByKey = emptyMap(),
            hourOfDay = 12,
        )

        assertTrue(home.topPicks.isNotEmpty())
        for (pick in home.topPicks) {
            val browseId = pick.browseId
            assertNotNull("Expected non-null browseId on ${pick.kind}", browseId)
            when (pick.kind) {
                TopPickKind.FEATURED_ARTIST -> assertTrue(LocalGroups.isArtist(browseId))
                TopPickKind.LATEST_RELEASE -> assertTrue(LocalGroups.typeOf(browseId!!) == BrowseType.ALBUM)
                else -> {
                    assertTrue(LocalMadeForYou.isMadeForYouMix(browseId))
                    val mix = LocalMadeForYou.resolveMix(
                        browseId = browseId!!,
                        librarySongs = songs,
                        playlists = emptyList(),
                        likedKeys = setOf(songs[0].localUri!!),
                        ownerName = "Shaquib",
                        playedStatsOverride = emptyList(),
                        genresByKeyOverride = genres,
                        bpmByKeyOverride = emptyMap(),
                    )
                    assertNotNull("Expected mix resolution for $browseId", mix)
                }
            }
        }
    }
}
