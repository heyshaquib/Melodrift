package dev.heyshaquib.melodrift.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import dev.heyshaquib.melodrift.ui.motion.MornyeMotion
import dev.heyshaquib.melodrift.ui.motion.PROGRESS_VISIBILITY_THRESHOLD
import dev.heyshaquib.melodrift.ui.motion.rememberMotionPace
import dev.heyshaquib.melodrift.ui.motion.rememberReduceMotion
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.heyshaquib.melodrift.ui.motion.cardZoomSource
import dev.heyshaquib.melodrift.ui.motion.cardZoomTapTarget
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.LocalGroup
import dev.heyshaquib.melodrift.data.library.LocalLibraryCatalog
import dev.heyshaquib.melodrift.data.library.RecentlyAddedEntry
import dev.heyshaquib.melodrift.data.model.CARD_ART_PX
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.artworkAt
import dev.heyshaquib.melodrift.data.settings.LibraryLayout
import dev.heyshaquib.melodrift.data.settings.LibrarySection
import dev.heyshaquib.melodrift.ui.components.CoverPlaceholder
import dev.heyshaquib.melodrift.ui.components.LIBRARY_GRID_SPACING
import dev.heyshaquib.melodrift.ui.components.PAGE_GUTTER
import dev.heyshaquib.melodrift.ui.components.PullToRefresh
import dev.heyshaquib.melodrift.ui.components.contextClick
import dev.heyshaquib.melodrift.ui.components.libraryGrid
import dev.heyshaquib.melodrift.ui.components.longPressMenuClickable
import dev.heyshaquib.melodrift.ui.components.thumbnailBorder
import dev.heyshaquib.melodrift.ui.icons.MelodriftIcons
import kotlin.math.roundToInt

