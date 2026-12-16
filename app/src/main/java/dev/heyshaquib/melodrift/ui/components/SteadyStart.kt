package dev.heyshaquib.melodrift.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalView

/** Maximum wall time a transition holds at 0 before starting regardless ([SteadyStartTicks.holdLimit]). */
const val STEADY_START_HOLD_LIMIT_MS = 200L

private const val LATE_FRAME_THRESHOLD = 2.5f
private const val MAX_ABSORBED_LATE_FRAMES = 3

/** Nominal frame duration in ms from the attached display (falls back to 60 Hz). */
@Composable
fun rememberFrameDurationMs(): Float {
    val view = LocalView.current
    return remember(view) {
        val rate = view.display?.refreshRate ?: 0f
        if (rate > 0f) 1000f / rate else 1000f / 60f
    }
}

/**
 * Waits out Frame 0 layout/shader warmup and optional backdrop capture readiness
 * (bounded strictly by [maxHoldMs]) before launching an entrance [Animatable],
 * matching Mornye's `SteadyStartTicks` so heavy screens don't skip their first
 * frames on open.
 */
suspend fun awaitSteadyTransitionStart(
    frameDurationMs: Float = 16.6667f,
    maxHoldMs: Long = STEADY_START_HOLD_LIMIT_MS,
    holdWhile: () -> Boolean = { false },
) {
    val startNanos = withFrameNanos { it }
    val limitNanos = maxHoldMs.coerceAtLeast(0L) * 1_000_000L
    val lateStepNanos = (frameDurationMs * LATE_FRAME_THRESHOLD * 1_000_000f).toLong()
    var prevNanos = startNanos
    var absorbedLate = 0

    while (true) {
        if (prevNanos - startNanos >= limitNanos) break
        val waitingOnReady = holdWhile()
        val shouldCheckSettledFrame = waitingOnReady || absorbedLate == 0
        if (!shouldCheckSettledFrame) break

        val nowNanos = withFrameNanos { it }
        val stepNanos = nowNanos - prevNanos
        prevNanos = nowNanos

        if (!waitingOnReady) {
            if (stepNanos > lateStepNanos && absorbedLate < MAX_ABSORBED_LATE_FRAMES) {
                absorbedLate++
            } else {
                break
            }
        }
    }
}
