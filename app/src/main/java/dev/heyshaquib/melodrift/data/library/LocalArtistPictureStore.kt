package dev.heyshaquib.melodrift.data.library

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.profile.LocalProfileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Stores optional custom artist pictures chosen by the listener on this device
 * as normalized PNG files under `<filesDir>/artist_pictures/`.
 *
 * Adapted conceptually from Mornye (`ArtistPictureStore`, LGPL-3.0-only).
 */
object LocalArtistPictureStore {

    const val MAX_DIMENSION_PX = 768
    private const val PREF_NAME = "melodrift_artist_pictures"
    private const val KEY_INDEX = "artist_pictures_v1"
    private const val DIR_NAME = "artist_pictures"
    private val FILE_PATTERN = Regex("^artist-(\\d+)\\.png$")
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class StoredIndex(
        val entries: Map<String, String> = emptyMap(),
    )

    private val lock = Any()
    private val monotonicMicros = AtomicLong(0L)

    @Volatile
    private lateinit var prefs: SharedPreferences

    @Volatile
    private lateinit var pictureDir: File

    private val _pictures = MutableStateFlow<Map<String, File>>(emptyMap())
    val pictures: StateFlow<Map<String, File>> = _pictures.asStateFlow()

    val isInitialized: Boolean
        get() = this::prefs.isInitialized && this::pictureDir.isInitialized

    fun init(context: Context) {
        val appContext = context.applicationContext
        val p = appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val dir = File(appContext.filesDir, DIR_NAME)
        synchronized(lock) {
            prefs = p
            pictureDir = dir
            _pictures.value = readFrom(p, dir)
        }
    }

    fun normalizeKey(artistName: String): String =
        artistName.trim().lowercase(Locale.ROOT)

    fun pictureFile(artistName: String, map: Map<String, File> = _pictures.value): File? =
        normalizeKey(artistName).takeIf { it.isNotEmpty() }?.let { key ->
            map[key]?.takeIf { it.isFile }
        }

    fun pictureUri(artistName: String, map: Map<String, File> = _pictures.value): String? =
        pictureFile(artistName, map)?.let { "file://${it.absolutePath}" }

    fun hasCustomPicture(artistName: String, map: Map<String, File> = _pictures.value): Boolean =
        pictureFile(artistName, map) != null

    /**
     * Resolves artwork for an artist using the offline 3-tier hierarchy:
     * 1. Custom picture chosen by the user in [LocalArtistPictureStore]
     * 2. Representative track/album cover from [songs]
     * 3. Null (rendered via styled monogram fallback)
     */
    fun resolveArtwork(
        artistName: String,
        songs: List<Song>,
        customMap: Map<String, File> = _pictures.value,
    ): String? = pictureUri(artistName, customMap)
        ?: songs.firstNotNullOfOrNull { it.thumbnailUrl }

    suspend fun loadAndNormalizeUri(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
            LocalProfileStore.readBoundedBytes(stream, LocalProfileStore.MAX_PHOTO_BYTES)
        } ?: error("Could not read selected image")
        LocalProfileStore.normalizePhotoPngBytes(raw, maxDimensionPx = MAX_DIMENSION_PX)
    }

    suspend fun setCustomPicture(artistName: String, pngBytes: ByteArray): File = withContext(Dispatchers.IO) {
        check(isInitialized) { "LocalArtistPictureStore.init must be called before saving" }
        synchronized(lock) {
            val (nextMap, file) = saveInto(prefs, pictureDir, artistName, pngBytes)
            _pictures.value = nextMap
            file
        }
    }

    suspend fun removeCustomPicture(artistName: String): Boolean = withContext(Dispatchers.IO) {
        check(isInitialized) { "LocalArtistPictureStore.init must be called before removing" }
        synchronized(lock) {
            val (nextMap, removed) = removeFrom(prefs, pictureDir, artistName)
            _pictures.value = nextMap
            removed
        }
    }

    internal fun readFrom(prefs: SharedPreferences, dir: File): Map<String, File> {
        val raw = prefs.getString(KEY_INDEX, null) ?: return emptyMap()
        val parsed = runCatching { json.decodeFromString<StoredIndex>(raw) }.getOrNull() ?: return emptyMap()
        val result = LinkedHashMap<String, File>(parsed.entries.size)
        parsed.entries.forEach { (artistKey, fileName) ->
            val key = normalizeKey(artistKey)
            if (key.isEmpty() || !FILE_PATTERN.matches(fileName)) return@forEach
            val file = File(dir, fileName)
            if (file.isFile) result[key] = file
        }
        return result
    }

    internal fun saveInto(
        prefs: SharedPreferences,
        dir: File,
        artistName: String,
        pngBytes: ByteArray,
        nowMs: Long = System.currentTimeMillis(),
    ): Pair<Map<String, File>, File> {
        val key = normalizeKey(artistName)
        require(key.isNotEmpty()) { "Artist name must not be blank" }
        require(pngBytes.isNotEmpty() && pngBytes.size <= LocalProfileStore.MAX_PHOTO_BYTES) {
            "Image size out of bounds"
        }
        if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory) {
            error("Could not create artist picture directory")
        }
        val current = readFrom(prefs, dir).toMutableMap()
        val oldFile = current[key]
        val fileName = "artist-${nextMicroStamp(nowMs)}.png"
        val target = File(dir, fileName)
        try {
            target.writeBytes(pngBytes)
            current[key] = target
            persistIndex(prefs, current)
            if (oldFile != null && oldFile.path != target.path) {
                runCatching { oldFile.delete() }
            }
            return current.toMap() to target
        } catch (t: Throwable) {
            runCatching { target.delete() }
            throw t
        }
    }

    internal fun removeFrom(
        prefs: SharedPreferences,
        dir: File,
        artistName: String,
    ): Pair<Map<String, File>, Boolean> {
        val key = normalizeKey(artistName)
        if (key.isEmpty()) return readFrom(prefs, dir) to false
        val current = readFrom(prefs, dir).toMutableMap()
        val old = current.remove(key) ?: return current.toMap() to false
        persistIndex(prefs, current)
        runCatching { old.delete() }
        return current.toMap() to true
    }

    @SuppressLint("UseKtx")
    private fun persistIndex(prefs: SharedPreferences, map: Map<String, File>) {
        val payload = json.encodeToString(
            StoredIndex(entries = map.mapValues { (_, file) -> file.name }),
        )
        // Synchronous commit checked immediately so index updates never drop silently.
        check(
            prefs.edit().putString(KEY_INDEX, payload).commit(),
        ) {
            "Could not commit artist picture index"
        }
    }

    private fun nextMicroStamp(nowMs: Long): Long {
        val candidate = nowMs * 1000L
        while (true) {
            val prev = monotonicMicros.get()
            val next = if (candidate > prev) candidate else prev + 1L
            if (monotonicMicros.compareAndSet(prev, next)) return next
        }
    }
}
