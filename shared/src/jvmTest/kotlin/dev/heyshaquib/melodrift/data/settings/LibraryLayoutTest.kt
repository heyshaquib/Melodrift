package dev.heyshaquib.melodrift.data.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryLayoutTest {

    @Test
    fun defaultLayout_hidesGenresAndFoldersOnly() {
        val layout = LibraryLayout()
        assertEquals(
            listOf(
                LibrarySection.PLAYLISTS,
                LibrarySection.ARTISTS,
                LibrarySection.ALBUMS,
                LibrarySection.SONGS,
                LibrarySection.MADE_FOR_YOU,
            ),
            layout.shownSections,
        )
        assertEquals(LibrarySection.entries, layout.sections)
        assertFalse(layout.shows(LibrarySection.GENRES))
        assertFalse(layout.shows(LibrarySection.FOLDERS))
    }

    @Test
    fun withVisible_enforcesAtLeastOneVisibleSection() {
        var layout = LibraryLayout()
        // Hide four of the five default visible sections -> allowed
        layout = layout.withVisible(LibrarySection.PLAYLISTS, false)
        layout = layout.withVisible(LibrarySection.ARTISTS, false)
        layout = layout.withVisible(LibrarySection.ALBUMS, false)
        layout = layout.withVisible(LibrarySection.SONGS, false)
        assertEquals(listOf(LibrarySection.MADE_FOR_YOU), layout.shownSections)

        // Trying to hide the last remaining visible section is ignored
        val unchanged = layout.withVisible(LibrarySection.MADE_FOR_YOU, false)
        assertEquals(listOf(LibrarySection.MADE_FOR_YOU), unchanged.shownSections)
        assertTrue(unchanged.shows(LibrarySection.MADE_FOR_YOU))
    }

    @Test
    fun move_and_encodeDecode_roundTripAndHandleEdgeCases() {
        val reordered = LibraryLayout()
            .withVisible(LibrarySection.GENRES, true)
            .move(0, 3)

        val encoded = reordered.encode()
        val decoded = LibraryLayout.decode(encoded)
        assertEquals(reordered.sections, decoded.sections)
        assertEquals(reordered.shownSections, decoded.shownSections)

        // Blank/invalid input falls back safely; all-hidden encoded state restores default visibility
        assertEquals(LibraryLayout(), LibraryLayout.decode(null))
        assertEquals(LibraryLayout(), LibraryLayout.decode("   "))

        val allHiddenNames = LibrarySection.entries.joinToString(",") { it.name }
        val recovered = LibraryLayout.decode("v1|order=ALBUMS,SONGS|hidden=$allHiddenNames")
        assertTrue(recovered.shownSections.isNotEmpty())
        assertEquals(LibrarySection.ALBUMS, recovered.sections.first())
        assertEquals(LibrarySection.entries.size, recovered.sections.size)
    }
}
