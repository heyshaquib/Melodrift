package dev.heyshaquib.melodrift.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.heyshaquib.melodrift.data.model.BrowseType
import dev.heyshaquib.melodrift.data.model.EntityType
import dev.heyshaquib.melodrift.data.model.ROW_ART_PX
import dev.heyshaquib.melodrift.data.model.SearchHistoryEntity
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.UiState
import dev.heyshaquib.melodrift.data.model.artworkAt
import dev.heyshaquib.melodrift.data.model.playingRowMatcher
import dev.heyshaquib.melodrift.sharedui.resources.Res
import dev.heyshaquib.melodrift.sharedui.resources.albums
import dev.heyshaquib.melodrift.sharedui.resources.artists
import dev.heyshaquib.melodrift.sharedui.resources.clear
import dev.heyshaquib.melodrift.sharedui.resources.playlists
import dev.heyshaquib.melodrift.sharedui.resources.remove
import dev.heyshaquib.melodrift.sharedui.resources.search_filter_albums
import dev.heyshaquib.melodrift.sharedui.resources.search_filter_all
import dev.heyshaquib.melodrift.sharedui.resources.search_filter_artists
import dev.heyshaquib.melodrift.sharedui.resources.search_filter_folders
import dev.heyshaquib.melodrift.sharedui.resources.search_filter_playlists
import dev.heyshaquib.melodrift.sharedui.resources.search_filter_songs
import dev.heyshaquib.melodrift.sharedui.resources.search_library_empty
import dev.heyshaquib.melodrift.sharedui.resources.search_library_hint
import dev.heyshaquib.melodrift.sharedui.resources.search_library_no_results
import dev.heyshaquib.melodrift.sharedui.resources.search_recent_searches
import dev.heyshaquib.melodrift.sharedui.resources.shelf_song_item
import dev.heyshaquib.melodrift.ui.components.MessageState
import dev.heyshaquib.melodrift.ui.components.PAGE_GUTTER
import dev.heyshaquib.melodrift.ui.components.PillSegmentedControl
import dev.heyshaquib.melodrift.ui.components.ROW_DIVIDER_INSET
import dev.heyshaquib.melodrift.ui.components.ROW_MORE_OUTSET
import dev.heyshaquib.melodrift.ui.components.RowMoreButton
import dev.heyshaquib.melodrift.ui.components.SearchField
import dev.heyshaquib.melodrift.ui.components.SongRow
import dev.heyshaquib.melodrift.ui.components.longPressMenuClickable
import dev.heyshaquib.melodrift.ui.components.songListSkeleton
import dev.heyshaquib.melodrift.ui.components.thumbnailBorder
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import dev.heyshaquib.melodrift.ui.motion.MornyeMotion
import dev.heyshaquib.melodrift.ui.motion.cardZoomSource
import dev.heyshaquib.melodrift.ui.motion.mornyeLoadedReveal
import dev.heyshaquib.melodrift.ui.motion.rememberMornyeLoadedAlphaState
import dev.heyshaquib.melodrift.ui.motion.rememberMotionPace
import dev.heyshaquib.melodrift.ui.motion.rememberReduceMotion
import org.jetbrains.compose.resources.stringResource

enum class LocalSearchFilter {
    ALL,
    SONGS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS,
    FOLDERS,
}

data class LocalSearchGroup(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val type: BrowseType,
)

data class LocalSearchResults(
    val songs: List<Song> = emptyList(),
    val albums: List<LocalSearchGroup> = emptyList(),
    val artists: List<LocalSearchGroup> = emptyList(),
    val playlists: List<LocalSearchGroup> = emptyList(),
    val folders: List<LocalSearchGroup> = emptyList(),
) {
    val isEmpty: Boolean
        get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && playlists.isEmpty() && folders.isEmpty()
}

/**
 * Local-only music search across tracks, albums, artists, playlists, and folders on device.
 */
