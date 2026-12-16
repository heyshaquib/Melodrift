package dev.heyshaquib.melodrift.ui.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase5MotionTest {

    @Test
    fun earlyTabLabelFadeOut_completesAt45PercentProgress() {
        assertEquals(1.0f, computeEarlyTabLabelFadeOut(0f), 0.0001f)
        assertTrue(computeEarlyTabLabelFadeOut(0.225f) in 0.49f..0.51f)
        assertEquals(0.0f, computeEarlyTabLabelFadeOut(0.45f), 0.0001f)
        assertEquals(0.0f, computeEarlyTabLabelFadeOut(0.80f), 0.0001f)
        assertEquals(0.0f, computeEarlyTabLabelFadeOut(1.0f), 0.0001f)
    }

    @Test
    fun pressScaleConstants_matchMornyePhysicsTargets() {
        assertEquals(0.945f, MORNYE_PRESS_COMPRESS_SCALE, 0.0001f)
        assertEquals(1.045f, MORNYE_GLASS_SWELL_SCALE, 0.0001f)
    }
}
