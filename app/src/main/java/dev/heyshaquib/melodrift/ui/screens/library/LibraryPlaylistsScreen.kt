package dev.heyshaquib.melodrift.ui.screens.library

import androidx.compose.foundation.ExperimentalFoundationApi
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
import dev.heyshaquib.melodrift.ui.motion.cardZoomSource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.LocalGroup
import dev.heyshaquib.melodrift.data.OfflinePlaylist
import dev.heyshaquib.melodrift.data.library.LocalLibraryCatalog
import dev.heyshaquib.melodrift.data.library.MadeForYouEntry
import dev.heyshaquib.melodrift.data.settings.AppSettings
import dev.heyshaquib.melodrift.data.settings.PlaylistsSort
import dev.heyshaquib.melodrift.data.toGroup
import dev.heyshaquib.melodrift.ui.components.MessageState
import dev.heyshaquib.melodrift.ui.components.PAGE_GUTTER
import dev.heyshaquib.melodrift.ui.components.contextClick
import dev.heyshaquib.melodrift.ui.components.longPressMenuClickable

private val PIN_STAR_COLOR = Color(0xFFF5B700)
private val COVER_SIZE = 60.dp
private val GUTTER_STAR_SLOT = 18.dp
private val ROW_START_GUTTER = 6.dp
private val ROW_ART_GAP = 14.dp

/**
 * Apple-Music-matched Playlists screen with New Playlist / Sort / More actions, inline search,
 * pinned star left gutter, unified Favourite Songs star art, and Replay playlist rows.
 */
