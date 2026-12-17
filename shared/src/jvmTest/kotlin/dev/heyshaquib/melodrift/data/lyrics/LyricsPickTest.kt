package dev.heyshaquib.melodrift.data.lyrics

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class LyricsPickTest {

    private fun result(source: LyricsSource, timeMs: Long, wordSynced: Boolean = false): LyricsRepository.Result {
        val words = if (wordSynced) listOf(LyricWord(timeMs, timeMs + 400L, "line")) else emptyList()
        return LyricsRepository.Result(source, listOf(LyricLine(timeMs = timeMs, text = "line", words = words)))
    }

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
    fun `line-synced result does not shadow lower-priority word-synced match when syllable sync is preferred`() = runBlocking {
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.KUGOU to suspend { result(LyricsSource.KUGOU, 1_000L) },
                LyricsSource.LRC_RED to suspend { result(LyricsSource.LRC_RED, 1_000L, wordSynced = true) },
            ),
            prioritizeSyllableSync = true,
        )

        assertEquals(LyricsSource.LRC_RED, picked?.source)
    }

    @Test
    fun `highest-priority line-synced result wins immediately when syllable sync is not preferred`() = runBlocking {
        var askedSecond = false
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.KUGOU to suspend { result(LyricsSource.KUGOU, 1_000L) },
                LyricsSource.LRC_RED to suspend {
                    askedSecond = true
                    result(LyricsSource.LRC_RED, 1_000L, wordSynced = true)
                },
            ),
            prioritizeSyllableSync = false,
        )

        assertEquals(LyricsSource.KUGOU, picked?.source)
        assertFalse(askedSecond)
    }

    @Test
    fun `genius is never awaited once an earlier source already matched`() = runBlocking {
        var askedGenius = false
        val picked = LyricsRepository.pick(
            listOf(
                LyricsSource.LRCLIB to suspend { result(LyricsSource.LRCLIB, 1_000L) },
                LyricsSource.GENIUS to suspend {
                    askedGenius = true
                    result(LyricsSource.GENIUS, 0L)
                },
            ),
            prioritizeSyllableSync = true,
        )

        assertEquals(LyricsSource.LRCLIB, picked?.source)
        assertFalse(askedGenius)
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
