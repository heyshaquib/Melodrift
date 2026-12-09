package dev.heyshaquib.melodrift.data.library

import dev.heyshaquib.melodrift.data.OfflinePlaylist
import dev.heyshaquib.melodrift.data.OfflinePlaylists
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.settings.AlbumsSort
import dev.heyshaquib.melodrift.data.settings.ArtistsSort
import dev.heyshaquib.melodrift.data.settings.GenresSort
import dev.heyshaquib.melodrift.data.settings.LocalMusicSort
import dev.heyshaquib.melodrift.data.settings.PlaylistsSort
import dev.heyshaquib.melodrift.data.settings.SongsSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalLibraryCatalogTest {

    private fun song(
        id: String,
        title: String,
        artist: String = "Artist A",
        album: String? = "Album A",
        addedSec: Long = 100L,
        modifiedSec: Long = addedSec,
        track: Int? = 1,
        path: String = "/storage/emulated/0/Music/$id.mp3",
        art: String? = "content://media/external/audio/media/$id/albumart",
    ): Song = Song(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = art,
        albumName = album,
        localUri = "content://media/external/audio/media/$id",
        localPath = path,
        localDateAddedSeconds = addedSec,
        localDateModifiedSeconds = modifiedSec,
        trackNumber = track,
    )

    @Test
    fun sectionIndexLetter_normalizesAccentsAndBucketsSymbolsLast() {
        assertEquals('E', LocalLibraryCatalog.sectionIndexLetter("École"))
        assertEquals('A', LocalLibraryCatalog.sectionIndexLetter("  adele"))
        assertEquals('#', LocalLibraryCatalog.sectionIndexLetter("30"))
        assertEquals('#', LocalLibraryCatalog.sectionIndexLetter("!Bang"))
        assertEquals('#', LocalLibraryCatalog.sectionIndexLetter(""))

        val sorted = listOf("30", "Élan", "Beta", "Alpha")
        val asc = LocalLibraryCatalog.sectionize(sorted, descending = false) { it }
        assertEquals(listOf('A', 'B', 'E', '#'), asc.map { it.letter })

        val desc = LocalLibraryCatalog.sectionize(sorted, descending = true) { it }
        assertEquals(listOf('E', 'B', 'A', '#'), desc.map { it.letter })
    }

    @Test
    fun buildAndSortAlbums_supportsAllSortOrdersAndYearResolution() {
        val s1 = song("1", "Track 1", artist = "Zed", album = "Zulu", addedSec = 50L)
        val s2 = song("2", "Track 2", artist = "Adele", album = "Alpha", addedSec = 300L)
        val s3 = song("3", "Track 3", artist = "Muse", album = "30", addedSec = 150L)
        val years = mapOf(
            LocalLibraryCatalog.songKey(s1) to 2010,
            LocalLibraryCatalog.songKey(s2) to 2024,
            LocalLibraryCatalog.songKey(s3) to 2021,
        )

        val entries = LocalLibraryCatalog.buildAlbumEntries(listOf(s1, s2, s3), years)
        assertEquals(
            listOf("Alpha", "Zulu", "30"),
            LocalLibraryCatalog.sortAlbums(entries, AlbumsSort.TITLE_ASC).map { it.group.title },
        )
        assertEquals(
            listOf("Alpha", "30", "Zulu"),
            LocalLibraryCatalog.sortAlbums(entries, AlbumsSort.ARTIST_ASC).map { it.group.title },
        )
        assertEquals(
            listOf("Alpha", "30", "Zulu"),
            LocalLibraryCatalog.sortAlbums(entries, AlbumsSort.DATE_ADDED_DESC).map { it.group.title },
        )
        assertEquals(
            listOf("Alpha", "30", "Zulu"),
            LocalLibraryCatalog.sortAlbums(entries, AlbumsSort.YEAR_DESC).map { it.group.title },
        )
        assertEquals(
            listOf("Zulu"),
            LocalLibraryCatalog.sortAlbums(entries, AlbumsSort.TITLE_ASC, query = "zed").map { it.group.title },
        )
    }

    @Test
    fun sortArtists_countsAlbumsAndSongsAccurately() {
        val songs = listOf(
            song("1", "S1", artist = "Artist One", album = "Alb1"),
            song("2", "S2", artist = "Artist One", album = "Alb2"),
            song("3", "S3", artist = "Artist Two", album = "OnlyOne"),
            song("4", "S4", artist = "Artist Two", album = "OnlyOne"),
            song("5", "S5", artist = "Artist Two", album = "OnlyOne"),
        )
        val built = LocalLibraryCatalog.buildArtistEntries(songs)
        val bySongs = LocalLibraryCatalog.sortArtists(built, ArtistsSort.SONG_COUNT_DESC)
        assertEquals(listOf("Artist Two", "Artist One"), bySongs.map { it.group.title })

        val byAlbums = LocalLibraryCatalog.sortArtists(built, ArtistsSort.ALBUM_COUNT_DESC)
        assertEquals(listOf("Artist One", "Artist Two"), byAlbums.map { it.group.title })
    }

    @Test
    fun filterAndSortSongs_handlesFavouritesAndMostPlayed() {
        val a = song("a", "Zebra", artist = "Amy", album = "Zed", addedSec = 10L)
        val b = song("b", "Amber", artist = "Zach", album = "First", addedSec = 50L)
        val c = song("c", "Middle", artist = "Ben", album = null, addedSec = 30L)
        val all = listOf(a, b, c)
        val liked = setOf(b.localUri!!)
        val plays = mapOf(a.localUri!! to 12, b.localUri!! to 4)

        assertEquals(
            listOf("Amber", "Middle", "Zebra"),
            LocalLibraryCatalog.filterAndSortSongs(all, SongsSort.TITLE_ASC).map { it.title },
        )
        assertEquals(
            listOf("Amber"),
            LocalLibraryCatalog.filterAndSortSongs(
                all,
                SongsSort.TITLE_ASC,
                favouritesOnly = true,
                likedUris = liked,
            ).map { it.title },
        )
        assertEquals(
            listOf("Zebra", "Amber", "Middle"),
            LocalLibraryCatalog.filterAndSortSongs(all, SongsSort.MOST_PLAYED_DESC, playsByKey = plays)
                .map { it.title },
        )
    }

    @Test
    fun sortPlaylists_keepsFavouritesFirstAndRespectsPins() {
        val fav = OfflinePlaylist(OfflinePlaylists.LIKED_ID, "Favourite Songs", listOf(song("1", "A")))
        val road = OfflinePlaylist("road", "Road Trip", listOf(song("2", "B"), song("3", "C")))
        val chill = OfflinePlaylist("chill", "Chill", emptyList())
        val zen = OfflinePlaylist("zen", "Zen", listOf(song("4", "D")))

        val defaultSorted = LocalLibraryCatalog.sortPlaylists(
            playlists = listOf(road, chill, fav, zen),
            sort = PlaylistsSort.DEFAULT,
            pinnedBrowseIds = listOf(zen.browseId),
        )
        assertEquals(listOf("Favourite Songs", "Zen", "Road Trip", "Chill"), defaultSorted.map { it.title })

        val byCount = LocalLibraryCatalog.sortPlaylists(
            playlists = listOf(road, chill, fav, zen),
            sort = PlaylistsSort.SONG_COUNT_DESC,
            pinnedBrowseIds = emptyList(),
        )
        assertEquals(listOf("Favourite Songs", "Road Trip", "Zen", "Chill"), byCount.map { it.title })
    }

    @Test
    fun recentlyAdded_includesAlbumsAndUntaggedSinglesOrderedByRecency() {
        val albumOld = song("1", "Track Old", album = "Old Album", addedSec = 20L)
        val singleNew = song("2", "Fresh Single", album = null, addedSec = 500L)
        val albumMid = song("3", "Mid Track", album = "Mid Album", addedSec = 200L)

        val entries = LocalLibraryCatalog.buildRecentlyAdded(listOf(albumOld, singleNew, albumMid))
        assertEquals(listOf("Fresh Single", "Mid Album", "Old Album"), entries.map { it.title })
        assertTrue(entries[0] is RecentlyAddedEntry.Single)
        assertTrue(entries[1] is RecentlyAddedEntry.Album)
    }

    @Test
    fun genresAndFolders_splitMultiGenresAndSortByTrackCount() {
        val s1 = song("1", "One", path = "/storage/emulated/0/Music/Rock/one.mp3")
        val s2 = song("2", "Two", path = "/storage/emulated/0/Music/Rock/two.mp3")
        val s3 = song("3", "Three", path = "/storage/emulated/0/Downloads/three.flac")
        val genres = mapOf(
            LocalLibraryCatalog.songKey(s1) to "Rock; Indie",
            LocalLibraryCatalog.songKey(s2) to "Rock",
            LocalLibraryCatalog.songKey(s3) to "Electronic",
        )

        val genreEntries = LocalLibraryCatalog.buildGenreEntries(listOf(s1, s2, s3), genres)
        val byTracks = LocalLibraryCatalog.sortGenres(genreEntries, GenresSort.TRACK_COUNT_DESC)
        assertEquals("Rock", byTracks.first().name)
        assertEquals(2, byTracks.first().songs.size)

        val folders = LocalLibraryCatalog.filterAndSortFolders(listOf(s1, s2, s3), LocalMusicSort.TITLE_ASC)
        assertEquals(listOf("Downloads", "Rock"), folders.map { it.title })
    }
}
