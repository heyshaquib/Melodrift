package dev.heyshaquib.melodrift

import dev.heyshaquib.melodrift.data.lyrics.LyricsSource
import dev.heyshaquib.melodrift.playback.lyricsSettingChanges
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsSettingChangesTest {

    @Test
    fun `reordering sources or switching syllable sync reloads the service's lyrics`() = runTest {
        val synced = MutableStateFlow(true)
        val sources = MutableStateFlow(setOf(LyricsSource.LOCAL_FILE, LyricsSource.EMBEDDED))
        val order = MutableStateFlow(listOf(LyricsSource.LOCAL_FILE, LyricsSource.EMBEDDED))
        val prioritize = MutableStateFlow(false)
        var reloads = 0
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            lyricsSettingChanges(synced, sources, order, prioritize).collect { reloads++ }
        }

        order.value = listOf(LyricsSource.EMBEDDED, LyricsSource.LOCAL_FILE)
        prioritize.value = true
        synced.value = true // unchanged: no reload

        assertEquals(3, reloads)
        job.cancel()
    }
}
