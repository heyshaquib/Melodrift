package dev.heyshaquib.melodrift.ui.screens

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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.library.MadeForYouEntry
import dev.heyshaquib.melodrift.data.settings.MadeForYouSort
import dev.heyshaquib.melodrift.ui.components.MessageState
import dev.heyshaquib.melodrift.ui.components.PAGE_GUTTER
import dev.heyshaquib.melodrift.ui.components.contextClick
import dev.heyshaquib.melodrift.ui.components.longPressMenuClickable
import dev.heyshaquib.melodrift.ui.screens.library.FrostedLibraryMenu
import dev.heyshaquib.melodrift.ui.screens.library.FrostedLibraryMenuRow
import dev.heyshaquib.melodrift.ui.screens.library.LibraryHairlineDivider
import dev.heyshaquib.melodrift.ui.screens.library.LibraryPageTitle
import dev.heyshaquib.melodrift.ui.screens.library.LibrarySearchField
import dev.heyshaquib.melodrift.ui.screens.library.ReplayMixArtwork

private val MIX_ART_SIZE = 60.dp
private val MIX_ROW_GAP = 14.dp

/**
 * Made For You hub opened from Home's "Top Picks for You -> Show all", combining
 * offline Replay playlists and personalized mixes/stations with search and sort.
 */
@Composable
fun MadeForYouScreen(
    items: List<MadeForYouEntry>,
    sort: MadeForYouSort,
    contentPadding: PaddingValues,
    onOpenMix: (MadeForYouEntry) -> Unit,
    onLongPressMix: (MadeForYouEntry) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
) {
    var query by rememberSaveable { mutableStateOf("") }

    val displayed = remember(items, sort, query) {
        val trimmed = query.trim()
        val filtered = if (trimmed.isEmpty()) {
            items
        } else {
            items.filter { entry ->
                entry.title.contains(trimmed, ignoreCase = true) ||
                    entry.subtitle.contains(trimmed, ignoreCase = true)
            }
        }
        when (sort) {
            MadeForYouSort.DEFAULT -> filtered
            MadeForYouSort.TITLE_ASC -> filtered.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })
            MadeForYouSort.TRACK_COUNT_DESC -> filtered.sortedByDescending { it.songs.size }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        item(key = "made-for-you-title") {
            LibraryPageTitle(title = stringResource(R.string.made_for_you))
        }
        item(key = "made-for-you-search") {
            LibrarySearchField(
                query = query,
                onQueryChange = { query = it },
                placeholder = stringResource(R.string.search_in_made_for_you),
            )
        }

        if (displayed.isEmpty()) {
            item(key = "made-for-you-empty") {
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
            items = displayed,
            key = { it.browseId },
        ) { entry ->
            MadeForYouRow(
                entry = entry,
                onClick = { onOpenMix(entry) },
                onLongPress = { onLongPressMix(entry) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MadeForYouRow(
    entry: MadeForYouEntry,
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
            ReplayMixArtwork(
                kind = entry.artworkKind,
                modifier = Modifier.size(MIX_ART_SIZE),
                cornerRadius = 8.dp,
                compactBadge = true,
            )
            Spacer(Modifier.width(MIX_ROW_GAP))
            Column(Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.subtitle.isNotBlank()) {
                    Text(
                        text = entry.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        LibraryHairlineDivider(startIndent = PAGE_GUTTER + MIX_ART_SIZE + MIX_ROW_GAP)
    }
}

@Composable
fun MadeForYouSortMenuOverlay(
    hazeState: HazeState,
    selected: MadeForYouSort,
    onSelect: (MadeForYouSort) -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedLibraryMenu(hazeState = hazeState, onDismiss = onDismiss) {
        MadeForYouSort.entries.forEach { option ->
            val label = when (option) {
                MadeForYouSort.DEFAULT -> stringResource(R.string.sort_default)
                MadeForYouSort.TITLE_ASC -> stringResource(R.string.sort_title_ascending)
                MadeForYouSort.TRACK_COUNT_DESC -> stringResource(R.string.sort_song_count)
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
fun MadeForYouMoreMenuOverlay(
    hazeState: HazeState,
    onRefresh: () -> Unit,
    onOpenReplay: () -> Unit,
    onDismiss: () -> Unit,
) {
    FrostedLibraryMenu(hazeState = hazeState, onDismiss = onDismiss) {
        FrostedLibraryMenuRow(
            label = stringResource(R.string.replay),
            checked = false,
            onClick = {
                onDismiss()
                onOpenReplay()
            },
        )
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
        FrostedLibraryMenuRow(
            label = stringResource(R.string.refresh),
            checked = false,
            onClick = {
                onDismiss()
                onRefresh()
            },
        )
    }
}
