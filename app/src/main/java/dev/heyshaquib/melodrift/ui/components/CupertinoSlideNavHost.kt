package dev.heyshaquib.melodrift.ui.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.heyshaquib.melodrift.ui.motion.CardZoomAnchor
import dev.heyshaquib.melodrift.ui.motion.MornyeMotion
import dev.heyshaquib.melodrift.ui.motion.PROGRESS_VISIBILITY_THRESHOLD
import dev.heyshaquib.melodrift.ui.motion.rememberMotionPace
import dev.heyshaquib.melodrift.ui.motion.rememberReduceMotion
import dev.heyshaquib.melodrift.ui.navigation.AppDestination
import dev.heyshaquib.melodrift.ui.navigation.RouteEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlin.math.abs

private val CUPERTINO_LEADING_SHADOW_WIDTH = 12.dp
private val CUPERTINO_EDGE_SWIPE_WIDTH = 24.dp
private val CUPERTINO_EDGE_FLING_VELOCITY = 900.dp
private const val CUPERTINO_PARALLAX_FRACTION = 0.33f
private const val CUPERTINO_UNDERLAY_SCRIM_ALPHA = 0.14f
private const val CUPERTINO_LEADING_SHADOW_ALPHA = 0.18f
private const val CUPERTINO_PREDICTIVE_BACK_MAX_SCRUB = 0.85f
private const val CUPERTINO_SWIPE_COMMIT_THRESHOLD = 0.35f

enum class CupertinoTransitionKind {
    HORIZONTAL,
    CARD_ZOOM,
    FADE,
    INSTANT,
}

@Immutable
data class CupertinoSlideLayout(
    val underneathOffsetPx: Float,
    val topOffsetPx: Float,
    val underneathScrimAlpha: Float,
    val leadingShadowAlpha: Float,
    val topAlpha: Float,
)

private data class ActiveSlidePair<T>(
    val underneath: T,
    val top: T,
    val kind: CupertinoTransitionKind,
    val zoomAnchor: CardZoomAnchor? = null,
)

/**
 * Computes RTL-aware horizontal offsets and shadow/scrim opacities for [topPresence] in `0..1`,
 * where `0` = underneath resting at 0 and top completely off trailing edge, and `1` = top resting
 * at 0 with underneath shifted `-33%` parallax (`+33%` in RTL).
 */
fun computeCupertinoSlideLayout(
    topPresence: Float,
    containerWidthPx: Float,
    rtlSign: Float,
    kind: CupertinoTransitionKind = CupertinoTransitionKind.HORIZONTAL,
): CupertinoSlideLayout {
    val clamped = if (topPresence.isFinite()) topPresence.coerceIn(0f, 1f) else 1f
    return when (kind) {
        CupertinoTransitionKind.INSTANT, CupertinoTransitionKind.CARD_ZOOM -> CupertinoSlideLayout(
            underneathOffsetPx = 0f,
            topOffsetPx = 0f,
            underneathScrimAlpha = 0f,
            leadingShadowAlpha = 0f,
            topAlpha = 1f,
        )

        CupertinoTransitionKind.FADE -> CupertinoSlideLayout(
            underneathOffsetPx = 0f,
            topOffsetPx = 0f,
            underneathScrimAlpha = 0f,
            leadingShadowAlpha = 0f,
            topAlpha = clamped,
        )

        CupertinoTransitionKind.HORIZONTAL -> {
            val topOffset = containerWidthPx * rtlSign * (1f - clamped)
            val underOffset = -containerWidthPx * CUPERTINO_PARALLAX_FRACTION * rtlSign * clamped
            val activeShadow = if (clamped in 0.002f..0.998f) {
                CUPERTINO_LEADING_SHADOW_ALPHA * (1f - clamped * 0.25f)
            } else {
                0f
            }
            CupertinoSlideLayout(
                underneathOffsetPx = underOffset,
                topOffsetPx = topOffset,
                underneathScrimAlpha = CUPERTINO_UNDERLAY_SCRIM_ALPHA * clamped,
                leadingShadowAlpha = activeShadow,
                topAlpha = 1f,
            )
        }
    }
}

