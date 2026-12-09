package dev.heyshaquib.melodrift.ui.screens.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Stable
interface FastScrollerAdapter {
    val totalItems: Int
    val firstVisibleIndex: Int
    val isScrollInProgress: Boolean
    val isLongList: Boolean
    suspend fun scrollToItem(index: Int)
}

@Composable
fun rememberListFastScrollerAdapter(listState: LazyListState): FastScrollerAdapter =
    remember(listState) {
        object : FastScrollerAdapter {
            override val totalItems: Int
                get() = listState.layoutInfo.totalItemsCount
            override val firstVisibleIndex: Int
                get() = listState.firstVisibleItemIndex
            override val isScrollInProgress: Boolean
                get() = listState.isScrollInProgress
            override val isLongList: Boolean
                get() {
                    val info = listState.layoutInfo
                    val total = info.totalItemsCount
                    val visible = info.visibleItemsInfo.size
                    return total > 12 && (total > visible * 1.4f || listState.canScrollForward || listState.canScrollBackward)
                }

            override suspend fun scrollToItem(index: Int) {
                listState.scrollToItem(index.coerceIn(0, (totalItems - 1).coerceAtLeast(0)))
            }
        }
    }

@Composable
fun rememberGridFastScrollerAdapter(gridState: LazyGridState): FastScrollerAdapter =
    remember(gridState) {
        object : FastScrollerAdapter {
            override val totalItems: Int
                get() = gridState.layoutInfo.totalItemsCount
            override val firstVisibleIndex: Int
                get() = gridState.firstVisibleItemIndex
            override val isScrollInProgress: Boolean
                get() = gridState.isScrollInProgress
            override val isLongList: Boolean
                get() {
                    val info = gridState.layoutInfo
                    val total = info.totalItemsCount
                    val visible = info.visibleItemsInfo.size
                    return total > 10 && (total > visible * 1.3f || gridState.canScrollForward || gridState.canScrollBackward)
                }

            override suspend fun scrollToItem(index: Int) {
                gridState.scrollToItem(index.coerceIn(0, (totalItems - 1).coerceAtLeast(0)))
            }
        }
    }

/**
 * Draggable right-edge section scrubber ported from Mornye (`LibraryFastScroller`): shows a compact
 * vertical accent pill on scrollable lists and surfaces a glass letter preview bubble while scrubbing.
 */
@Composable
fun LibraryFastScrollerBox(
    adapter: FastScrollerAdapter,
    sectionLabelForIndex: (Int) -> String?,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    alwaysShowWhenScrollable: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    var dragging by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var trackHeightPx by remember { mutableIntStateOf(1) }
    var lastHapticLabel by remember { mutableStateOf<String?>(null) }

    val scrollable by remember(adapter) {
        derivedStateOf { adapter.isLongList && adapter.totalItems > 0 }
    }

    LaunchedEffect(adapter.isScrollInProgress, dragging, scrollable, alwaysShowWhenScrollable) {
        if (!scrollable) {
            visible = false
            return@LaunchedEffect
        }
        if (alwaysShowWhenScrollable || dragging || adapter.isScrollInProgress) {
            visible = true
        } else {
            delay(1_400L)
            if (!dragging && !adapter.isScrollInProgress) visible = false
        }
    }

    val liveFraction by remember(adapter) {
        derivedStateOf {
            val max = (adapter.totalItems - 1).coerceAtLeast(1)
            (adapter.firstVisibleIndex.toFloat() / max.toFloat()).coerceIn(0f, 1f)
        }
    }
    val activeFraction = if (dragging) dragFraction else liveFraction
    val currentIndex by remember(adapter, activeFraction) {
        derivedStateOf {
            val max = (adapter.totalItems - 1).coerceAtLeast(0)
            (activeFraction * max).roundToInt().coerceIn(0, max)
        }
    }
    val activeLabel = sectionLabelForIndex(currentIndex)

    Box(modifier = modifier.fillMaxSize()) {
        content()

        val topPad = contentPadding.calculateTopPadding() + 8.dp
        val bottomPad = contentPadding.calculateBottomPadding() + 8.dp
        val thumbHeightPx = with(density) { THUMB_HEIGHT.toPx() }
        val maxOffsetPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
        val thumbTopPx = (activeFraction * maxOffsetPx).roundToInt()

        AnimatedVisibility(
            visible = visible && scrollable,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(240)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxHeight()
                .padding(top = topPad, bottom = bottomPad, end = 2.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(HIT_WIDTH)
                    .fillMaxHeight()
                    .onSizeChanged { trackHeightPx = it.height.coerceAtLeast(1) }
                    .pointerInput(adapter) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                dragging = true
                                val frac = ((offset.y - thumbHeightPx / 2f) / maxOffsetPx).coerceIn(0f, 1f)
                                dragFraction = frac
                                val idx = (frac * (adapter.totalItems - 1).coerceAtLeast(0)).roundToInt()
                                val label = sectionLabelForIndex(idx)
                                lastHapticLabel = label
                                scope.launch { adapter.scrollToItem(idx) }
                            },
                            onDragEnd = {
                                dragging = false
                                lastHapticLabel = null
                            },
                            onDragCancel = {
                                dragging = false
                                lastHapticLabel = null
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                val next = (dragFraction + dragAmount / maxOffsetPx).coerceIn(0f, 1f)
                                dragFraction = next
                                val max = (adapter.totalItems - 1).coerceAtLeast(0)
                                val idx = (next * max).roundToInt().coerceIn(0, max)
                                val label = sectionLabelForIndex(idx)
                                if (label != null && label != lastHapticLabel) {
                                    lastHapticLabel = label
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                scope.launch { adapter.scrollToItem(idx) }
                            },
                        )
                    },
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(0, thumbTopPx) }
                        .padding(end = 4.dp)
                        .width(if (dragging) THUMB_DRAG_WIDTH else THUMB_WIDTH)
                        .height(THUMB_HEIGHT)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = if (dragging) 0.95f else 0.78f)),
                )

                if (dragging && !activeLabel.isNullOrBlank()) {
                    val bubbleSizePx = with(density) { BUBBLE_SIZE.roundToPx() }
                    val bubbleY = (thumbTopPx - (bubbleSizePx - thumbHeightPx.roundToInt()) / 2)
                        .coerceIn(0, (trackHeightPx - bubbleSizePx).coerceAtLeast(0))
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset { IntOffset(-with(density) { 42.dp.roundToPx() }, bubbleY) }
                            .size(BUBBLE_SIZE)
                            .shadow(8.dp, CircleShape)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = activeLabel,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

private val HIT_WIDTH = 30.dp
private val THUMB_WIDTH = 4.dp
private val THUMB_DRAG_WIDTH = 6.dp
private val THUMB_HEIGHT = 44.dp
private val BUBBLE_SIZE = 52.dp
