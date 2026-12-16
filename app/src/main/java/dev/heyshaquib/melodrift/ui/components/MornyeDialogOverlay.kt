package dev.heyshaquib.melodrift.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.heyshaquib.melodrift.ui.motion.MornyeMotion
import dev.heyshaquib.melodrift.ui.motion.rememberMotionPace
import dev.heyshaquib.melodrift.ui.motion.rememberReduceMotion

internal const val MORNYE_DIALOG_ENTER_INITIAL_SCALE = 0.92f
internal const val MORNYE_MENU_PANEL_INITIAL_SCALE = 0.84f

internal data class MornyeDialogPose(
    val scale: Float,
    val cardAlpha: Float,
    val scrimAlpha: Float,
)

internal fun computeMornyeDialogPose(
    progress: Float,
    reduceMotion: Boolean,
    initialScale: Float = MORNYE_DIALOG_ENTER_INITIAL_SCALE,
): MornyeDialogPose {
    val scrimAlpha = progress.coerceIn(0f, 1f)
    val cardAlpha = (progress * 1.8f).coerceIn(0f, 1f)
    val scale = if (reduceMotion) {
        1f
    } else {
        initialScale + (1f - initialScale) * progress
    }
    return MornyeDialogPose(
        scale = scale,
        cardAlpha = cardAlpha,
        scrimAlpha = scrimAlpha,
    )
}

@Composable
internal fun rememberMornyeDialogProgress(
    overlayKey: String,
    observeUnderlay: Boolean = true,
): Animatable<Float, *> {
    val reduceMotion = rememberReduceMotion()
    val pace = rememberMotionPace()
    val frameMs = rememberFrameDurationMs()
    val progress = remember { Animatable(0f) }
    if (observeUnderlay) {
        ObserveOverlayUnderlay(key = overlayKey, transitionActive = progress.isRunning)
    }
    LaunchedEffect(Unit) {
        if (!reduceMotion && progress.value == 0f) {
            awaitSteadyTransitionStart(frameDurationMs = frameMs, maxHoldMs = 60L)
        }
        progress.animateTo(
            targetValue = 1f,
            animationSpec = if (reduceMotion) {
                tween(durationMillis = 120, easing = LinearEasing)
            } else {
                MornyeMotion.glassMorphSpring(pace)
            },
        )
    }
    return progress
}

/**
 * Shared Mornye modal overlay container: smoothly fades the dimming scrim
 * while opening the card with [MornyeMotion.glassMorphSpring] scale + fade
 * (or a crisp fade under Reduce Motion) and pauses underlying dynamic chrome
 * via [ObserveOverlayUnderlay].
 */
@Composable
internal fun MornyeDialogOverlay(
    onDismiss: () -> Unit,
    scrimColor: Color,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    overlayKey: String = "mornye_dialog",
    initialScale: Float = MORNYE_DIALOG_ENTER_INITIAL_SCALE,
    cardTransformOrigin: TransformOrigin = TransformOrigin.Center,
    content: @Composable BoxScope.(cardModifier: Modifier) -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    val progress = rememberMornyeDialogProgress(overlayKey = overlayKey)
    val pose = computeMornyeDialogPose(
        progress = progress.value,
        reduceMotion = reduceMotion,
        initialScale = initialScale,
    )

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer { alpha = pose.scrimAlpha }
                .background(scrimColor)
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = onDismiss,
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding),
            contentAlignment = contentAlignment,
        ) {
            content(
                Modifier.graphicsLayer {
                    alpha = pose.cardAlpha
                    scaleX = pose.scale
                    scaleY = pose.scale
                    transformOrigin = cardTransformOrigin
                },
            )
        }
    }
}

internal fun Modifier.mornyeDialogCardEntrance(
    overlayKey: String = "mornye_dialog_card",
    initialScale: Float = MORNYE_DIALOG_ENTER_INITIAL_SCALE,
    origin: TransformOrigin = TransformOrigin.Center,
    observeUnderlay: Boolean = true,
): Modifier = composed {
    val reduceMotion = rememberReduceMotion()
    val progress = rememberMornyeDialogProgress(overlayKey = overlayKey, observeUnderlay = observeUnderlay)
    graphicsLayer {
        val pose = computeMornyeDialogPose(
            progress = progress.value,
            reduceMotion = reduceMotion,
            initialScale = initialScale,
        )
        alpha = pose.cardAlpha
        scaleX = pose.scale
        scaleY = pose.scale
        transformOrigin = origin
    }
}
