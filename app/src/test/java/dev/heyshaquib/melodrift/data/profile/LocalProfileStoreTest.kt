package dev.heyshaquib.melodrift.data.profile

import android.content.SharedPreferences
import dev.heyshaquib.melodrift.ui.components.firstAvatarInitial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalProfileStoreTest {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    @Test
    fun localProfile_firstNameAndIdentity() {
        val empty = LocalProfile()
        assertFalse(empty.hasIdentity)
        assertEquals("", empty.firstName)

        val named = LocalProfile(name = "  Alex   Mercer  ")
        assertTrue(named.hasIdentity)
        assertEquals("Alex", named.firstName)

        val missingPhoto = LocalProfile(
            photoFileName = "avatar-10.png",
            photoFile = File(tempFolder.root, "missing.png"),
        )
        assertFalse(missingPhoto.hasIdentity)

        val realFile = tempFolder.newFile("real.png")
        assertTrue(LocalProfile(photoFileName = "real.png", photoFile = realFile).hasIdentity)
    }

    @Test
    fun firstAvatarInitial_handlesEmptyWhitespaceAndLocaleUpper() {
        assertEquals("", firstAvatarInitial(""))
        assertEquals("", firstAvatarInitial("   "))
        assertEquals("S", firstAvatarInitial("  shaquib khan"))
    }

    @Test
    fun saveInto_and_readFrom_roundTripsNameAndPhotoAndCleansUpOldFile() {
        val prefs = InMemorySharedPreferences()
        val profileDir = tempFolder.newFolder("profile")
        val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)

        val saved1 = LocalProfileStore.saveInto(
            prefs = prefs,
            profileDir = profileDir,
            name = "   Shaquib Khan  ",
            photoPngBytes = pngHeader,
            nowMs = 1_700_000_000_000L,
        )

        assertEquals("Shaquib Khan", saved1.name)
        assertEquals(1_700_000_000_000L, saved1.nameEditedMs)
        assertEquals(1_700_000_000_000L, saved1.photoEditedMs)
        assertNotNull(saved1.photoFileName)
        assertTrue(saved1.photoFile!!.isFile)
        assertTrue(saved1.photoFileName!!.startsWith("avatar-"))

        val loaded = LocalProfileStore.readFrom(prefs, profileDir)
        assertEquals(saved1, loaded)

        // Updating name without passing photo preserves avatar file and photo timestamp.
        val saved2 = LocalProfileStore.saveInto(
            prefs = prefs,
            profileDir = profileDir,
            name = "A".repeat(65),
            nowMs = 1_700_000_100_000L,
        )
        assertEquals(LocalProfileStore.MAX_NAME_LENGTH, saved2.name.length)
        assertEquals(saved1.photoFileName, saved2.photoFileName)
        assertEquals(saved1.photoEditedMs, saved2.photoEditedMs)
        assertEquals(1_700_000_100_000L, saved2.nameEditedMs)

        // Replacing photo writes a new file and removes the old one.
        val saved3 = LocalProfileStore.saveInto(
            prefs = prefs,
            profileDir = profileDir,
            name = "A".repeat(LocalProfileStore.MAX_NAME_LENGTH),
            photoPngBytes = byteArrayOf(1, 2, 3, 4),
            nowMs = 1_700_000_200_000L,
        )
        assertNotEquals(saved1.photoFileName, saved3.photoFileName)
        assertFalse(saved1.photoFile!!.exists())
        assertTrue(saved3.photoFile!!.exists())
        // Name unchanged -> previous nameEditedMs preserved.
        assertEquals(1_700_000_100_000L, saved3.nameEditedMs)

        // Removing photo deletes the file from disk.
        val saved4 = LocalProfileStore.saveInto(
            prefs = prefs,
            profileDir = profileDir,
            name = "Shaquib",
            removePhoto = true,
            nowMs = 1_700_000_300_000L,
        )
        assertNull(saved4.photoFileName)
        assertNull(saved4.photoFile)
        assertFalse(saved3.photoFile!!.exists())
    }

    @Test
    fun readFrom_rejectsTraversalPhotoNamesAndCorruptJson() {
        val prefs = InMemorySharedPreferences()
        val profileDir = tempFolder.newFolder("profile2")

        prefs.edit().putString("local_profile_v1", """{"name":"Test","photo":"../escape.png"}""").commit()
        val sanitized = LocalProfileStore.readFrom(prefs, profileDir)
        assertEquals("Test", sanitized.name)
        assertNull(sanitized.photoFileName)
        assertNull(sanitized.photoFile)

        prefs.edit().putString("local_profile_v1", "{not-json").commit()
        assertEquals(LocalProfile(), LocalProfileStore.readFrom(prefs, profileDir))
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
