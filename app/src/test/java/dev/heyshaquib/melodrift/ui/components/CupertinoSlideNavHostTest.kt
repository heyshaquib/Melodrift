package dev.heyshaquib.melodrift.ui.components

import dev.heyshaquib.melodrift.ui.navigation.AppDestination
import dev.heyshaquib.melodrift.ui.navigation.AppRoute
import dev.heyshaquib.melodrift.ui.navigation.RouteEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CupertinoSlideNavHostTest {

    @Test
    fun slideLayout_ltrPushesFromRightAndShiftsUnderneathLeft33Percent() {
        val width = 1000f
        val start = computeCupertinoSlideLayout(topPresence = 0f, containerWidthPx = width, rtlSign = 1f)
        assertEquals(width, start.topOffsetPx, 0.01f)
        assertEquals(0f, start.underneathOffsetPx, 0.01f)

        val mid = computeCupertinoSlideLayout(topPresence = 0.5f, containerWidthPx = width, rtlSign = 1f)
        assertEquals(500f, mid.topOffsetPx, 0.01f)
        assertEquals(-165f, mid.underneathOffsetPx, 0.01f)
        assertTrue(mid.leadingShadowAlpha > 0f)
        assertTrue(mid.underneathScrimAlpha > 0f)

        val settled = computeCupertinoSlideLayout(topPresence = 1f, containerWidthPx = width, rtlSign = 1f)
        assertEquals(0f, settled.topOffsetPx, 0.01f)
        assertEquals(-330f, settled.underneathOffsetPx, 0.01f)
        assertEquals(0f, settled.leadingShadowAlpha, 0.0001f)
    }

    @Test
    fun slideLayout_rtlMirrorsPushAndParallaxDirections() {
        val width = 1000f
        val start = computeCupertinoSlideLayout(topPresence = 0f, containerWidthPx = width, rtlSign = -1f)
        assertEquals(-width, start.topOffsetPx, 0.01f)

        val settled = computeCupertinoSlideLayout(topPresence = 1f, containerWidthPx = width, rtlSign = -1f)
        assertEquals(0f, settled.topOffsetPx, 0.01f)
        assertEquals(330f, settled.underneathOffsetPx, 0.01f)
    }

    @Test
    fun predictiveBackPreview_capsHorizontalScrubAt85Percent() {
        assertEquals(1.0f, computeCupertinoPredictivePresence(0f), 0.0001f)
        assertEquals(0.575f, computeCupertinoPredictivePresence(0.5f), 0.0001f)
        assertEquals(0.15f, computeCupertinoPredictivePresence(1.0f), 0.0001f)
    }

    @Test
    fun edgeSwipeHelpers_respectRtlZoneAndCommitThresholds() {
        assertTrue(isInLeadingEdgeZone(pointerX = 20f, containerWidthPx = 1000f, edgeZonePx = 60f, isRtl = false))
        assertFalse(isInLeadingEdgeZone(pointerX = 980f, containerWidthPx = 1000f, edgeZonePx = 60f, isRtl = false))

        assertTrue(isInLeadingEdgeZone(pointerX = 980f, containerWidthPx = 1000f, edgeZonePx = 60f, isRtl = true))
        assertFalse(isInLeadingEdgeZone(pointerX = 20f, containerWidthPx = 1000f, edgeZonePx = 60f, isRtl = true))

        assertTrue(shouldCommitLeadingEdgeSwipe(topPresence = 0.60f, velocityXPxPerSec = 0f, rtlSign = 1f, velocityThresholdPx = 2000f))
        assertTrue(shouldCommitLeadingEdgeSwipe(topPresence = 0.85f, velocityXPxPerSec = 2500f, rtlSign = 1f, velocityThresholdPx = 2000f))
        assertTrue(shouldCommitLeadingEdgeSwipe(topPresence = 0.85f, velocityXPxPerSec = -2500f, rtlSign = -1f, velocityThresholdPx = 2000f))
        assertFalse(shouldCommitLeadingEdgeSwipe(topPresence = 0.80f, velocityXPxPerSec = 100f, rtlSign = 1f, velocityThresholdPx = 2000f))
    }

    @Test
    fun buildMainNavDestinations_interleavesRoutesAndReleasesInOrder() {
        val libAlbums = RouteEntry(1L, AppRoute.LibraryAlbums, detailDepth = 0)
        val history = RouteEntry(2L, AppRoute.History, detailDepth = 1)
        val stack = buildMainNavDestinations(
            selectedTab = 1,
            entries = listOf(libAlbums, history),
            detailIds = listOf("album_1", "artist_2"),
        )
        assertEquals(
            listOf(
                AppDestination.Tab(1),
                AppDestination.Route(libAlbums),
                AppDestination.Release("album_1"),
                AppDestination.Route(history),
                AppDestination.Release("artist_2"),
            ),
            stack,
        )
    }
}
