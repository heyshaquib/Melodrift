package dev.heyshaquib.melodrift.data.localdb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MetadataFingerprintTest {

    private fun track(
        uri: String,
        path: String?,
        name: String?,
        size: Long?,
        title: String,
        artist: String,
        album: String? = "Album",
        durationMs: Long = 200_000L,
    ) = MetadataFingerprint.IndexedTrack(
        trackKey = uri,
        localUri = uri,
        localPath = path,
        displayName = name,
        fileSizeBytes = size,
        title = title,
        artist = artist,
        albumName = album,
        durationMs = durationMs,
        metadataHash = MetadataFingerprint.computeHash(title, artist, album, durationMs, size),
    )

    @Test
    fun relinksMovedFileByFilenameAndSizeWhenMediaStoreIdChanges() {
        val moved = track(
            uri = "content://media/external/audio/media/9001",
            path = "/storage/emulated/0/Music/Archive/track_one.flac",
            name = "track_one.flac",
            size = 24_500_120L,
            title = "Midnight Drift",
            artist = "Artist One",
        )
        val stale = MetadataFingerprint.StaleReference(
            trackKey = "content://media/external/audio/media/102",
            localPath = "/storage/emulated/0/Music/Downloads/track_one.flac",
            displayName = "track_one.flac",
            fileSizeBytes = 24_500_120L,
            title = "Midnight Drift",
            artist = "Artist One",
            albumName = "Album",
            durationMs = 200_000L,
            metadataHash = moved.metadataHash,
        )

        val match = MetadataFingerprint.findRelinkTarget(stale, listOf(moved))
        assertNotNull(match)
        assertEquals(moved.trackKey, match!!.target.trackKey)
        assertEquals(MetadataFingerprint.MatchReason.FILENAME_AND_SIZE, match.reason)
    }

    @Test
    fun relinksRenamedFileByMetadataHash() {
        val renamed = track(
            uri = "content://media/external/audio/media/777",
            path = "/storage/emulated/0/Music/01 - Sunrise.mp3",
            name = "01 - Sunrise.mp3",
            size = 8_100_000L,
            title = "Sunrise",
            artist = "Artist Two",
            album = "Horizon",
            durationMs = 185_200L,
        )
        val hash = MetadataFingerprint.computeHash("Sunrise", "Artist Two", "Horizon", 185_000L, 8_100_000L)
        val stale = MetadataFingerprint.StaleReference(
            trackKey = "content://media/external/audio/media/12",
            localPath = "/storage/emulated/0/Download/sunrise.mp3",
            displayName = "sunrise.mp3",
            fileSizeBytes = 8_100_000L,
            title = "Sunrise",
            artist = "Artist Two",
            albumName = "Horizon",
            durationMs = 185_000L,
            metadataHash = hash,
        )

        val match = MetadataFingerprint.findRelinkTarget(stale, listOf(renamed))
        assertNotNull(match)
        assertEquals(renamed.trackKey, match!!.target.trackKey)
        assertEquals(MetadataFingerprint.MatchReason.METADATA_HASH, match.reason)
    }

    @Test
    fun relinksAcrossUnicodeNormalizationDifferences() {
        val accented = track(
            uri = "content://media/external/audio/media/404",
            path = "/storage/emulated/0/Music/café.mp3",
            name = "café.mp3",
            size = 4_200_000L,
            title = "Café",
            artist = "Beyoncé",
            durationMs = 180_000L,
        )
        val stale = MetadataFingerprint.StaleReference(
            trackKey = "content://media/external/audio/media/1",
            localPath = null,
            displayName = null,
            fileSizeBytes = null,
            title = "cafe",
            artist = "beyonce",
            albumName = null,
            durationMs = 181_500L,
            metadataHash = null,
        )

        val match = MetadataFingerprint.findRelinkTarget(stale, listOf(accented))
        assertNotNull(match)
        assertEquals(MetadataFingerprint.MatchReason.METADATA_FUZZY, match!!.reason)
    }

    @Test
    fun returnsNullWhenDurationMismatchesTooMuch() {
        val candidate = track(
            uri = "content://media/external/audio/media/50",
            path = "/storage/emulated/0/Music/intro.mp3",
            name = "intro.mp3",
            size = 1_000_000L,
            title = "Intro",
            artist = "Artist",
            durationMs = 45_000L,
        )
        val stale = MetadataFingerprint.StaleReference(
            trackKey = "content://media/external/audio/media/1",
            localPath = null,
            displayName = null,
            fileSizeBytes = null,
            title = "Intro",
            artist = "Artist",
            albumName = null,
            durationMs = 220_000L,
            metadataHash = null,
        )

        assertNull(MetadataFingerprint.findRelinkTarget(stale, listOf(candidate)))
    }
}
