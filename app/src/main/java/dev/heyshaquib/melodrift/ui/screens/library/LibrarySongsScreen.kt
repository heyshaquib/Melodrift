package dev.heyshaquib.melodrift.ui.screens.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.library.LocalLibraryCatalog
import dev.heyshaquib.melodrift.data.model.ROW_ART_PX
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.artworkAt
import dev.heyshaquib.melodrift.data.model.playingRowMatcher
import dev.heyshaquib.melodrift.data.settings.SongsSort
import dev.heyshaquib.melodrift.ui.components.CoverPlaceholder
import dev.heyshaquib.melodrift.ui.components.ExplicitSongTitle
import dev.heyshaquib.melodrift.ui.components.MessageState
import dev.heyshaquib.melodrift.ui.components.PAGE_GUTTER
import dev.heyshaquib.melodrift.ui.components.RowMoreButton
import dev.heyshaquib.melodrift.ui.components.SearchPlayingBars
import dev.heyshaquib.melodrift.ui.components.SwipeToQueueBox
import dev.heyshaquib.melodrift.ui.components.contextClick
import dev.heyshaquib.melodrift.ui.components.longPressMenuClickable
import dev.heyshaquib.melodrift.ui.components.thumbnailBorder
import dev.heyshaquib.melodrift.ui.icons.MelodriftIcons

private val SONG_GUTTER_STAR_COLOR = Color(0xFFF5B700)
private val SONG_ROW_ART_SIZE = 48.dp
private val SONG_STAR_SLOT = 18.dp
private val SONG_START_GUTTER = 6.dp
private val SONG_TEXT_GAP = 14.dp
private val SONG_CONTENT_START = SONG_START_GUTTER + SONG_STAR_SLOT + SONG_ROW_ART_SIZE + SONG_TEXT_GAP

private sealed interface SongsFeedEntry {
    val key: String
    val sectionLetter: Char

    data class Header(val letter: Char) : SongsFeedEntry {
        override val key: String get() = "header:$letter"
        override val sectionLetter: Char get() = letter
    }

    data class TrackRow(
        val song: Song,
        val playIndex: Int,
        override val sectionLetter: Char,
    ) : SongsFeedEntry {
        override val key: String get() = "song:$playIndex:${song.localUri ?: song.videoId}"
    }
}

/**
 * Apple-Music-matched Songs library view: Search in Songs, Play/Shuffle pills, A-Z section
 * headers + fast scroller, left-gutter favourite Star badge, [E] explicit tag, and song menus.
 */
