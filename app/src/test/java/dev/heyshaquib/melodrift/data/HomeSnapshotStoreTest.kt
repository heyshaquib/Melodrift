package dev.heyshaquib.melodrift.data

import android.content.SharedPreferences
import dev.heyshaquib.melodrift.data.library.MadeForYouArtKind
import dev.heyshaquib.melodrift.data.library.MadeForYouEntry
import dev.heyshaquib.melodrift.data.model.HomeShelf
import dev.heyshaquib.melodrift.data.model.ShelfItem
import dev.heyshaquib.melodrift.data.model.ShelfLayout
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.TopPick
import dev.heyshaquib.melodrift.data.model.TopPickKind
import dev.heyshaquib.melodrift.data.model.TopPickMood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSnapshotStoreTest {

    private fun testSong(id: String, title: String, artist: String, album: String? = null) = Song(
        videoId = "content://media/external/audio/media/$id",
        title = title,
        artist = artist,
        thumbnailUrl = "content://media/external/audio/media/$id/albumart",
        durationText = "3:20",
        albumName = album,
        localUri = "content://media/external/audio/media/$id",
        localPath = "/storage/emulated/0/Music/$id.flac",
        localDateAddedSeconds = 1_700_000_000L,
        localDateModifiedSeconds = 1_700_000_100L,
        trackNumber = 2,
    )

    @Test
    fun saveAndReload_roundTripsContentMadeForYouAndShelfSongs() {
        val prefs = FakeSharedPreferences()
        HomeSnapshotStore.initForTesting(prefs)

        val s1 = testSong("101", "Midnight Pulse", "Aurora Drift", "Neon Skylines")
        val s2 = testSong("102", "Easy On Me", "Adele", "30")
        val s3 = testSong("103", "Recents Only", "Bonobo", "Migration")

        val shelves = listOf(
            HomeShelf(
                title = "Recents",
                layout = ShelfLayout.LIST,
                items = listOf(
                    ShelfItem(
                        title = s3.title,
                        subtitle = s3.artist,
                        thumbnailUrl = s3.thumbnailUrl,
                        videoId = s3.localUri,
                        browseId = null,
                    ),
                ),
            ),
            HomeShelf(
                title = "From your library",
                layout = ShelfLayout.CARDS,
                items = listOf(
                    ShelfItem(
                        title = "Neon Skylines",
                        subtitle = "Aurora Drift",
                        thumbnailUrl = s1.thumbnailUrl,
                        videoId = null,
                        browseId = "local:album:Neon%20Skylines",
                    ),
                ),
            ),
        )
        val picks = listOf(
            TopPick(
                kind = TopPickKind.PERSONAL_STATION,
                title = "Your Station",
                images = listOf(s1.thumbnailUrl!!),
                browseId = "local:mix:station:personal",
            ),
            TopPick(
                kind = TopPickKind.MOOD,
                mood = TopPickMood.CHILL,
                images = listOf(s2.thumbnailUrl!!),
                browseId = "local:mix:station:mood:chill",
            ),
        )
        val content = LocalHomeContent(
            shelves = shelves,
            topPicks = picks,
            topPickQueues = mapOf(
                LocalHomeFeed.pickKey(picks[0]) to listOf(s1),
                LocalHomeFeed.pickKey(picks[1]) to listOf(s2),
            ),
        )
        val mixes = listOf(
            MadeForYouEntry(
                browseId = "local:mix:replay:all",
                title = "Replay All Time",
                subtitle = "Updated today",
                artworkKind = MadeForYouArtKind.ReplayAllTime,
                songs = listOf(s1, s2),
                isReplay = true,
            ),
            MadeForYouEntry(
                browseId = "local:mix:replay:year:2026",
                title = "Replay 2026",
                subtitle = "Melodrift for You",
                artworkKind = MadeForYouArtKind.ReplayYear(2026),
                songs = listOf(s2),
                isReplay = true,
            ),
            MadeForYouEntry(
                browseId = "local:mix:station:personal",
                title = "Your Station",
                subtitle = "Updated today",
                artworkKind = MadeForYouArtKind.Station(
                    badge = "Your Station",
                    images = listOf(s1.thumbnailUrl!!),
                    paletteIndex = 0,
                ),
                songs = listOf(s1),
            ),
        )

        HomeSnapshotStore.save(
            filterNonMusic = true,
            treeUri = "",
            localeTag = "en-US",
            content = content,
            madeForYou = mixes,
            shelfSongs = listOf(s1, s2, s3),
        )

        // Simulate fresh app process init from the same SharedPreferences
        HomeSnapshotStore.initForTesting(prefs)

        val restored = HomeSnapshotStore.snapshotIfMatches(
            filterNonMusic = true,
            treeUri = "",
            localeTag = "en-US",
        )
        assertNotNull(restored)
        assertEquals(2, restored!!.content.shelves.size)
        assertEquals(ShelfLayout.LIST, restored.content.shelves[0].layout)
        assertEquals(2, restored.content.topPicks.size)
        assertEquals(listOf(s1.title), restored.content.topPickQueues[LocalHomeFeed.pickKey(picks[0])]?.map { it.title })
        assertEquals(3, restored.madeForYou.size)
        assertEquals(MadeForYouArtKind.ReplayAllTime, restored.madeForYou[0].artworkKind)
        assertEquals(MadeForYouArtKind.ReplayYear(2026), restored.madeForYou[1].artworkKind)
        assertTrue(restored.madeForYou[2].artworkKind is MadeForYouArtKind.Station)
        assertEquals("/storage/emulated/0/Music/103.flac", restored.songsByKey[s3.localUri]?.localPath)
        assertEquals(2, restored.songsByKey[s3.localUri]?.trackNumber)
    }

    @Test
    fun snapshotIfMatches_rejectsMismatchedFilterTreeOrLocaleAndClearRemovesIt() {
        val prefs = FakeSharedPreferences()
        HomeSnapshotStore.initForTesting(prefs)

        val s1 = testSong("201", "Track", "Artist")
        val content = LocalHomeContent(
            shelves = listOf(
                HomeShelf(
                    title = "Recently added",
                    layout = ShelfLayout.LIST,
                    items = listOf(ShelfItem(s1.title, s1.artist, s1.thumbnailUrl, s1.localUri, null)),
                ),
            ),
            topPicks = emptyList(),
            topPickQueues = emptyMap(),
        )
        HomeSnapshotStore.save(
            filterNonMusic = true,
            treeUri = "content://tree/primary%3AMusic",
            localeTag = "en-US",
            content = content,
            madeForYou = emptyList(),
            shelfSongs = listOf(s1),
        )

        assertNull(HomeSnapshotStore.snapshotIfMatches(false, "content://tree/primary%3AMusic", "en-US"))
        assertNull(HomeSnapshotStore.snapshotIfMatches(true, "", "en-US"))
        assertNull(HomeSnapshotStore.snapshotIfMatches(true, "content://tree/primary%3AMusic", "sv-SE"))
        assertNotNull(HomeSnapshotStore.snapshotIfMatches(true, "content://tree/primary%3AMusic", "en-US"))

        HomeSnapshotStore.clear()
        HomeSnapshotStore.initForTesting(prefs)
        assertNull(HomeSnapshotStore.snapshotIfMatches(true, "content://tree/primary%3AMusic", "en-US"))
    }

    @Test
    fun saveEmptyContent_clearsPersistedSnapshot() {
        val prefs = FakeSharedPreferences()
        HomeSnapshotStore.initForTesting(prefs)

        val s1 = testSong("301", "Song", "Artist")
        HomeSnapshotStore.save(
            filterNonMusic = true,
            treeUri = "",
            localeTag = "en-US",
            content = LocalHomeContent(
                shelves = listOf(
                    HomeShelf(
                        title = "Recents",
                        layout = ShelfLayout.LIST,
                        items = listOf(ShelfItem(s1.title, s1.artist, s1.thumbnailUrl, s1.localUri, null)),
                    ),
                ),
                topPicks = emptyList(),
                topPickQueues = emptyMap(),
            ),
            madeForYou = emptyList(),
            shelfSongs = listOf(s1),
        )
        assertNotNull(HomeSnapshotStore.snapshotIfMatches(true, "", "en-US"))

        HomeSnapshotStore.save(
            filterNonMusic = true,
            treeUri = "",
            localeTag = "en-US",
            content = LocalHomeContent(emptyList(), emptyList(), emptyMap()),
            madeForYou = emptyList(),
        )
        assertNull(HomeSnapshotStore.snapshotIfMatches(true, "", "en-US"))
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val store = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = HashMap(store)
        override fun getString(key: String?, defValue: String?): String? = store[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = store[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = store[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = store[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = store[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = store.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private val removed = HashSet<String>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) {
                    if (value == null) removed.add(key) else pending[key] = value
                }
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?) = this
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) { removed.add(key); pending.remove(key) } }
            override fun clear() = apply { clearAll = true; pending.clear(); removed.clear() }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) store.clear()
                removed.forEach { store.remove(it) }
                store.putAll(pending)
            }
        }
    }
}
