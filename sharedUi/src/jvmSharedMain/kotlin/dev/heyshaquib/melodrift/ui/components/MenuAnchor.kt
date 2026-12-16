package dev.heyshaquib.melodrift.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import dev.heyshaquib.melodrift.ui.motion.MORNYE_MENU_RETURN_COMPRESS_MS
import dev.heyshaquib.melodrift.ui.motion.MORNYE_MENU_RETURN_MIN_SCALE
import dev.heyshaquib.melodrift.ui.motion.MornyeMotion
import dev.heyshaquib.melodrift.ui.motion.rememberMotionPace
import dev.heyshaquib.melodrift.ui.motion.rememberReduceMotion

@Immutable
data class ConsumedMenuAnchor(
    val bounds: Rect,
    val id: Long,
)

/**
 * Where the ⋮ or ⋯ that opened a menu sits, so the menu can hang off that
 * button rather than rise from the bottom of the screen.
 *
 * The counterpart to [LongPressOrigin] for a tap: a single slot, written when
 * a finger lands on the button and read by the menu's host in the click that
 * follows. Every ⋮ opens its menu through the same callback a hold does, so
 * the host asks [consume] rather than having bounds threaded through every
 * list. The timestamp keeps a press that never became a click — dragged off,
 * or a scroll that started on the button — from being claimed by a later,
 * unrelated opening.
 */
object MenuAnchor {
    private var bounds: Rect? = null
    private var anchorId: Long = 0L
    private var recordedAt = 0L
    private var nextAnchorId = 1L

    internal var returningAnchorId by mutableLongStateOf(0L)
        private set
    internal var returningSeq by mutableIntStateOf(0)
        private set

    internal fun nextId(): Long = synchronized(this) { nextAnchorId++ }

    internal fun record(bounds: Rect, id: Long = 0L) {
        this.bounds = bounds
        this.anchorId = id
        recordedAt = System.nanoTime()
    }

    /** The button and ID this opening was a tap on, in window coordinates, or null. */
    fun consumeAnchored(): ConsumedMenuAnchor? {
        val anchor = bounds?.takeIf { System.nanoTime() - recordedAt < FRESH_NANOS }
        val id = if (anchor != null) anchorId else 0L
        bounds = null
        anchorId = 0L
        return anchor?.let { ConsumedMenuAnchor(bounds = it, id = id) }
    }

    /** The button this opening was a tap on, in window coordinates, or null. */
    fun consume(): Rect? = consumeAnchored()?.bounds

    /** Signals the source button [id] to play a brief squeeze-rebound as its menu closes. */
    fun triggerReturn(id: Long) {
        if (id <= 0L) return
        returningAnchorId = id
        returningSeq++
    }

    private const val FRESH_NANOS = 3_000_000_000L
}

/**
 * Marks this — a ⋮ or ⋯ button — as what a menu hangs off: its bounds go to
 * [MenuAnchor] the moment it is pressed, without taking the press from the
 * button's own click.
 */
@Composable
fun Modifier.menuAnchor(): Modifier {
    val anchor = remember { AnchorCoordinates() }
    val anchorId = remember { MenuAnchor.nextId() }
    val returnScale = remember { Animatable(1f) }
    val reduceMotion = rememberReduceMotion()
    val pace = rememberMotionPace()
    val shouldReturn = !reduceMotion &&
        MenuAnchor.returningAnchorId == anchorId &&
        MenuAnchor.returningSeq > 0
    LaunchedEffect(reduceMotion) {
        if (reduceMotion && returnScale.value != 1f) {
            returnScale.snapTo(1f)
        }
    }
    LaunchedEffect(if (shouldReturn) MenuAnchor.returningSeq else 0) {
        if (!shouldReturn) return@LaunchedEffect
        returnScale.snapTo(1f)
        returnScale.animateTo(
            targetValue = MORNYE_MENU_RETURN_MIN_SCALE,
            animationSpec = tween(
                durationMillis = MornyeMotion.scaleMillis(MORNYE_MENU_RETURN_COMPRESS_MS, pace),
                easing = FastOutSlowInEasing,
            ),
        )
        returnScale.animateTo(1f, MornyeMotion.snappySpring(pace))
    }
    return this
        .graphicsLayer {
            val scale = if (reduceMotion) 1f else returnScale.value
            if (scale != 1f) {
                scaleX = scale
                scaleY = scale
            }
        }
        .onPlaced { anchor.coordinates = it }
        .pointerInput(anchorId) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                anchor.coordinates?.takeIf { it.isAttached }?.let { MenuAnchor.record(it.boundsInWindow(), anchorId) }
            }
        }
}

private class AnchorCoordinates {
    var coordinates: LayoutCoordinates? = null
}

/**
 * Leaves this — a row's ⋮ — out of the picture a hold takes of its row (see
 * [longPressMenuClickable]): the lifted row is the thing the menu is about,
 * and a ⋮ on it would offer the very menu already open under it.
 *
 * Not just hidden but given no width for as long as the picture is being
 * taken, so what sat beside it — a duration, a download mark — closes up to
 * the row's edge as it would on a row with no ⋮, instead of stopping short
 * of a blank space. It has to be the outermost of the button's modifiers to
 * do that: a fixed size outside it would hold the width open.
 */
@Composable
fun Modifier.leftOutOfHeldPicture(): Modifier {
    val position = remember { HeldPosition() }
    return this
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            // Only read while a hold is being captured, and only the held
            // row's own button is inside what it covers.
            val capturing = LongPressOrigin.capturing
            if (capturing != null && position.center?.let(capturing::contains) == true) {
                layout(0, placeable.height) {}
            } else {
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            }
        }
        // Kept from the last time it was placed: while collapsed it isn't.
        .onPlaced { position.center = it.boundsInWindow().center }
}

private class HeldPosition {
    var center: Offset? = null
}
