package dev.heyshaquib.melodrift

import dev.heyshaquib.melodrift.data.lyrics.LyricsSource
import dev.heyshaquib.melodrift.ui.lyricsLookupKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The player's lyrics are looked up again when a setting that picks the answer changes. */
class LyricsLookupKeyTest {
    private val sources = setOf(LyricsSource.LOCAL_FILE, LyricsSource.EMBEDDED)
    private val order = listOf(LyricsSource.LOCAL_FILE, LyricsSource.EMBEDDED)

    private fun key(
        order: List<LyricsSource> = this.order,
        prioritize: Boolean = false,
        durationReady: Boolean = true,
        metadataSignature: String = "title|artist",
        retryNonce: Long = 0L,
    ) = lyricsLookupKey(
        videoId = "abcdefghijk",
        sources = sources,
        order = order,
        prioritizeSyllableSync = prioritize,
        durationReady = durationReady,
        metadataSignature = metadataSignature,
        retryNonce = retryNonce,
    )

    @Test
    fun `the same track under the same settings is not looked up twice`() {
        assertEquals(key(), key())
    }

    @Test
    fun `reordering sources or switching syllable sync is a new lookup`() {
        assertNotEquals(key(), key(order = order.reversed()))
        assertNotEquals(key(), key(prioritize = true))
    }

    @Test
    fun `duration becoming ready, edited metadata, or manual retry triggers a new lookup`() {
        assertNotEquals(key(durationReady = false), key(durationReady = true))
        assertNotEquals(key(metadataSignature = "old|artist"), key(metadataSignature = "new|artist"))
        assertNotEquals(key(retryNonce = 0L), key(retryNonce = 1L))
    }
}
