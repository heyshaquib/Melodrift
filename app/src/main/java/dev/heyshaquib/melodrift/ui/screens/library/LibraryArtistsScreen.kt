package dev.heyshaquib.melodrift.ui.screens.library

import androidx.compose.foundation.ExperimentalFoundationApi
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
import dev.heyshaquib.melodrift.ui.motion.cardZoomSource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.LocalGroup
import dev.heyshaquib.melodrift.data.library.ArtistCatalogItem
import dev.heyshaquib.melodrift.data.library.LocalLibraryCatalog
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.settings.ArtistsSort
import dev.heyshaquib.melodrift.ui.components.MessageState
import dev.heyshaquib.melodrift.ui.components.PAGE_GUTTER
import dev.heyshaquib.melodrift.ui.components.contextClick
import dev.heyshaquib.melodrift.ui.components.longPressMenuClickable
import java.io.File

private val ARTIST_AVATAR_SIZE = 52.dp
private val ARTIST_ROW_GAP = 16.dp

private sealed interface ArtistsListEntry {
    val key: String
    val sectionLetter: Char

    data class Header(val letter: Char) : ArtistsListEntry {
        override val key: String get() = "header:$letter"
        override val sectionLetter: Char get() = letter
    }

    data class RowItem(
        val item: ArtistCatalogItem,
        override val sectionLetter: Char,
    ) : ArtistsListEntry {
        override val key: String get() = item.group.browseId
    }
}

/**
 * Apple-Music-matched Artists directory with inline search, A-Z headers, circular artist artwork
 * (custom photo / representative track cover / monogram), and draggable fast scroller.
 */
@Composable
fun LibraryArtistsScreen(
    songs: List<Song>,
    customPictures: Map<String, File>,
    sort: ArtistsSort,
    contentPadding: PaddingValues,
    onOpenArtist: (LocalGroup) -> Unit,
    onLongPressArtist: (LocalGroup) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    var query by rememberSaveable { mutableStateOf("") }
    val scroller = rememberListFastScrollerAdapter(listState)

    val allArtists = remember(songs, customPictures) {
        LocalLibraryCatalog.buildArtistEntries(songs = songs, customPictures = customPictures)
    }
    val sorted = remember(allArtists, sort, query) {
        LocalLibraryCatalog.sortArtists(items = allArtists, sort = sort, query = query)
    }

    val useSectionHeaders = sort == ArtistsSort.TITLE_ASC || sort == ArtistsSort.TITLE_DESC
    val entries = remember(sorted, useSectionHeaders, sort) {
        if (!useSectionHeaders) {
            sorted.map {
                ArtistsListEntry.RowItem(it, LocalLibraryCatalog.sectionIndexLetter(it.group.title))
            }
        } else {
            val sections = LocalLibraryCatalog.sectionize(
                items = sorted,
                descending = sort == ArtistsSort.TITLE_DESC,
                keySelector = { it.group.title },
            )
            buildList<ArtistsListEntry> {
                sections.forEach { sec ->
                    add(ArtistsListEntry.Header(sec.letter))
                    sec.items.forEach { add(ArtistsListEntry.RowItem(it, sec.letter)) }
                }
            }
        }
    }

    LibraryFastScrollerBox(
        adapter = scroller,
        sectionLabelForIndex = { idx ->
            val listIdx = (idx - 2).coerceAtLeast(0)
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
            item(key = "artists-title") {
                LibraryPageTitle(title = stringResource(R.string.artists))
            }
            item(key = "artists-search") {
                LibrarySearchField(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = stringResource(R.string.search_in_artists),
                )
            }

            if (entries.isEmpty()) {
                item(key = "artists-empty") {
                    MessageState(
                        message = if (query.isNotBlank()) {
                            stringResource(R.string.nothing_matches, query)
                        } else {
                            stringResource(R.string.no_local_audio_found)
                        },
                    )
                }
            }

            items(
                items = entries,
                key = { it.key },
            ) { entry ->
                when (entry) {
                    is ArtistsListEntry.Header -> {
                        LibrarySectionLetterHeader(
                            letter = entry.letter,
                            leadingInset = PAGE_GUTTER + ARTIST_AVATAR_SIZE + ARTIST_ROW_GAP,
                        )
                    }
                    is ArtistsListEntry.RowItem -> {
                        ArtistDirectoryRow(
                            item = entry.item,
                            onClick = { onOpenArtist(entry.item.group) },
                            onLongPress = { onLongPressArtist(entry.item.group) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistDirectoryRow(
    item: ArtistCatalogItem,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
                .contextClick(onLongPress)
                .padding(horizontal = PAGE_GUTTER, vertical = 9.dp),
        ) {
            ArtistAvatar(
                artistName = item.group.title,
                artworkUrl = item.artworkUrl,
                modifier = Modifier
                    .size(ARTIST_AVATAR_SIZE)
                    .cardZoomSource(
                        browseId = item.group.browseId,
                        cornerRadius = 26.dp,
                        isCircle = true,
                    ),
            )
            Spacer(Modifier.width(ARTIST_ROW_GAP))
            Text(
                text = item.group.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        LibraryHairlineDivider(startIndent = PAGE_GUTTER + ARTIST_AVATAR_SIZE + ARTIST_ROW_GAP)
    }
}

@Composable
fun ArtistsSortMenuOverlay(
    hazeState: HazeState,
    selected: ArtistsSort,
    onSelect: (ArtistsSort) -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedLibraryMenu(hazeState = hazeState, onDismiss = onDismiss) {
        ArtistsSort.entries.forEach { option ->
            val label = when (option) {
                ArtistsSort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
                ArtistsSort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
                ArtistsSort.SONG_COUNT_DESC -> stringResource(R.string.sort_song_count)
                ArtistsSort.ALBUM_COUNT_DESC -> stringResource(R.string.sort_album_count)
            }
            FrostedLibraryMenuRow(
                label = label,
                checked = option == selected,
                onClick = { onSelect(option) },
            )
        }
    }
}
