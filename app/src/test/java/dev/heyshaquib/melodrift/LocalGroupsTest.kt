package dev.heyshaquib.melodrift

import dev.heyshaquib.melodrift.data.LocalGroups
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import dev.heyshaquib.melodrift.data.localdb.TrackEntity
import dev.heyshaquib.melodrift.data.model.BrowseType
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.openableArtists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalGroupsTest {

    private fun song(id: String, title: String, artist: String = "Artist", album: String? = "Album", track: Int? = null) =
        Song(videoId = id, title = title, artist = artist, thumbnailUrl = null, albumName = album, trackNumber = track)

    @Test
    fun pageIds_roundTripNamesWithColons() {
        val id = LocalGroups.albumPageId("local:downloads", "Live: At The Hall")
        assertEquals("local:downloads", LocalGroups.folderOf(id))
        assertEquals(BrowseType.ALBUM, LocalGroups.typeOf(id))
        assertFalse(LocalGroups.isArtist(id))

        val artist = LocalGroups.artistPageId("local:all", "AC/DC")
        assertEquals("local:all", LocalGroups.folderOf(artist))
        assertEquals(BrowseType.ARTIST, LocalGroups.typeOf(artist))
        assertTrue(LocalGroups.isArtist(artist))
    }

    @Test
    fun folderOf_ignoresEverythingElse() {
        assertNull(LocalGroups.folderOf("local:downloads"))
        assertNull(LocalGroups.folderOf("local:playlist:1"))
        assertNull(LocalGroups.folderOf("local:group:bogus:all:x"))
        assertNull(LocalGroups.folderOf(null))
    }

    @Test
    fun songsOf_rebuildsTheGroupInReleaseOrder() {
        val folder = listOf(
            song("b", "B", album = "Live: At The Hall", track = 2),
            song("x", "X", album = "Other"),
            song("a", "A", album = "Live: At The Hall", track = 1),
        )
        val id = LocalGroups.albumPageId("local:all", "Live: At The Hall")
        assertEquals(listOf("a", "b"), LocalGroups.songsOf(id, folder).map { it.videoId })
    }

    @Test
    fun albumsOf_namedReleaseWinsOverItsOwnTags() {
        val tracks = listOf(song("a", "A", album = "Record"), song("b", "B", album = "Tagged"))
        val albums = LocalGroups.albumsOf("local:all", tracks)
        assertEquals(listOf("Record", "Tagged"), albums.map { it.title })
        assertEquals(LocalGroups.albumPageId("local:all", "Record"), albums[0].browseId)
        assertNull(albums[0].downloadId)
        assertNull(albums[1].downloadId)
    }

    private fun file(id: String, title: String, path: String?) =
        Song(videoId = id, title = title, artist = "Artist", thumbnailUrl = null, localUri = "content://$id", localPath = path)

    @Test
    fun directoryPageIds_roundTripPaths() {
        val id = LocalGroups.directoryPageId("local:all", "/storage/emulated/0/Music/Live: 2019")
        assertEquals("local:all", LocalGroups.folderOf(id))
        assertEquals(BrowseType.PLAYLIST, LocalGroups.typeOf(id))
        assertTrue(LocalGroups.isDirectory(id))
        assertFalse(LocalGroups.isArtist(id))
        assertFalse(LocalGroups.isDirectory(LocalGroups.albumPageId("local:all", "Live: 2019")))
    }

    @Test
    fun foldersOf_groupsByDirectoryAndSkipsPathless() {
        val tracks = listOf(
            file("b", "B", "/storage/emulated/0/Music/Rock/b.mp3"),
            file("a", "A", "/storage/emulated/0/Music/Rock/a.mp3"),
            file("c", "C", "/storage/1A2B-3C4D/Music/c.flac"),
            file("d", "D", "/storage/emulated/0/Download/d.mp3"),
            file("x", "X", null),
        )
        val folders = LocalGroups.foldersOf("local:all", tracks)
        assertEquals(listOf("Download", "Music", "Rock"), folders.map { it.title })
        assertEquals(listOf("", "1A2B-3C4D", "Music"), folders.map { it.subtitle })
        val rock = folders.last()
        assertEquals(listOf("a", "b"), rock.songs.map { it.videoId })
        // The page reads the same rows back off a fresh listing.
        assertEquals(listOf("a", "b"), LocalGroups.songsOf(rock.browseId, tracks).map { it.videoId })
    }

    @Test
    fun artistRefs_and_indexedTrack_exposeAllLocalCreditsForPicker() {
        val refs = LocalGroups.artistRefs("Nadia & Friends")
        assertEquals(listOf("Nadia", "Friends"), refs.map { it.name })
        assertEquals(
            listOf(
                LocalGroups.artistPageId("local:all", "Nadia"),
                LocalGroups.artistPageId("local:all", "Friends"),
            ),
            refs.map { it.browseId },
        )

        val entity = TrackEntity(
            trackKey = "content://media/external/audio/media/451",
            mediaStoreId = 451L,
            title = "Mirage 256",
            artist = "Nadia & Friends",
            albumName = "Solstice Anthology",
            thumbnailUrl = null,
            durationText = "0:33",
            durationMs = 33_000L,
            localUri = "content://media/external/audio/media/451",
            localPath = null,
            displayName = null,
            fileSizeBytes = null,
            mimeType = null,
            year = null,
            genre = null,
            bitrateBps = null,
            sampleRateHz = null,
            channelCount = null,
            dateAddedSeconds = null,
            dateModifiedSeconds = null,
            trackNumber = null,
            metadataHash = "h",
            lastSeenScanMs = 1L,
            present = true,
        )
        val openable = with(LocalIndexStore) { entity.toSong() }.openableArtists()
        assertEquals(listOf("Nadia", "Friends"), openable.map { it.name })
        assertEquals(refs.map { it.browseId }, openable.map { it.browseId })
    }
}
