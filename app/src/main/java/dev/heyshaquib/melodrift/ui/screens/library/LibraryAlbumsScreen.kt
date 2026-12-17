package dev.heyshaquib.melodrift.ui.screens.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import dev.heyshaquib.melodrift.ui.motion.MornyeMotion
import dev.heyshaquib.melodrift.ui.motion.PROGRESS_VISIBILITY_THRESHOLD
import dev.heyshaquib.melodrift.ui.motion.cardZoomSource
import dev.heyshaquib.melodrift.ui.motion.cardZoomTapTarget
import dev.heyshaquib.melodrift.ui.motion.rememberMotionPace
import dev.heyshaquib.melodrift.ui.motion.rememberReduceMotion
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.chrisbanes.haze.HazeState
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.LocalGroup
import dev.heyshaquib.melodrift.data.library.AlbumCatalogItem
import dev.heyshaquib.melodrift.data.library.LocalLibraryCatalog
import dev.heyshaquib.melodrift.data.model.CARD_ART_PX
import dev.heyshaquib.melodrift.data.model.ROW_ART_PX
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.artworkAt
import dev.heyshaquib.melodrift.data.settings.AlbumsSort
import dev.heyshaquib.melodrift.data.settings.LibraryViewType
import dev.heyshaquib.melodrift.ui.components.CoverPlaceholder
import dev.heyshaquib.melodrift.ui.components.LIBRARY_GRID_SPACING
import dev.heyshaquib.melodrift.ui.components.MessageState
import dev.heyshaquib.melodrift.ui.components.PAGE_GUTTER
import dev.heyshaquib.melodrift.ui.components.contextClick
import dev.heyshaquib.melodrift.ui.components.libraryGrid
import dev.heyshaquib.melodrift.ui.components.longPressMenuClickable
import dev.heyshaquib.melodrift.ui.components.thumbnailBorder
import dev.heyshaquib.melodrift.ui.icons.MelodriftIcons

private sealed interface AlbumsFeedEntry {
    val key: String
    val sectionLetter: Char

    data class Header(val letter: Char) : AlbumsFeedEntry {
        override val key: String get() = "header:$letter"
        override val sectionLetter: Char get() = letter
    }

    data class Card(
        val item: AlbumCatalogItem,
        override val sectionLetter: Char,
    ) : AlbumsFeedEntry {
        override val key: String get() = item.group.browseId
    }
}

/**
 * Apple-Music-matched Albums screen: inline Search in Albums, Play / Shuffle pills, A-Z section
 * headers, draggable fast scroller, and 2-column square album artwork grid (with List View option).
 */
