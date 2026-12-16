package dev.heyshaquib.melodrift.ui.motion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class Phase6MotionTest {

    @Test
    fun starBounceTargetPeaksWhenActivatedAndDipsWhenCleared() {
        assertEquals(MORNYE_STAR_POP_PEAK, starBounceTarget(active = true), 0.0001f)
        assertTrue(starBounceTarget(active = true) > 1.2f)
        assertEquals(MORNYE_STAR_UNSET_DIP, starBounceTarget(active = false), 0.0001f)
        assertTrue(starBounceTarget(active = false) < 1f)
    }

    @Test
    fun artistHeroPoseRestAndScrollBlurAndPullStretchBehaveCorrectly() {
        val rest = computeArtistHeroPose(
            pullDownPx = 0f,
            firstVisibleIndex = 0,
            firstVisibleOffsetPx = 0,
            artHeightPx = 600f,
            reduceMotion = false,
            reduceDynamicBlur = false,
        )
        assertEquals(1f, rest.scale, 0.0001f)
        assertEquals(0f, rest.scrollBlurAlpha, 0.0001f)

        val pulled = computeArtistHeroPose(
            pullDownPx = 120f,
            firstVisibleIndex = 0,
            firstVisibleOffsetPx = 0,
            artHeightPx = 600f,
            reduceMotion = false,
            reduceDynamicBlur = false,
        )
        assertTrue(pulled.scale in 1.05f..1.18f)
        assertEquals(0f, pulled.scrollBlurAlpha, 0.0001f)

        val midScroll = computeArtistHeroPose(
            pullDownPx = 0f,
            firstVisibleIndex = 0,
            firstVisibleOffsetPx = 165,
            artHeightPx = 600f,
            reduceMotion = false,
            reduceDynamicBlur = false,
        )
        assertEquals(1f, midScroll.scale, 0.0001f)
        assertTrue(midScroll.scrollBlurAlpha in 0.45f..0.55f)

        val pastHero = computeArtistHeroPose(
            pullDownPx = 0f,
            firstVisibleIndex = 1,
            firstVisibleOffsetPx = 40,
            artHeightPx = 600f,
            reduceMotion = false,
            reduceDynamicBlur = false,
        )
        assertEquals(1f, pastHero.scrollBlurAlpha, 0.0001f)
    }

    @Test
    fun artistHeroPoseHonoursReduceMotionAndReduceDynamicBlur() {
        val reducedMotion = computeArtistHeroPose(
            pullDownPx = 200f,
            firstVisibleIndex = 0,
            firstVisibleOffsetPx = 250,
            artHeightPx = 600f,
            reduceMotion = true,
            reduceDynamicBlur = false,
        )
        assertEquals(1f, reducedMotion.scale, 0.0001f)
        assertEquals(0f, reducedMotion.scrollBlurAlpha, 0.0001f)

        val reducedBlur = computeArtistHeroPose(
            pullDownPx = 150f,
            firstVisibleIndex = 1,
            firstVisibleOffsetPx = 0,
            artHeightPx = 600f,
            reduceMotion = false,
            reduceDynamicBlur = true,
        )
        assertTrue(reducedBlur.scale > 1f)
        assertEquals(0f, reducedBlur.scrollBlurAlpha, 0.0001f)
    }

    @Test
    fun menuReturnConstantsMatchMornyeSpec() {
        assertEquals(0.78f, MORNYE_MENU_RETURN_MIN_SCALE, 0.0001f)
        assertEquals(115, MORNYE_MENU_RETURN_COMPRESS_MS)
        assertEquals(0.5f, MORNYE_MENU_RETURN_AT_FRACTION, 0.0001f)
    }

    @Test
    fun landingDipVelocityClampsBoundsAndPreservesPeakAcrossPace() {
        val maxDip = 18f
        assertEquals(0f, computeLandingDipPeakPx(0f, maxDip), 0.0001f)
        assertEquals(0f, computeLandingDipPeakPx(-400f, maxDip), 0.0001f)
        assertEquals(0f, computeLandingDipPeakPx(Float.NaN, maxDip), 0.0001f)
        assertEquals(maxDip * 0.5f, computeLandingDipPeakPx(800f, maxDip), 0.0001f)
        assertEquals(maxDip, computeLandingDipPeakPx(5000f, maxDip), 0.0001f)

        val slowStiffness = MornyeMotion.STANDARD.stiffnessFor(0.5f)
        val fastStiffness = MornyeMotion.STANDARD.stiffnessFor(2.0f)
        val slowVel = computeLandingDipVelocityPx(800f, maxDip, slowStiffness)
        val fastVel = computeLandingDipVelocityPx(800f, maxDip, fastStiffness)
        assertTrue(slowVel > 0f)
        assertEquals(slowVel * 4f, fastVel, 0.01f)
    }
}
