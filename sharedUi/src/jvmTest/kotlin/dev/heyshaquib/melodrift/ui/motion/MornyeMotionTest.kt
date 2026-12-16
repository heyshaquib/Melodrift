package dev.heyshaquib.melodrift.ui.motion

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class MornyeMotionTest {

    @Test
    fun springToken_matchesSwiftUiDurationAndBounceConversion() {
        val fast = MornyeMotion.FAST
        val expectedStiffness = (2.0 * PI / 0.25).let { it * it }.toFloat()
        assertEquals(expectedStiffness, fast.baseStiffness, 0.5f)
        assertEquals(1.0f, fast.dampingRatio, 0.0001f)

        val landing = MornyeMotion.LANDING
        assertEquals(0.78f, landing.dampingRatio, 0.0001f)

        val glassPress = MornyeMotion.GLASS_PRESS
        assertEquals(0.75f, glassPress.dampingRatio, 0.0001f)
    }

    @Test
    fun motionPace_scalesStiffnessByPaceSquaredAndPreservesBounce() {
        val base = MornyeMotion.SNAPPY
        val spec1x = base.spec<Float>(pace = 1.0f)
        val spec2x = base.spec<Float>(pace = 2.0f)
        val specHalf = base.spec<Float>(pace = 0.5f)

        assertEquals(spec1x.dampingRatio, spec2x.dampingRatio, 0.0001f)
        assertEquals(spec1x.dampingRatio, specHalf.dampingRatio, 0.0001f)
        assertEquals(spec1x.stiffness * 4f, spec2x.stiffness, 1f)
        assertEquals(spec1x.stiffness * 0.25f, specHalf.stiffness, 0.25f)
    }

    @Test
    fun scaleMillis_scalesInverseOfPaceAndClampsMinimum() {
        assertEquals(250, MornyeMotion.scaleMillis(250, pace = 1.0f))
        assertEquals(500, MornyeMotion.scaleMillis(250, pace = 0.5f))
        assertEquals(125, MornyeMotion.scaleMillis(250, pace = 2.0f))
        assertEquals(1, MornyeMotion.scaleMillis(1, pace = 100f))
        assertEquals(250, MornyeMotion.scaleMillis(250, pace = -1f))
    }

    @Test
    fun snapMotionPace_picksNearestSupportedPreset() {
        assertEquals(0.5f, snapMotionPace(0.4f), 0.0001f)
        assertEquals(1.0f, snapMotionPace(1.0f), 0.0001f)
        assertEquals(1.5f, snapMotionPace(1.4f), 0.0001f)
        assertEquals(2.0f, snapMotionPace(2.5f), 0.0001f)
        assertEquals(1.0f, snapMotionPace(Float.NaN), 0.0001f)
        assertEquals("0.5×", formatMotionPaceLabel(0.5f))
        assertEquals("1×", formatMotionPaceLabel(1.0f))
        assertEquals("1.5×", formatMotionPaceLabel(1.5f))
        assertEquals("2×", formatMotionPaceLabel(2.0f))
    }

    @Test
    fun specOrSnap_switchesBetweenSpringAndSnap() {
        val animated = MornyeMotion.STANDARD.specOrSnap<Float>(reduceMotion = false, pace = 1.5f)
        val reduced = MornyeMotion.STANDARD.specOrSnap<Float>(reduceMotion = true, pace = 1.5f)

        assertTrue(animated is SpringSpec)
        assertTrue(reduced is SnapSpec)
    }

    @Test
    fun fastLeavingEasing_movesFastestFirstAndSettlesCleanly() {
        val t0 = MornyeMotion.FastLeavingEasing.transform(0f)
        val tQuarter = MornyeMotion.FastLeavingEasing.transform(0.25f)
        val tHalf = MornyeMotion.FastLeavingEasing.transform(0.50f)
        val t1 = MornyeMotion.FastLeavingEasing.transform(1f)

        assertEquals(0f, t0, 0.0001f)
        assertTrue("Expected >50% progress by quarter mark, got $tQuarter", tQuarter > 0.50f)
        assertTrue("Expected monotonic progress", tHalf > tQuarter && tHalf < 1f)
        assertEquals(1f, t1, 0.0001f)
    }
}
