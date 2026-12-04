package dev.heyshaquib.melodrift.data.lyrics

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class LyricsPickTest {

    private fun result(source: LyricsSource, timeMs: Long) =
        LyricsRepository.Result(source, listOf(LyricLine(timeMs = timeMs, text = "line")))

    @Test
    fun `plain lyrics found first do not shadow line-synced ones when syllable sync is preferred`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.EMBEDDED to suspend { result(LyricsSource.EMBEDDED, 0L) },
                LyricsSource.LOCAL_FILE to suspend { result(LyricsSource.LOCAL_FILE, 1_000L) },
            ),
            prioritizeSyllableSync = true,
        )

        assertEquals(LyricsSource.LOCAL_FILE, picked?.source)
    }

    @Test
    fun `plain lyrics are still the answer when nothing is timed`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(LyricsSource.EMBEDDED to suspend { result(LyricsSource.EMBEDDED, 0L) }),
            prioritizeSyllableSync = true,
        )

        assertEquals(LyricsSource.EMBEDDED, picked?.source)
    }
}
