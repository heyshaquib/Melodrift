package dev.heyshaquib.melodrift

import dev.heyshaquib.melodrift.data.lyrics.EnhancedLrc
import dev.heyshaquib.melodrift.data.lyrics.KaraokeLrc
import dev.heyshaquib.melodrift.data.lyrics.LrcParser
import dev.heyshaquib.melodrift.data.lyrics.LyricLine
import dev.heyshaquib.melodrift.data.lyrics.LyricSyllable
import dev.heyshaquib.melodrift.data.lyrics.LyricWord
import dev.heyshaquib.melodrift.data.lyrics.LyricsSource
import dev.heyshaquib.melodrift.data.lyrics.ProviderLyrics
import dev.heyshaquib.melodrift.data.lyrics.toEnhancedLrc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderLyricsTest {

    @Test
    fun `local and allowlisted online lyrics sources are exposed in priority order`() {
        val expected = listOf(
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
        )
        assertEquals(expected, LyricsSource.entries)
        assertEquals(expected, LyricsSource.offered)
    }

    @Test
    fun `ordered merges saved priority cleanly and enables upgraded online sources`() {
        val upgraded = LyricsSource.ordered(listOf(LyricsSource.LOCAL_FILE, LyricsSource.EMBEDDED))
        assertEquals(LyricsSource.LOCAL_FILE, upgraded[0])
        assertEquals(LyricsSource.EMBEDDED, upgraded[1])
        assertEquals(LyricsSource.offered.size, upgraded.size)
        assertEquals(LyricsSource.offered.drop(2), upgraded.drop(2))

        val custom = LyricsSource.ordered(
            listOf(LyricsSource.EMBEDDED, LyricsSource.LOCAL_FILE, LyricsSource.GENIUS, LyricsSource.LRCLIB),
        )
        assertEquals(LyricsSource.EMBEDDED, custom.first())
        assertEquals(LyricsSource.LOCAL_FILE, custom[1])
        assertEquals(LyricsSource.offered.size, custom.size)
        assertTrue(custom.indexOf(LyricsSource.GENIUS) < custom.indexOf(LyricsSource.LRCLIB))
        assertEquals(LyricsSource.offered, LyricsSource.ordered(emptyList()))
    }

    @Test
    fun `json wrapped TTML keeps Apple word timing`() {
        val raw = """{"content":"<tt><body><div><p begin=\"1.0\" end=\"2.0\"><span begin=\"1.0\" end=\"1.4\">sing </span><span begin=\"1.4\" end=\"2.0\">along</span></p></div></body></tt>"}"""
        val line = ProviderLyrics.parse(raw)!!.single { !it.isGap }
        assertEquals("sing along", line.text)
        assertEquals(2, line.words.size)
        assertEquals(2_000L, line.words.last().endMs)
    }

    @Test
    fun `NetEase prefix YRC gets Apple style word animation`() {
        val line = KaraokeLrc.parse("[1000,900](1000,400,0)sing(1400,500,0)along")
            .single { !it.isGap }
        assertEquals("singalong", line.text)
        assertEquals(listOf(1_000L, 1_400L), line.words.map { it.startMs })
        assertEquals(1_900L, line.words.last().endMs)
    }

    @Test
    fun `QQ suffix QRC gets Apple style word animation`() {
        val line = KaraokeLrc.parse("[1000,900]sing (1000,400,0)along(1400,500,0)")
            .single { !it.isGap }
        assertEquals("sing along", line.text)
        assertEquals(2, line.words.size)
        assertTrue(line.isWordSynced)
    }

    @Test
    fun `QQ XML envelope is recognized as karaoke rather than TTML`() {
        val qrc = """<QrcInfos><LyricInfo LyricContent="[1000,900]sing (1000,400,0)along(1400,500,0)"/></QrcInfos>"""
        val line = ProviderLyrics.parse(qrc)!!.single { !it.isGap }
        assertEquals("sing along", line.text)
        assertEquals(2, line.words.size)
    }

    // ---- Syllables, provider by provider -------------------------------------

    private val enoughSyllables = listOf(LyricSyllable(31_839, 31_996, 0, 1), LyricSyllable(31_996, 32_529, 1, 6))

    @Test
    fun `YRC glues syllables written without a space into one word`() {
        val line = KaraokeLrc.parse("[31000,1600](31000,839,0)long (31839,157,0)e(31996,533,0)nough")
            .single { !it.isGap }
        assertEquals("long enough", line.text)
        assertEquals(listOf("long", "enough"), line.words.map { it.text })
        assertEquals(enoughSyllables, line.words[1].syllables)
    }

    @Test
    fun `QRC in a script without spaces keeps a word per stamp`() {
        val line = KaraokeLrc.parse("[1000,900]\u6211(1000,300,0)\u7231(1300,300,0)\u4F60(1600,300,0)")
            .single { !it.isGap }
        assertEquals(3, line.words.size)
        assertTrue(line.words.all { it.syllables.isEmpty() })
    }

    @Test
    fun `enhanced lrc glues syllables instead of spacing them apart`() {
        val line = EnhancedLrc.parse("[00:30.18]<00:30.189>long <00:31.839>e<00:31.996>nough<00:32.529>")
            .single { !it.isGap }
        // Joined with a space per stamp, this used to read "long e nough".
        assertEquals("long enough", line.text)
        assertEquals(enoughSyllables, line.words[1].syllables)
    }

    @Test
    fun `enhanced lrc with no spaces anywhere keeps a word per stamp`() {
        val line = EnhancedLrc.parse("[00:01.00]<00:01.00>I<00:01.20>been<00:01.50>tryna<00:02.00>")
            .single { !it.isGap }
        assertEquals(listOf("I", "been", "tryna"), line.words.map { it.text })
        assertEquals("I been tryna", line.text)
    }

    @Test
    fun `downloaded lyrics keep their syllables`() {
        val lines = listOf(
            LyricLine(
                timeMs = 31_498,
                text = "long enough",
                words = listOf(
                    LyricWord(31_498, 31_839, "long"),
                    LyricWord(31_839, 32_529, "enough", enoughSyllables),
                ),
            ),
            LyricLine(
                timeMs = 40_000,
                text = "enough",
                words = listOf(LyricWord(40_000, 40_690, "enough", enoughSyllables.map {
                    it.copy(startMs = it.startMs + 8_161, endMs = it.endMs + 8_161)
                })),
            ),
        )
        val back = LrcParser.parseLrc(lines.toEnhancedLrc()).filterNot { it.isGap }
        assertEquals(listOf("long enough", "enough"), back.map { it.text })
        assertEquals(listOf("long", "enough"), back[0].words.map { it.text })
        // Stamps are written in centiseconds, so times come back to the 10 ms.
        assertEquals(
            listOf(LyricSyllable(31_830, 31_990, 0, 1), LyricSyllable(31_990, 32_520, 1, 6)),
            back[0].words[1].syllables,
        )
        // One split word alone on its line still comes back as one word.
        assertEquals(listOf("enough"), back[1].words.map { it.text })
        assertEquals(2, back[1].words[0].syllables.size)
    }
}
