package dev.heyshaquib.melodrift.data.stats

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ListeningRhythmStoreTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun appendCapped_keepsNewestEntriesUpToLimit() {
        val buffer = mutableListOf<RhythmEntry>()
        for (i in 0 until ListeningRhythmStore.MAX_ENTRIES + 25) {
            ListeningRhythmStore.appendCapped(
                buffer,
                RhythmEntry(atMs = i.toLong(), hour = i % 24, kind = RhythmKind.PLAYED_THROUGH),
            )
        }
        assertEquals(ListeningRhythmStore.MAX_ENTRIES, buffer.size)
        assertEquals(25L, buffer.first().atMs)
        assertEquals((ListeningRhythmStore.MAX_ENTRIES + 24).toLong(), buffer.last().atMs)
    }

    @Test
    fun writeEntries_and_readEntries_roundTripsAndFiltersInvalidHours() = runTest {
        val file = tempFolder.newFile("rhythm.json")
        val input = listOf(
            RhythmEntry(atMs = 1_000L, hour = 8, kind = RhythmKind.PLAYED_THROUGH),
            RhythmEntry(atMs = 2_000L, hour = 25, kind = RhythmKind.SKIPPED),
            RhythmEntry(atMs = 3_000L, hour = -1, kind = RhythmKind.PLAYED_THROUGH),
            RhythmEntry(atMs = 4_000L, hour = 22, kind = RhythmKind.SKIPPED),
        )

        ListeningRhythmStore.writeEntries(file, input)
        val parsed = ListeningRhythmStore.readEntries(file)

        assertEquals(
            listOf(
                RhythmEntry(atMs = 1_000L, hour = 8, kind = RhythmKind.PLAYED_THROUGH),
                RhythmEntry(atMs = 4_000L, hour = 22, kind = RhythmKind.SKIPPED),
            ),
            parsed,
        )
    }

    @Test
    fun readEntries_handlesMissingOrCorruptFile() {
        val missing = tempFolder.root.resolve("does-not-exist.json")
        assertTrue(ListeningRhythmStore.readEntries(missing).isEmpty())

        val corrupt = tempFolder.newFile("corrupt.json").apply { writeText("not valid json") }
        assertTrue(ListeningRhythmStore.readEntries(corrupt).isEmpty())
    }
}
