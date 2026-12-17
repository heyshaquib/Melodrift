package dev.heyshaquib.melodrift.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.heyshaquib.melodrift.ui.theme.stableStatusBarInsets

/** Option 1B underlay depth constants matching Mornye's iOS-style sheet stack. */
private const val UNDERLAY_REST_SCALE = 1.0f
private const val UNDERLAY_DEPTH_SCALE = 0.94f
private const val UNDERLAY_MAX_CORNER_DP = 18f
private const val UNDERLAY_MAX_SCRIM_ALPHA = 0.48f

@Immutable
data class UnderlayVisualState(
    val scale: Float,
    val cornerDp: Float,
    val scrimAlpha: Float,
)

/** Pure visual mapping for Option 1B underlay depth (`depth` in `0f..1f`). */
fun computeUnderlayVisualState(depth: Float, reduceMotion: Boolean): UnderlayVisualState {
    val clamped = if (depth.isFinite()) depth.coerceIn(0f, 1f) else 0f
    val scale = if (reduceMotion || clamped <= 0f) {
        UNDERLAY_REST_SCALE
    } else {
        lerp(UNDERLAY_REST_SCALE, UNDERLAY_DEPTH_SCALE, clamped)
    }
    val cornerDp = if (reduceMotion || clamped <= 0.001f) {
        0f
    } else {
        lerp(0f, UNDERLAY_MAX_CORNER_DP, clamped)
    }
    val scrimAlpha = (clamped * UNDERLAY_MAX_SCRIM_ALPHA).coerceIn(0f, UNDERLAY_MAX_SCRIM_ALPHA)
    return UnderlayVisualState(
        scale = scale,
        cornerDp = cornerDp,
        scrimAlpha = scrimAlpha,
    )
}

/**
 * Coordinates underlying page motion pause and Option 1B depth transform
 * (`1.0x -> 0.94x`, `18.dp` corners, `48%` dark scrim) while full-height overlays
 * or popup transitions are in flight.
 */
@Stable
class OverlayUnderlayController {
    private data class OverlayEntry(
        val depth: Float,
        val transitionActive: Boolean,
    )

    private val entries = LinkedHashMap<Any, OverlayEntry>()

    var depthProgress by mutableFloatStateOf(0f)
        private set

    var isTransitionActive by mutableStateOf(false)
        private set

    var userTouchedUnderlay by mutableStateOf(false)
        private set

    /** True while an overlay transition is in flight and the user has not touched the underlay yet. */
    val pauseBars: Boolean
        get() = isTransitionActive && !userTouchedUnderlay

    fun update(key: Any, depth: Float = 0f, transitionActive: Boolean = false) {
        val normalizedDepth = if (depth.isFinite()) depth.coerceIn(0f, 1f) else 0f
        if (normalizedDepth <= 0f && !transitionActive) {
            remove(key)
            return
        }
        val next = OverlayEntry(depth = normalizedDepth, transitionActive = transitionActive)
        if (entries[key] != next) {
            entries[key] = next
            recompute()
        }
    }

    fun remove(key: Any) {
        if (entries.remove(key) != null) {
            recompute()
        }
    }

    fun onUnderlayTouch() {
        if (isTransitionActive && !userTouchedUnderlay) {
            userTouchedUnderlay = true
        }
    }

    private fun recompute() {
        var maxDepth = 0f
        var active = false
        for (entry in entries.values) {
            if (entry.depth > maxDepth) maxDepth = entry.depth
            if (entry.transitionActive) active = true
        }
        depthProgress = maxDepth
        isTransitionActive = active
        if (!active) {
            userTouchedUnderlay = false
        }
    }
}

val LocalOverlayUnderlayController = compositionLocalOf<OverlayUnderlayController?> { null }

/** Registers an overlay's depth & active transition state with [LocalOverlayUnderlayController]. */
@Composable
fun ObserveOverlayUnderlay(
    key: Any,
    depth: Float = 0f,
    transitionActive: Boolean = false,
) {
    val controller = LocalOverlayUnderlayController.current ?: return
    SideEffect {
        controller.update(key = key, depth = depth, transitionActive = transitionActive)
    }
    DisposableEffect(controller, key) {
        onDispose { controller.remove(key) }
    }
}

/**
 * Wraps the main chrome/pages underlay with Option 1B iOS depth transform and
 * automatic playing-bars motion pause signaling while overlays animate.
 *
 * Uses standard GPU [RoundedCornerShape] rather than continuous squircle paths so
 * scaling frames never re-tessellate CPU `Path` clips.
 */
@Composable
fun OverlayUnderlayContainer(
    controller: OverlayUnderlayController,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val visual = computeUnderlayVisualState(
        depth = controller.depthProgress,
        reduceMotion = reduceMotion,
    )
    // Only allocate an offscreen GPU layer when rounded depth clipping is actually visible (Option 1B),
    // avoiding wasted full-screen offscreen FBO allocations during nav slide/zoom transitions.
    val useOffscreen = visual.cornerDp > 0.01f
    val density = LocalDensity.current
    val statusBarPx = stableStatusBarInsets().getTop(density).toFloat()

    Box(
        modifier = modifier
            .pointerInput(controller) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (controller.isTransitionActive && event.changes.any { it.pressed }) {
                            controller.onUnderlayTouch()
                        }
                    }
                }
            }
            .graphicsLayer {
                scaleX = visual.scale
                scaleY = visual.scale
                transformOrigin = TransformOrigin.Center
                val shiftFactor = (
                    (UNDERLAY_REST_SCALE - visual.scale) /
                        (UNDERLAY_REST_SCALE - UNDERLAY_DEPTH_SCALE)
                    ).coerceIn(0f, 1f)
                translationY = if (shiftFactor > 0f && statusBarPx > 0f) {
                    val naturalTop = size.height * (1f - visual.scale) * 0.5f
                    val desiredTop = (statusBarPx + 1.dp.toPx()) * shiftFactor
                    (desiredTop - naturalTop).coerceAtLeast(0f)
                } else {
                    0f
                }
                if (visual.cornerDp > 0.01f) {
                    shape = RoundedCornerShape(visual.cornerDp.dp)
                    clip = true
                } else {
                    clip = false
                }
                compositingStrategy = if (useOffscreen) {
                    CompositingStrategy.Offscreen
                } else {
                    CompositingStrategy.Auto
                }
            },
    ) {
        content()
        if (visual.scrimAlpha > 0.001f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = visual.scrimAlpha)),
            )
        }
    }
}
