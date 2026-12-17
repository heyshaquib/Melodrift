package dev.heyshaquib.melodrift.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.heyshaquib.melodrift.ui.motion.CardZoomAnchor

private const val ZOOM_BACKDROP_SCRIM_MAX_ALPHA = 0.24f
private const val ZOOM_PREDICTIVE_MAX_PREVIEW = 0.40f
private const val ZOOM_MIN_BASE_SCALE = 0.16f
private const val ZOOM_MAX_BASE_SCALE = 0.96f
private const val ZOOM_SOLID_AT = 0.35f
private const val ZOOM_CLOSING_GONE_AT = 0.10f

@Immutable
data class CardZoomPose(
    val scale: Float,
    val translationX: Float,
    val translationY: Float,
    val clipHeightFraction: Float,
    val cornerRadiusPx: Float,
    val contentAlpha: Float,
    val scrimAlpha: Float,
    val clipActive: Boolean,
)

/**
 * Pure Mornye `_zoomPose` + `_swipePose` geometry mapping `topPresence` (`0 = cardBounds`, `1 = full page`)
 * using GPU top-center `TransformOrigin(0.5f, 0f)` alignment. When [swipePreview] (`0..0.40`) is active,
 * blends seamlessly from `_swipePose` (`p = 1`) straight back into [cardInHost] (`p = 0`) on commit.
 * When [isClosing] is true, [contentAlpha] reaches `0` cleanly at `topPresence <= 0.10f` (`_goneAt`)
 * so the closing spring's final settle never lingers over the card beneath.
 */
fun computeCardZoomPose(
    topPresence: Float,
    hostSize: Size,
    cardInHost: Rect?,
    cardCornerPx: Float,
    swipePreview: Float = 0f,
    rtlSign: Float = 1f,
    isClosing: Boolean = false,
): CardZoomPose {
    val p = if (topPresence.isFinite()) topPresence.coerceIn(0f, 1f) else 1f
    val w = hostSize.width.coerceAtLeast(1f)
    val h = hostSize.height.coerceAtLeast(1f)
    val preview = if (swipePreview.isFinite()) swipePreview.coerceIn(0f, ZOOM_PREDICTIVE_MAX_PREVIEW) else 0f
    val hostBounds = Rect(0f, 0f, w, h)
    val fadeStart = if (isClosing) ZOOM_CLOSING_GONE_AT else 0f
    val fade = ((p - fadeStart) / (ZOOM_SOLID_AT - fadeStart)).coerceIn(0f, 1f)

    val zoomPose = if (
        cardInHost == null ||
        cardInHost.width <= 1f ||
        cardInHost.height <= 1f ||
        !cardInHost.overlaps(hostBounds)
    ) {
        CardZoomPose(
            scale = lerp(0.86f, 1f, p),
            translationX = 0f,
            translationY = 0f,
            clipHeightFraction = 1f,
            cornerRadiusPx = lerp(24f, 0f, p),
            contentAlpha = fade,
            scrimAlpha = ZOOM_BACKDROP_SCRIM_MAX_ALPHA * p,
            clipActive = p < 0.998f,
        )
    } else {
        val baseScale = (cardInHost.width / w).coerceIn(ZOOM_MIN_BASE_SCALE, ZOOM_MAX_BASE_SCALE)
        val scale = lerp(baseScale, 1f, p)
        val unscaledCardH = (cardInHost.height / baseScale).coerceIn(1f, h)
        val clipHeightFrac = lerp(unscaledCardH / h, 1f, p).coerceIn(0.05f, 1f)

        val startDx = cardInHost.center.x - w * 0.5f
        val startDy = cardInHost.top
        val tx = lerp(startDx, 0f, p)
        val ty = lerp(startDy, 0f, p)

        // Divide corner by baseScale at t=0 so on-screen scaled corner equals cardCornerPx exactly.
        val unscaledCornerStart = cardCornerPx / baseScale
        val cornerPx = lerp(unscaledCornerStart, 0f, p)

        CardZoomPose(
            scale = scale,
            translationX = tx,
            translationY = ty,
            clipHeightFraction = clipHeightFrac,
            cornerRadiusPx = cornerPx,
            contentAlpha = fade,
            scrimAlpha = ZOOM_BACKDROP_SCRIM_MAX_ALPHA * p,
            clipActive = p < 0.998f,
        )
    }

    if (preview <= 0.0005f) return zoomPose

    val swipeScale = (1f - preview * 0.35f).coerceIn(0.6f, 1f)
    val swipeOffsetX = preview * w * 0.22f * rtlSign
    val swipeOffsetY = preview * h * 0.06f
    val swipeCornerPx = cardCornerPx.coerceAtLeast(24f) * (preview / ZOOM_PREDICTIVE_MAX_PREVIEW)
    val swipeScrim = ZOOM_BACKDROP_SCRIM_MAX_ALPHA * (1f - preview * 0.8f)

    // At p=1, render pure _swipePose; as commit animates p -> 0, glide smoothly into zoomPose(0) (exact card).
    return CardZoomPose(
        scale = lerp(zoomPose.scale, swipeScale, p),
        translationX = lerp(zoomPose.translationX, swipeOffsetX, p),
        translationY = lerp(zoomPose.translationY, swipeOffsetY, p),
        clipHeightFraction = lerp(zoomPose.clipHeightFraction, 1f, p),
        cornerRadiusPx = lerp(zoomPose.cornerRadiusPx, swipeCornerPx, p),
        contentAlpha = lerp(zoomPose.contentAlpha, 1f, p),
        scrimAlpha = lerp(zoomPose.scrimAlpha, swipeScrim, p),
        clipActive = true,
    )
}

/** Caps Android Predictive Back zoom preview strictly at 40% (`_swipePose`). */
fun computeCardZoomPredictivePreview(backProgress: Float): Float {
    val clamped = if (backProgress.isFinite()) backProgress.coerceIn(0f, 1f) else 0f
    return clamped * ZOOM_PREDICTIVE_MAX_PREVIEW
}

/** Resolves effective card corner px in density space (supporting circular artist avatars cleanly). */
fun resolveCardZoomCornerPx(anchor: CardZoomAnchor?, density: Density): Float {
    if (anchor == null) return 0f
    return if (anchor.isCircle) {
        minOf(anchor.boundsInWindow.width, anchor.boundsInWindow.height) * 0.5f
    } else {
        with(density) { anchor.cornerRadiusDp.dp.toPx() }
    }
}

/**
 * Value-typed GPU-backed [Shape] clipping top-anchored height fraction and rounded corners
 * cleanly via [Outline.Rounded]. Structural equality triggers Compose `OutlineResolver`
 * invalidation on every animation frame while active.
 */
internal data class CardZoomClipShape(
    val heightFraction: Float,
    val cornerRadiusPx: Float,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val h = (size.height * heightFraction.coerceIn(0.01f, 1f)).coerceAtMost(size.height)
        val r = cornerRadiusPx.coerceAtLeast(0f).coerceAtMost(minOf(size.width, h) * 0.5f)
        return Outline.Rounded(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = h,
                cornerRadius = CornerRadius(r, r),
            ),
        )
    }
}
