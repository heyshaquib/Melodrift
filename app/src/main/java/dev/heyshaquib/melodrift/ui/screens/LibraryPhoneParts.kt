package dev.heyshaquib.melodrift.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.model.ShelfItem
import dev.heyshaquib.melodrift.ui.components.PAGE_GUTTER
import dev.heyshaquib.melodrift.ui.components.ReplayCardRowSkeleton
import dev.heyshaquib.melodrift.ui.replay.ReplayCardRow
import dev.heyshaquib.melodrift.ui.replay.ReplayHeroCard
import dev.heyshaquib.melodrift.ui.replay.ReplayStoryPage

/** The phone's local music folder link drawn on Library. */
@Composable
fun libraryLinks(): List<LibraryLink> = listOf(
    LibraryLink(
        item = ShelfItem(
            title = stringResource(R.string.local_music),
            subtitle = stringResource(R.string.audio_files_on_device),
            thumbnailUrl = null,
            videoId = null,
            browseId = "local:all",
        ),
        icon = Icons.Rounded.Folder,
    ),
)

/** The glyph a device folder is drawn with, or null for anything else. */
fun deviceFolderIcon(browseId: String): ImageVector? = when (browseId) {
    "local:all" -> Icons.Rounded.Folder
    else -> null
}

/**
 * The phone's way in to Replay: its row of headline cards, placeholders for
 * them while the history is read, and nothing at all while there is not yet
 * enough listening to deal them — Settings still opens Replay either way.
 */
@Composable
fun LibraryReplayEntry(
    cards: List<ReplayHeroCard>,
    loading: Boolean,
    holder: String,
    memberSince: String?,
    onOpenReplay: (ReplayStoryPage) -> Unit,
) {
    if (loading) {
        ReplayCardRowSkeleton()
    } else if (cards.isNotEmpty()) {
        ReplayCardRow(
            cards = cards,
            holder = holder,
            memberSince = memberSince,
            onCardClick = onOpenReplay,
            modifier = Modifier.padding(vertical = 6.dp),
            contentPadding = PaddingValues(horizontal = PAGE_GUTTER),
        )
    }
}
