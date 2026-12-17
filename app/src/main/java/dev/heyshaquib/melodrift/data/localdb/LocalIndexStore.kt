package dev.heyshaquib.melodrift.data.localdb

import android.content.Context
import dev.heyshaquib.melodrift.data.DebugLog as Log
import dev.heyshaquib.melodrift.data.LocalGroups
import dev.heyshaquib.melodrift.data.OfflinePlaylist
import dev.heyshaquib.melodrift.data.OfflinePlaylists
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.durationMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates Melodrift's Room index (`melodrift.db`) with fast in-memory caches
 * for real-time audio-thread loudness lookup, per-track lyrics/offset storage,
 * playlist mirroring, and automatic relinking across MediaStore scans/moves.
 */
object LocalIndexStore {

    private const val TAG = "MelodriftIndex"

    @Volatile
    private var database: MelodriftDatabase? = null
    private val initLock = Any()
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var tracksWarmJob: Job? = null

    @Volatile
    private var warmJob: Job? = null

    private val trackCache = ConcurrentHashMap<String, TrackEntity>()
    private val analysisCache = ConcurrentHashMap<String, TrackAnalysisEntity>()
    private val lyricsCache = ConcurrentHashMap<String, TrackLyricsEntity>()

    private val _indexRevision = MutableStateFlow(0L)
    val indexRevision: StateFlow<Long> = _indexRevision.asStateFlow()

    private val _lyricsRevision = MutableStateFlow(0L)
    val lyricsRevision: StateFlow<Long> = _lyricsRevision.asStateFlow()

    private val _lastScanCount = MutableStateFlow(0)
    val lastScanCount: StateFlow<Int> = _lastScanCount.asStateFlow()

    private val _lastRelinkedCount = MutableStateFlow(0)
    val lastRelinkedCount: StateFlow<Int> = _lastRelinkedCount.asStateFlow()

    data class RelinkStats(
        val scannedCount: Int,
        val relinkedPlaylists: Int,
        val relinkedLyrics: Int,
        val relinkedAnalysis: Int,
    )

    fun init(context: Context, inMemory: Boolean = false) {
        val db = synchronized(initLock) {
            database ?: (if (inMemory) MelodriftDatabase.createInMemory(context) else MelodriftDatabase.create(context))
                .also { database = it }
        }
        val tracksJob = io.launch {
            warmTracksAndAnalysis(db)
        }
        tracksWarmJob = tracksJob
        warmJob = io.launch {
            tracksJob.join()
            warmLyricsAndPlaylists(db)
        }
    }

    /** Returns cached present songs after track index warm-up finishes (zero MediaStore IPC, unblocked from lyrics/playlists). */
    suspend fun awaitCachedSongs(): List<Song> {
        (tracksWarmJob ?: warmJob)?.join()
        return trackCache.values
            .asSequence()
            .filter { it.present }
            .map { it.toSong() }
            .sortedBy { it.title.lowercase(Locale.ROOT) }
            .toList()
    }

    private suspend fun warmTracksAndAnalysis(db: MelodriftDatabase) = runCatching {
        val tracks = db.trackDao().getAll()
        tracks.forEach { trackCache[it.trackKey] = it }
        _lastScanCount.value = tracks.count { it.present }

        db.analysisDao().getAll().forEach { analysisCache[it.trackKey] = it }
        if (tracks.isNotEmpty() || analysisCache.isNotEmpty()) {
            bumpRevision()
        }
    }.onFailure {
        Log.w(TAG, "Failed warming cached Room tracks: ${it.message}")
    }