@Composable
fun LibrarySongsScreen(
    songs: List<Song>,
    likedUris: Set<String>,
    playsByKey: Map<String, Int>,
    sort: SongsSort,
    favouritesOnly: Boolean,
    currentSong: Song?,
    isPlaying: Boolean,
    contentPadding: PaddingValues,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongMenu: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    onPlayAll: (List<Song>) -> Unit,
    onShuffleAll: (List<Song>) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    var query by rememberSaveable { mutableStateOf("") }
    val scroller = rememberListFastScrollerAdapter(listState)

    val filteredAndSorted = remember(songs, sort, query, favouritesOnly, likedUris, playsByKey) {
        LocalLibraryCatalog.filterAndSortSongs(
            songs = songs,
            sort = sort,
            query = query,
            favouritesOnly = favouritesOnly,
            likedUris = likedUris,
            playsByKey = playsByKey,
        )
    }

    val useSectionHeaders = sort == SongsSort.TITLE_ASC ||
        sort == SongsSort.TITLE_DESC ||
        sort == SongsSort.ARTIST_ASC ||
        sort == SongsSort.ALBUM_ASC

    val entries = remember(filteredAndSorted, useSectionHeaders, sort) {
        if (!useSectionHeaders) {
            filteredAndSorted.mapIndexed { index, song ->
                SongsFeedEntry.TrackRow(
                    song = song,
                    playIndex = index,
                    sectionLetter = LocalLibraryCatalog.sectionIndexLetter(song.title),
                )
            }
        } else {
            val sections = LocalLibraryCatalog.sectionize(
                items = filteredAndSorted.withIndex().toList(),
                descending = sort == SongsSort.TITLE_DESC,
                keySelector = { (_, song) ->
                    when (sort) {
                        SongsSort.ARTIST_ASC -> song.artist
                        SongsSort.ALBUM_ASC -> song.albumName.orEmpty()
                        else -> song.title
                    }
                },
            )
            buildList<SongsFeedEntry> {
                sections.forEach { sec ->
                    add(SongsFeedEntry.Header(sec.letter))
                    sec.items.forEach { indexed ->
                        add(SongsFeedEntry.TrackRow(indexed.value, indexed.index, sec.letter))
                    }
                }
            }
        }
    }

    val isCurrentRow = playingRowMatcher(filteredAndSorted, currentSong)

    LibraryFastScrollerBox(
        adapter = scroller,
        sectionLabelForIndex = { idx ->
            val listIdx = (idx - 3).coerceAtLeast(0)
            entries.getOrNull(listIdx)?.sectionLetter?.toString()
        },
        contentPadding = contentPadding,
        modifier = modifier,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            item(key = "songs-title") {
                LibraryPageTitle(title = stringResource(R.string.library_songs))
            }
            item(key = "songs-search") {
                LibrarySearchField(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = stringResource(R.string.search_in_songs),
                )
            }
            item(key = "songs-actions") {
                LibraryPlayShuffleRow(
                    onPlay = { onPlayAll(filteredAndSorted) },
                    onShuffle = { onShuffleAll(filteredAndSorted) },
                    enabled = filteredAndSorted.isNotEmpty(),
                )
            }

            if (entries.isEmpty()) {
                item(key = "songs-empty") {
                    MessageState(
                        message = when {
                            query.isNotBlank() -> stringResource(R.string.nothing_matches, query)
                            favouritesOnly -> stringResource(R.string.auto_empty_liked_subtitle)
                            else -> stringResource(R.string.no_local_audio_found)
                        },
                    )
                }
            }

            items(
                items = entries,
                key = { it.key },
            ) { entry ->
                when (entry) {
                    is SongsFeedEntry.Header -> {
                        LibrarySectionLetterHeader(
                            letter = entry.letter,
                            leadingInset = SONG_START_GUTTER + SONG_STAR_SLOT,
                        )
                    }
                    is SongsFeedEntry.TrackRow -> {
                        val starred = entry.song.localUri != null && entry.song.localUri in likedUris
                        val isCurrent = isCurrentRow(entry.song)
                        LibrarySongListRow(
                            song = entry.song,
                            starred = starred,
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && isPlaying,
                            onClick = { onSongClick(filteredAndSorted, entry.playIndex) },
                            onMenu = { onSongMenu(entry.song) },
                            onSwipeToQueue = { onSongSwipe(entry.song) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibrarySongListRow(
    song: Song,
    starred: Boolean,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    onSwipeToQueue: () -> Unit,
) {
    val artShape = RoundedCornerShape(8.dp)
    SwipeToQueueBox(onSwipeToQueue = onSwipeToQueue) {
        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .longPressMenuClickable(onClick = onClick, onLongClick = onMenu)
                    .contextClick(onMenu)
                    .padding(start = SONG_START_GUTTER, end = 6.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Box(
                    modifier = Modifier.width(SONG_STAR_SLOT),
                    contentAlignment = Alignment.Center,
                ) {
                    if (starred) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = SONG_GUTTER_STAR_COLOR,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(SONG_ROW_ART_SIZE)
                        .clip(artShape)
                        .thumbnailBorder(artShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    CoverPlaceholder(MelodriftIcons.MusicNote, Modifier.fillMaxSize())
                    if (song.thumbnailUrl != null) {
                        AsyncImage(
                            model = song.thumbnailUrl.artworkAt(ROW_ART_PX),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (isCurrent && isPlaying) {
                        SearchPlayingBars(Modifier.align(Alignment.Center))
                    }
                }
                Spacer(Modifier.width(SONG_TEXT_GAP))
                Column(Modifier.weight(1f)) {
                    ExplicitSongTitle(
                        song = song,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                    )
                    val subtitle = song.artist.ifBlank { song.albumName.orEmpty() }
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                RowMoreButton(onClick = onMenu)
            }
            LibraryHairlineDivider(startIndent = SONG_CONTENT_START)
        }
    }
}

@Composable
fun SongsSortMenuOverlay(
    hazeState: HazeState,
    selected: SongsSort,
    onSelect: (SongsSort) -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedLibraryMenu(hazeState = hazeState, onDismiss = onDismiss) {
        SongsSort.entries.forEach { option ->
            val label = when (option) {
                SongsSort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
                SongsSort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
                SongsSort.ARTIST_ASC -> stringResource(R.string.sort_artist_ascending)
                SongsSort.ALBUM_ASC -> stringResource(R.string.sort_album_ascending)
                SongsSort.DATE_ADDED_DESC -> stringResource(R.string.sort_date_added)
                SongsSort.MOST_PLAYED_DESC -> stringResource(R.string.sort_most_played)
            }
            FrostedLibraryMenuRow(
                label = label,
                checked = option == selected,
                onClick = { onSelect(option) },
            )
        }
    }
}

@Composable
fun SongsMoreMenuOverlay(
    hazeState: HazeState,
    favouritesOnly: Boolean,
    onToggleFavouritesOnly: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedLibraryMenu(hazeState = hazeState, onDismiss = onDismiss) {
        FrostedLibraryMenuRow(
            label = stringResource(R.string.favourites_only),
            checked = favouritesOnly,
            onClick = {
                onToggleFavouritesOnly()
                onDismiss()
            },
        )
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
        FrostedLibraryMenuRow(
            label = stringResource(R.string.play),
            checked = false,
            onClick = {
                onDismiss()
                onPlayAll()
            },
        )
        FrostedLibraryMenuRow(
            label = stringResource(R.string.shuffle),
            checked = false,
            onClick = {
                onDismiss()
                onShuffleAll()
            },
        )
    }
}
