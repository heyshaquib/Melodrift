package dev.heyshaquib.melodrift.data.lyrics

/**
 * Local offline lyrics sources supported by Melodrift.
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
    ;

    companion object {
        /** Every local source offered to the listener, in default priority. */
        val offered: List<LyricsSource> = entries.filterNot { it.hidden }

        /**
         * Merges a persisted order with the current offered entries cleanly,
         * dropping unknown/retired names while preserving relative user order.
         */
        fun ordered(saved: List<LyricsSource>): List<LyricsSource> {
            val result = saved.filter { it in offered }.distinct().toMutableList()
            offered.forEachIndexed { index, source ->
                if (source in result) return@forEachIndexed
                val before = offered.subList(0, index).lastOrNull { it in result }
                result.add(before?.let { result.indexOf(it) + 1 } ?: 0, source)
            }
            return result
        }
    }
}