    private suspend fun warmLyricsAndPlaylists(db: MelodriftDatabase) = runCatching {
        db.lyricsDao().getAll().forEach { lyricsCache[it.trackKey] = it }

        val roomPlaylistCount = db.playlistDao().countPlaylists()
        val inMemoryPlaylists = OfflinePlaylists.playlists.value
        val hasUserTracks = inMemoryPlaylists.any { it.songs.isNotEmpty() || !it.isLiked }
        var playlistsChanged = false
        if (roomPlaylistCount == 0 && hasUserTracks) {
            persistPlaylists(db, inMemoryPlaylists)
        } else if (roomPlaylistCount > 0 && !hasUserTracks) {
            val loaded = loadPlaylists(db)
            if (loaded.isNotEmpty()) {
                OfflinePlaylists.restoreFromDatabase(loaded)
                playlistsChanged = true
            }
        } else if (roomPlaylistCount > 0) {
            // Room & SharedPrefs both present: avoid redundant SQLite rewrites on every cold start
            // unless Room has extra playlists or differs from the authoritative in-memory store.
            val loaded = loadPlaylists(db)
            if (loaded.size > inMemoryPlaylists.size) {
                OfflinePlaylists.restoreFromDatabase(loaded)
                playlistsChanged = true
            } else if (!playlistsEquivalent(loaded, inMemoryPlaylists)) {
                persistPlaylists(db, inMemoryPlaylists)
            }
        }
        if (playlistsChanged) {
            bumpRevision()
        }
    }.onFailure {
        Log.w(TAG, "Failed warming local Room lyrics/playlists: ${it.message}")
    }

    private fun playlistsEquivalent(
        roomPlaylists: List<OfflinePlaylist>,
        memoryPlaylists: List<OfflinePlaylist>,
    ): Boolean {
        if (roomPlaylists.size != memoryPlaylists.size) return false
        for (i in roomPlaylists.indices) {
            val a = roomPlaylists[i]
            val b = memoryPlaylists[i]
            if (a.id != b.id || a.title != b.title || a.songs.size != b.songs.size) return false
            for (j in a.songs.indices) {
                val keyA = a.songs[j].localUri ?: a.songs[j].videoId
                val keyB = b.songs[j].localUri ?: b.songs[j].videoId
                if (keyA != keyB) return false
            }
        }
        return true
    }

    fun isInitialized(): Boolean = database != null

