package dev.heyshaquib.melodrift

import dev.heyshaquib.melodrift.data.stats.rankedByTimeAndPlays
import org.junit.Assert.assertEquals
import org.junit.Test

/** Replay's top songs weigh times played alongside time listened. */
class ReplaySongRankTest {

    private data class Row(val id: String, val ms: Long, val plays: Int)

    private fun rank(vararg rows: Row) =
        rows.toList().rankedByTimeAndPlays(ms = { it.ms }, plays = { it.plays }).map { it.id }

    @Test
    fun `short song on repeat beats a long mix heard once`() {
        val mix = Row("mix", ms = 60 * 60_000L, plays = 1)
        val single = Row("single", ms = 40 * 60_000L, plays = 15)
        assertEquals(listOf("single", "mix"), rank(mix, single))
    }

    @Test
    fun `more time wins when plays are equal`() {
        assertEquals(listOf("b", "a"), rank(Row("a", 1_000, 3), Row("b", 2_000, 3)))
    }

    @Test
    fun `more plays wins when time is equal`() {
        assertEquals(listOf("b", "a"), rank(Row("a", 5_000, 1), Row("b", 5_000, 4)))
    }

    @Test
    fun `songs with no counted plays still rank by time`() {
        assertEquals(listOf("b", "a"), rank(Row("a", 1_000, 0), Row("b", 9_000, 0)))
    }

    @Test
    fun `empty list stays empty`() {
        assertEquals(emptyList<String>(), rank())
    }
}
