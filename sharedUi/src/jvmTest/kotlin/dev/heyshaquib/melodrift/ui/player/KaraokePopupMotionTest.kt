package dev.heyshaquib.melodrift.ui.player

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KaraokePopupMotionTest {

    @Test
    fun `pose scales smoothly within popup surface bounds and settles cleanly`() {
        val closed = computeKaraokePopupPose(progress = 0f, placedAbove = true, reduceMotion = false)
        assertEquals(0f, closed.alpha, 0.0001f)
        assertTrue(closed.scale in 0.8f..0.95f)
        assertEquals(1f, closed.pivotY, 0.0001f)

        val mid = computeKaraokePopupPose(progress = 0.5f, placedAbove = true, reduceMotion = false)
        assertTrue(mid.alpha in 0.5f..1f)
        assertTrue(mid.scale in closed.scale..1f)

        val open = computeKaraokePopupPose(progress = 1f, placedAbove = true, reduceMotion = false)
        assertEquals(1f, open.alpha, 0.0001f)
        assertEquals(1f, open.scale, 0.0001f)

        val clampedOvershoot = computeKaraokePopupPose(progress = 1.1f, placedAbove = true, reduceMotion = false)
        assertEquals(1f, clampedOvershoot.scale, 0.0001f)
        assertEquals(1f, clampedOvershoot.alpha, 0.0001f)
    }

    @Test
    fun `reduce motion keeps unit scale and linear fade`() {
        val mid = computeKaraokePopupPose(progress = 0.4f, placedAbove = true, reduceMotion = true)
        assertEquals(1f, mid.scale, 0.0001f)
        assertEquals(0.4f, mid.alpha, 0.0001f)
    }

    @Test
    fun `pivot adapts vertically and horizontally for placement and rtl`() {
        val aboveLtr = computeKaraokePopupPose(progress = 1f, placedAbove = true, isRtl = false, reduceMotion = false)
        val belowRtl = computeKaraokePopupPose(progress = 1f, placedAbove = false, isRtl = true, reduceMotion = false)
        assertEquals(1f, aboveLtr.pivotY, 0.0001f)
        assertEquals(0f, belowRtl.pivotY, 0.0001f)
        assertEquals(1f - aboveLtr.pivotX, belowRtl.pivotX, 0.0001f)
    }

    @Test
    fun `anchor alignment keeps popup aligned to trailing disc edge in ltr and rtl`() {
        val window = IntSize(1080, 2400)
        val popup = IntSize(415, 415)
        val ltrAnchor = IntRect(left = 900, top = 1260, right = 990, bottom = 1350)
        val (ltrOffset, ltrAbove) = resolveKaraokePopupPosition(ltrAnchor, window, LayoutDirection.Ltr, popup)
        assertTrue(ltrAbove)
        assertEquals(IntOffset(990 - 415, 1260 - 27 - 415), ltrOffset)

        val rtlAnchor = IntRect(left = 90, top = 1260, right = 180, bottom = 1350)
        val (rtlOffset, rtlAbove) = resolveKaraokePopupPosition(rtlAnchor, window, LayoutDirection.Rtl, popup)
        assertTrue(rtlAbove)
        assertEquals(IntOffset(90, 1260 - 27 - 415), rtlOffset)

        val nearTopAnchor = IntRect(left = 900, top = 100, right = 990, bottom = 190)
        val (belowOffset, placedAbove) = resolveKaraokePopupPosition(nearTopAnchor, window, LayoutDirection.Ltr, popup)
        assertFalse(placedAbove)
        assertEquals(IntOffset(990 - 415, 190 + 27), belowOffset)
    }
}