@Composable
fun LibraryAlbumsScreen(
    songs: List<Song>,
    yearsByKey: Map<String, Int>,
    sort: AlbumsSort,
    viewType: LibraryViewType,
    contentPadding: PaddingValues,
    onOpenAlbum: (LocalGroup) -> Unit,
    onLongPressAlbum: (LocalGroup) -> Unit,
    onPlaySongs: (List<Song>) -> Unit,
    onShuffleSongs: (List<Song>) -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    listState: LazyListState = rememberLazyListState(),
) {
    var query by rememberSaveable { mutableStateOf("") }

    val allAlbums = remember(songs, yearsByKey) {
        LocalLibraryCatalog.buildAlbumEntries(songs = songs, yearsByKey = yearsByKey)
    }
    val sortedAlbums = remember(allAlbums, sort, query) {
        LocalLibraryCatalog.sortAlbums(items = allAlbums, sort = sort, query = query)
    }
    val allPlayableSongs = remember(sortedAlbums) {
        sortedAlbums.flatMap { it.group.songs }.distinctBy(LocalLibraryCatalog::songKey)
    }

    val useSectionHeaders = sort == AlbumsSort.TITLE_ASC ||
        sort == AlbumsSort.TITLE_DESC ||
        sort == AlbumsSort.ARTIST_ASC

    val entries = remember(sortedAlbums, useSectionHeaders, sort) {
        if (!useSectionHeaders) {
            sortedAlbums.map {
                AlbumsFeedEntry.Card(it, LocalLibraryCatalog.sectionIndexLetter(it.group.title))
            }
        } else {
            val sections = LocalLibraryCatalog.sectionize(
                items = sortedAlbums,
                descending = sort == AlbumsSort.TITLE_DESC,
                keySelector = { item ->
                    if (sort == AlbumsSort.ARTIST_ASC) item.group.subtitle else item.group.title
                },
            )
            buildList<AlbumsFeedEntry> {
                sections.forEach { sec ->
                    add(AlbumsFeedEntry.Header(sec.letter))
                    sec.items.forEach { add(AlbumsFeedEntry.Card(it, sec.letter)) }
                }
            }
        }
    }

    if (viewType == LibraryViewType.GRID) {
        val scroller = rememberGridFastScrollerAdapter(gridState)
        val reduceMotion = rememberReduceMotion()
        val pace = rememberMotionPace()
        val haptics = LocalHapticFeedback.current
        var userPinchedColumns by rememberSaveable { mutableIntStateOf(0) }
        BoxWithConstraints(modifier.fillMaxSize()) {
            val defaultColumns = libraryGrid(maxWidth - PAGE_GUTTER * 2).columns.coerceAtLeast(2)
            val minCols = 2
            val maxCols = (defaultColumns + 1).coerceIn(3, 5)
            val columns = if (userPinchedColumns in minCols..maxCols) userPinchedColumns else defaultColumns

            val gridPulse = remember { Animatable(1f) }
            var prevColumns by remember { mutableIntStateOf(columns) }
            LaunchedEffect(columns) {
                if (prevColumns != columns) {
                    prevColumns = columns
                    if (!reduceMotion) {
                        gridPulse.snapTo(0.94f)
                        gridPulse.animateTo(
                            targetValue = 1f,
                            animationSpec = MornyeMotion.glassMorphSpring(
                                pace = pace,
                                visibilityThreshold = PROGRESS_VISIBILITY_THRESHOLD,
                            ),
                        )
                    } else {
                        gridPulse.snapTo(1f)
                    }
                }
            }

            LibraryFastScrollerBox(
                adapter = scroller,
                sectionLabelForIndex = { idx ->
                    val entryIdx = (idx - 3).coerceAtLeast(0)
                    entries.getOrNull(entryIdx)?.sectionLetter?.toString()
                },
                contentPadding = contentPadding,
                modifier = Modifier.pointerInput(columns, minCols, maxCols) {
                    awaitEachGesture {
                        var zoomAccum = 1f
                        var adjusted = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount == 0) break
                            if (pressedCount >= 2 && !adjusted) {
                                val zoomChange = event.calculateZoom()
                                if (zoomChange != 1f) {
                                    zoomAccum *= zoomChange
                                    if (zoomAccum >= 1.18f && columns > minCols) {
                                        userPinchedColumns = columns - 1
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        adjusted = true
                                        event.changes.forEach { it.consume() }
                                    } else if (zoomAccum <= 0.84f && columns < maxCols) {
                                        userPinchedColumns = columns + 1
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        adjusted = true
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                        }
                    }
                },
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = gridPulse.value
                            scaleY = gridPulse.value
                        },
                    contentPadding = PaddingValues(
                        start = PAGE_GUTTER,
                        end = PAGE_GUTTER,
                        top = contentPadding.calculateTopPadding(),
                        bottom = contentPadding.calculateBottomPadding(),
                    ),
                    horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    item(key = "albums-title", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(R.string.albums),
                            style = MaterialTheme.typography.displayLarge.copy(
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                    item(key = "albums-search", span = { GridItemSpan(maxLineSpan) }) {
                        LibrarySearchField(
                            query = query,
                            onQueryChange = { query = it },
                            placeholder = stringResource(R.string.search_in_albums),
                            horizontalPadding = 0.dp,
                        )
                    }
                    item(key = "albums-actions", span = { GridItemSpan(maxLineSpan) }) {
                        LibraryPlayShuffleRow(
                            onPlay = { onPlaySongs(allPlayableSongs) },
                            onShuffle = { onShuffleSongs(allPlayableSongs) },
                            enabled = allPlayableSongs.isNotEmpty(),
                            horizontalPadding = 0.dp,
                        )
                    }

                    if (entries.isEmpty()) {
                        item(key = "albums-empty", span = { GridItemSpan(maxLineSpan) }) {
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
                        span = { entry ->
                            if (entry is AlbumsFeedEntry.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1)
                        },
                    ) { entry ->
                        when (entry) {
                            is AlbumsFeedEntry.Header -> {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(
                                        text = entry.letter.toString(),
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                        ),
                                        color = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                                    )
                                }
                            }
                            is AlbumsFeedEntry.Card -> {
                                AlbumTileCard(
                                    item = entry.item,
                                    onClick = { onOpenAlbum(entry.item.group) },
                                    onLongPress = { onLongPressAlbum(entry.item.group) },
                                    modifier = if (reduceMotion) {
                                        Modifier
                                    } else {
                                        Modifier.animateItem(
                                            placementSpec = MornyeMotion.glassMorphSpring(pace),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        val scroller = rememberListFastScrollerAdapter(listState)
        LibraryFastScrollerBox(
            adapter = scroller,
            sectionLabelForIndex = { idx ->
                val entryIdx = (idx - 3).coerceAtLeast(0)
                entries.getOrNull(entryIdx)?.sectionLetter?.toString()
            },
            contentPadding = contentPadding,
            modifier = modifier,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
            ) {
                item(key = "albums-title") { LibraryPageTitle(stringResource(R.string.albums)) }
                item(key = "albums-search") {
                    LibrarySearchField(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = stringResource(R.string.search_in_albums),
                    )
                }
                item(key = "albums-actions") {
                    LibraryPlayShuffleRow(
                        onPlay = { onPlaySongs(allPlayableSongs) },
                        onShuffle = { onShuffleSongs(allPlayableSongs) },
                        enabled = allPlayableSongs.isNotEmpty(),
                    )
                }
                if (entries.isEmpty()) {
                    item(key = "albums-empty") {
                        MessageState(
                            message = if (query.isNotBlank()) {
                                stringResource(R.string.nothing_matches, query)
                            } else {
                                stringResource(R.string.no_local_audio_found)
                            },
                        )
                    }
                }
                items(entries, key = { it.key }) { entry ->
                    when (entry) {
                        is AlbumsFeedEntry.Header -> LibrarySectionLetterHeader(letter = entry.letter)
                        is AlbumsFeedEntry.Card -> AlbumListRow(
                            item = entry.item,
                            onClick = { onOpenAlbum(entry.item.group) },
                            onLongPress = { onLongPressAlbum(entry.item.group) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumTileCard(
    item: AlbumCatalogItem,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    val art = item.group.thumbnailUrl ?: item.group.songs.firstNotNullOfOrNull { it.thumbnailUrl }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .cardZoomTapTarget(item.group.browseId)
            .longPressMenuClickable(onClick = onClick, onLongClick = onLongPress)
            .contextClick(onLongPress),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .cardZoomSource(browseId = item.group.browseId, cornerRadius = 10.dp)
                .clip(shape)
                .thumbnailBorder(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            CoverPlaceholder(Icons.Rounded.Album, Modifier.fillMaxSize())
            if (art != null) {
                AsyncImage(
                    model = art.artworkAt(CARD_ART_PX),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = item.group.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.group.subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.group.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumListRow(
    item: AlbumCatalogItem,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val art = item.group.thumbnailUrl ?: item.group.songs.firstNotNullOfOrNull { it.thumbnailUrl }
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
                    .size(54.dp)
                    .clip(shape)
                    .thumbnailBorder(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                CoverPlaceholder(Icons.Rounded.Album, Modifier.fillMaxSize())
                if (art != null) {
                    AsyncImage(
                        model = art.artworkAt(ROW_ART_PX),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.group.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = listOfNotNull(
                    item.group.subtitle.takeIf { it.isNotBlank() },
                    item.year?.toString(),
                ).joinToString(" · ")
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
            Icon(
                imageVector = MelodriftIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(16.dp),
            )
        }
        LibraryHairlineDivider(startIndent = PAGE_GUTTER + 54.dp + 14.dp)
    }
}

@Composable
fun AlbumsSortMenuOverlay(
    hazeState: HazeState,
    selected: AlbumsSort,
    onSelect: (AlbumsSort) -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedLibraryMenu(hazeState = hazeState, onDismiss = onDismiss) {
        AlbumsSort.entries.forEach { option ->
            val label = when (option) {
                AlbumsSort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
                AlbumsSort.TITLE_DESC -> stringResource(R.string.sort_title_descending)
                AlbumsSort.ARTIST_ASC -> stringResource(R.string.sort_artist_ascending)
                AlbumsSort.DATE_ADDED_DESC -> stringResource(R.string.sort_date_added)
                AlbumsSort.YEAR_DESC -> stringResource(R.string.sort_year_newest)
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
fun AlbumsMoreMenuOverlay(
    hazeState: HazeState,
    viewType: LibraryViewType,
    onToggleViewType: () -> Unit,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedLibraryMenu(hazeState = hazeState, onDismiss = onDismiss) {
        val isGrid = viewType == LibraryViewType.GRID
        FrostedLibraryMenuRow(
            label = stringResource(if (isGrid) R.string.switch_to_list_view else R.string.switch_to_grid_view),
            checked = false,
            icon = if (isGrid) MelodriftIcons.ListView else MelodriftIcons.GridView,
            onClick = {
                onToggleViewType()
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