@Composable
fun LibraryPlaylistsScreen(
    playlists: List<OfflinePlaylist>,
    madeForYouItems: List<MadeForYouEntry>,
    pinnedPlaylists: List<String>,
    sort: PlaylistsSort,
    showReplayInPlaylists: Boolean,
    contentPadding: PaddingValues,
    onOpenPlaylist: (LocalGroup) -> Unit,
    onLongPressPlaylist: (LocalGroup) -> Unit,
    onOpenReplayMix: (MadeForYouEntry) -> Unit,
    onLongPressReplayMix: (MadeForYouEntry) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    var query by rememberSaveable { mutableStateOf("") }
    val scroller = rememberListFastScrollerAdapter(listState)

    val sortedPlaylists = remember(playlists, sort, pinnedPlaylists, query) {
        LocalLibraryCatalog.sortPlaylists(
            playlists = playlists,
            sort = sort,
            pinnedBrowseIds = pinnedPlaylists,
            query = query,
        )
    }

    val replayRows = remember(madeForYouItems, showReplayInPlaylists, query) {
        if (!showReplayInPlaylists) {
            emptyList()
        } else {
            val trimmed = query.trim()
            madeForYouItems
                .filter { it.isReplay }
                .filter { trimmed.isEmpty() || it.title.contains(trimmed, ignoreCase = true) }
        }
    }

    LibraryFastScrollerBox(
        adapter = scroller,
        sectionLabelForIndex = { idx ->
            val playlistIdx = idx - 2
            sortedPlaylists.getOrNull(playlistIdx)?.title?.let { LocalLibraryCatalog.sectionIndexLetter(it).toString() }
        },
        contentPadding = contentPadding,
        alwaysShowWhenScrollable = false,
        modifier = modifier,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
        ) {
            item(key = "playlists-title") {
                LibraryPageTitle(title = stringResource(R.string.playlists))
            }
            item(key = "playlists-search") {
                LibrarySearchField(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = stringResource(R.string.search_in_playlists),
                )
            }

            if (sortedPlaylists.isEmpty() && replayRows.isEmpty()) {
                item(key = "playlists-empty") {
                    MessageState(
                        message = if (query.isNotBlank()) {
                            stringResource(R.string.nothing_matches, query)
                        } else {
                            stringResource(R.string.no_playlists_yet)
                        },
                    )
                }
            }

            items(
                items = sortedPlaylists,
                key = { it.browseId },
            ) { playlist ->
                val isPinned = playlist.isLiked || playlist.browseId in pinnedPlaylists
                val group = remember(playlist) { playlist.toGroup() }
                val coverUrls = remember(playlist) {
                    playlist.songs.mapNotNull { it.thumbnailUrl }.distinct().take(4)
                }
                val subtitle = if (playlist.isLiked && playlist.songs.isEmpty()) {
                    ""
                } else {
                    pluralStringResource(R.plurals.song_count_plural, playlist.songs.size, playlist.songs.size)
                }
                PlaylistRow(
                    title = playlist.title,
                    subtitle = subtitle,
                    pinned = isPinned,
                    zoomBrowseId = group.browseId,
                    onClick = { onOpenPlaylist(group) },
                    onLongPress = { onLongPressPlaylist(group) },
                    cover = {
                        PlaylistCoverArtwork(
                            coverUrls = coverUrls,
                            isLiked = playlist.isLiked,
                            modifier = Modifier.size(COVER_SIZE),
                            cornerRadius = 8.dp,
                        )
                    },
                )
            }

            items(
                items = replayRows,
                key = { "playlist-${it.browseId}" },
            ) { mix ->
                PlaylistRow(
                    title = mix.title,
                    subtitle = mix.subtitle,
                    pinned = false,
                    zoomBrowseId = mix.browseId,
                    onClick = { onOpenReplayMix(mix) },
                    onLongPress = { onLongPressReplayMix(mix) },
                    cover = {
                        ReplayMixArtwork(
                            kind = mix.artworkKind,
                            modifier = Modifier.size(COVER_SIZE),
                            cornerRadius = 8.dp,
                            compactBadge = true,
                        )
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistRow(
    title: String,
    subtitle: String,
    pinned: Boolean,
    zoomBrowseId: String? = null,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    cover: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
                .contextClick(onLongPress)
                .padding(start = ROW_START_GUTTER, end = PAGE_GUTTER, top = 8.dp, bottom = 8.dp),
        ) {
            Box(
                modifier = Modifier.width(GUTTER_STAR_SLOT),
                contentAlignment = Alignment.Center,
            ) {
                if (pinned) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = stringResource(R.string.pinned),
                        tint = PIN_STAR_COLOR,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
            Box(Modifier.cardZoomSource(browseId = zoomBrowseId, cornerRadius = 8.dp)) {
                cover()
            }
            Spacer(Modifier.width(ROW_ART_GAP))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
        }
        LibraryHairlineDivider(
            startIndent = ROW_START_GUTTER + GUTTER_STAR_SLOT + COVER_SIZE + ROW_ART_GAP,
        )
    }
}

@Composable
fun PlaylistsSortMenuOverlay(
    hazeState: HazeState,
    selected: PlaylistsSort,
    onSelect: (PlaylistsSort) -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedLibraryMenu(hazeState = hazeState, onDismiss = onDismiss) {
        PlaylistsSort.entries.forEach { option ->
            val label = when (option) {
                PlaylistsSort.DEFAULT -> stringResource(R.string.sort_default)
                PlaylistsSort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
                PlaylistsSort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
                PlaylistsSort.SONG_COUNT_DESC -> stringResource(R.string.sort_song_count)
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
fun PlaylistsMoreMenuOverlay(
    hazeState: HazeState,
    showReplay: Boolean,
    onToggleShowReplay: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedLibraryMenu(hazeState = hazeState, onDismiss = onDismiss) {
        FrostedLibraryMenuRow(
            label = stringResource(R.string.new_playlist),
            checked = false,
            onClick = {
                onDismiss()
                onCreatePlaylist()
            },
        )
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
        FrostedLibraryMenuRow(
            label = stringResource(R.string.show_replay_playlists),
            checked = showReplay,
            onClick = {
                onToggleShowReplay()
                onDismiss()
            },
        )
    }
}