    fun indexedTracks(): List<TrackEntity> =
        trackCache.values.filter { it.present }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title })

    fun track(trackKey: String?): TrackEntity? =
        trackKey?.let { trackCache[it] }

    fun analysis(trackKey: String?): TrackAnalysisEntity? =
        trackKey?.let { analysisCache[it] }

    fun resolveSong(key: String?): Song? {
        if (key.isNullOrBlank()) return null
        return trackCache[key]?.toSong()
    }

    fun allYearsByKey(): Map<String, Int> =
        buildMap(trackCache.size) {
            trackCache.values.forEach { entity ->
                val y = entity.year?.takeIf { it > 0 } ?: return@forEach
                put(entity.trackKey, y)
            }
        }

    fun allGenresByKey(): Map<String, String> =
        buildMap {
            trackCache.values.forEach { track ->
                val genre = track.genre?.takeIf { it.isNotBlank() }
                    ?: analysisCache[track.trackKey]?.genreTag?.takeIf { it.isNotBlank() }
                if (genre != null) put(track.trackKey, genre)
            }
        }

    fun allBpmByKey(): Map<String, Double> =
        buildMap {
            analysisCache.values.forEach { entry ->
                val bpm = entry.bpm?.takeIf { it > 0.0 } ?: return@forEach
                put(entry.trackKey, bpm)
            }
        }

    fun TrackEntity.toSong(): Song {
        val artists = LocalGroups.artistRefs(artist)
        val albumBrowseId = albumName?.takeIf { it.isNotBlank() }?.let {
            LocalGroups.albumPageId("local:all", it)
        }
        val leadArtistId = artists.firstOrNull()?.browseId
        return Song(
            videoId = trackKey,
            title = title,
            artist = artist,
            thumbnailUrl = thumbnailUrl,
            durationText = durationText,
            albumId = albumBrowseId,
            albumName = albumName,
            artistId = leadArtistId,
            artists = artists,
            localUri = localUri,
            localPath = localPath,
            localDateAddedSeconds = dateAddedSeconds,
            localDateModifiedSeconds = dateModifiedSeconds,
            trackNumber = trackNumber,
        )
    }

    fun lyrics(trackKey: String?): TrackLyricsEntity? =
        trackKey?.let { lyricsCache[it] }

    fun allGenres(): List<String> =
        trackCache.values
            .asSequence()
            .filter { it.present }
            .mapNotNull { it.genre?.trim()?.takeIf(String::isNotEmpty) }
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
            .toList()

    fun mergeAnalysis(update: TrackAnalysisEntity) {
        val merged = analysisCache.compute(update.trackKey) { _, existing ->
            if (existing == null) {
                update
            } else {
                TrackAnalysisEntity(
                    trackKey = update.trackKey,
                    replayGainTrackDb = update.replayGainTrackDb ?: existing.replayGainTrackDb,
                    replayGainAlbumDb = update.replayGainAlbumDb ?: existing.replayGainAlbumDb,
                    replayGainPeak = update.replayGainPeak ?: existing.replayGainPeak,
                    r128TrackGainDb = update.r128TrackGainDb ?: existing.r128TrackGainDb,
                    iTunNormDb = update.iTunNormDb ?: existing.iTunNormDb,
                    measuredLufs = update.measuredLufs ?: existing.measuredLufs,
                    measuredPeakLinear = update.measuredPeakLinear ?: existing.measuredPeakLinear,
                    recommendedGainDb = update.recommendedGainDb ?: existing.recommendedGainDb,
                    bpm = update.bpm ?: existing.bpm,
                    musicalKey = update.musicalKey ?: existing.musicalKey,
                    genreTag = update.genreTag ?: existing.genreTag,
                    bitrateBps = update.bitrateBps ?: existing.bitrateBps,
                    sampleRateHz = update.sampleRateHz ?: existing.sampleRateHz,
                    channelCount = update.channelCount ?: existing.channelCount,
                    codecName = update.codecName ?: existing.codecName,
                    bitDepth = update.bitDepth ?: existing.bitDepth,
                    scannedModifiedSeconds = update.scannedModifiedSeconds ?: existing.scannedModifiedSeconds,
                    scannedAtMs = maxOf(update.scannedAtMs, existing.scannedAtMs),
                )
            }
        } ?: return

        val genre = merged.genreTag?.takeIf { it.isNotBlank() }
        if (genre != null) {
            val currentTrack = trackCache[update.trackKey]
            if (currentTrack != null && currentTrack.genre.isNullOrBlank()) {
                val updatedTrack = currentTrack.copy(genre = genre)
                trackCache[update.trackKey] = updatedTrack
                database?.let { db -> io.launch { runCatching { db.trackDao().upsertAll(listOf(updatedTrack)) } } }
            }
        }

        database?.let { db ->
            io.launch {
                runCatching { db.analysisDao().upsert(merged) }
                    .onFailure { Log.w(TAG, "Could not persist analysis for ${merged.trackKey}: ${it.message}") }
            }
        }
        bumpRevision()
    }

    fun recordAudioFeatures(trackKey: String, bpm: Double?, musicalKey: String?) {
        if (trackKey.isBlank()) return
        if ((bpm == null || bpm <= 0.0) && musicalKey.isNullOrBlank()) return
        mergeAnalysis(
            TrackAnalysisEntity(
                trackKey = trackKey,
                bpm = bpm?.takeIf { it > 0.0 },
                musicalKey = musicalKey?.takeIf { it.isNotBlank() },
                scannedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    fun saveImportedLyrics(
        trackKey: String,
        format: String,
        raw: String,
        label: String,
    ) {
        if (trackKey.isBlank() || raw.isBlank()) return
        val current = lyricsCache[trackKey]
        val next = TrackLyricsEntity(
            trackKey = trackKey,
            importedFormat = format,
            importedRaw = raw,
            importedLabel = label,
            importedAtMs = System.currentTimeMillis(),
            lyricOffsetMs = current?.lyricOffsetMs,
        )
        lyricsCache[trackKey] = next
        database?.let { db ->
            io.launch {
                runCatching { db.lyricsDao().upsert(next) }
            }
        }
        bumpLyricsRevision()
    }

    fun clearImportedLyrics(trackKey: String) {
        val current = lyricsCache[trackKey] ?: return
        val updated = current.copy(
            importedFormat = null,
            importedRaw = null,
            importedLabel = null,
            importedAtMs = null,
        )
        if (updated.lyricOffsetMs == null) {
            lyricsCache.remove(trackKey)
            database?.let { db -> io.launch { runCatching { db.lyricsDao().deleteByKey(trackKey) } } }
        } else {
            lyricsCache[trackKey] = updated
            database?.let { db -> io.launch { runCatching { db.lyricsDao().upsert(updated) } } }
        }
        bumpLyricsRevision()
    }

    fun trackLyricOffsetOverride(trackKey: String?): Int? =
        trackKey?.let { lyricsCache[it]?.lyricOffsetMs }

    fun effectiveLyricOffsetMs(trackKey: String?, globalDefaultMs: Int): Int =
        trackLyricOffsetOverride(trackKey) ?: globalDefaultMs

    fun setTrackLyricOffsetMs(trackKey: String, offsetMs: Int?) {
        if (trackKey.isBlank()) return
        val current = lyricsCache[trackKey]
        if (offsetMs == null && current?.importedRaw == null) {
            lyricsCache.remove(trackKey)
            database?.let { db -> io.launch { runCatching { db.lyricsDao().deleteByKey(trackKey) } } }
        } else {
            val next = (current ?: TrackLyricsEntity(trackKey = trackKey)).copy(lyricOffsetMs = offsetMs)
            lyricsCache[trackKey] = next
            database?.let { db -> io.launch { runCatching { db.lyricsDao().upsert(next) } } }
        }
        bumpLyricsRevision()
    }

    fun syncPlaylistsAsync(playlists: List<OfflinePlaylist>) {
        val db = database ?: return
        io.launch {
            runCatching { persistPlaylists(db, playlists) }
                .onFailure { Log.w(TAG, "Failed syncing playlists to Room: ${it.message}") }
        }
    }

    /**
     * Upserts the latest MediaStore scan into Room and relinks any stale playlist,
     * lyrics, or analysis records whose file URI changed after a folder move or rescan.
     */
    suspend fun syncMediaStoreScan(rows: List<TrackEntity>): RelinkStats = withContext(Dispatchers.IO) {
        warmJob?.join()
        val presentKeys = rows.mapTo(HashSet(rows.size * 2)) { it.trackKey }

        val missingKeys = ArrayList<String>()
        trackCache.entries.forEach { (key, existing) ->
            if (key !in presentKeys && existing.present) {
                missingKeys.add(key)
                trackCache[key] = existing.copy(present = false)
            }
        }

        val changedOrNewRows = ArrayList<TrackEntity>()
        rows.forEach { row ->
            val prev = trackCache[row.trackKey]
            val mergedGenre = row.genre?.takeIf { it.isNotBlank() }
                ?: analysisCache[row.trackKey]?.genreTag
                ?: prev?.genre
            val mergedRow = if (mergedGenre != row.genre) row.copy(genre = mergedGenre) else row
            val changed = prev == null || !prev.hasSameIndexedMetadata(mergedRow)
            if (changed) {
                trackCache[row.trackKey] = mergedRow
                changedOrNewRows.add(mergedRow)
            }
        }
        _lastScanCount.value = rows.size

        val db = database
        if (db != null && (changedOrNewRows.isNotEmpty() || missingKeys.isNotEmpty())) {
            runCatching {
                db.trackDao().applyScanDiff(changedOrNewRows, missingKeys)
            }.onFailure {
                Log.w(TAG, "Room track sync failed: ${it.message}")
            }
        }

        val currentPlaylists = OfflinePlaylists.playlists.value
        val hasStalePlaylistKey = currentPlaylists.any { pl ->
            pl.songs.any { song -> song.localUri != null && song.localUri !in presentKeys }
        }
        val hasStaleLyricsKey = lyricsCache.keys.any { it !in presentKeys }
        val hasStaleAnalysisKey = analysisCache.keys.any { it !in presentKeys }

        var relinkedPlaylistSongs = 0
        var relinkedLyrics = 0
        var relinkedAnalysis = 0

        if (hasStalePlaylistKey || hasStaleLyricsKey || hasStaleAnalysisKey) {
            val candidates = rows.map {
                MetadataFingerprint.IndexedTrack(
                    trackKey = it.trackKey,
                    localUri = it.localUri,
                    localPath = it.localPath,
                    displayName = it.displayName,
                    fileSizeBytes = it.fileSizeBytes,
                    title = it.title,
                    artist = it.artist,
                    albumName = it.albumName,
                    durationMs = it.durationMs,
                    metadataHash = it.metadataHash,
                )
            }
            val candidateByKey = rows.associateBy { it.trackKey }

            if (hasStalePlaylistKey) {
                val updatedPlaylists = currentPlaylists.map { playlist ->
                    var changed = false
                    val nextSongs = playlist.songs.map { song ->
                        val key = song.localUri ?: return@map song
                        if (key in presentKeys) return@map song
                        val knownTrack = trackCache[key]
                        val stale = MetadataFingerprint.StaleReference(
                            trackKey = key,
                            localPath = song.localPath ?: knownTrack?.localPath,
                            displayName = (song.localPath ?: knownTrack?.localPath)?.substringAfterLast('/')
                                ?: knownTrack?.displayName,
                            fileSizeBytes = knownTrack?.fileSizeBytes,
                            title = song.title,
                            artist = song.artist,
                            albumName = song.albumName,
                            durationMs = song.durationMillis().takeIf { it > 0 } ?: (knownTrack?.durationMs ?: 0L),
                            metadataHash = knownTrack?.metadataHash ?: MetadataFingerprint.computeHash(
                                song.title,
                                song.artist,
                                song.albumName,
                                song.durationMillis(),
                                knownTrack?.fileSizeBytes,
                            ),
                        )
                        val match = MetadataFingerprint.findRelinkTarget(stale, candidates) ?: return@map song
                        val matchedRow = candidateByKey[match.target.trackKey] ?: return@map song
                        if (match.target.trackKey != key) {
                            changed = true
                            relinkedPlaylistSongs++
                            song.copy(
                                videoId = matchedRow.localUri,
                                localUri = matchedRow.localUri,
                                localPath = matchedRow.localPath,
                                thumbnailUrl = matchedRow.thumbnailUrl ?: song.thumbnailUrl,
                                localDateAddedSeconds = matchedRow.dateAddedSeconds ?: song.localDateAddedSeconds,
                                localDateModifiedSeconds = matchedRow.dateModifiedSeconds ?: song.localDateModifiedSeconds,
                            )
                        } else song
                    }
                    if (changed) playlist.copy(songs = nextSongs.distinctBy { it.localUri }) else playlist
                }
                if (relinkedPlaylistSongs > 0) {
                    OfflinePlaylists.restoreFromDatabase(updatedPlaylists)
                    if (db != null) runCatching { persistPlaylists(db, updatedPlaylists) }
                }
            }

            if (hasStaleLyricsKey) {
                lyricsCache.keys.toList().forEach { oldKey ->
                    if (oldKey in presentKeys) return@forEach
                    val staleTrack = trackCache[oldKey] ?: return@forEach
                    val match = MetadataFingerprint.findRelinkTarget(staleTrack.toStaleReference(), candidates) ?: return@forEach
                    val newKey = match.target.trackKey
                    if (newKey != oldKey && !lyricsCache.containsKey(newKey)) {
                        val entry = lyricsCache.remove(oldKey)?.copy(trackKey = newKey) ?: return@forEach
                        lyricsCache[newKey] = entry
                        relinkedLyrics++
                        if (db != null) {
                            runCatching {
                                db.lyricsDao().deleteByKey(oldKey)
                                db.lyricsDao().upsert(entry)
                            }
                        }
                    }
                }
            }

            if (hasStaleAnalysisKey) {
                analysisCache.keys.toList().forEach { oldKey ->
                    if (oldKey in presentKeys) return@forEach
                    val staleTrack = trackCache[oldKey] ?: return@forEach
                    val match = MetadataFingerprint.findRelinkTarget(staleTrack.toStaleReference(), candidates) ?: return@forEach
                    val newKey = match.target.trackKey
                    if (newKey != oldKey && !analysisCache.containsKey(newKey)) {
                        val entry = analysisCache.remove(oldKey)?.copy(trackKey = newKey) ?: return@forEach
                        analysisCache[newKey] = entry
                        relinkedAnalysis++
                        if (db != null) {
                            runCatching {
                                db.analysisDao().deleteByKey(oldKey)
                                db.analysisDao().upsert(entry)
                            }
                        }
                    }
                }
            }
        }

        val totalRelinked = relinkedPlaylistSongs + relinkedLyrics + relinkedAnalysis
        _lastRelinkedCount.value = totalRelinked
        if (relinkedLyrics > 0) {
            bumpLyricsRevision()
        } else if (changedOrNewRows.isNotEmpty() || missingKeys.isNotEmpty() || totalRelinked > 0) {
            bumpRevision()
        }
        RelinkStats(
            scannedCount = rows.size,
            relinkedPlaylists = relinkedPlaylistSongs,
            relinkedLyrics = relinkedLyrics,
            relinkedAnalysis = relinkedAnalysis,
        )
    }

    private fun TrackEntity.hasSameIndexedMetadata(other: TrackEntity): Boolean =
        mediaStoreId == other.mediaStoreId &&
            localUri == other.localUri &&
            localPath == other.localPath &&
            displayName == other.displayName &&
            fileSizeBytes == other.fileSizeBytes &&
            title == other.title &&
            artist == other.artist &&
            albumName == other.albumName &&
            genre == other.genre &&
            durationMs == other.durationMs &&
            durationText == other.durationText &&
            trackNumber == other.trackNumber &&
            year == other.year &&
            mimeType == other.mimeType &&
            bitrateBps == other.bitrateBps &&
            sampleRateHz == other.sampleRateHz &&
            channelCount == other.channelCount &&
            dateAddedSeconds == other.dateAddedSeconds &&
            dateModifiedSeconds == other.dateModifiedSeconds &&
            thumbnailUrl == other.thumbnailUrl &&
            metadataHash == other.metadataHash &&
            present == other.present

    suspend fun searchFts(query: String): List<TrackEntity> = withContext(Dispatchers.IO) {
        val tokens = query.trim()
            .split(Regex("\\s+"))
            .map { it.replace(Regex("[^\\p{L}\\p{N}_]"), "") }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return@withContext emptyList()
        val ftsQuery = tokens.joinToString(" ") { "$it*" }
        val db = database
        if (db != null) {
            runCatching { db.trackDao().searchFts(ftsQuery) }.getOrNull()?.let { return@withContext it }
        }
        val lower = query.trim().lowercase(Locale.ROOT)
        indexedTracks().filter {
            it.title.lowercase(Locale.ROOT).contains(lower) ||
                it.artist.lowercase(Locale.ROOT).contains(lower) ||
                it.albumName?.lowercase(Locale.ROOT)?.contains(lower) == true ||
                it.genre?.lowercase(Locale.ROOT)?.contains(lower) == true
        }
    }

    suspend fun exportLyricsEntries(): List<TrackLyricsEntity> = withContext(Dispatchers.IO) {
        database?.lyricsDao()?.getAll() ?: lyricsCache.values.toList()
    }

    suspend fun importLyricsEntries(entries: List<TrackLyricsEntity>) = withContext(Dispatchers.IO) {
        entries.forEach { lyricsCache[it.trackKey] = it }
        database?.lyricsDao()?.upsertAll(entries)
        bumpLyricsRevision()
    }

    suspend fun exportAnalysisEntries(): List<TrackAnalysisEntity> = withContext(Dispatchers.IO) {
        database?.analysisDao()?.getAll() ?: analysisCache.values.toList()
    }

    suspend fun importAnalysisEntries(entries: List<TrackAnalysisEntity>) = withContext(Dispatchers.IO) {
        entries.forEach { mergeAnalysis(it) }
    }

    private suspend fun persistPlaylists(db: MelodriftDatabase, playlists: List<OfflinePlaylist>) {
        val now = System.currentTimeMillis()
        val entities = playlists.mapIndexed { index, playlist ->
            PlaylistEntity(
                id = playlist.id,
                title = playlist.title,
                sortOrder = index,
                createdAtMs = now,
            )
        }
        val rows = mutableListOf<PlaylistTrackEntity>()
        playlists.forEach { playlist ->
            playlist.songs.forEachIndexed { pos, song ->
                val uri = song.localUri ?: return@forEachIndexed
                val track = trackCache[uri]
                val durationMs = song.durationMillis().takeIf { it > 0 } ?: (track?.durationMs ?: 0L)
                val sizeBytes = track?.fileSizeBytes
                rows += PlaylistTrackEntity(
                    playlistId = playlist.id,
                    position = pos,
                    trackKey = uri,
                    title = song.title,
                    artist = song.artist,
                    albumName = song.albumName,
                    durationText = song.durationText,
                    durationMs = durationMs,
                    thumbnailUrl = song.thumbnailUrl,
                    localPath = song.localPath ?: track?.localPath,
                    displayName = (song.localPath ?: track?.localPath)?.substringAfterLast('/')
                        ?: track?.displayName,
                    fileSizeBytes = sizeBytes,
                    dateAddedSeconds = song.localDateAddedSeconds,
                    dateModifiedSeconds = song.localDateModifiedSeconds,
                    trackNumber = song.trackNumber,
                    metadataHash = track?.metadataHash ?: MetadataFingerprint.computeHash(
                        song.title,
                        song.artist,
                        song.albumName,
                        durationMs,
                        sizeBytes,
                    ),
                    addedAtMs = now,
                )
            }
        }
        db.playlistDao().replaceAll(entities, rows)
    }

    private suspend fun loadPlaylists(db: MelodriftDatabase): List<OfflinePlaylist> {
        val entities = db.playlistDao().getAllPlaylists()
        if (entities.isEmpty()) return emptyList()
        val grouped = db.playlistDao().getAllPlaylistTracks().groupBy { it.playlistId }
        return entities.map { entity ->
            val songs = grouped[entity.id].orEmpty().sortedBy { it.position }.map { row ->
                val artists = LocalGroups.artistRefs(row.artist)
                val albumBrowseId = row.albumName?.takeIf { it.isNotBlank() }?.let {
                    LocalGroups.albumPageId("local:all", it)
                }
                Song(
                    videoId = row.trackKey,
                    title = row.title,
                    artist = row.artist,
                    thumbnailUrl = row.thumbnailUrl,
                    durationText = row.durationText,
                    artistId = artists.firstOrNull()?.browseId,
                    artists = artists,
                    albumId = albumBrowseId,
                    albumName = row.albumName,
                    localUri = row.trackKey,
                    localPath = row.localPath,
                    localDateAddedSeconds = row.dateAddedSeconds,
                    localDateModifiedSeconds = row.dateModifiedSeconds,
                    trackNumber = row.trackNumber,
                )
            }
            OfflinePlaylist(id = entity.id, title = entity.title, songs = songs)
        }
    }

    private fun TrackEntity.toStaleReference() = MetadataFingerprint.StaleReference(
        trackKey = trackKey,
        localPath = localPath,
        displayName = displayName,
        fileSizeBytes = fileSizeBytes,
        title = title,
        artist = artist,
        albumName = albumName,
        durationMs = durationMs,
        metadataHash = metadataHash,
    )

    internal fun notifyLyricsRevision() = bumpLyricsRevision()

    private fun bumpRevision() {
        _indexRevision.value = _indexRevision.value + 1L
    }

    private fun bumpLyricsRevision() {
        _lyricsRevision.value = _lyricsRevision.value + 1L
        bumpRevision()
    }
}
