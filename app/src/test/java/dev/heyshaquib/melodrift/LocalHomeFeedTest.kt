package dev.heyshaquib.melodrift

import dev.heyshaquib.melodrift.data.LocalHomeFeed
import dev.heyshaquib.melodrift.data.LocalPlayedTrack
import dev.heyshaquib.melodrift.data.OfflinePlaylist
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.TopPickKind
import dev.heyshaquib.melodrift.data.model.TopPickMood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LocalHomeFeedTest {

    private fun song(
        id: String,
        title: String,
        artist: String,
        album: String? = null,
        addedSec: Long? = null,
        art: String? = "embedded-art://audio/$id",
    ) = Song(
        videoId = "content://media/$id",
        title = title,
        artist = artist,
        albumName = album,
        thumbnailUrl = art,
        localUri = "content://media/$id",
        localDateAddedSeconds = addedSec,
    )

    @Test
    fun build_createsShelvesAndExecutableTopPickQueues() {
        val today = LocalDate.of(2026, 6, 15)
        val s1 = song("1", "Midnight Pulse", "Artist A", "Night Album", addedSec = 100L)
        val s2 = song("2", "Solar Flare", "Artist A", "Night Album", addedSec = 200L)
        val s3 = song("3", "Quiet Echoes", "Artist B", "Calm EP", addedSec = 300L)
        val s4 = song("4", "Old Favorite", "Artist C", "Classic", addedSec = 50L)
        val s5 = song("5", "Unheard Gem", "Artist D", "Fresh LP", addedSec = 500L)
        val s6 = song("6", "Fresh Beat", "Artist D", "Fresh LP", addedSec = 600L)
        val songs = listOf(s1, s2, s3, s4, s5, s6)

        val stats = listOf(
            LocalPlayedTrack("content://media/1", s1.title, s1.artist, ms = 600_000L, plays = 5, lastPlayedMs = 5_000L, lastDay = "2026-06-15"),
            LocalPlayedTrack("content://media/2", s2.title, s2.artist, ms = 300_000L, plays = 3, lastPlayedMs = 4_000L, lastDay = "2026-06-14"),
            LocalPlayedTrack("content://media/4", s4.title, s4.artist, ms = 900_000L, plays = 8, lastPlayedMs = 1_000L, lastDay = "2026-05-01"),
        )
        val playlists = listOf(
            OfflinePlaylist(id = "liked", title = "Liked songs", songs = listOf(s4)),
            OfflinePlaylist(id = "p1", title = "Night Mix", songs = listOf(s1, s3)),
        )

        val content = LocalHomeFeed.build(
            songs = songs,
            playedStats = stats,
            playlists = playlists,
            likedKeys = setOf("content://media/4"),
            genresByKey = mapOf(
                "content://media/1" to "Synthwave",
                "content://media/2" to "Electronic",
                "content://media/3" to "Ambient",
                "content://media/5" to "Electronic",
            ),
            bpmByKey = mapOf(
                "content://media/1" to 124.0,
                "content://media/3" to 78.0,
            ),
            hourOfDay = 13,
            today = today,
        )

        val titles = content.shelves.map { it.title }
        assertTrue(titles.containsAll(listOf("Recents", "Recently added", "Listen again", "Forgotten favorites", "From your library")))

        val recents = content.shelves.first { it.title == "Recents" }
        assertEquals("Midnight Pulse", recents.items.first().title)

        val recentlyAdded = content.shelves.first { it.title == "Recently added" }
        assertEquals("Fresh Beat", recentlyAdded.items.first().title)

        val forgotten = content.shelves.first { it.title == "Forgotten favorites" }
        assertEquals("Old Favorite", forgotten.items.first().title)

        assertTrue(content.topPicks.any { it.kind == TopPickKind.PERSONAL_STATION })
        assertTrue(content.topPicks.any { it.kind == TopPickKind.DISCOVERY_STATION })
        assertTrue(content.topPicks.any { it.kind == TopPickKind.LATEST_RELEASE && it.browseId != null })
        val mood = content.topPicks.firstOrNull { it.kind == TopPickKind.MOOD }
        assertNotNull(mood)
        assertEquals(TopPickMood.ENERGY, mood?.mood)

        content.topPicks.forEach { pick ->
            val queue = content.topPickQueues[LocalHomeFeed.pickKey(pick)]
            assertNotNull("Expected non-null queue for ${pick.kind}", queue)
            assertTrue("Expected non-empty queue for ${pick.kind}", queue!!.isNotEmpty())
        }
    }

    @Test
    fun build_emptySongs_returnsEmptyContent() {
        val empty = LocalHomeFeed.build(
            songs = emptyList(),
            playedStats = emptyList(),
            playlists = emptyList(),
            likedKeys = emptySet(),
        )
        assertTrue(empty.shelves.isEmpty())
        assertTrue(empty.topPicks.isEmpty())
    }
}
