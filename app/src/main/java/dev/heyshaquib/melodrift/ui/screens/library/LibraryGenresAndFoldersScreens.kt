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
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Folder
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.LocalGroup
import dev.heyshaquib.melodrift.data.library.GenreCatalogItem
import dev.heyshaquib.melodrift.data.library.LocalLibraryCatalog
import dev.heyshaquib.melodrift.data.model.BrowseType
import dev.heyshaquib.melodrift.data.model.ROW_ART_PX
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.artworkAt
import dev.heyshaquib.melodrift.data.settings.GenresSort
import dev.heyshaquib.melodrift.data.settings.LocalMusicSort
import dev.heyshaquib.melodrift.ui.components.CoverPlaceholder
import dev.heyshaquib.melodrift.ui.components.MessageState
import dev.heyshaquib.melodrift.ui.components.PAGE_GUTTER
import dev.heyshaquib.melodrift.ui.components.contextClick
import dev.heyshaquib.melodrift.ui.components.longPressMenuClickable
import dev.heyshaquib.melodrift.ui.components.thumbnailBorder
import dev.heyshaquib.melodrift.ui.icons.MelodriftIcons

private val CATEGORY_COVER_SIZE = 54.dp
private val CATEGORY_GAP = 14.dp

@Composable
fun LibraryGenresScreen(
    songs: List<Song>,
    genresByKey: Map<String, String>,
    sort: GenresSort,
    contentPadding: PaddingValues,
    onOpenGenre: (LocalGroup) -> Unit,
    onLongPressGenre: (LocalGroup) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    var query by rememberSaveable { mutableStateOf("") }

    val genres = remember(songs, genresByKey) {
        LocalLibraryCatalog.buildGenreEntries(songs = songs, genresByKey = genresByKey)
    }
    val displayed = remember(genres, sort, query) {
        LocalLibraryCatalog.sortGenres(items = genres, sort = sort, query = query)
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "genres-title") { LibraryPageTitle(stringResource(R.string.library_genres)) }
        item(key = "genres-search") {
            LibrarySearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = stringResource(R.string.search_in_genres),
            )
        }
        if (displayed.isEmpty()) {
            item(key = "genres-empty") {
                MessageState(
                    message = if (query.isNotBlank()) {
                        stringResource(R.string.nothing_matches, query)
                    } else {
                        stringResource(R.string.profile_taste_empty)
                    },
                )
            }
        }
        items(displayed, key = { it.browseId }) { item ->
            GenreRow(
                item = item,
                onClick = { onOpenGenre(item.toLocalGroup()) },
                onLongPress = { onLongPressGenre(item.toLocalGroup()) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GenreRow(
    item: GenreCatalogItem,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val countLabel = pluralStringResource(R.plurals.song_count_plural, item.songs.size, item.songs.size)
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
                .contextClick(onLongPress)
                .padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(CATEGORY_COVER_SIZE)
                    .clip(shape)
                    .thumbnailBorder(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                CoverPlaceholder(Icons.Rounded.Category, Modifier.fillMaxSize())
                val firstCover = item.artworkUrls.firstOrNull()
                if (firstCover != null) {
                    AsyncImage(
                        model = firstCover.artworkAt(ROW_ART_PX),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.width(CATEGORY_GAP))
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = MelodriftIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(16.dp),
            )
        }
        LibraryHairlineDivider(startIndent = PAGE_GUTTER + CATEGORY_COVER_SIZE + CATEGORY_GAP)
    }
}

@Composable
fun LibraryFoldersScreen(
    songs: List<Song>,
    sort: LocalMusicSort,
    contentPadding: PaddingValues,
    onOpenFolder: (LocalGroup) -> Unit,
    onLongPressFolder: (LocalGroup) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    var query by rememberSaveable { mutableStateOf("") }

    val folders = remember(songs, sort, query) {
        LocalLibraryCatalog.filterAndSortFolders(songs = songs, sort = sort, query = query)
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "folders-title") { LibraryPageTitle(stringResource(R.string.library_folders)) }
        item(key = "folders-search") {
            LibrarySearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = stringResource(R.string.search_in_folders),
            )
        }
        if (folders.isEmpty()) {
            item(key = "folders-empty") {
                MessageState(
                    message = if (query.isNotBlank()) {
                        stringResource(R.string.nothing_matches, query)
                    } else {
                        stringResource(R.string.no_local_folders)
                    },
                )
            }
        }
        items(folders, key = { it.browseId }) { folder ->
            FolderRow(
                group = folder,
                onClick = { onOpenFolder(folder) },
                onLongPress = { onLongPressFolder(folder) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderRow(
    group: LocalGroup,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val countLabel = pluralStringResource(R.plurals.song_count_plural, group.songs.size, group.songs.size)
    val subtitle = listOfNotNull(group.subtitle.takeIf { it.isNotBlank() }, countLabel).joinToString(" · ")
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
                .contextClick(onLongPress)
                .padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(CATEGORY_COVER_SIZE)
                    .clip(shape)
                    .thumbnailBorder(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                CoverPlaceholder(Icons.Rounded.Folder, Modifier.fillMaxSize())
                if (group.thumbnailUrl != null) {
                    AsyncImage(
                        model = group.thumbnailUrl.artworkAt(ROW_ART_PX),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.width(CATEGORY_GAP))
            Column(Modifier.weight(1f)) {
                Text(
                    text = group.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = MelodriftIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(16.dp),
            )
        }
        LibraryHairlineDivider(startIndent = PAGE_GUTTER + CATEGORY_COVER_SIZE + CATEGORY_GAP)
    }
}

@Composable
fun GenresSortMenuOverlay(
    hazeState: HazeState,
    selected: GenresSort,
    onSelect: (GenresSort) -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedLibraryMenu(hazeState = hazeState, onDismiss = onDismiss) {
        GenresSort.entries.forEach { option ->
            val label = when (option) {
                GenresSort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
                GenresSort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
                GenresSort.TRACK_COUNT_DESC -> stringResource(R.string.sort_song_count)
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
fun FoldersSortMenuOverlay(
    hazeState: HazeState,
    selected: LocalMusicSort,
    onSelect: (LocalMusicSort) -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedLibraryMenu(hazeState = hazeState, onDismiss = onDismiss) {
        LocalMusicSort.entries.forEach { option ->
            val label = when (option) {
                LocalMusicSort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
                LocalMusicSort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
                LocalMusicSort.DATE_ADDED -> stringResource(R.string.sort_date_added)
                LocalMusicSort.DATE_MODIFIED -> stringResource(R.string.sort_date_modified)
            }
            FrostedLibraryMenuRow(
                label = label,
                checked = option == selected,
                onClick = { onSelect(option) },
            )
        }
    }
}

private fun GenreCatalogItem.toLocalGroup(): LocalGroup = LocalGroup(
    browseId = browseId,
    title = name,
    subtitle = "",
    thumbnailUrl = artworkUrls.firstOrNull(),
    type = BrowseType.PLAYLIST,
    songs = songs,
)
