package dev.heyshaquib.melodrift.data.library

import dev.heyshaquib.melodrift.data.LocalGroup
import dev.heyshaquib.melodrift.data.LocalGroups
import dev.heyshaquib.melodrift.data.OfflinePlaylist
import dev.heyshaquib.melodrift.data.model.BrowseType
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.settings.AlbumsSort
import dev.heyshaquib.melodrift.data.settings.ArtistsSort
import dev.heyshaquib.melodrift.data.settings.GenresSort
import dev.heyshaquib.melodrift.data.settings.LocalMusicSort
import dev.heyshaquib.melodrift.data.settings.PlaylistsSort
import dev.heyshaquib.melodrift.data.settings.SongsSort
import dev.heyshaquib.melodrift.data.sortedForLibrary
import java.io.File
import java.text.Normalizer
import java.util.Locale

data class AlbumCatalogItem(
    val group: LocalGroup,
    val year: Int?,
    val latestSeconds: Long,
)

data class ArtistCatalogItem(
    val group: LocalGroup,
    val albumCount: Int,
    val songCount: Int,
    val artworkUrl: String?,
)

data class GenreCatalogItem(
    val name: String,
    val browseId: String,
    val songs: List<Song>,
    val artworkUrls: List<String>,
)

sealed interface RecentlyAddedEntry {
    val key: String
    val title: String
    val subtitle: String
    val thumbnailUrl: String?
    val latestSeconds: Long

    data class Album(
        val item: AlbumCatalogItem,
    ) : RecentlyAddedEntry {
        override val key: String get() = item.group.browseId
        override val title: String get() = item.group.title
        override val subtitle: String get() = item.group.subtitle
        override val thumbnailUrl: String? get() = item.group.thumbnailUrl
        override val latestSeconds: Long get() = item.latestSeconds
    }

    data class Single(
        val song: Song,
        override val latestSeconds: Long,
    ) : RecentlyAddedEntry {
        override val key: String get() = "single:${song.localUri ?: song.videoId}"
        override val title: String get() = song.title
        override val subtitle: String get() = song.artist
        override val thumbnailUrl: String? get() = song.thumbnailUrl
    }
}

data class CatalogSection<T>(
    val letter: Char,
    val items: List<T>,
)

/**
 * Pure catalog assembly, filtering, sorting, and A-Z section indexing helpers for Melodrift's
 * offline Library pages.
 */
object LocalLibraryCatalog {

    private val COMBINING_MARKS = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun songTimestampSeconds(song: Song): Long =
        maxOf(song.localDateAddedSeconds ?: 0L, song.localDateModifiedSeconds ?: 0L)

    fun songKey(song: Song): String = song.localUri ?: song.videoId

    fun sectionIndexLetter(label: String): Char {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return '#'
        val normalized = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
            .replace(COMBINING_MARKS, "")
        for (ch in normalized) {
            if (ch.isWhitespace()) continue
            val upper = ch.uppercaseChar()
            return if (upper in 'A'..'Z') upper else '#'
        }
        return '#'
    }

    fun <T> sectionize(
        items: List<T>,
        descending: Boolean = false,
        keySelector: (T) -> String,
    ): List<CatalogSection<T>> {
        if (items.isEmpty()) return emptyList()
        val buckets = linkedMapOf<Char, MutableList<T>>()
        items.forEach { item ->
            val letter = sectionIndexLetter(keySelector(item))
            buckets.getOrPut(letter) { mutableListOf() }.add(item)
        }
        val comparator = Comparator<Char> { a, b ->
            when {
                a == b -> 0
                a == '#' -> 1
                b == '#' -> -1
                else -> if (descending) b.compareTo(a) else a.compareTo(b)
            }
        }
        return buckets.entries
            .sortedWith { a, b -> comparator.compare(a.key, b.key) }
            .map { (letter, sectionItems) -> CatalogSection(letter = letter, items = sectionItems) }
    }