/**
 * Root Library tab modeled after Apple Music (categories above a 2-column Recently Added grid)
 * paired with Mornye's Edit Sections mode.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryRootScreen(
    layout: LibraryLayout,
    editingSections: Boolean,
    onExitEditing: () -> Unit,
    onToggleSection: (LibrarySection) -> Unit,
    onMoveSection: (Int, Int) -> Unit,
    onOpenSection: (LibrarySection) -> Unit,
    hasStoragePermission: Boolean,
    onRequestPermission: () -> Unit,
    onOpenAudioFile: () -> Unit,
    songs: List<Song>,
    yearsByKey: Map<String, Int>,
    listState: LazyListState,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    pullState: PullToRefreshState,
    contentPadding: PaddingValues,
    onOpenAlbum: (LocalGroup) -> Unit,
    onPlaySingle: (Song) -> Unit,
    onAlbumLongPress: (LocalGroup) -> Unit,
    onSingleLongPress: (Song) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = editingSections, onBack = onExitEditing)

    val recentlyAdded = remember(songs, yearsByKey) {
        LocalLibraryCatalog.buildRecentlyAdded(songs = songs, yearsByKey = yearsByKey)
    }

    PullToRefresh(
        refreshing = refreshing && !editingSections,
        onRefresh = { if (!editingSections) onRefresh() },
        state = pullState,
        modifier = modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val grid = libraryGrid(maxWidth - PAGE_GUTTER * 2)
            val columns = grid.columns.coerceAtLeast(2)
            val recentlyAddedRows = remember(recentlyAdded, columns) {
                recentlyAdded.chunked(columns)
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
            ) {
                item(key = "library-title") {
                    LibraryPageTitle(title = stringResource(R.string.library))
                }

                item(key = "library-sections") {
                    LibrarySectionsBlock(
                        layout = layout,
                        editing = editingSections,
                        onOpenSection = onOpenSection,
                        onToggleSection = onToggleSection,
                        onMoveSection = onMoveSection,
                    )
                }

                if (!editingSections) {
                    if (!hasStoragePermission) {
                        item(key = "library-permission") {
                            PermissionPromptBanner(
                                onRequestPermission = onRequestPermission,
                                onOpenAudioFile = onOpenAudioFile,
                            )
                        }
                    } else if (songs.isEmpty()) {
                        item(key = "library-empty") {
                            EmptyLibraryBanner(onOpenAudioFile = onOpenAudioFile)
                        }
                    }

                    if (recentlyAdded.isNotEmpty()) {
                        item(key = "recently-added-heading") {
                            Text(
                                text = stringResource(R.string.recently_added),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.padding(
                                    start = PAGE_GUTTER,
                                    end = PAGE_GUTTER,
                                    top = 20.dp,
                                    bottom = 14.dp,
                                ),
                            )
                        }
                        items(
                            items = recentlyAddedRows,
                            key = { row -> row.first().key },
                        ) { row ->
                            RecentlyAddedGridRow(
                                row = row,
                                columns = columns,
                                onOpenAlbum = onOpenAlbum,
                                onPlaySingle = onPlaySingle,
                                onAlbumLongPress = onAlbumLongPress,
                                onSingleLongPress = onSingleLongPress,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibrarySectionsBlock(
    layout: LibraryLayout,
    editing: Boolean,
    onOpenSection: (LibrarySection) -> Unit,
    onToggleSection: (LibrarySection) -> Unit,
    onMoveSection: (Int, Int) -> Unit,
) {
    val allSections = layout.sections
    val visibleSections = if (editing) allSections else layout.shownSections
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val reduceMotion = rememberReduceMotion()
    val pace = rememberMotionPace()
    val rowHeightPx = with(density) { SECTION_ROW_HEIGHT.toPx() }
    val shownCount = allSections.count { layout.shows(it) }

    var draggingSection by remember { mutableStateOf<LibrarySection?>(null) }
    var dragAccumulatedPx by remember { mutableFloatStateOf(0f) }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp)
            .animateContentSize(
                animationSpec = if (reduceMotion) {
                    snap()
                } else {
                    MornyeMotion.glassMorphSpring(pace)
                },
            ),
    ) {
        visibleSections.forEachIndexed { index, section ->
            key(section) {
                val checked = layout.shows(section)
                val isDragging = draggingSection == section
                val elevation by animateDpAsState(
                    targetValue = if (isDragging) 6.dp else 0.dp,
                    animationSpec = if (reduceMotion) snap() else MornyeMotion.fastSpring(pace),
                    label = "sectionElev",
                )
                val rowBg by animateColorAsState(
                    targetValue = if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent,
                    animationSpec = if (reduceMotion) snap() else MornyeMotion.effectsFastSpring(pace),
                    label = "sectionBg",
                )
                val dragOffsetPx = if (isDragging) dragAccumulatedPx else 0f

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragging) 2f else 0f)
                        .offset { IntOffset(0, dragOffsetPx.roundToInt()) },
                ) {
                    Surface(
                        color = rowBg,
                        tonalElevation = elevation,
                        shadowElevation = elevation,
                        shape = if (isDragging) RoundedCornerShape(12.dp) else RoundedCornerShape(0.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = SECTION_ROW_HEIGHT)
                                .clickable(role = Role.Button) {
                                    if (editing) {
                                        if (!(checked && shownCount <= 1)) {
                                            onToggleSection(section)
                                        }
                                    } else {
                                        onOpenSection(section)
                                    }
                                }
                                .padding(horizontal = PAGE_GUTTER),
                        ) {
                            AnimatedVisibility(
                                visible = editing,
                                enter = if (reduceMotion) {
                                    fadeIn(snap())
                                } else {
                                    fadeIn(MornyeMotion.effectsSpring(pace)) +
                                        expandHorizontally(MornyeMotion.glassMorphSpring(pace))
                                },
                                exit = if (reduceMotion) {
                                    fadeOut(snap())
                                } else {
                                    fadeOut(MornyeMotion.effectsFastSpring(pace)) +
                                        shrinkHorizontally(MornyeMotion.fastSpring(pace))
                                },
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SectionCheckCircle(checked = checked)
                                    Spacer(Modifier.width(SECTION_CIRCLE_GAP))
                                }
                            }
                            Icon(
                                imageVector = sectionIcon(section),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(SECTION_ICON_SIZE),
                            )
                            Spacer(Modifier.width(SECTION_ICON_GAP))
                            Text(
                                text = sectionLabel(section),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (editing) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 40.dp, height = 44.dp)
                                        .pointerInput(section, allSections.size) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    draggingSection = section
                                                    dragAccumulatedPx = 0f
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                },
                                                onDragEnd = {
                                                    draggingSection = null
                                                    dragAccumulatedPx = 0f
                                                },
                                                onDragCancel = {
                                                    draggingSection = null
                                                    dragAccumulatedPx = 0f
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    dragAccumulatedPx += dragAmount.y
                                                    val currentIndex = allSections.indexOf(section)
                                                    if (currentIndex < 0) return@detectDragGestures
                                                    if (dragAccumulatedPx >= rowHeightPx * 0.6f && currentIndex < allSections.lastIndex) {
                                                        onMoveSection(currentIndex, currentIndex + 1)
                                                        dragAccumulatedPx -= rowHeightPx
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    } else if (dragAccumulatedPx <= -rowHeightPx * 0.6f && currentIndex > 0) {
                                                        onMoveSection(currentIndex, currentIndex - 1)
                                                        dragAccumulatedPx += rowHeightPx
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                },
                                            )
                                        },
                                    contentAlignment = Alignment.CenterEnd,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DragHandle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = MelodriftIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    if (!isDragging) {
                        val dividerIndent = PAGE_GUTTER +
                            (if (editing) SECTION_CIRCLE_SIZE + SECTION_CIRCLE_GAP else 0.dp) +
                            SECTION_ICON_SIZE + SECTION_ICON_GAP
                        LibraryHairlineDivider(startIndent = dividerIndent)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCheckCircle(checked: Boolean) {
    val reduceMotion = rememberReduceMotion()
    val pace = rememberMotionPace()
    val colorSpec = if (reduceMotion) snap<Color>() else MornyeMotion.effectsFastSpring(pace)
    val fillColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = colorSpec,
        label = "checkCircleFill",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        animationSpec = colorSpec,
        label = "checkCircleBorder",
    )
    val checkScale by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (reduceMotion) {
            snap()
        } else {
            MornyeMotion.snappySpring(pace, visibilityThreshold = PROGRESS_VISIBILITY_THRESHOLD)
        },
        label = "checkCircleScale",
    )
    Box(
        modifier = Modifier
            .size(SECTION_CIRCLE_SIZE)
            .clip(CircleShape)
            .background(fillColor)
            .border(1.5.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (checkScale > 0.01f) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .size(15.dp)
                    .graphicsLayer {
                        scaleX = checkScale
                        scaleY = checkScale
                    },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentlyAddedGridRow(
    row: List<RecentlyAddedEntry>,
    columns: Int,
    onOpenAlbum: (LocalGroup) -> Unit,
    onPlaySingle: (Song) -> Unit,
    onAlbumLongPress: (LocalGroup) -> Unit,
    onSingleLongPress: (Song) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER)
            .padding(bottom = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(LIBRARY_GRID_SPACING),
    ) {
        for (slot in 0 until columns) {
            val entry = row.getOrNull(slot)
            if (entry == null) {
                Spacer(Modifier.weight(1f))
            } else {
                val shape = RoundedCornerShape(10.dp)
                val zoomBrowseId = (entry as? RecentlyAddedEntry.Album)?.item?.group?.browseId
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .cardZoomTapTarget(zoomBrowseId)
                        .longPressMenuClickable(
                            onClick = {
                                when (entry) {
                                    is RecentlyAddedEntry.Album -> onOpenAlbum(entry.item.group)
                                    is RecentlyAddedEntry.Single -> onPlaySingle(entry.song)
                                }
                            },
                            onLongClick = {
                                when (entry) {
                                    is RecentlyAddedEntry.Album -> onAlbumLongPress(entry.item.group)
                                    is RecentlyAddedEntry.Single -> onSingleLongPress(entry.song)
                                }
                            },
                        )
                        .contextClick {
                            when (entry) {
                                is RecentlyAddedEntry.Album -> onAlbumLongPress(entry.item.group)
                                is RecentlyAddedEntry.Single -> onSingleLongPress(entry.song)
                            }
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .cardZoomSource(browseId = zoomBrowseId, cornerRadius = 10.dp)
                            .clip(shape)
                            .thumbnailBorder(shape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        CoverPlaceholder(
                            icon = if (entry is RecentlyAddedEntry.Album) Icons.Rounded.Album else Icons.Rounded.MusicNote,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (entry.thumbnailUrl != null) {
                            AsyncImage(
                                model = entry.thumbnailUrl.artworkAt(CARD_ART_PX),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (entry.subtitle.isNotBlank()) {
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
            }
        }
    }
}

@Composable
private fun PermissionPromptBanner(
    onRequestPermission: () -> Unit,
    onOpenAudioFile: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER, vertical = 14.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.storage_required_read),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onRequestPermission) {
                    Text(stringResource(R.string.grant_storage_permission))
                }
                OutlinedButton(onClick = onOpenAudioFile) {
                    Text(stringResource(R.string.open_audio_file))
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryBanner(onOpenAudioFile: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = PAGE_GUTTER, vertical = 14.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.no_local_audio_found),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.library_empty_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onOpenAudioFile) {
                Text(stringResource(R.string.open_audio_file))
            }
        }
    }
}

private fun sectionIcon(section: LibrarySection): ImageVector = when (section) {
    LibrarySection.PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
    LibrarySection.ARTISTS -> Icons.Rounded.Person
    LibrarySection.ALBUMS -> Icons.Rounded.Album
    LibrarySection.SONGS -> Icons.Rounded.MusicNote
    LibrarySection.GENRES -> Icons.Rounded.Category
    LibrarySection.FOLDERS -> Icons.Rounded.Folder
}

@Composable
private fun sectionLabel(section: LibrarySection): String = when (section) {
    LibrarySection.PLAYLISTS -> stringResource(R.string.playlists)
    LibrarySection.ARTISTS -> stringResource(R.string.artists)
    LibrarySection.ALBUMS -> stringResource(R.string.albums)
    LibrarySection.SONGS -> stringResource(R.string.library_songs)
    LibrarySection.GENRES -> stringResource(R.string.library_genres)
    LibrarySection.FOLDERS -> stringResource(R.string.library_folders)
}

private val SECTION_ROW_HEIGHT = 54.dp
private val SECTION_ICON_SIZE = 24.dp
private val SECTION_ICON_GAP = 16.dp
private val SECTION_CIRCLE_SIZE = 22.dp
private val SECTION_CIRCLE_GAP = 14.dp