@Composable
fun SearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    currentSong: Song?,
    isPlaying: Boolean,
    listState: LazyListState,
    scrollResetTrigger: Int,
    focusRequested: Boolean,
    onFocusHandled: () -> Unit,
    libraryResults: UiState<List<Song>>?,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues,
    topPadding: Dp,
    showField: Boolean = true,
    localSearchResults: UiState<LocalSearchResults>? = null,
    activeFilter: LocalSearchFilter = LocalSearchFilter.ALL,
    onFilterChange: (LocalSearchFilter) -> Unit = {},
    recentHistory: List<SearchHistoryEntity> = emptyList(),
    onHistoryClick: (SearchHistoryEntity) -> Unit = {},
    onHistoryRemove: (String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onGroupClick: (LocalSearchGroup) -> Unit = {},
    onGroupLongPress: ((LocalSearchGroup) -> Unit)? = null,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(focusRequested) {
        if (focusRequested && showField) {
            focusRequester.requestFocus()
            keyboardController?.show()
            onFocusHandled()
        }
    }
    LaunchedEffect(scrollResetTrigger) {
        if (scrollResetTrigger > 0) listState.scrollToItem(0)
    }

    val effectiveResults: UiState<LocalSearchResults>? = when {
        localSearchResults != null -> localSearchResults
        libraryResults is UiState.Success -> UiState.Success(LocalSearchResults(songs = libraryResults.data))
        libraryResults is UiState.Loading -> UiState.Loading
        libraryResults is UiState.Error -> UiState.Error(libraryResults.message)
        else -> null
    }

    val filterLabels = listOf(
        stringResource(Res.string.search_filter_all),
        stringResource(Res.string.search_filter_songs),
        stringResource(Res.string.search_filter_albums),
        stringResource(Res.string.search_filter_artists),
        stringResource(Res.string.search_filter_playlists),
        stringResource(Res.string.search_filter_folders),
    )

    val reduceMotion = rememberReduceMotion()
    val pace = rememberMotionPace()
    val loadedResultsAlpha = rememberMornyeLoadedAlphaState(
        isLoading = effectiveResults is UiState.Loading,
        reduceMotion = reduceMotion,
        pace = pace,
    )
    val resultsRevealModifier = Modifier.mornyeLoadedReveal(loadedResultsAlpha)
    Column(
        modifier = modifier
            .fillMaxSize()
            .animateContentSize(
                animationSpec = if (reduceMotion) snap() else MornyeMotion.standardSpring(pace),
            ),
    ) {
        if (showField) {
            Column(modifier = Modifier.padding(top = topPadding)) {
                SearchField(
                    query = query,
                    onQueryChange = onQueryChange,
                    onSubmit = onSubmit,
                    focusRequester = focusRequester,
                    placeholder = stringResource(Res.string.search_library_hint),
                    modifier = Modifier.padding(start = PAGE_GUTTER, end = PAGE_GUTTER, bottom = 4.dp),
                )
            }
        }

        if (query.isNotBlank()) {
            PillSegmentedControl(
                options = filterLabels,
                selectedIndex = activeFilter.ordinal,
                onSelect = { onFilterChange(LocalSearchFilter.entries[it]) },
                modifier = Modifier
                    .padding(top = if (showField) 4.dp else topPadding)
                    .padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(
                top = if (showField || query.isNotBlank()) 0.dp else topPadding,
                bottom = contentPadding.calculateBottomPadding(),
            ),
        ) {
            if (query.isBlank()) {
                if (recentHistory.isEmpty()) {
                    item(key = "library:empty") {
                        MessageState(stringResource(Res.string.search_library_empty))
                    }
                } else {
                    recentSearchSection(
                        recent = recentHistory,
                        onClick = onHistoryClick,
                        onRemove = onHistoryRemove,
                        onClear = onClearHistory,
                    )
                }
            } else {
                multiEntitySearchResults(
                    query = query.trim(),
                    results = effectiveResults,
                    filter = activeFilter,
                    currentSong = currentSong,
                    isPlaying = isPlaying,
                    onSongClick = onSongClick,
                    onSongLongPress = onSongLongPress,
                    onSongSwipe = onSongSwipe,
                    onGroupClick = onGroupClick,
                    onGroupLongPress = onGroupLongPress,
                    revealModifier = resultsRevealModifier,
                )
            }
        }
    }
}

private fun LazyListScope.recentSearchSection(
    recent: List<SearchHistoryEntity>,
    onClick: (SearchHistoryEntity) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
    item(key = "history:header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PAGE_GUTTER, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.search_recent_searches),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(Res.string.clear),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onClear)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
    itemsIndexed(recent, key = { index, item -> "history_${item.id}_$index" }) { index, entry ->
        RecentHistoryRow(
            entry = entry,
            onClick = { onClick(entry) },
            onRemove = { onRemove(entry.id) },
        )
        if (index < recent.lastIndex) {
            HorizontalDivider(
                modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun RecentHistoryRow(
    entry: SearchHistoryEntity,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val isQuery = entry.id.startsWith("q:")
    val isArtist = entry.entityType == EntityType.ARTIST
    val shape = if (isArtist) CircleShape else RoundedCornerShape(8.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = PAGE_GUTTER, end = PAGE_GUTTER - ROW_MORE_OUTSET, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val icon = when {
                isQuery -> Icons.Rounded.History
                isArtist -> Icons.Rounded.Person
                entry.entityType == EntityType.ALBUM -> Icons.Rounded.Album
                entry.entityType == EntityType.PLAYLIST -> Icons.AutoMirrored.Rounded.QueueMusic
                entry.entityType == EntityType.OTHER -> Icons.Rounded.Folder
                else -> Icons.Rounded.MusicNote
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            if (entry.artworkUrl != null) {
                AsyncImage(
                    model = entry.artworkUrl.artworkAt(ROW_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!isQuery && entry.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(Res.string.remove),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun LazyListScope.multiEntitySearchResults(
    query: String,
    results: UiState<LocalSearchResults>?,
    filter: LocalSearchFilter,
    currentSong: Song?,
    isPlaying: Boolean,
    onSongClick: (List<Song>, Int) -> Unit,
    onSongLongPress: (Song) -> Unit,
    onSongSwipe: (Song) -> Unit,
    onGroupClick: (LocalSearchGroup) -> Unit,
    onGroupLongPress: ((LocalSearchGroup) -> Unit)?,
    revealModifier: Modifier = Modifier,
) {
    when (results) {
        null -> item(key = "library:empty") {
            MessageState(stringResource(Res.string.search_library_empty))
        }
        UiState.Loading -> songListSkeleton(keyPrefix = "skeleton:search:library")
        is UiState.Error -> item(key = "library:error") { MessageState(results.message) }
        is UiState.Success -> {
            val data = results.data
            val songs = if (filter == LocalSearchFilter.ALL || filter == LocalSearchFilter.SONGS) data.songs else emptyList()
            val albums = if (filter == LocalSearchFilter.ALL || filter == LocalSearchFilter.ALBUMS) data.albums else emptyList()
            val artists = if (filter == LocalSearchFilter.ALL || filter == LocalSearchFilter.ARTISTS) data.artists else emptyList()
            val playlists = if (filter == LocalSearchFilter.ALL || filter == LocalSearchFilter.PLAYLISTS) data.playlists else emptyList()
            val folders = if (filter == LocalSearchFilter.ALL || filter == LocalSearchFilter.FOLDERS) data.folders else emptyList()

            val hasAny = songs.isNotEmpty() || albums.isNotEmpty() || artists.isNotEmpty() ||
                playlists.isNotEmpty() || folders.isNotEmpty()
            if (!hasAny) {
                item(key = "library:no-match") {
                    MessageState(stringResource(Res.string.search_library_no_results, query))
                }
                return
            }

            val showHeaders = filter == LocalSearchFilter.ALL
            val groupCap = if (filter == LocalSearchFilter.ALL) 4 else Int.MAX_VALUE

            if (artists.isNotEmpty()) {
                searchGroupSection(
                    items = artists.take(groupCap),
                    keyPrefix = "search_artist",
                    headerKey = "hdr:artists",
                    headerRes = Res.string.artists,
                    showHeader = showHeaders,
                    revealModifier = revealModifier,
                    onGroupClick = onGroupClick,
                    onGroupLongPress = onGroupLongPress,
                )
            }
            if (albums.isNotEmpty()) {
                searchGroupSection(
                    items = albums.take(groupCap),
                    keyPrefix = "search_album",
                    headerKey = "hdr:albums",
                    headerRes = Res.string.albums,
                    showHeader = showHeaders,
                    revealModifier = revealModifier,
                    onGroupClick = onGroupClick,
                    onGroupLongPress = onGroupLongPress,
                )
            }
            if (playlists.isNotEmpty()) {
                searchGroupSection(
                    items = playlists.take(groupCap),
                    keyPrefix = "search_playlist",
                    headerKey = "hdr:playlists",
                    headerRes = Res.string.playlists,
                    showHeader = showHeaders,
                    revealModifier = revealModifier,
                    onGroupClick = onGroupClick,
                    onGroupLongPress = onGroupLongPress,
                )
            }
            if (folders.isNotEmpty()) {
                searchGroupSection(
                    items = folders.take(groupCap),
                    keyPrefix = "search_folder",
                    headerKey = "hdr:folders",
                    headerRes = Res.string.search_filter_folders,
                    showHeader = showHeaders,
                    revealModifier = revealModifier,
                    onGroupClick = onGroupClick,
                    onGroupLongPress = onGroupLongPress,
                )
            }
            if (songs.isNotEmpty()) {
                if (showHeaders && (artists.isNotEmpty() || albums.isNotEmpty() || playlists.isNotEmpty() || folders.isNotEmpty())) {
                    searchSectionHeader(key = "hdr:songs", titleRes = Res.string.search_filter_songs, modifier = revealModifier)
                }
                val isCurrentRow = playingRowMatcher(songs, currentSong)
                itemsIndexed(songs, key = { index, song -> "library_${song.videoId}_$index" }) { index, song ->
                    Column(revealModifier) {
                        SongRow(
                            song = song,
                            onClick = { onSongClick(songs, index) },
                            onLongPress = { onSongLongPress(song) },
                            onSwipeToQueue = { onSongSwipe(song) },
                            isCurrent = isCurrentRow(song),
                            isPlaying = isCurrentRow(song) && isPlaying,
                            searchPlayingStyle = true,
                        )
                        if (index < songs.lastIndex) SearchRowDivider()
                    }
                }
            }
        }
    }
}

private fun LazyListScope.searchGroupSection(
    items: List<LocalSearchGroup>,
    keyPrefix: String,
    headerKey: String,
    headerRes: org.jetbrains.compose.resources.StringResource,
    showHeader: Boolean,
    revealModifier: Modifier,
    onGroupClick: (LocalSearchGroup) -> Unit,
    onGroupLongPress: ((LocalSearchGroup) -> Unit)?,
) {
    if (showHeader) searchSectionHeader(key = headerKey, titleRes = headerRes, modifier = revealModifier)
    itemsIndexed(items, key = { index, g -> "${keyPrefix}_${g.browseId}_$index" }) { index, group ->
        Column(revealModifier) {
            SearchGroupRow(group, onGroupClick, onGroupLongPress)
            if (index < items.lastIndex) SearchRowDivider()
        }
    }
}

private fun LazyListScope.searchSectionHeader(
    key: String,
    titleRes: org.jetbrains.compose.resources.StringResource,
    modifier: Modifier = Modifier,
) {
    item(key = key) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = modifier.padding(horizontal = PAGE_GUTTER, vertical = 10.dp),
        )
    }
}

@Composable
private fun SearchRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outline,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SearchGroupRow(
    group: LocalSearchGroup,
    onClick: (LocalSearchGroup) -> Unit,
    onLongPress: ((LocalSearchGroup) -> Unit)?,
) {
    val isArtist = group.type == BrowseType.ARTIST
    val shape = if (isArtist) CircleShape else RoundedCornerShape(8.dp)
    val icon = when (group.type) {
        BrowseType.ARTIST -> Icons.Rounded.Person
        BrowseType.ALBUM -> Icons.Rounded.Album
        BrowseType.PLAYLIST -> Icons.AutoMirrored.Rounded.QueueMusic
        BrowseType.OTHER -> Icons.Rounded.Folder
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .longPressMenuClickable(
                onClick = { onClick(group) },
                onLongClick = onLongPress?.let { { it(group) } },
                liftPadding = PaddingValues(horizontal = PAGE_GUTTER),
            )
            .padding(horizontal = PAGE_GUTTER, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .cardZoomSource(browseId = group.browseId, cornerRadius = 8.dp, isCircle = isArtist)
                .clip(shape)
                .thumbnailBorder(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
            if (group.thumbnailUrl != null) {
                AsyncImage(
                    model = group.thumbnailUrl.artworkAt(ROW_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = group.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (group.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = group.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (onLongPress != null && group.type != BrowseType.ARTIST) {
            RowMoreButton(onClick = { onLongPress(group) })
        }
    }
}
