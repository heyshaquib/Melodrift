package dev.heyshaquib.melodrift.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.heyshaquib.melodrift.ui.player.PlayerSettings
import kotlin.math.E
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Allowed speed factors under Settings -> Appearance -> Animation speed. */
val MOTION_PACE_OPTIONS: List<Float> = listOf(0.5f, 1.0f, 1.5f, 2.0f)

/** Threshold small enough for 0..1 normalized progress & scale springs not to pop visibly at settle. */
const val PROGRESS_VISIBILITY_THRESHOLD: Float = 0.0005f

/** Converts any persisted speed value to a finite positive pace factor. */
fun sanitizeMotionPace(pace: Float): Float =
    if (pace.isFinite() && pace > 0f) pace else 1.0f

/** Snaps a stored pace float to the nearest selectable preset (`0.5x`, `1x`, `1.5x`, `2x`). */
fun snapMotionPace(pace: Float): Float {
    if (!pace.isFinite() || pace <= 0f) return 1.0f
    return MOTION_PACE_OPTIONS.minByOrNull { abs(it - pace) } ?: 1.0f
}

/** Human-readable chip label for a [MOTION_PACE_OPTIONS] entry. */
fun formatMotionPaceLabel(pace: Float): String = when (snapMotionPace(pace)) {
    0.5f -> "0.5×"
    1.5f -> "1.5×"
    2.0f -> "2×"
    else -> "1×"
}

/**
 * Physical spring parameters matching Mornye's SwiftUI-style `(duration, bounce)`
 * definition and pace-invariant damping ratio.
 */