/** Caps Android Predictive Back preview at 85% horizontal travel (`topPresence` in `1.0..0.15`). */
fun computeCupertinoPredictivePresence(backProgress: Float): Float {
    val clamped = if (backProgress.isFinite()) backProgress.coerceIn(0f, 1f) else 0f
    return (1f - clamped * CUPERTINO_PREDICTIVE_BACK_MAX_SCRUB).coerceIn(0f, 1f)
}

/** True if initial pointer [pointerX] landed inside the `24.dp` leading-edge zone (RTL-aware). */
fun isInLeadingEdgeZone(
    pointerX: Float,
    containerWidthPx: Float,
    edgeZonePx: Float,
    isRtl: Boolean,
): Boolean = if (isRtl) {
    pointerX >= (containerWidthPx - edgeZonePx)
} else {
    pointerX <= edgeZonePx
}

/** True when a leading-edge horizontal back drag should commit the pop transition on release. */
fun shouldCommitLeadingEdgeSwipe(
    topPresence: Float,
    velocityXPxPerSec: Float,
    rtlSign: Float,
    velocityThresholdPx: Float,
): Boolean {
    val directionalVelocity = velocityXPxPerSec * rtlSign
    if (directionalVelocity < -velocityThresholdPx * 0.5f) return false
    if (directionalVelocity >= velocityThresholdPx && topPresence < 0.96f) return true
    return (1f - topPresence) >= CUPERTINO_SWIPE_COMMIT_THRESHOLD
}

/** Interleaves `navigator.entries` and `detailStack` by `detailDepth` for unified navigation transitions. */
fun buildMainNavDestinations(
    selectedTab: Int,
    entries: List<RouteEntry>,
    detailIds: List<String>,
): List<AppDestination> {
    val out = ArrayList<AppDestination>(1 + entries.size + detailIds.size)
    out += AppDestination.Tab(selectedTab)
    var nextDetail = 0
    for (entry in entries) {
        val targetDepth = entry.detailDepth.coerceIn(0, detailIds.size)
        while (nextDetail < targetDepth) {
            out += AppDestination.Release(detailIds[nextDetail++])
        }
        out += AppDestination.Route(entry)
    }
    while (nextDetail < detailIds.size) {
        out += AppDestination.Release(detailIds[nextDetail++])
    }
    return out
}

/**
 * Unified Mornye navigation host supporting:
 * - Cupertino horizontal push/pop (`-33%` parallax, `12.dp` leading shadow, `85%` predictive back, `24.dp` edge swipe)
 * - Card-to-page hero zoom (`CARD_ZOOM` -> `_zoomPose` expand, live return anchor shrink, `40%` predictive back `_swipePose`)
 * - Instant swaps (`Tab <-> Tab`, `LibraryShowAll`, `ArtistShelf`)
 */
