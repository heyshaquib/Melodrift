package dev.heyshaquib.melodrift.data.stats

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.ZoneId

@Serializable
enum class RhythmKind {
    PLAYED_THROUGH,
    SKIPPED,
}

@Serializable
data class RhythmEntry(
    val atMs: Long,
    val hour: Int,
    val kind: RhythmKind,
)

/**
 * Rolling local log of the most recent [MAX_ENTRIES] playback sessions (completed vs skipped),
 * used by the Profile screen's Time of Day rhythm stats and Patient / Quick Skipper traits.
 *
 * Mirrors [ListeningStats]'s single-writer IO queue and atomic `.tmp` rename pattern.
 */
object ListeningRhythmStore {

    const val MAX_ENTRIES = 500
    const val MIN_SESSION_MS = 3_000L

    private const val TAG = "ListeningRhythmStore"
    private const val DIRECTORY = "listening"
    private const val FILE_NAME = "rhythm.json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private lateinit var storeFile: File
    private val ready: Boolean get() = this::storeFile.isInitialized

    private val lock = Any()
    private val entries = ArrayList<RhythmEntry>()

    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()

    private val _changeVersion = MutableStateFlow(0L)
    val changeVersion: StateFlow<Long> = _changeVersion.asStateFlow()

    fun init(context: Context) {
        val file = File(File(context.applicationContext.filesDir, DIRECTORY), FILE_NAME)
        synchronized(lock) {
            storeFile = file
            entries.clear()
        }
        writer.launch {
            val loaded = writeLock.withLock { readEntries(file) }
            synchronized(lock) {
                if (loaded.isNotEmpty()) {
                    // Preserve anything already recorded between init() and async load.
                    val existing = entries.toList()
                    entries.clear()
                    entries.addAll((loaded + existing).takeLast(MAX_ENTRIES))
                }
            }
            _changeVersion.value++
        }
    }

    fun record(
        kind: RhythmKind,
        atMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ) {
        if (!ready) return
        val hour = Instant.ofEpochMilli(atMs).atZone(zoneId).hour.coerceIn(0, 23)
        val entry = RhythmEntry(atMs = atMs, hour = hour, kind = kind)
        val snapshot = synchronized(lock) {
            entries.add(entry)
            if (entries.size > MAX_ENTRIES) {
                entries.subList(0, entries.size - MAX_ENTRIES).clear()
            }
            entries.toList()
        }
        val target = storeFile
        writer.launch {
            writeEntries(target, snapshot)
            _changeVersion.value++
        }
    }

    /** Current in-memory list for instant reads. */
    fun currentSnapshot(): List<RhythmEntry> = synchronized(lock) { entries.toList() }

    /** Awaits any pending disk write before returning the latest entries. */
    suspend fun snapshot(): List<RhythmEntry> = withContext(Dispatchers.IO) {
        writeLock.withLock {
            synchronized(lock) { entries.toList() }
        }
    }

    internal fun readEntries(file: File): List<RhythmEntry> {
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<List<RhythmEntry>>(file.readText())
                .filter { it.hour in 0..23 }
                .takeLast(MAX_ENTRIES)
        }.onFailure {
            Log.w(TAG, "Could not parse rhythm log", it)
        }.getOrDefault(emptyList())
    }

    internal suspend fun writeEntries(file: File, snapshot: List<RhythmEntry>) = writeLock.withLock {
        runCatching {
            file.parentFile?.mkdirs()
            val bounded = snapshot.takeLast(MAX_ENTRIES)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(json.encodeToString(bounded))
            if (!tmp.renameTo(file)) {
                if (file.delete() && tmp.renameTo(file)) Unit else tmp.delete()
            }
        }.onFailure { Log.w(TAG, "Could not write rhythm log", it) }
    }

    internal fun appendCapped(
        buffer: MutableList<RhythmEntry>,
        entry: RhythmEntry,
        cap: Int = MAX_ENTRIES,
    ) {
        buffer.add(entry)
        if (buffer.size > cap) {
            buffer.subList(0, buffer.size - cap).clear()
        }
    }
}
