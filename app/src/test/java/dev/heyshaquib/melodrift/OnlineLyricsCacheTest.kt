package dev.heyshaquib.melodrift

import android.content.Context
import android.content.ContextWrapper
import dev.heyshaquib.melodrift.data.lyrics.LyricLine
import dev.heyshaquib.melodrift.data.lyrics.LyricWord
import dev.heyshaquib.melodrift.data.lyrics.LyricsRepository
import dev.heyshaquib.melodrift.data.lyrics.LyricsSource
import dev.heyshaquib.melodrift.data.lyrics.OnlineLyricsCache
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class OnlineLyricsCacheTest {

    private lateinit var tempDir: File
    private lateinit var fakeContext: Context

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("online_lyrics_cache_test").toFile()
        fakeContext = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getCacheDir(): File = tempDir
        }
        OnlineLyricsCache.clear(fakeContext)
    }

    @After
    fun tearDown() {
        OnlineLyricsCache.clear(fakeContext)
        tempDir.deleteRecursively()
    }

    @Test
    fun `stores and retrieves online lyrics offline per source`() {
        val wordLine = LyricLine(
            timeMs = 1_000L,
            text = "hello world",
            words = listOf(LyricWord(1_000L, 1_500L, "hello"), LyricWord(1_500L, 2_000L, "world")),
        )
        val result = LyricsRepository.Result(LyricsSource.LRC_RED, listOf(wordLine))
        OnlineLyricsCache.put(fakeContext, "Golden Hour (feat. Nobody)", "JVKE - Topic", 209_000L, result)

        val cached = OnlineLyricsCache.get(fakeContext, "Golden Hour", "JVKE", 209_400L, LyricsSource.LRC_RED)
        assertEquals(LyricsSource.LRC_RED, cached?.source)
        assertEquals("hello world", cached?.lines?.single()?.text)
        assertTrue(cached?.lines?.single()?.isWordSynced == true)
    }

    @Test
    fun `rejects local sources and placeholder metadata`() {
        val lines = listOf(LyricLine(timeMs = 1_000L, text = "real line"))
        OnlineLyricsCache.put(fakeContext, "Track", "Artist", 200_000L, LyricsRepository.Result(LyricsSource.EMBEDDED, lines))
        OnlineLyricsCache.put(fakeContext, "Track", "Unknown Artist", 200_000L, LyricsRepository.Result(LyricsSource.LRCLIB, lines))
        OnlineLyricsCache.put(fakeContext, "<unknown>", "Artist", 200_000L, LyricsRepository.Result(LyricsSource.LRCLIB, lines))

        assertNull(OnlineLyricsCache.get(fakeContext, "Track", "Artist", 200_000L, LyricsSource.EMBEDDED))
        assertNull(OnlineLyricsCache.get(fakeContext, "Track", "Unknown Artist", 200_000L, LyricsSource.LRCLIB))
        assertNull(OnlineLyricsCache.get(fakeContext, "<unknown>", "Artist", 200_000L, LyricsSource.LRCLIB))
    }

    @Test
    fun `best respects priority and syllable sync preference across cached sources`() {
        val lineSynced = LyricsRepository.Result(LyricsSource.KUGOU, listOf(LyricLine(timeMs = 1_000L, text = "line")))
        val wordSynced = LyricsRepository.Result(
            LyricsSource.LRC_RED,
            listOf(LyricLine(timeMs = 1_000L, text = "word", words = listOf(LyricWord(1_000L, 1_500L, "word")))),
        )
        OnlineLyricsCache.put(fakeContext, "Song", "Artist", 180_000L, lineSynced)
        OnlineLyricsCache.put(fakeContext, "Song", "Artist", 180_000L, wordSynced)

        val order = listOf(LyricsSource.KUGOU, LyricsSource.LRC_RED)
        val allowed = setOf(LyricsSource.KUGOU, LyricsSource.LRC_RED)

        assertEquals(
            LyricsSource.KUGOU,
            OnlineLyricsCache.best(fakeContext, "Song", "Artist", 180_000L, allowed, order, prioritizeSyllableSync = false)?.source,
        )
        assertEquals(
            LyricsSource.LRC_RED,
            OnlineLyricsCache.best(fakeContext, "Song", "Artist", 180_000L, allowed, order, prioritizeSyllableSync = true)?.source,
        )

        val all = OnlineLyricsCache.cachedResults(fakeContext, "Song", "Artist", 180_000L, allowed)
        assertEquals(setOf(LyricsSource.KUGOU, LyricsSource.LRC_RED), all.keys)
    }
}
