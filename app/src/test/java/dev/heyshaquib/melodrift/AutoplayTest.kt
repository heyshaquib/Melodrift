package dev.heyshaquib.melodrift

import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.playback.AutoplayCandidate
import dev.heyshaquib.melodrift.playback.parseCamelotKey
import dev.heyshaquib.melodrift.playback.rankSimilarTracks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoplayTest {

    private fun song(id: String, title: String, artist: String, album: String? = null) = Song(
        videoId = "content://media/$id",
        title = title,
        artist = artist,
        thumbnailUrl = null,
        albumName = album,
        localUri = "content://media/$id",
    )

    @Test
    fun parseCamelotKey_parsesStandardAndCamelotNotations() {
        val cMajor = parseCamelotKey("C major")
        val aMinor = parseCamelotKey("A minor")
        val eightB = parseCamelotKey("8B")
        assertNotNull(cMajor)
        assertNotNull(aMinor)
        assertEquals(eightB, cMajor)
        assertEquals(parseCamelotKey("8A"), aMinor)
    }

    @Test
    fun rankSimilarTracks_prefersGenreArtistHarmonicTempoAndExcludesExisting() {
        val seed = AutoplayCandidate(
            song = song("seed", "Horizon", "Nova", "Cosmos"),
            genre = "Synthwave",
            bpm = 120.0,
            musicalKey = "A minor",
        )
        val alreadyQueued = song("q1", "In Queue", "Nova", "Cosmos")
        val exactMatch = AutoplayCandidate(
            song = song("1", "Starlight", "Nova feat. Echo", "Cosmos"),
            genre = "Synthwave",
            bpm = 121.0,
            musicalKey = "C major",
            liked = true,
        )
        val doubleTempoHarmonicGenre = AutoplayCandidate(
            song = song("2", "Cyberdrive", "Vortex", "Neon"),
            genre = "Synthwave",
            bpm = 60.5, // double time = 121 BPM
            musicalKey = "D minor", // Camelot 7A adjacent to 8A
        )
        val unrelated = AutoplayCandidate(
            song = song("3", "Sonata", "Classical Orchestra", "Strings"),
            genre = "Classical",
            bpm = 72.0,
            musicalKey = "F# major",
        )
        val nonMusic = AutoplayCandidate(
            song = song("4", "Voice Memo", "Unknown"),
            genre = "Synthwave",
            bpm = 120.0,
            eligibleMusic = false,
        )

        val picked = rankSimilarTracks(
            candidates = listOf(unrelated, AutoplayCandidate(alreadyQueued, genre = "Synthwave", bpm = 120.0), nonMusic, doubleTempoHarmonicGenre, exactMatch),
            existing = listOf(alreadyQueued),
            seed = seed,
            limit = 5,
        )

        assertEquals(3, picked.size)
        assertEquals("Starlight", picked[0].title)
        assertEquals("Cyberdrive", picked[1].title)
        assertEquals("Sonata", picked[2].title)
        assertTrue(picked.all { it.fromAutoplay })
        assertFalse(picked.any { it.videoId == alreadyQueued.videoId || it.title == "Voice Memo" })
    }
}