    fun buildAlbumEntries(
        songs: List<Song>,
        yearsByKey: Map<String, Int> = emptyMap(),
        folderId: String = "local:all",
    ): List<AlbumCatalogItem> {
        val rawGroups = LocalGroups.albumsOf(folderId, songs)
        return rawGroups.map { group ->
            val latest = group.songs.maxOfOrNull(::songTimestampSeconds) ?: 0L
            val year = group.songs.mapNotNull { song ->
                yearsByKey[songKey(song)] ?: yearsByKey[song.videoId]
            }.maxOrNull()
            AlbumCatalogItem(group = group, year = year, latestSeconds = latest)
        }
    }

    fun sortAlbums(
        items: List<AlbumCatalogItem>,
        sort: AlbumsSort,
        query: String = "",
    ): List<AlbumCatalogItem> {
        val trimmed = query.trim()
        val filtered = if (trimmed.isEmpty()) {
            items
        } else {
            items.filter { item ->
                item.group.title.contains(trimmed, ignoreCase = true) ||
                    item.group.subtitle.contains(trimmed, ignoreCase = true)
            }
        }
        return when (sort) {
            AlbumsSort.TITLE_ASC -> filtered.sortedWith(
                compareBy<AlbumCatalogItem> { sectionIndexLetter(it.group.title) == '#' }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.group.title },
            )
            AlbumsSort.TITLE_DESC -> filtered.sortedWith(
                compareBy<AlbumCatalogItem> { sectionIndexLetter(it.group.title) == '#' }
                    .thenByDescending(String.CASE_INSENSITIVE_ORDER) { it.group.title },
            )
            AlbumsSort.ARTIST_ASC -> filtered.sortedWith(
                compareBy<AlbumCatalogItem> { sectionIndexLetter(it.group.subtitle) == '#' }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.group.subtitle }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.group.title },
            )
            AlbumsSort.DATE_ADDED_DESC -> filtered.sortedWith(
                compareByDescending<AlbumCatalogItem> { it.latestSeconds }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.group.title },
            )
            AlbumsSort.YEAR_DESC -> filtered.sortedWith(
                compareByDescending<AlbumCatalogItem> { it.year ?: Int.MIN_VALUE }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.group.title },
            )
        }
    }

    fun buildArtistEntries(
        songs: List<Song>,
        customPictures: Map<String, File> = emptyMap(),
        folderId: String = "local:all",
    ): List<ArtistCatalogItem> {
        val rawArtists = LocalGroups.artistsOf(folderId, songs)
        return rawArtists.map { group ->
            val albumCount = group.songs.mapNotNull { it.albumName?.takeIf(String::isNotBlank) }.distinct().size
            val artwork = LocalArtistPictureStore.resolveArtwork(group.title, group.songs, customPictures)
            ArtistCatalogItem(
                group = if (artwork != null && group.thumbnailUrl != artwork) {
                    group.copy(thumbnailUrl = artwork)
                } else {
                    group
                },
                albumCount = albumCount,
                songCount = group.songs.size,
                artworkUrl = artwork,
            )
        }
    }

    fun sortArtists(
        items: List<ArtistCatalogItem>,
        sort: ArtistsSort,
        query: String = "",
    ): List<ArtistCatalogItem> {
        val trimmed = query.trim()
        val filtered = if (trimmed.isEmpty()) {
            items
        } else {
            items.filter { it.group.title.contains(trimmed, ignoreCase = true) }
        }
        return when (sort) {
            ArtistsSort.TITLE_ASC -> filtered.sortedWith(
                compareBy<ArtistCatalogItem> { sectionIndexLetter(it.group.title) == '#' }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.group.title },
            )
            ArtistsSort.TITLE_DESC -> filtered.sortedWith(
                compareBy<ArtistCatalogItem> { sectionIndexLetter(it.group.title) == '#' }
                    .thenByDescending(String.CASE_INSENSITIVE_ORDER) { it.group.title },
            )
            ArtistsSort.SONG_COUNT_DESC -> filtered.sortedWith(
                compareByDescending<ArtistCatalogItem> { it.songCount }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.group.title },
            )
            ArtistsSort.ALBUM_COUNT_DESC -> filtered.sortedWith(
                compareByDescending<ArtistCatalogItem> { it.albumCount }
                    .thenByDescending { it.songCount }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.group.title },
            )
        }
    }

    fun filterAndSortSongs(
        songs: List<Song>,
        sort: SongsSort,
        query: String = "",
        favouritesOnly: Boolean = false,
        likedUris: Set<String> = emptySet(),
        playsByKey: Map<String, Int> = emptyMap(),
    ): List<Song> {
        val trimmed = query.trim()
        val filtered = songs.filter { song ->
            val matchesFav = !favouritesOnly || (song.localUri != null && song.localUri in likedUris)
            val matchesQuery = trimmed.isEmpty() ||
                song.title.contains(trimmed, ignoreCase = true) ||
                song.artist.contains(trimmed, ignoreCase = true) ||
                song.albumName?.contains(trimmed, ignoreCase = true) == true
            matchesFav && matchesQuery
        }
        return when (sort) {
            SongsSort.TITLE_ASC -> filtered.sortedWith(
                compareBy<Song> { sectionIndexLetter(it.title) == '#' }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.artist },
            )
            SongsSort.TITLE_DESC -> filtered.sortedWith(
                compareBy<Song> { sectionIndexLetter(it.title) == '#' }
                    .thenByDescending(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
            SongsSort.ARTIST_ASC -> filtered.sortedWith(
                compareBy<Song> { sectionIndexLetter(it.artist) == '#' }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.artist }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
            SongsSort.ALBUM_ASC -> filtered.sortedWith(
                compareBy<Song> { (it.albumName ?: "").isBlank() }
                    .thenBy { sectionIndexLetter(it.albumName.orEmpty()) == '#' }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.albumName.orEmpty() }
                    .thenBy { it.trackNumber ?: Int.MAX_VALUE }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
            SongsSort.DATE_ADDED_DESC -> filtered.sortedWith(
                compareByDescending<Song> { songTimestampSeconds(it) }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
            SongsSort.MOST_PLAYED_DESC -> filtered.sortedWith(
                compareByDescending<Song> { playsByKey[songKey(it)] ?: playsByKey[it.videoId] ?: 0 }
                    .thenByDescending { songKey(it) in likedUris }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
        }
    }

    fun sortPlaylists(
        playlists: List<OfflinePlaylist>,
        sort: PlaylistsSort,
        pinnedBrowseIds: List<String>,
        query: String = "",
    ): List<OfflinePlaylist> {
        val trimmed = query.trim()
        val filtered = if (trimmed.isEmpty()) {
            playlists
        } else {
            playlists.filter { it.title.contains(trimmed, ignoreCase = true) }
        }
        val pinOrder = pinnedBrowseIds.withIndex().associate { (index, id) -> id to index }
        return when (sort) {
            PlaylistsSort.DEFAULT -> filtered.sortedWith(
                compareBy<OfflinePlaylist> { !it.isLiked }
                    .thenBy { pinOrder[it.browseId] ?: Int.MAX_VALUE },
            )
            PlaylistsSort.TITLE_ASC -> filtered.sortedWith(
                compareBy<OfflinePlaylist> { !it.isLiked }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
            PlaylistsSort.TITLE_DESC -> filtered.sortedWith(
                compareBy<OfflinePlaylist> { !it.isLiked }
                    .thenByDescending(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
            PlaylistsSort.SONG_COUNT_DESC -> filtered.sortedWith(
                compareBy<OfflinePlaylist> { !it.isLiked }
                    .thenByDescending { it.songs.size }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
        }
    }

    fun buildRecentlyAdded(
        songs: List<Song>,
        yearsByKey: Map<String, Int> = emptyMap(),
        limit: Int = 60,
        folderId: String = "local:all",
    ): List<RecentlyAddedEntry> {
        val albumEntries = buildAlbumEntries(songs, yearsByKey, folderId)
            .map { RecentlyAddedEntry.Album(it) }
        val untaggedSingles = songs
            .filter { it.albumName.isNullOrBlank() }
            .map { song -> RecentlyAddedEntry.Single(song = song, latestSeconds = songTimestampSeconds(song)) }
        return (albumEntries + untaggedSingles)
            .sortedWith(
                compareByDescending<RecentlyAddedEntry> { it.latestSeconds }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
            .take(limit)
    }

    fun buildGenreEntries(
        songs: List<Song>,
        genresByKey: Map<String, String>,
        folderId: String = "local:all",
    ): List<GenreCatalogItem> {
        val buckets = linkedMapOf<String, MutableList<Song>>()
        val displayNames = linkedMapOf<String, String>()
        songs.forEach { song ->
            val raw = genresByKey[songKey(song)] ?: genresByKey[song.videoId]
            LocalGroups.splitGenreLabels(raw).forEach { label ->
                val key = label.lowercase(Locale.ROOT)
                displayNames.putIfAbsent(key, label)
                buckets.getOrPut(key) { mutableListOf() }.add(song)
            }
        }
        return buckets.entries.map { (key, genreSongs) ->
            val distinctSongs = genreSongs.distinctBy(::songKey)
            val name = displayNames.getValue(key)
            GenreCatalogItem(
                name = name,
                browseId = LocalGroups.genrePageId(folderId, name),
                songs = distinctSongs.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }),
                artworkUrls = distinctSongs.mapNotNull { it.thumbnailUrl }.distinct().take(4),
            )
        }
    }

    fun sortGenres(
        items: List<GenreCatalogItem>,
        sort: GenresSort,
        query: String = "",
    ): List<GenreCatalogItem> {
        val trimmed = query.trim()
        val filtered = if (trimmed.isEmpty()) items else items.filter { it.name.contains(trimmed, ignoreCase = true) }
        return when (sort) {
            GenresSort.TITLE_ASC -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            GenresSort.TITLE_DESC -> filtered.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name })
            GenresSort.TRACK_COUNT_DESC -> filtered.sortedWith(
                compareByDescending<GenreCatalogItem> { it.songs.size }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.name },
            )
        }
    }

    fun filterAndSortFolders(
        songs: List<Song>,
        sort: LocalMusicSort,
        query: String = "",
        folderId: String = "local:all",
    ): List<LocalGroup> {
        val trimmed = query.trim()
        val folders = LocalGroups.foldersOf(folderId, songs)
        val filtered = if (trimmed.isEmpty()) {
            folders
        } else {
            folders.filter { group ->
                group.title.contains(trimmed, ignoreCase = true) ||
                    group.subtitle.contains(trimmed, ignoreCase = true)
            }
        }
        return when (sort) {
            LocalMusicSort.TITLE_ASC -> filtered.sortedWith(
                compareBy<LocalGroup> { it.title.lowercase(Locale.ROOT) }
                    .thenBy { it.subtitle.lowercase(Locale.ROOT) },
            )
            LocalMusicSort.TITLE_DESC -> filtered.sortedWith(
                compareByDescending<LocalGroup> { it.title.lowercase(Locale.ROOT) }
                    .thenBy { it.subtitle.lowercase(Locale.ROOT) },
            )
            LocalMusicSort.DATE_ADDED -> filtered.sortedWith(
                compareByDescending<LocalGroup> { group ->
                    group.songs.maxOfOrNull { it.localDateAddedSeconds ?: 0L } ?: 0L
                }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
            LocalMusicSort.DATE_MODIFIED -> filtered.sortedWith(
                compareByDescending<LocalGroup> { group ->
                    group.songs.maxOfOrNull { it.localDateModifiedSeconds ?: 0L } ?: 0L
                }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title },
            )
        }
    }

    fun LocalGroup.toGenreDetail(): LocalGroup =
        copy(type = BrowseType.PLAYLIST)

    fun List<Song>.albumsForArtist(
        artistName: String,
        yearsByKey: Map<String, Int> = emptyMap(),
        folderId: String = "local:all",
    ): List<AlbumCatalogItem> {
        val artistSongs = filter { song ->
            song.artist.equals(artistName, ignoreCase = true) ||
                LocalGroups.splitArtistNames(song.artist).any { it.equals(artistName, ignoreCase = true) }
        }
        return buildAlbumEntries(artistSongs, yearsByKey, folderId)
            .sortedWith(
                compareByDescending<AlbumCatalogItem> { it.year ?: Int.MIN_VALUE }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.group.title },
            )
    }

    fun songsInFoldersOrder(
        songs: List<Song>,
        order: LocalMusicSort,
    ): List<Song> = songs.sortedForLibrary(order)
}
