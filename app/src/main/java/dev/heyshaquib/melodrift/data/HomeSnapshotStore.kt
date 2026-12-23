package dev.heyshaquib.melodrift.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.heyshaquib.melodrift.data.library.LocalLibraryCatalog
import dev.heyshaquib.melodrift.data.library.MadeForYouArtKind
import dev.heyshaquib.melodrift.data.library.MadeForYouEntry
import dev.heyshaquib.melodrift.data.model.HomeShelf
import dev.heyshaquib.melodrift.data.model.ShelfItem
import dev.heyshaquib.melodrift.data.model.ShelfLayout
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.TopPick
import dev.heyshaquib.melodrift.data.model.TopPickMood
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * Persistent snapshot of the last built on-device Home feed, Top Picks, and
 * Made For You catalog so cold starts render real shelves on frame 0 instead
 * of flashing a loading skeleton while Room and MediaStore warm up.
 */
object HomeSnapshotStore {

    data class Snapshot(
        val filterNonMusic: Boolean,
        val treeUri: String,
        val localeTag: String,
        val content: LocalHomeContent,
        val madeForYou: List<MadeForYouEntry>,
        val songsByKey: Map<String, Song>,
    )

    private const val PREFS_NAME = "melodrift_home_snapshot"
    private const val KEY_SNAPSHOT = "home_snapshot_v1"
    private const val SCHEMA_VERSION = 1
    private const val MAX_REPLAY_KEYS = 200

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var cachedSnapshot: Snapshot? = null

    @Volatile
    private var lastPersistedSignature: SnapshotSignature? = null

