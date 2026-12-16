package dev.heyshaquib.melodrift.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MornyeDialogOverlayTest {

    @Test
    fun computeMornyeDialogPoseScalesFromInitialToSettled() {
        val start = computeMornyeDialogPose(progress = 0f, reduceMotion = false)
        assertEquals(MORNYE_DIALOG_ENTER_INITIAL_SCALE, start.scale, 0.0001f)
        assertEquals(0f, start.cardAlpha, 0.0001f)
        assertEquals(0f, start.scrimAlpha, 0.0001f)

        val mid = computeMornyeDialogPose(progress = 0.5f, reduceMotion = false)
        assertEquals(0.96f, mid.scale, 0.0001f)
        assertTrue(mid.cardAlpha > 0.85f)
        assertEquals(0.5f, mid.scrimAlpha, 0.0001f)

        val overshoot = computeMornyeDialogPose(progress = 1.03f, reduceMotion = false)
        assertTrue(overshoot.scale > 1f)
        assertEquals(1f, overshoot.cardAlpha, 0.0001f)
        assertEquals(1f, overshoot.scrimAlpha, 0.0001f)
    }

    @Test
    fun computeMornyeDialogPoseKeepsUnitScaleUnderReduceMotion() {
        val mid = computeMornyeDialogPose(progress = 0.4f, reduceMotion = true)
        assertEquals(1f, mid.scale, 0.0001f)
        assertEquals(0.4f, mid.scrimAlpha, 0.0001f)
    }
}