@Composable
fun <T> CupertinoSlideNavHost(
    stack: List<T>,
    itemKey: (T) -> Any,
    modifier: Modifier = Modifier,
    transitionKindBetween: (underneath: T, top: T) -> CupertinoTransitionKind = { _, _ ->
        CupertinoTransitionKind.HORIZONTAL
    },
    resolveZoomAnchor: (top: T, isPop: Boolean) -> CardZoomAnchor? = { _, _ -> null },
    canInteractivePop: (top: T) -> Boolean = { true },
    canBackPop: Boolean = true,
    underlayPauseKey: Any = "cupertino_slide_nav",
    onBackAttempt: () -> Unit,
    pageBackground: @Composable (T) -> Color = { MaterialTheme.colorScheme.background },
    content: @Composable (T) -> Unit,
) {
    if (stack.isEmpty()) return

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val rtlSign = if (isRtl) -1f else 1f
    val viewConfig = LocalViewConfiguration.current
    val reduceMotion = rememberReduceMotion()
    val pace = rememberMotionPace()
    val frameDurationMs = rememberFrameDurationMs()

    val currentTop = stack.last()
    val currentKey = itemKey(currentTop)
    val currentUnderneath = stack.getOrNull(stack.lastIndex - 1)
    val stackKeys = stack.map(itemKey)

    var prevStack by remember { mutableStateOf(stack) }
    var activePair by remember { mutableStateOf<ActiveSlidePair<T>?>(null) }
    var interactiveScrubActive by remember { mutableStateOf(false) }
    var skipPopKey by remember { mutableStateOf<Any?>(null) }
    val topPresence = remember { Animatable(1f) }
    val zoomSwipePreview = remember { Animatable(0f) }
    var hostOriginInWindow by remember { mutableStateOf(Offset.Zero) }

    val latestStack by rememberUpdatedState(stack)
    val latestOnBackAttempt by rememberUpdatedState(onBackAttempt)

    ObserveOverlayUnderlay(
        key = underlayPauseKey,
        depth = 0f,
        transitionActive = activePair != null || interactiveScrubActive,
    )

    // Respond to programmatic pushes and pops outside active interactive scrub.
    LaunchedEffect(stackKeys) {
        val oldKeys = prevStack.map(itemKey)
        if (oldKeys == stackKeys) return@LaunchedEffect

        if (skipPopKey != null && skipPopKey == currentKey) {
            skipPopKey = null
            activePair = null
            zoomSwipePreview.snapTo(0f)
            topPresence.snapTo(1f)
            prevStack = stack
            return@LaunchedEffect
        }
        skipPopKey = null

        val prevTop = prevStack.lastOrNull()
        val prevIndexOfNewTop = oldKeys.indexOf(currentKey)
        val isPop = prevTop != null &&
            itemKey(prevTop) != currentKey &&
            prevIndexOfNewTop in 0 until oldKeys.lastIndex

        if (prevTop == null || itemKey(prevTop) == currentKey || reduceMotion) {
            activePair = null
            zoomSwipePreview.snapTo(0f)
            topPresence.snapTo(1f)
            prevStack = stack
            return@LaunchedEffect
        }

        if (isPop) {
            val kind = transitionKindBetween(currentTop, prevTop)
            if (kind == CupertinoTransitionKind.INSTANT) {
                activePair = null
                zoomSwipePreview.snapTo(0f)
                topPresence.snapTo(1f)
            } else {
                val anchor = if (kind == CupertinoTransitionKind.CARD_ZOOM) {
                    resolveZoomAnchor(prevTop, true)
                } else {
                    null
                }
                activePair = ActiveSlidePair(underneath = currentTop, top = prevTop, kind = kind, zoomAnchor = anchor)
                zoomSwipePreview.snapTo(0f)
                topPresence.snapTo(1f)
                val spec = when (kind) {
                    CupertinoTransitionKind.FADE -> MornyeMotion.effectsFastSpring(pace, PROGRESS_VISIBILITY_THRESHOLD)
                    CupertinoTransitionKind.CARD_ZOOM -> MornyeMotion.standardSpring(pace, PROGRESS_VISIBILITY_THRESHOLD)
                    else -> MornyeMotion.standardSpring(pace, PROGRESS_VISIBILITY_THRESHOLD)
                }
                topPresence.animateTo(targetValue = 0f, animationSpec = spec)
                activePair = null
                topPresence.snapTo(1f)
            }
        } else {
            val kind = transitionKindBetween(prevTop, currentTop)
            if (kind == CupertinoTransitionKind.INSTANT) {
                activePair = null
                zoomSwipePreview.snapTo(0f)
                topPresence.snapTo(1f)
            } else {
                val anchor = if (kind == CupertinoTransitionKind.CARD_ZOOM) {
                    resolveZoomAnchor(currentTop, false)
                } else {
                    null
                }
                activePair = ActiveSlidePair(underneath = prevTop, top = currentTop, kind = kind, zoomAnchor = anchor)
                zoomSwipePreview.snapTo(0f)
                topPresence.snapTo(0f)
                awaitSteadyTransitionStart(frameDurationMs = frameDurationMs)
                val spec = when (kind) {
                    CupertinoTransitionKind.FADE -> MornyeMotion.effectsSpring(pace, PROGRESS_VISIBILITY_THRESHOLD)
                    CupertinoTransitionKind.CARD_ZOOM -> MornyeMotion.slowSpring(pace, PROGRESS_VISIBILITY_THRESHOLD)
                    else -> MornyeMotion.standardSpring(pace, PROGRESS_VISIBILITY_THRESHOLD)
                }
                topPresence.animateTo(targetValue = 1f, animationSpec = spec)
                activePair = null
            }
        }
        prevStack = stack
    }

    val topKind = if (stack.size > 1 && currentUnderneath != null) {
        transitionKindBetween(currentUnderneath, currentTop)
    } else {
        CupertinoTransitionKind.INSTANT
    }

    val allowHorizontalScrub = canBackPop &&
        stack.size > 1 &&
        currentUnderneath != null &&
        topKind == CupertinoTransitionKind.HORIZONTAL &&
        canInteractivePop(currentTop)

    val allowZoomPredictive = canBackPop &&
        stack.size > 1 &&
        currentUnderneath != null &&
        topKind == CupertinoTransitionKind.CARD_ZOOM &&
        canInteractivePop(currentTop)

    val allowAnyPredictive = allowHorizontalScrub || allowZoomPredictive

    BackHandler(enabled = canBackPop && stack.size > 1 && !allowAnyPredictive && !interactiveScrubActive) {
        latestOnBackAttempt()
    }

    // Option 2A: Live Predictive Back (85% horizontal scrub for push routes, 40% _swipePose for card-zoom).
    PredictiveBackHandler(enabled = allowAnyPredictive && (!interactiveScrubActive || activePair != null)) { events: Flow<BackEventCompat> ->
        val under = latestStack.getOrNull(latestStack.lastIndex - 1) ?: return@PredictiveBackHandler
        val top = latestStack.last()
        val kind = transitionKindBetween(under, top)
        if (reduceMotion) {
            events.collect { }
            latestOnBackAttempt()
            return@PredictiveBackHandler
        }
        interactiveScrubActive = true
        if (kind == CupertinoTransitionKind.CARD_ZOOM) {
            val anchor = resolveZoomAnchor(top, true)
            activePair = ActiveSlidePair(
                underneath = under,
                top = top,
                kind = CupertinoTransitionKind.CARD_ZOOM,
                zoomAnchor = anchor,
            )
            topPresence.snapTo(1f)
            zoomSwipePreview.snapTo(0f)
            try {
                events.collect { event ->
                    zoomSwipePreview.snapTo(computeCardZoomPredictivePreview(event.progress))
                }
                val liveReturnAnchor = resolveZoomAnchor(top, true)
                if (liveReturnAnchor != null && liveReturnAnchor != anchor) {
                    activePair = activePair?.copy(zoomAnchor = liveReturnAnchor)
                }
                topPresence.animateTo(
                    targetValue = 0f,
                    animationSpec = MornyeMotion.standardSpring(pace, PROGRESS_VISIBILITY_THRESHOLD),
                )
                zoomSwipePreview.snapTo(0f)
                skipPopKey = itemKey(under)
                interactiveScrubActive = false
                latestOnBackAttempt()
            } catch (e: CancellationException) {
                scope.launch {
                    if (zoomSwipePreview.value > 0f) {
                        zoomSwipePreview.animateTo(
                            targetValue = 0f,
                            animationSpec = MornyeMotion.standardSpring(pace, PROGRESS_VISIBILITY_THRESHOLD),
                        )
                    }
                    interactiveScrubActive = false
                    activePair = null
                }
                throw e
            }
        } else {
            activePair = ActiveSlidePair(
                underneath = under,
                top = top,
                kind = CupertinoTransitionKind.HORIZONTAL,
            )
            topPresence.snapTo(1f)
            zoomSwipePreview.snapTo(0f)
            try {
                events.collect { event ->
                    topPresence.snapTo(computeCupertinoPredictivePresence(event.progress))
                }
                topPresence.animateTo(
                    targetValue = 0f,
                    animationSpec = MornyeMotion.fastLeavingSpec(pace),
                )
                skipPopKey = itemKey(under)
                interactiveScrubActive = false
                latestOnBackAttempt()
            } catch (e: CancellationException) {
                scope.launch {
                    if (topPresence.value < 1f) {
                        topPresence.animateTo(
                            targetValue = 1f,
                            animationSpec = MornyeMotion.standardSpring(pace, PROGRESS_VISIBILITY_THRESHOLD),
                        )
                    }
                    interactiveScrubActive = false
                    activePair = null
                }
                throw e
            }
        }
    }

    val edgeZonePx = with(density) { CUPERTINO_EDGE_SWIPE_WIDTH.toPx() }
    val flingVelocityPx = with(density) { CUPERTINO_EDGE_FLING_VELOCITY.toPx() }
    val touchSlop = viewConfig.touchSlop

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onPlaced { hostOriginInWindow = it.positionInWindow() }
            .pointerInput(allowHorizontalScrub, reduceMotion, pace, isRtl, currentKey) {
                if (!allowHorizontalScrub) return@pointerInput
                val containerWidthPx = size.width.toFloat().coerceAtLeast(1f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (!isInLeadingEdgeZone(down.position.x, containerWidthPx, edgeZonePx, isRtl)) {
                        return@awaitEachGesture
                    }
                    val under = latestStack.getOrNull(latestStack.lastIndex - 1) ?: return@awaitEachGesture
                    val top = latestStack.last()

                    var dragStarted = false
                    var totalDx = 0f
                    var totalDy = 0f
                    val velocityTracker = VelocityTracker()
                    velocityTracker.addPosition(down.uptimeMillis, down.position)

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (dragStarted) {
                                val velocityX = velocityTracker.calculateVelocity().x
                                val commit = shouldCommitLeadingEdgeSwipe(
                                    topPresence = topPresence.value,
                                    velocityXPxPerSec = velocityX,
                                    rtlSign = rtlSign,
                                    velocityThresholdPx = flingVelocityPx,
                                )
                                scope.launch {
                                    if (commit) {
                                        if (!reduceMotion) {
                                            topPresence.animateTo(0f, MornyeMotion.fastLeavingSpec(pace))
                                        } else {
                                            topPresence.snapTo(0f)
                                        }
                                        skipPopKey = itemKey(under)
                                        interactiveScrubActive = false
                                        latestOnBackAttempt()
                                    } else {
                                        if (!reduceMotion) {
                                            topPresence.animateTo(
                                                1f,
                                                MornyeMotion.standardSpring(pace, PROGRESS_VISIBILITY_THRESHOLD),
                                            )
                                        } else {
                                            topPresence.snapTo(1f)
                                        }
                                        interactiveScrubActive = false
                                        activePair = null
                                    }
                                }
                            }
                            break
                        }

                        val delta = change.positionChange()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        if (!dragStarted) {
                            totalDx += delta.x
                            totalDy += delta.y
                            val directionalDx = totalDx * rtlSign
                            if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx)) {
                                break
                            }
                            if (directionalDx > touchSlop && abs(totalDx) > abs(totalDy) * 1.15f) {
                                dragStarted = true
                                interactiveScrubActive = true
                                activePair = ActiveSlidePair(
                                    underneath = under,
                                    top = top,
                                    kind = CupertinoTransitionKind.HORIZONTAL,
                                )
                                change.consume()
                                scope.launch {
                                    val presence = (1f - directionalDx / containerWidthPx).coerceIn(0f, 1f)
                                    topPresence.snapTo(presence)
                                }
                            }
                        } else {
                            totalDx += delta.x
                            change.consume()
                            val presence = (1f - (totalDx * rtlSign) / containerWidthPx).coerceIn(0f, 1f)
                            scope.launch { topPresence.snapTo(presence) }
                        }
                    }
                }
            },
    ) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val pair = activePair
        if (pair == null) {
            Box(Modifier.fillMaxSize()) {
                content(currentTop)
            }
        } else if (pair.kind == CupertinoTransitionKind.CARD_ZOOM) {
            val anchor = pair.zoomAnchor
            val cardInHost = remember(anchor, hostOriginInWindow) {
                anchor?.boundsInWindow?.translate(-hostOriginInWindow.x, -hostOriginInWindow.y)
            }
            val cardCornerPx = remember(anchor, density) { resolveCardZoomCornerPx(anchor, density) }
            val zoomShape = remember(cardInHost, cardCornerPx, widthPx, heightPx, rtlSign) {
                CardZoomClipShape(
                    heightFraction = {
                        computeCardZoomPose(
                            topPresence = topPresence.value,
                            hostSize = Size(widthPx, heightPx),
                            cardInHost = cardInHost,
                            cardCornerPx = cardCornerPx,
                            swipePreview = zoomSwipePreview.value,
                            rtlSign = rtlSign,
                        ).clipHeightFraction
                    },
                    cornerRadiusPx = {
                        computeCardZoomPose(
                            topPresence = topPresence.value,
                            hostSize = Size(widthPx, heightPx),
                            cardInHost = cardInHost,
                            cardCornerPx = cardCornerPx,
                            swipePreview = zoomSwipePreview.value,
                            rtlSign = rtlSign,
                        ).cornerRadiusPx
                    },
                )
            }
            val pose = computeCardZoomPose(
                topPresence = topPresence.value,
                hostSize = Size(widthPx, heightPx),
                cardInHost = cardInHost,
                cardCornerPx = cardCornerPx,
                swipePreview = zoomSwipePreview.value,
                rtlSign = rtlSign,
            )

            // Underneath screen stays still and crisp with progressive dim scrim behind expanding card.
            Box(Modifier.fillMaxSize()) {
                content(pair.underneath)
                if (pose.scrimAlpha > 0.001f) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = pose.scrimAlpha)),
                    )
                }
            }

            // Zooming Detail surface aligned via top-center TransformOrigin(0.5f, 0f).
            val topBg = pageBackground(pair.top)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = pose.scale
                        scaleY = pose.scale
                        translationX = pose.translationX
                        translationY = pose.translationY
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        shape = if (pose.clipActive) zoomShape else RectangleShape
                        clip = pose.clipActive
                    },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(topBg)
                        .graphicsLayer { alpha = pose.contentAlpha },
                ) {
                    content(pair.top)
                }
            }
        } else {
            val layout = computeCupertinoSlideLayout(
                topPresence = topPresence.value,
                containerWidthPx = widthPx,
                rtlSign = rtlSign,
                kind = pair.kind,
            )
            // Underneath destination (-33% parallax + subtle dim scrim)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationX = layout.underneathOffsetPx },
            ) {
                content(pair.underneath)
                if (layout.underneathScrimAlpha > 0.001f) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = layout.underneathScrimAlpha)),
                    )
                }
            }

            // Sliding top destination (+100% -> 0% with opaque canvas and 12.dp leading shadow)
            val topBg = pageBackground(pair.top)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = layout.topOffsetPx
                        alpha = layout.topAlpha
                    },
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(topBg),
                ) {
                    content(pair.top)
                }
            }

            if (layout.leadingShadowAlpha > 0.001f) {
                val shadowColors = if (isRtl) {
                    listOf(Color.Black.copy(alpha = layout.leadingShadowAlpha), Color.Transparent)
                } else {
                    listOf(Color.Transparent, Color.Black.copy(alpha = layout.leadingShadowAlpha))
                }
                val shadowBrush = remember(layout.leadingShadowAlpha, isRtl) {
                    Brush.horizontalGradient(shadowColors)
                }
                val shadowWidthPx = with(density) { CUPERTINO_LEADING_SHADOW_WIDTH.toPx() }
                val shadowX = if (isRtl) {
                    widthPx + layout.topOffsetPx
                } else {
                    layout.topOffsetPx - shadowWidthPx
                }
                Box(
                    Modifier
                        .width(CUPERTINO_LEADING_SHADOW_WIDTH)
                        .fillMaxHeight()
                        .graphicsLayer { translationX = shadowX }
                        .background(shadowBrush),
                )
            }
        }
    }
}
