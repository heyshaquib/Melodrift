package dev.heyshaquib.melodrift.data.library

import android.content.SharedPreferences
import dev.heyshaquib.melodrift.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalArtistPictureStoreTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun saveInto_readFrom_andRemoveFrom_persistAndCleanOldFiles() {
        val prefs = InMemorySharedPreferences()
        val dir = tempFolder.newFolder("artist_pictures")
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

        val (map1, file1) = LocalArtistPictureStore.saveInto(
            prefs = prefs,
            dir = dir,
            artistName = "  Adele  ",
            pngBytes = pngHeader,
            nowMs = 1_700_000_000_000L,
        )
        assertTrue(file1.isFile)
        assertTrue(LocalArtistPictureStore.hasCustomPicture("ADELE", map1))
        assertEquals(map1, LocalArtistPictureStore.readFrom(prefs, dir))

        // Replacing replaces the file on disk and deletes the previous one
        val (map2, file2) = LocalArtistPictureStore.saveInto(
            prefs = prefs,
            dir = dir,
            artistName = "adele",
            pngBytes = pngHeader,
            nowMs = 1_700_000_001_000L,
        )
        assertTrue(file2.isFile)
        assertFalse(file1.exists())
        assertEquals(file2, LocalArtistPictureStore.pictureFile("Adele", map2))

        val (map3, removed) = LocalArtistPictureStore.removeFrom(prefs, dir, "Adele")
        assertTrue(removed)
        assertFalse(file2.exists())
        assertFalse(LocalArtistPictureStore.hasCustomPicture("Adele", map3))
        assertTrue(LocalArtistPictureStore.readFrom(prefs, dir).isEmpty())
    }

    @Test
    fun resolveArtwork_prefersCustomOverTrackCoverAndReturnsNullForEmpty() {
        val customDir = tempFolder.newFolder("custom")
        val customFile = File(customDir, "artist-1.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val customMap = mapOf(LocalArtistPictureStore.normalizeKey("Tame Impala") to customFile)

        val trackWithCover = Song(
            videoId = "1",
            title = "Borderline",
            artist = "Tame Impala",
            thumbnailUrl = "content://media/external/audio/media/1/albumart",
        )
        val trackWithoutCover = trackWithCover.copy(thumbnailUrl = null)

        assertEquals(
            "file://${customFile.absolutePath}",
            LocalArtistPictureStore.resolveArtwork("Tame Impala", listOf(trackWithCover), customMap),
        )
        assertEquals(
            "content://media/external/audio/media/1/albumart",
            LocalArtistPictureStore.resolveArtwork("Tame Impala", listOf(trackWithCover), emptyMap()),
        )
        assertNull(
            LocalArtistPictureStore.resolveArtwork("Tame Impala", listOf(trackWithoutCover), emptyMap()),
        )
    }

    @Test
    fun readFrom_rejectsMalformedJsonAndTraversalEntries() {
        val prefs = InMemorySharedPreferences()
        val dir = tempFolder.newFolder("bad")
        prefs.edit().putString("artist_pictures_v1", """{"entries":{"adele":"../evil.png"}}""").commit()
        assertTrue(LocalArtistPictureStore.readFrom(prefs, dir).isEmpty())

        prefs.edit().putString("artist_pictures_v1", "{bad-json").commit()
        assertTrue(LocalArtistPictureStore.readFrom(prefs, dir).isEmpty())
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = HashMap(data)
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            @Suppress("UNCHECKED_CAST")
            (data[key] as? MutableSet<String>) ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = EditorImpl()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        private inner class EditorImpl : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = REMOVE }
            override fun clear() = apply { clearAll = true }

            override fun commit(): Boolean {
                if (clearAll) data.clear()
                for ((k, v) in pending) {
                    if (v === REMOVE || v == null) data.remove(k) else data[k] = v
                }
                return true
            }

            override fun apply() {
                commit()
            }
        }

        private object REMOVE
    }
}
