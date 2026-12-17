package dev.heyshaquib.melodrift.data.lyrics

import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class TranslationMarkerTest {
    @Test
    fun aChineseAnswerSplitsBackIntoItsLines() {
        // Google's zh-CN answer, as returned: each marker closes on U+E000.
        val body = "我会永远爱你\n\uE0000001\uE000\n今晚你别哭\n\uE0000002\uE000\n[合唱]"
        assertEquals(listOf("我会永远爱你", "今晚你别哭", "[合唱]"), LyricsTranslation.splitMarked(body))
    }

    @Test
    fun otherAnswersStillSplit() {
        val body = "Je t'aimerai toujours\n\uE0000001\uE001\nNe pleure pas ce soir"
        assertEquals(listOf("Je t'aimerai toujours", "Ne pleure pas ce soir"), LyricsTranslation.splitMarked(body))
    }

    @Test
    fun clearCacheRemovesTranslationCacheDirectory() = runBlocking {
        val tempRoot = Files.createTempDirectory("translation_cache_test").toFile()
        try {
            val cacheSubdir = tempRoot.resolve("lyrics_translation_v3").apply { mkdirs() }
            cacheSubdir.resolve("sample.json.gz").writeBytes(byteArrayOf(1, 2, 3))
            LyricsTranslation.cacheDir = tempRoot
            LyricsTranslation.clearCache()
            assertFalse(cacheSubdir.exists())
        } finally {
            LyricsTranslation.cacheDir = null
            tempRoot.deleteRecursively()
        }
    }
}
