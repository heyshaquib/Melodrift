package dev.heyshaquib.melodrift.data.lyrics

/**
 * Local and allowlisted online lyrics sources supported by Melodrift.
 *
 * Audio file metadata/sidecar sources stay ahead of online providers in default
 * declaration order so upgrading installs keep local lyrics prioritized while
 * inheriting online sources as enabled fallbacks via [ordered].
 */
enum class LyricsSource(
    val label: String,
    val detail: String,
    /** Whether it can return per-word timings, or only whole lines. */
    val wordSynced: Boolean,
    val hidden: Boolean = false,
) {
    EMBEDDED(
        label = "Embedded tags",
        detail = "Timed or plain lyrics stored inside the audio file",
        wordSynced = true,
    ),
    LOCAL_FILE(
        label = "Local file",
        detail = "Sibling .lrc or .ttml file beside the track",
        wordSynced = true,
    ),
    LRC_RED(
        label = "lrc.red",
        detail = "Apple timings by recording, syllable by syllable",
        wordSynced = true,
    ),
    BINI_LYRICS(
        label = "BiniLyrics",
        detail = "The same Apple timings, matched on the recording itself",
        wordSynced = true,
    ),
    BETTER_LYRICS(
        label = "BetterLyrics",
        detail = "Apple Music timings, word by word",
        wordSynced = true,
    ),
    BETTER_LYRICS_PORTATO(
        label = "BetterLyrics Portato",
        detail = "QQ Music karaoke timings through BetterLyrics",
        wordSynced = true,
    ),
    LYRICS_PLUS(
        label = "LyricsPlus",
        detail = "Syllable by syllable, on community mirrors",
        wordSynced = true,
    ),
    UNISON(
        label = "Unison",
        detail = "Contributed by listeners, so it has what nobody licensed",
        wordSynced = true,
    ),
    KUGOU(
        label = "KuGou",
        detail = "Whole lines, strong outside the English catalogue",
        wordSynced = false,
    ),
    LRCLIB(
        label = "LRCLIB",
        detail = "Whole lines only, and always up",
        wordSynced = false,
    ),
    GENIUS(
        label = "Genius",
        detail = "Plain text fallback, massive web catalogue",
        wordSynced = false,
    ),
    ;

    companion object {
        /** Every visible source offered to the listener, in default priority. */
        val offered: List<LyricsSource> = entries.filterNot { it.hidden }

        /**
         * Merges a persisted order with [offered] cleanly, dropping retired names
         * and slotting newly added sources behind their declared neighbours.
         */
        fun ordered(saved: List<LyricsSource>): List<LyricsSource> {
            val result = saved.filter { it in offered }.distinct().toMutableList()
            offered.forEachIndexed { index, source ->
                if (source in result) return@forEachIndexed
                val earlier = offered.subList(0, index)
                val insertAt = if (source != EMBEDDED && source != LOCAL_FILE) {
                    val prevOnline = earlier.lastOrNull { it != EMBEDDED && it != LOCAL_FILE && it in result }
                    if (prevOnline != null) {
                        result.indexOf(prevOnline) + 1
                    } else {
                        listOf(EMBEDDED, LOCAL_FILE)
                            .mapNotNull { local -> result.indexOf(local).takeIf { it >= 0 } }
                            .maxOrNull()
                            ?.plus(1)
                            ?: 0
                    }
                } else {
                    val before = earlier.lastOrNull { it in result }
                    before?.let { result.indexOf(it) + 1 } ?: 0
                }
                result.add(insertAt, source)
            }
            return result
        }
    }
}
