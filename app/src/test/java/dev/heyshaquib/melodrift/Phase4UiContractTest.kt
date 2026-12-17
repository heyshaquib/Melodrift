package dev.heyshaquib.melodrift

import dev.heyshaquib.melodrift.data.lyrics.LyricsSource
import dev.heyshaquib.melodrift.data.settings.SearchHistory
import dev.heyshaquib.melodrift.playback.smart.AutomixModels
import dev.heyshaquib.melodrift.ui.navigation.AppRoute
import dev.heyshaquib.melodrift.ui.player.QueueBulkAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies Phase 4 local-only UI/navigation contract cleanup so removed online
 * routes, download bulk actions, and model download states cannot creep back in.
 */
class Phase4UiContractTest {

    @Test
    fun queueBulkActionsOnlyOfferPlaylistAddition() {
        assertEquals(listOf(QueueBulkAction.PLAYLIST), QueueBulkAction.entries)
    }

    @Test
    fun appRoutesDoNotContainMoods() {
        val routeNames = AppRoute::class.java.declaredClasses.map { it.simpleName }
        assertTrue("Expected offline AppRoute subclasses", "Settings" in routeNames && "History" in routeNames)
        assertFalse("AppRoute.Moods should remain removed", "Moods" in routeNames)
    }

    @Test
    fun automixModelExposesUnpackingStateWithoutDownloadState() {
        val unpackAction: () -> Unit = AutomixModels::unpack
        assertNotNull(unpackAction)
        val state: AutomixModels.State = AutomixModels.State.Unpacking(0.42f)
        assertEquals(0.42f, (state as AutomixModels.State.Unpacking).fraction, 0.0001f)
        val stateNames = AutomixModels.State::class.java.declaredClasses.map { it.simpleName }
        assertTrue("Expected AutomixModels.State.Unpacking", "Unpacking" in stateNames)
        assertFalse("AutomixModels.State.Downloading should remain removed", "Downloading" in stateNames)
    }

    @Test
    fun lyricsSourcesExposeLocalAndAllowlistedOnlineOnly() {
        assertEquals(
            listOf(
                LyricsSource.EMBEDDED,
                LyricsSource.LOCAL_FILE,
                LyricsSource.LRC_RED,
                LyricsSource.BINI_LYRICS,
                LyricsSource.BETTER_LYRICS,
                LyricsSource.BETTER_LYRICS_PORTATO,
                LyricsSource.LYRICS_PLUS,
                LyricsSource.UNISON,
                LyricsSource.KUGOU,
                LyricsSource.LRCLIB,
                LyricsSource.GENIUS,
            ),
            LyricsSource.entries,
        )
        val names = LyricsSource.entries.map { it.name }
        assertFalse(names.any { "YOUTUBE" in it || "SIMP_MUSIC" in it || "MEGALOBIZ" in it })
    }

    @Test
    fun searchHistoryExcludesAddonSearchMethods() {
        val methodNames = SearchHistory::class.java.declaredMethods.map { it.name }
        assertFalse("addonRecent should remain removed", methodNames.any { it.contains("Addon", ignoreCase = true) })
    }
}