data class MornyeSpringToken(
    val durationMs: Int,
    val bounce: Float = 0f,
) {
    /** Undamped stiffness `k = (2*pi / durationSeconds)^2` at `1x` pace (unit mass). */
    val baseStiffness: Float
        get() {
            val seconds = durationMs / 1000f
            val omega = (2.0 * PI / seconds).toFloat()
            return omega * omega
        }

    /** Dimensionless damping ratio `zeta = 1 - bounce`, invariant across [pace]. */
    val dampingRatio: Float
        get() = if (bounce >= 0f) {
            (1f - bounce).coerceAtLeast(0.05f)
        } else {
            1f / (1f + bounce)
        }

    /** Scaled stiffness `baseStiffness * pace^2` preserving bounce shape at the chosen speed. */
    fun stiffnessFor(pace: Float = 1.0f): Float {
        val p = sanitizeMotionPace(pace)
        return baseStiffness * p * p
    }

    /** Builds a Compose [SpringSpec] scaled by [pace]. */
    fun <T> spec(
        pace: Float = 1.0f,
        visibilityThreshold: T? = null,
    ): SpringSpec<T> = spring(
        dampingRatio = dampingRatio,
        stiffness = stiffnessFor(pace),
        visibilityThreshold = visibilityThreshold,
    )

    /** Builds either a paced [SpringSpec] or an instant [snap] when [reduceMotion] is active. */
    fun <T> specOrSnap(
        reduceMotion: Boolean,
        pace: Float = 1.0f,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> =
        if (reduceMotion) snap() else spec(pace = pace, visibilityThreshold = visibilityThreshold)
}

/**
 * Mornye spring presets ported cleanly from `app_motion.dart` (`MornyeMotion`).
 *
 * Naming follows SwiftUI `spring(duration:bounce:)`:
 * - [FAST], [STANDARD], [SLOW], [EFFECTS_FAST], [EFFECTS]: critically damped (`bounce = 0`).
 * - [SNAPPY], [CARRY]: light 15% bounce (`dampingRatio = 0.85`).
 * - [LANDING], [GLASS_MORPH]: 22% bounce (`dampingRatio = 0.78`) for weight/morph settle.
 * - [GLASS_PRESS]: 25% bounce (`dampingRatio = 0.75`) for tactile Liquid Glass rebound.
 */
object MornyeMotion {
    val FAST = MornyeSpringToken(durationMs = 250, bounce = 0f)
    val STANDARD = MornyeSpringToken(durationMs = 350, bounce = 0f)
    val SLOW = MornyeSpringToken(durationMs = 500, bounce = 0f)
    val SNAPPY = MornyeSpringToken(durationMs = 350, bounce = 0.15f)
    val CARRY = MornyeSpringToken(durationMs = 480, bounce = 0.15f)
    val LANDING = MornyeSpringToken(durationMs = 500, bounce = 0.22f)
    val GLASS_PRESS = MornyeSpringToken(durationMs = 300, bounce = 0.25f)
    val GLASS_MORPH = MornyeSpringToken(durationMs = 480, bounce = 0.22f)
    val EFFECTS_FAST = MornyeSpringToken(durationMs = 150, bounce = 0f)
    val EFFECTS = MornyeSpringToken(durationMs = 250, bounce = 0f)

    /**
     * Analytical normalized step response of a critically damped spring (`omega_n * t` across `[0, 7.2]`)
     * so exiting surfaces depart fastest-first without tail lag.
     */
    val FastLeavingEasing: Easing = Easing { raw ->
        val t = raw.coerceIn(0f, 1f)
        if (t <= 0f) return@Easing 0f
        if (t >= 1f) return@Easing 1f
        val k = 7.2f
        val maxStep = 1f - (1f + k) * exp(-k)
        val u = k * t
        val y = 1f - (1f + u) * exp(-u)
        (y / maxStep).coerceIn(0f, 1f)
    }

    fun scaleMillis(designedMs: Int, pace: Float = 1.0f): Int =
        (designedMs / sanitizeMotionPace(pace)).roundToInt().coerceAtLeast(1)

    fun <T> fastSpring(pace: Float = 1.0f, visibilityThreshold: T? = null): SpringSpec<T> =
        FAST.spec(pace, visibilityThreshold)

    fun <T> standardSpring(pace: Float = 1.0f, visibilityThreshold: T? = null): SpringSpec<T> =
        STANDARD.spec(pace, visibilityThreshold)

    fun <T> slowSpring(pace: Float = 1.0f, visibilityThreshold: T? = null): SpringSpec<T> =
        SLOW.spec(pace, visibilityThreshold)

    fun <T> snappySpring(pace: Float = 1.0f, visibilityThreshold: T? = null): SpringSpec<T> =
        SNAPPY.spec(pace, visibilityThreshold)

    fun <T> carrySpring(pace: Float = 1.0f, visibilityThreshold: T? = null): SpringSpec<T> =
        CARRY.spec(pace, visibilityThreshold)

    fun <T> landingSpring(pace: Float = 1.0f, visibilityThreshold: T? = null): SpringSpec<T> =
        LANDING.spec(pace, visibilityThreshold)

    fun <T> glassPressSpring(pace: Float = 1.0f, visibilityThreshold: T? = null): SpringSpec<T> =
        GLASS_PRESS.spec(pace, visibilityThreshold)

    fun <T> glassMorphSpring(pace: Float = 1.0f, visibilityThreshold: T? = null): SpringSpec<T> =
        GLASS_MORPH.spec(pace, visibilityThreshold)

    fun <T> effectsFastSpring(pace: Float = 1.0f, visibilityThreshold: T? = null): SpringSpec<T> =
        EFFECTS_FAST.spec(pace, visibilityThreshold)

    fun <T> effectsSpring(pace: Float = 1.0f, visibilityThreshold: T? = null): SpringSpec<T> =
        EFFECTS.spec(pace, visibilityThreshold)

    /** Fastest-first leaving spec matching Mornye's `_fast.leaving` (`FastLeavingEasing` over paced 250ms). */
    fun <T> fastLeavingSpec(pace: Float = 1.0f): FiniteAnimationSpec<T> = tween(
        durationMillis = scaleMillis(FAST.durationMs, pace),
        easing = FastLeavingEasing,
    )

    fun <T> fastLeavingSpecOrSnap(
        reduceMotion: Boolean,
        pace: Float = 1.0f,
    ): FiniteAnimationSpec<T> = if (reduceMotion) snap() else fastLeavingSpec(pace)
}

/**
 * Effective reduce-motion flag combining Settings -> Appearance -> Reduce animation
 * with OS Developer Options -> Animator duration scale = 0.
 */
@Composable
fun rememberReduceMotion(): Boolean {
    val appReduce by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val systemDisabled = rememberSystemAnimatorDisabled()
    return appReduce || systemDisabled
}

/**
 * User-selected animation pace (`0.5x`, `1x`, `1.5x`, `2x`). Non-timing motion
 * (lyrics clocks, seek bars, direct finger drags) should not scale by this value.
 */
@Composable
fun rememberMotionPace(): Float {
    val raw by PlayerSettings.motionPace.collectAsStateWithLifecycle()
    return sanitizeMotionPace(raw)
}

/** Returns [spec] unchanged when motion is active, or [snap] when [reduceMotion] is true. */
@Composable
fun <T> motionSpecOrSnap(
    spec: FiniteAnimationSpec<T>,
    reduceMotion: Boolean = rememberReduceMotion(),
): FiniteAnimationSpec<T> = if (reduceMotion) snap() else spec

/** Non-composable variant avoiding allocating [spec] when [reduceMotion] is active. */
inline fun <T> finiteSpecOrSnap(
    reduceMotion: Boolean,
    spec: () -> FiniteAnimationSpec<T>,
): FiniteAnimationSpec<T> = if (reduceMotion) snap() else spec()

const val MORNYE_STAR_POP_PEAK: Float = 1.25f
const val MORNYE_STAR_UNSET_DIP: Float = 0.88f
const val ARTIST_HERO_SCROLL_BLUR_DP: Float = 18f
const val MORNYE_MENU_RETURN_MIN_SCALE: Float = 0.78f
const val MORNYE_MENU_RETURN_COMPRESS_MS: Int = 115
const val MORNYE_MENU_RETURN_AT_FRACTION: Float = 0.5f
const val MORNYE_MINI_LANDING_DIP_MAX_DP: Float = 6f
private const val LANDING_DIP_FULL_VELOCITY_PX: Float = 1600f

/** Computes bounded downward dip peak (px) for a drag-closed player sheet landing on the mini-player. */
fun computeLandingDipPeakPx(arrivalVelocityPx: Float, maxDipPx: Float): Float {
    if (!arrivalVelocityPx.isFinite() || !maxDipPx.isFinite()) return 0f
    if (arrivalVelocityPx <= 0f || maxDipPx <= 0f) return 0f
    return (arrivalVelocityPx / LANDING_DIP_FULL_VELOCITY_PX).coerceIn(0f, 1f) * maxDipPx
}

/** Converts a desired landing dip peak (px) into an initial impulse velocity for a critically damped spring. */
fun computeLandingDipVelocityPx(
    arrivalVelocityPx: Float,
    maxDipPx: Float,
    stiffness: Float,
): Float {
    if (!stiffness.isFinite() || stiffness <= 0f) return 0f
    val peak = computeLandingDipPeakPx(arrivalVelocityPx, maxDipPx)
    if (peak <= 0f) return 0f
    return peak * E.toFloat() * sqrt(stiffness)
}

fun starBounceTarget(active: Boolean): Float =
    if (active) MORNYE_STAR_POP_PEAK else MORNYE_STAR_UNSET_DIP

@Composable
fun rememberMornyeIconPopScale(
    trigger: Boolean,
    reduceMotion: Boolean = rememberReduceMotion(),
    pace: Float = rememberMotionPace(),
): Float {
    var initialized by remember { mutableStateOf(false) }
    val scale = remember { Animatable(1f) }
    LaunchedEffect(trigger, reduceMotion) {
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        if (reduceMotion) {
            scale.snapTo(1f)
            return@LaunchedEffect
        }
        scale.animateTo(starBounceTarget(trigger), MornyeMotion.effectsFastSpring(pace))
        scale.animateTo(1f, MornyeMotion.glassPressSpring(pace))
    }
    return if (reduceMotion) 1f else scale.value
}

data class MornyeArtistHeroPose(
    val scale: Float,
    val scrollBlurAlpha: Float,
)

fun computeArtistHeroPose(
    pullDownPx: Float,
    firstVisibleIndex: Int,
    firstVisibleOffsetPx: Int,
    artHeightPx: Float,
    reduceMotion: Boolean,
    reduceDynamicBlur: Boolean,
): MornyeArtistHeroPose {
    val stretchScale = if (reduceMotion || artHeightPx <= 0f || pullDownPx <= 0f) {
        1f
    } else {
        1f + (pullDownPx.coerceAtLeast(0f) / (artHeightPx * 2.2f)).coerceAtMost(0.18f)
    }
    val blurAlpha = if (reduceDynamicBlur || reduceMotion || artHeightPx <= 0f) {
        0f
    } else {
        val scrolled = if (firstVisibleIndex > 0) artHeightPx else firstVisibleOffsetPx.toFloat().coerceAtLeast(0f)
        (scrolled / (artHeightPx * 0.55f)).coerceIn(0f, 1f)
    }
    return MornyeArtistHeroPose(
        scale = stretchScale,
        scrollBlurAlpha = blurAlpha,
    )
}

/**
 * State-backed fade-in for loaded lists after an observed [isLoading] skeleton;
 * cached cold-start launches stay at `1f` immediately and never delay first paint.
 */
@Composable
fun rememberMornyeLoadedAlphaState(
    isLoading: Boolean,
    resetKey: Any? = Unit,
    reduceMotion: Boolean = rememberReduceMotion(),
    pace: Float = rememberMotionPace(),
): State<Float> {
    var sawLoading by remember(resetKey) { mutableStateOf(isLoading) }
    if (isLoading && !sawLoading) {
        sawLoading = true
    }
    val target = if (isLoading) 0.15f else 1f
    if (reduceMotion || !sawLoading) {
        return rememberUpdatedState(if (isLoading) 0f else 1f)
    }
    return animateFloatAsState(
        targetValue = target,
        animationSpec = MornyeMotion.effectsSpring(pace),
        label = "mornyeLoadedReveal",
    )
}

/**
 * Fades loaded content in only after an observed loading skeleton state;
 * cached cold-start launches start at `1f` immediately with zero delay.
 */
@Composable
fun rememberMornyeLoadedAlpha(
    isLoading: Boolean,
    resetKey: Any? = Unit,
    reduceMotion: Boolean = rememberReduceMotion(),
    pace: Float = rememberMotionPace(),
): Float = rememberMornyeLoadedAlphaState(
    isLoading = isLoading,
    resetKey = resetKey,
    reduceMotion = reduceMotion,
    pace = pace,
).value

/** Applies post-loading reveal alpha in the draw layer without recomposing rows. */
fun Modifier.mornyeLoadedReveal(alphaState: State<Float>): Modifier =
    graphicsLayer {
        val value = alphaState.value
        if (value < 0.999f) alpha = value
    }
