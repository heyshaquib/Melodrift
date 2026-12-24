package dev.heyshaquib.melodrift.data.lyrics

/**
 * Parses standard `[mm:ss.xx]` LRC and enhanced `<mm:ss.xx>` A2 word-timed
 * LRC lines from local files and embedded metadata tags.
 */
object LrcParser {

    /**
     * Parses `[mm:ss.xx] words` lines. Metadata tags carry no timestamp and
     * fall out on their own. Instrumental gap stamps longer than [MIN_GAP_MS]
     * are preserved.
     */
    fun parseLrc(lrc: String): List<LyricLine> {
        // `[bg:…]` rows carry no line stamp of their own; each rides on the
        // stamped row above it, see [lrcRows].
        val all = lrcRows(lrc) { STAMP.containsMatchIn(it) }.asSequence().flatMap { row ->
            val line = row.line
            val stamps = generateSequence(STAMP.find(line)) { previous ->
                STAMP.find(line, previous.range.last + 1)?.takeIf {
                    line.substring(previous.range.last + 1, it.range.first).isBlank()
                }
            }.toList()
            if (stamps.isEmpty()) return@flatMap emptySequence()
            val body = line.substring(stamps.last().range.last + 1)
            val (marked, alignment) = stripAlignmentMarker(body)
            val voice = VOICE_TAG.find(marked)
            val text = voice?.let { marked.substring(it.range.last + 1) } ?: marked
            val singer = voice?.groupValues?.get(1)?.lowercase()
            val sung = stamps.map { match ->
                val (minutes, seconds, fraction) = match.destructured
                val fractionMs = when (fraction.length) {
                    2 -> fraction.toLong() * 10
                    3 -> fraction.toLong()
                    else -> 0L
                }
                singer to LyricLine(
                    timeMs = minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fractionMs,
                    text = EnhancedLrc.decodeEntities(text.replace(WORD_STAMP, "")).trim(),
                    words = parseWordRuns(text),
                    alignment = alignment,
                )
            }
            if (row.backgrounds.isEmpty()) return@flatMap sung.asSequence()
            val backed = sung.map { (lineVoice, lyric) -> lineVoice to lyric.withBackgroundRows(row.backgrounds) }
            // A timed backing vocal belongs to one singing of a repeated line,
            // the last one to start before it; untimed, it goes under each.
            val backing = backed.first().second.background
            val owner = if (backing?.isWordSynced == true) {
                backed.indexOfLast { it.second.timeMs <= backing.timeMs }.coerceAtLeast(0)
            } else {
                -1
            }
            backed.mapIndexed { index, pair ->
                if (owner < 0 || index == owner) pair else sung[index]
            }.asSequence()
        }.sortedBy { it.second.timeMs }.toList()
            .let { voiced ->
                if (voiced.none { it.first != null }) return@let voiced.map { it.second }
                val sides = lineAlignments(voiced.map { it.first }, emptyMap())
                voiced.mapIndexed { i, (voice, item) -> if (voice == null) item else item.copy(alignment = sides[i]) }
            }

        val kept = all.filterIndexed { index, line ->
            if (!line.isGap) return@filterIndexed true
            val next = all.getOrNull(index + 1) ?: return@filterIndexed true
            next.timeMs - line.timeMs >= MIN_GAP_MS
        }

        val first = kept.firstOrNull() ?: return kept
        return if (!first.isGap && first.timeMs >= MIN_GAP_MS) {
            listOf(LyricLine(0L, "")) + kept
        } else {
            kept
        }
    }

    private fun stripAlignmentMarker(body: String): Pair<String, LyricAlignment> {
        if (body.startsWith(ALIGNMENT_MARKER)) {
            return body.substringAfter(ALIGNMENT_MARKER) to LyricAlignment.End
        }
        return body to LyricAlignment.Start
    }

    private fun parseWordRuns(body: String): List<LyricWord> {
        val marks = WORD_STAMP.findAll(body).toList()
        if (marks.isEmpty()) return emptyList()
        val runs = marks.mapIndexed { index, mark ->
            val until = marks.getOrNull(index + 1)?.range?.first ?: body.length
            msOf(mark) to body.substring(mark.range.last + 1, until)
        }
        return wordsFromRuns(
            runs.mapIndexed { index, (startMs, text) ->
                TimedRun(startMs, runs.getOrNull(index + 1)?.first ?: startMs, EnhancedLrc.decodeEntities(text))
            }.withoutClosingStamps(),
        )
    }

    /**
     * The body of a `[bg:…]` row as the backing line it is: its own words and
     * stamps where it has them, else its text at [leadMs], the stamp of the
     * line it answers. Null when it carries no words.
     */
    internal fun backgroundLine(body: String, leadMs: Long): LyricLine? {
        val text = EnhancedLrc.decodeEntities(body.replace(WORD_STAMP, "")).trim()
        if (text.isEmpty()) return null
        val words = parseWordRuns(body)
        return LyricLine(timeMs = words.firstOrNull()?.startMs ?: leadMs, text = text, words = words)
    }

    private fun msOf(mark: MatchResult): Long {
        val (minutes, seconds, fraction) = mark.destructured
        val fractionMs = when (fraction.length) {
            2 -> fraction.toLong() * 10
            3 -> fraction.toLong()
            else -> 0L
        }
        return minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fractionMs
    }

    private const val ALIGNMENT_MARKER = "<R>"
    private val STAMP = Regex("""\[(\d{1,2}):(\d{2})[.:](\d{2,3})]""")
    private val VOICE_TAG = Regex("""^\s*(v\d+):\s*""", RegexOption.IGNORE_CASE)
    private val WORD_STAMP = Regex("""<(\d{1,3}):(\d{2})[.:](\d{2,3})>""")
}
