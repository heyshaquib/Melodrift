package dev.heyshaquib.melodrift.ui.motion

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Window-space origin geometry captured from a card that launches a Detail screen. */
@Immutable
data class CardZoomAnchor(
    val browseId: String,
    val boundsInWindow: Rect,
    val cornerRadiusDp: Float,
    val isCircle: Boolean = false,
    val recordedAtNanos: Long = System.nanoTime(),
)

private class LiveCardSlot(
    val token: Any,
    var coordinates: LayoutCoordinates?,
    var cornerRadiusDp: Float,
    var isCircle: Boolean,
)

private class CardCoordHolder {
    var coordinates: LayoutCoordinates? = null
}

/**
 * Coordinates tapped card bounds (`boundsInWindow` + corner radius) across `sharedUi` and `app`
 * so `DetailScreen` expands directly from the tapped card and shrinks back into its live slot.
 */
object CardZoomOrigin {
    private const val FRESH_NANOS = 3_000_000_000L

    private val liveSlots = LinkedHashMap<String, MutableList<LiveCardSlot>>()
    private var lastTapped: CardZoomAnchor? = null

    fun registerSlot(
        token: Any,
        browseId: String,
        coordinates: LayoutCoordinates,
        cornerRadiusDp: Float,
        isCircle: Boolean,
    ) {
        val list = liveSlots.getOrPut(browseId) { mutableListOf() }
        val existing = list.firstOrNull { it.token === token }
        if (existing != null) {
            existing.coordinates = coordinates
            existing.cornerRadiusDp = cornerRadiusDp
            existing.isCircle = isCircle
        } else {
            list += LiveCardSlot(token, coordinates, cornerRadiusDp, isCircle)
        }
    }

    fun unregisterSlot(token: Any, browseId: String) {
        val list = liveSlots[browseId] ?: return
        list.removeAll { it.token === token }
        if (list.isEmpty()) liveSlots.remove(browseId)
    }

    fun recordTap(
        browseId: String,
        boundsInWindow: Rect,
        cornerRadiusDp: Float,
        isCircle: Boolean = false,
    ) {
        if (boundsInWindow.width <= 0f || boundsInWindow.height <= 0f) return
        lastTapped = CardZoomAnchor(
            browseId = browseId,
            boundsInWindow = boundsInWindow,
            cornerRadiusDp = cornerRadiusDp,
            isCircle = isCircle,
        )
    }

    /** Consumes the most recent tap origin if it matches [browseId] and is fresh (< 3s). */
    fun consumeTap(browseId: String): CardZoomAnchor? {
        val tap = lastTapped ?: return null
        if (tap.browseId != browseId) return null
        if (System.nanoTime() - tap.recordedAtNanos > FRESH_NANOS) {
            lastTapped = null
            return null
        }
        lastTapped = null
        return tap
    }

    /**
     * Resolves a return target when shrinking [browseId] back into a card: prefers the card's
     * current attached window bounds if still on screen, falling back to [fallback].
     */
    fun resolveReturnTarget(browseId: String, fallback: CardZoomAnchor?): CardZoomAnchor? {
        val live = liveSlots[browseId].orEmpty().lastOrNull { slot ->
            val coords = slot.coordinates
            coords != null && coords.isAttached && coords.boundsInWindow().let { it.width > 0f && it.height > 0f }
        }
        if (live != null) {
            val coords = live.coordinates
            if (coords != null && coords.isAttached) {
                return CardZoomAnchor(
                    browseId = browseId,
                    boundsInWindow = coords.boundsInWindow(),
                    cornerRadiusDp = live.cornerRadiusDp,
                    isCircle = live.isCircle,
                )
            }
        }
        return fallback
    }
}

/**
 * Marks a card or thumbnail artwork as a zoom source for destination [browseId], recording its
 * window bounds on pointer-down and staying registered while attached for zoom-back return.
 */
@Composable
fun Modifier.cardZoomSource(
    browseId: String?,
    cornerRadius: Dp = 10.dp,
    isCircle: Boolean = false,
): Modifier {
    val cleanId = browseId?.takeIf { it.isNotBlank() } ?: return this
    val token = remember(cleanId) { Any() }
    val coordHolder = remember(cleanId) { CardCoordHolder() }

    DisposableEffect(cleanId, token) {
        onDispose { CardZoomOrigin.unregisterSlot(token, cleanId) }
    }

    return this
        .onGloballyPositioned { coords ->
            coordHolder.coordinates = coords
            if (coords.isAttached) {
                CardZoomOrigin.registerSlot(
                    token = token,
                    browseId = cleanId,
                    coordinates = coords,
                    cornerRadiusDp = cornerRadius.value,
                    isCircle = isCircle,
                )
            }
        }
        .pointerInput(cleanId, cornerRadius, isCircle) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val coords = coordHolder.coordinates
                if (coords != null && coords.isAttached) {
                    CardZoomOrigin.recordTap(
                        browseId = cleanId,
                        boundsInWindow = coords.boundsInWindow(),
                        cornerRadiusDp = cornerRadius.value,
                        isCircle = isCircle,
                    )
                }
            }
        }
}
