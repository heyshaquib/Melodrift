package dev.heyshaquib.melodrift.ui.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardZoomGeometryTest {

    @Test
    fun zoomPose_startsAlignedExactlyToCardBoundsAndSettlesToFullScreen() {
        val host = Size(width = 1000f, height = 2000f)
        val card = Rect(left = 60f, top = 400f, right = 460f, bottom = 800f) // 400x400 card
        val cornerPx = 30f

        val start = computeCardZoomPose(
            topPresence = 0f,
            hostSize = host,
            cardInHost = card,
            cardCornerPx = cornerPx,
        )
        assertEquals(0.40f, start.scale, 0.001f)
        // Center of scaled host X = host.width/2 + start.translationX -> card.center.x (260f)
        val scaledCenterX = host.width * 0.5f + start.translationX
        assertEquals(card.center.x, scaledCenterX, 0.01f)
        // Top of scaled host = start.translationY -> card.top (400f)
        assertEquals(card.top, start.translationY, 0.01f)
        // Visible scaled height = host.height * clipHeightFraction * scale -> card.height (400f)
        val visibleHeight = host.height * start.clipHeightFraction * start.scale
        assertEquals(card.height, visibleHeight, 0.5f)
        // On-screen scaled corner = start.cornerRadiusPx * start.scale -> cornerPx (30f)
        assertEquals(cornerPx, start.cornerRadiusPx * start.scale, 0.05f)
        assertTrue(start.clipActive)

        val end = computeCardZoomPose(
            topPresence = 1f,
            hostSize = host,
            cardInHost = card,
            cardCornerPx = cornerPx,
        )
        assertEquals(1f, end.scale, 0.0001f)
        assertEquals(0f, end.translationX, 0.0001f)
        assertEquals(0f, end.translationY, 0.0001f)
        assertEquals(1f, end.clipHeightFraction, 0.0001f)
        assertEquals(0f, end.cornerRadiusPx, 0.0001f)
        assertFalse(end.clipActive)
    }

    @Test
    fun predictiveBackSwipePose_capsAt40PercentAndMirrorsForRtl() {
        assertEquals(0f, computeCardZoomPredictivePreview(0f), 0.0001f)
        assertEquals(0.20f, computeCardZoomPredictivePreview(0.5f), 0.0001f)
        assertEquals(0.40f, computeCardZoomPredictivePreview(1f), 0.0001f)
        assertEquals(0.40f, computeCardZoomPredictivePreview(1.8f), 0.0001f)

        val host = Size(1000f, 2000f)
        val ltr = computeCardZoomPose(1f, host, null, 30f, swipePreview = 0.40f, rtlSign = 1f)
        val rtl = computeCardZoomPose(1f, host, null, 30f, swipePreview = 0.40f, rtlSign = -1f)
        assertTrue(ltr.scale in 0.80f..0.90f)
        assertTrue(ltr.translationX > 0f)
        assertEquals(-ltr.translationX, rtl.translationX, 0.01f)
        assertTrue(ltr.cornerRadiusPx > 0f)
        assertTrue(ltr.clipActive)

        // Commit blends smoothly from _swipePose at p=1 back into exact cardRect at p=0.
        val card = Rect(left = 60f, top = 400f, right = 460f, bottom = 800f)
        val landed = computeCardZoomPose(
            topPresence = 0f,
            hostSize = host,
            cardInHost = card,
            cardCornerPx = 30f,
            swipePreview = 0.40f,
            rtlSign = 1f,
        )
        assertEquals(0.40f, landed.scale, 0.001f)
        assertEquals(card.top, landed.translationY, 0.01f)
    }

    @Test
    fun closingFade_clearsBeforeTenPercentAndNeverGhostsZero() {
        val host = Size(1000f, 2000f)
        val card = Rect(left = 60f, top = 400f, right = 460f, bottom = 800f)

        val openingAtZero = computeCardZoomPose(0f, host, card, 30f, isClosing = false)
        assertEquals(0f, openingAtZero.contentAlpha, 0.0001f)
        val openingSolid = computeCardZoomPose(0.35f, host, card, 30f, isClosing = false)
        assertEquals(1f, openingSolid.contentAlpha, 0.0001f)

        val closingAtGoneThreshold = computeCardZoomPose(0.10f, host, card, 30f, isClosing = true)
        assertEquals(0f, closingAtGoneThreshold.contentAlpha, 0.0001f)
        val closingMid = computeCardZoomPose(0.225f, host, card, 30f, isClosing = true)
        assertEquals(0.5f, closingMid.contentAlpha, 0.01f)
        val closingSolid = computeCardZoomPose(0.35f, host, card, 30f, isClosing = true)
        assertEquals(1f, closingSolid.contentAlpha, 0.0001f)
    }

    @Test
    fun offscreenCard_fallsBackToCenterShrink() {
        val host = Size(1000f, 2000f)
        val offscreen = Rect(left = 1200f, top = 400f, right = 1600f, bottom = 800f)
        val pose = computeCardZoomPose(0f, host, offscreen, 30f)
        assertEquals(0.86f, pose.scale, 0.001f)
        assertEquals(0f, pose.translationX, 0.001f)
        assertEquals(0f, pose.translationY, 0.001f)
    }
}
