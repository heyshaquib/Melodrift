package dev.heyshaquib.melodrift.ui.components

import androidx.compose.runtime.mutableStateListOf
import dev.heyshaquib.melodrift.ui.navigation.AppRoute
import dev.heyshaquib.melodrift.ui.navigation.RouteEntry
import dev.heyshaquib.melodrift.ui.screens.SettingsCategory
import dev.heyshaquib.melodrift.ui.screens.SettingsChoiceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSheetHostTest {

    @Test
    fun partitionSettingsStack_closedWhenSettingsNotPresent() {
        val albums = RouteEntry(1L, AppRoute.LibraryAlbums, 0)
        val result = partitionSettingsStack(
            entries = listOf(albums),
            detailCount = 0,
            visibleEntry = albums,
        )
        assertFalse(result.isOpen)
        assertTrue(result.sheetStack.isEmpty())
        assertEquals(albums, result.underlayEntry)
        assertNull(result.underlayDetailIndex)
    }

    @Test
    fun partitionSettingsStack_capturesSettingsSliceOverUnderlayTab() {
        val settings = RouteEntry(10L, AppRoute.Settings, 0)
        val section = RouteEntry(11L, AppRoute.SettingsSection(SettingsCategory.APPEARANCE), 0)
        val choice = RouteEntry(12L, AppRoute.SettingsChoice(SettingsChoiceKind.FONT), 0)
        val result = partitionSettingsStack(
            entries = listOf(settings, section, choice),
            detailCount = 0,
            visibleEntry = choice,
        )
        assertTrue(result.isOpen)
        assertEquals(listOf(settings, section, choice), result.sheetStack)
        assertNull(result.underlayEntry)
        assertNull(result.underlayDetailIndex)
    }

    @Test
    fun partitionSettingsStack_preservesRouteOrDetailUnderneathSettings() {
        val lib = RouteEntry(1L, AppRoute.LibraryPlaylists, 0)
        val settings = RouteEntry(2L, AppRoute.Settings, 0)
        val profile = RouteEntry(3L, AppRoute.Profile, 0)
        val result = partitionSettingsStack(
            entries = listOf(lib, settings, profile),
            detailCount = 0,
            visibleEntry = profile,
        )
        assertTrue(result.isOpen)
        assertEquals(listOf(settings, profile), result.sheetStack)
        assertEquals(lib, result.underlayEntry)
        assertNull(result.underlayDetailIndex)

        val localFolderUnderSettings = RouteEntry(4L, AppRoute.Settings, 1)
        val detailResult = partitionSettingsStack(
            entries = listOf(localFolderUnderSettings),
            detailCount = 1,
            visibleEntry = localFolderUnderSettings,
        )
        assertTrue(detailResult.isOpen)
        assertEquals(0, detailResult.underlayDetailIndex)
        assertNull(detailResult.underlayEntry)
    }

    @Test
    fun partitionSettingsStack_stepsAsideWhenReplayOrDetailOpensAboveProfile() {
        val settings = RouteEntry(1L, AppRoute.Settings, 0)
        val profile = RouteEntry(2L, AppRoute.Profile, 0)
        val replay = RouteEntry(3L, AppRoute.Replay, 0)
        val replayResult = partitionSettingsStack(
            entries = listOf(settings, profile, replay),
            detailCount = 0,
            visibleEntry = replay,
        )
        assertFalse(replayResult.isOpen)
        assertEquals(replay, replayResult.underlayEntry)

        // Album opened above Profile makes visibleEntry == null (`detail` covers it).
        val detailResult = partitionSettingsStack(
            entries = listOf(settings, profile),
            detailCount = 1,
            visibleEntry = null,
        )
        assertFalse(detailResult.isOpen)
    }

    @Test
    fun predictiveBackPreview_capsDropAt25PercentAndClamps() {
        assertEquals(1.0f, computePredictiveBackPreviewFraction(0f), 0.0001f)
        assertEquals(0.875f, computePredictiveBackPreviewFraction(0.5f), 0.0001f)
        assertEquals(0.75f, computePredictiveBackPreviewFraction(1.0f), 0.0001f)
        assertEquals(0.75f, computePredictiveBackPreviewFraction(2.0f), 0.0001f)
        assertEquals(1.0f, computePredictiveBackPreviewFraction(-0.5f), 0.0001f)
    }

    @Test
    fun dragDismissThreshold_respectsDistanceUpwardAbortAndFlingVelocity() {
        assertTrue(shouldDismissSettingsDrag(400f, 1600f, 0f, 380f, 2400f))
        assertTrue(shouldDismissSettingsDrag(80f, 1600f, 2600f, 380f, 2400f))
        assertFalse(shouldDismissSettingsDrag(120f, 1600f, 100f, 380f, 2400f))
        assertFalse(shouldDismissSettingsDrag(500f, 1600f, -1800f, 380f, 2400f))
    }

    @Test
    fun partitionSettingsStack_returnsDetachedCopyImmuneToSourceMutation() {
        val backing = mutableStateListOf(RouteEntry(1L, AppRoute.Settings, 0))
        val result = partitionSettingsStack(
            entries = backing,
            detailCount = 0,
            visibleEntry = backing.first(),
        )
        backing.add(RouteEntry(2L, AppRoute.SettingsSection(SettingsCategory.APPEARANCE), 0))
        assertEquals(1, result.sheetStack.size)
        assertEquals(AppRoute.Settings, result.sheetStack.last().route)
    }

    @Test
    fun dismissInitialVelocity_preservesDownwardFlingAndPreventsOffscreenOvershoot() {
        assertEquals(0f, computeDismissInitialVelocity(0f, 2000f, 1f, 1f), 0.0001f)
        assertEquals(0f, computeDismissInitialVelocity(-1200f, 2000f, 1f, 1f), 0.0001f)

        // Moderate downward fling: exact unit velocity (-3000 / 2000 = -1.5 /s).
        val moderate = computeDismissInitialVelocity(
            velocityYPxPerSec = 3000f,
            availableTravelPx = 2000f,
            startOpenFraction = 0.8f,
            pace = 1f,
        )
        assertEquals(-1.5f, moderate, 0.0001f)

        // Fast flick near bottom: clamped cleanly to -omega * startOpenFraction so spring never overshoots < 0.
        val nearBottomFast = computeDismissInitialVelocity(
            velocityYPxPerSec = 9000f,
            availableTravelPx = 2000f,
            startOpenFraction = 0.1f,
            pace = 1f,
        )
        val omega = (2.0 * Math.PI / 0.35).toFloat()
        assertEquals(-omega * 0.1f, nearBottomFast, 0.0001f)
    }
}