    private var writer: Executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "home-snapshot-save").apply { isDaemon = true }
    }
    private val writeLock = Any()
    private var pendingWrite: Snapshot? = null
    private var generation = 0L

    private data class SnapshotSignature(
        val filterNonMusic: Boolean,
        val treeUri: String,
        val localeTag: String,
        val content: LocalHomeContent,
        val madeForYou: List<MadeForYouEntry>,
    )

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = p
        val loaded = readFrom(p)
        cachedSnapshot = loaded
        lastPersistedSignature = loaded?.toSignature()
    }

    /** Test-only initializer isolating persistence behind caller-supplied [SharedPreferences]. */
    @Synchronized
    internal fun initForTesting(testPrefs: SharedPreferences) {
        prefs = testPrefs
        writer = Executor { it.run() }
        synchronized(writeLock) {
            generation += 1L
            pendingWrite = null
        }
        val loaded = readFrom(testPrefs)
        cachedSnapshot = loaded
        lastPersistedSignature = loaded?.toSignature()
    }

    fun snapshotIfMatches(
        filterNonMusic: Boolean,
        treeUri: String,
        localeTag: String,
    ): Snapshot? {
        val current = cachedSnapshot ?: return null
        if (current.filterNonMusic != filterNonMusic ||
            current.treeUri != treeUri ||
            current.localeTag != localeTag
        ) {
            return null
        }
        if (current.content.shelves.isEmpty() && current.content.topPicks.isEmpty()) {
            return null
        }
        return current
    }

    fun save(
        filterNonMusic: Boolean,
        treeUri: String,
        localeTag: String,
        content: LocalHomeContent,
        madeForYou: List<MadeForYouEntry>,
        shelfSongs: List<Song> = emptyList(),
    ) {
        if (content.shelves.isEmpty() && content.topPicks.isEmpty()) {
            clear()
            return
        }
        val signature = SnapshotSignature(
            filterNonMusic = filterNonMusic,
            treeUri = treeUri,
            localeTag = localeTag,
            content = content,
            madeForYou = madeForYou,
        )
        val shelfReached = reachShelfSongs(content.shelves, shelfSongs)
        val snapshot = Snapshot(
            filterNonMusic = filterNonMusic,
            treeUri = treeUri,
            localeTag = localeTag,
            content = content,
            madeForYou = madeForYou,
            songsByKey = buildSongsByKey(content.topPickQueues, madeForYou, shelfReached),
        )
        cachedSnapshot = snapshot
        if (prefs == null) return
        val shouldQueue = synchronized(writeLock) {
            if (lastPersistedSignature == signature && pendingWrite == null) {
                false
            } else {
                val alreadyQueued = pendingWrite != null
                pendingWrite = snapshot
                !alreadyQueued
            }
        }
        if (shouldQueue) {
            writer.execute(::flushPending)
        }
    }

    fun clear() {
        cachedSnapshot = null
        lastPersistedSignature = null
        val targetPrefs = prefs ?: return
        synchronized(writeLock) {
            generation += 1L
            pendingWrite = null
        }
        targetPrefs.edit { remove(KEY_SNAPSHOT) }
    }

    private fun flushPending() {
        val (snapshot, startedGen) = synchronized(writeLock) {
            val next = pendingWrite ?: return
            pendingWrite = null
            next to generation
        }
        val targetPrefs = prefs ?: return
        val encoded = runCatching {
            json.encodeToString(snapshot.toStored())
        }.getOrNull() ?: return
        synchronized(writeLock) {
            if (startedGen != generation) return
            targetPrefs.edit { putString(KEY_SNAPSHOT, encoded) }
            lastPersistedSignature = snapshot.toSignature()
        }
    }

    private fun readFrom(targetPrefs: SharedPreferences): Snapshot? {
        val raw = targetPrefs.getString(KEY_SNAPSHOT, null) ?: return null
        val stored = runCatching { json.decodeFromString<StoredSnapshot>(raw) }.getOrNull()
            ?: return null
        if (stored.version != SCHEMA_VERSION) return null
        return stored.toDomain()
    }

    private fun Snapshot.toSignature() = SnapshotSignature(
        filterNonMusic = filterNonMusic,
        treeUri = treeUri,
        localeTag = localeTag,
        content = content,
        madeForYou = madeForYou,
    )

    private fun reachShelfSongs(
        shelves: List<HomeShelf>,
        librarySongs: List<Song>,
    ): List<Song> {
        if (librarySongs.isEmpty() || shelves.isEmpty()) return emptyList()
        val wantedIds = HashSet<String>()
        shelves.forEach { shelf ->
            shelf.items.forEach { item ->
                item.videoId?.let(wantedIds::add)
            }
        }
        if (wantedIds.isEmpty()) return emptyList()
        return librarySongs.filter { song ->
            LocalLibraryCatalog.songKey(song) in wantedIds || song.videoId in wantedIds
        }
    }

    private fun buildSongsByKey(
        topPickQueues: Map<String, List<Song>>,
        madeForYou: List<MadeForYouEntry>,
        extraSongs: Iterable<Song> = emptyList(),
    ): Map<String, Song> {
        val map = LinkedHashMap<String, Song>()
        fun addSong(song: Song) {
            val key = LocalLibraryCatalog.songKey(song)
            map.putIfAbsent(key, song)
            if (song.videoId != key) map.putIfAbsent(song.videoId, song)
        }
        topPickQueues.values.forEach { queue -> queue.forEach(::addSong) }
        madeForYou.forEach { entry -> entry.songs.forEach(::addSong) }
        extraSongs.forEach(::addSong)
        return map
    }

    private fun Snapshot.toStored(): StoredSnapshot {
        val songTable = LinkedHashMap<String, StoredSong>()
        fun intern(song: Song): String {
            val key = LocalLibraryCatalog.songKey(song)
            songTable.putIfAbsent(key, StoredSong.from(song))
            return key
        }
        val queueKeys = content.topPickQueues.mapValues { (_, list) ->
            list.map(::intern)
        }
        val storedMixes = madeForYou.map { entry ->
            val limitedSongs = if (entry.isReplay && entry.songs.size > MAX_REPLAY_KEYS) {
                entry.songs.take(MAX_REPLAY_KEYS)
            } else {
                entry.songs
            }
            val songKeys = limitedSongs.map(::intern)
            when (val art = entry.artworkKind) {
                MadeForYouArtKind.ReplayAllTime -> StoredMadeForYou(
                    browseId = entry.browseId,
                    title = entry.title,
                    subtitle = entry.subtitle,
                    artType = ART_REPLAY_ALL,
                    songKeys = songKeys,
                    isReplay = entry.isReplay,
                )
                is MadeForYouArtKind.ReplayYear -> StoredMadeForYou(
                    browseId = entry.browseId,
                    title = entry.title,
                    subtitle = entry.subtitle,
                    artType = ART_REPLAY_YEAR,
                    year = art.year,
                    songKeys = songKeys,
                    isReplay = entry.isReplay,
                )
                is MadeForYouArtKind.Station -> StoredMadeForYou(
                    browseId = entry.browseId,
                    title = entry.title,
                    subtitle = entry.subtitle,
                    artType = ART_STATION,
                    badge = art.badge,
                    images = art.images,
                    paletteIndex = art.paletteIndex,
                    mood = art.mood,
                    songKeys = songKeys,
                    isReplay = entry.isReplay,
                )
            }
        }
        // Also persist metadata for songs appearing directly on Home shelves so Frame-0 taps resolve immediately.
        songsByKey.values.forEach(::intern)
        return StoredSnapshot(
            version = SCHEMA_VERSION,
            filterNonMusic = filterNonMusic,
            treeUri = treeUri,
            localeTag = localeTag,
            shelves = content.shelves.map { shelf ->
                StoredShelf(
                    title = shelf.title,
                    subtitle = shelf.subtitle,
                    moreBrowseId = shelf.moreBrowseId,
                    moreParams = shelf.moreParams,
                    layout = shelf.layout.name,
                    items = shelf.items.map { item ->
                        StoredShelfItem(
                            title = item.title,
                            subtitle = item.subtitle,
                            thumbnailUrl = item.thumbnailUrl,
                            videoId = item.videoId,
                            browseId = item.browseId,
                            isVideo = item.isVideo,
                        )
                    },
                )
            },
            topPicks = content.topPicks,
            songs = songTable,
            topPickQueueKeys = queueKeys,
            madeForYou = storedMixes,
        )
    }

    private fun StoredSnapshot.toDomain(): Snapshot {
        val domainSongs = songs.mapValues { (_, stored) -> stored.toSong() }
        val queues = topPickQueueKeys.mapValues { (_, keys) ->
            keys.mapNotNull { key -> domainSongs[key] }
        }
        val domainShelves = shelves.map { shelf ->
            HomeShelf(
                title = shelf.title,
                subtitle = shelf.subtitle,
                moreBrowseId = shelf.moreBrowseId,
                moreParams = shelf.moreParams,
                layout = runCatching { ShelfLayout.valueOf(shelf.layout) }.getOrDefault(ShelfLayout.CARDS),
                items = shelf.items.map { item ->
                    ShelfItem(
                        title = item.title,
                        subtitle = item.subtitle,
                        thumbnailUrl = item.thumbnailUrl,
                        videoId = item.videoId,
                        browseId = item.browseId,
                        isVideo = item.isVideo,
                    )
                },
            )
        }
        val domainMixes = madeForYou.mapNotNull { entry ->
            val kind = when (entry.artType) {
                ART_REPLAY_ALL -> MadeForYouArtKind.ReplayAllTime
                ART_REPLAY_YEAR -> MadeForYouArtKind.ReplayYear(entry.year ?: return@mapNotNull null)
                ART_STATION -> MadeForYouArtKind.Station(
                    badge = entry.badge.orEmpty(),
                    images = entry.images,
                    paletteIndex = entry.paletteIndex,
                    mood = entry.mood,
                )
                else -> return@mapNotNull null
            }
            val mixSongs = entry.songKeys.mapNotNull { key -> domainSongs[key] }
            if (mixSongs.isEmpty()) return@mapNotNull null
            MadeForYouEntry(
                browseId = entry.browseId,
                title = entry.title,
                subtitle = entry.subtitle,
                artworkKind = kind,
                songs = mixSongs,
                isReplay = entry.isReplay,
            )
        }
        val content = LocalHomeContent(
            shelves = domainShelves,
            topPicks = topPicks,
            topPickQueues = queues,
        )
        return Snapshot(
            filterNonMusic = filterNonMusic,
            treeUri = treeUri,
            localeTag = localeTag,
            content = content,
            madeForYou = domainMixes,
            songsByKey = buildSongsByKey(queues, domainMixes, domainSongs.values),
        )
    }

    private const val ART_REPLAY_ALL = "replay_all"
    private const val ART_REPLAY_YEAR = "replay_year"
    private const val ART_STATION = "station"

    @Serializable
    private data class StoredSnapshot(
        val version: Int = SCHEMA_VERSION,
        val filterNonMusic: Boolean = true,
        val treeUri: String = "",
        val localeTag: String = "",
        val shelves: List<StoredShelf> = emptyList(),
        val topPicks: List<TopPick> = emptyList(),
        val songs: Map<String, StoredSong> = emptyMap(),
        val topPickQueueKeys: Map<String, List<String>> = emptyMap(),
        val madeForYou: List<StoredMadeForYou> = emptyList(),
    )

    @Serializable
    private data class StoredShelf(
        val title: String,
        val items: List<StoredShelfItem> = emptyList(),
        val subtitle: String = "",
        val moreBrowseId: String? = null,
        val moreParams: String? = null,
        val layout: String = ShelfLayout.CARDS.name,
    )

    @Serializable
    private data class StoredShelfItem(
        val title: String,
        val subtitle: String,
        val thumbnailUrl: String? = null,
        val videoId: String? = null,
        val browseId: String? = null,
        val isVideo: Boolean = false,
    )

    @Serializable
    private data class StoredMadeForYou(
        val browseId: String,
        val title: String,
        val subtitle: String,
        val artType: String,
        val year: Int? = null,
        val badge: String? = null,
        val images: List<String> = emptyList(),
        val paletteIndex: Int = 0,
        val mood: TopPickMood? = null,
        val songKeys: List<String> = emptyList(),
        val isReplay: Boolean = false,
    )

    @Serializable
    private data class StoredSong(
        val id: String,
        val title: String,
        val artist: String,
        val artwork: String? = null,
        val duration: String? = null,
        val album: String? = null,
        val local: String? = null,
        val path: String? = null,
        val addedSec: Long? = null,
        val modSec: Long? = null,
        val trackNum: Int? = null,
        val video: Boolean = false,
    ) {
        fun toSong(): Song {
            val artists = LocalGroups.artistRefs(artist)
            val albumBrowseId = album?.takeIf { it.isNotBlank() }?.let {
                LocalGroups.albumPageId("local:all", it)
            }
            return Song(
                videoId = id,
                title = title,
                artist = artist,
                thumbnailUrl = artwork,
                durationText = duration,
                artistId = artists.firstOrNull()?.browseId,
                artists = artists,
                albumId = albumBrowseId,
                albumName = album,
                isVideo = video,
                localUri = local,
                localPath = path,
                localDateAddedSeconds = addedSec,
                localDateModifiedSeconds = modSec,
                trackNumber = trackNum,
            )
        }

        companion object {
            fun from(song: Song) = StoredSong(
                id = song.videoId,
                title = song.title,
                artist = song.artist,
                artwork = song.thumbnailUrl,
                duration = song.durationText,
                album = song.albumName,
                local = song.localUri,
                path = song.localPath,
                addedSec = song.localDateAddedSeconds,
                modSec = song.localDateModifiedSeconds,
                trackNum = song.trackNumber,
                video = song.isVideo,
            )
        }
    }
}
