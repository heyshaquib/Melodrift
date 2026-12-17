package dev.heyshaquib.melodrift.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.HomeSnapshotStore
import dev.heyshaquib.melodrift.data.LocalMediaRepository
import dev.heyshaquib.melodrift.data.LocalHomeContent
import dev.heyshaquib.melodrift.data.LocalHomeFeed
import dev.heyshaquib.melodrift.data.LocalPlayedTrack
import dev.heyshaquib.melodrift.data.OfflinePlaylist
import dev.heyshaquib.melodrift.data.library.LocalArtistPictureStore
import dev.heyshaquib.melodrift.data.library.LocalMadeForYou
import dev.heyshaquib.melodrift.data.library.MadeForYouEntry
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore.toSong
import dev.heyshaquib.melodrift.data.profile.LocalProfileStore
import dev.heyshaquib.melodrift.data.stats.ReplayPeriod
import dev.heyshaquib.melodrift.data.model.TopPick
import dev.heyshaquib.melodrift.data.stats.ListeningStats
import dev.heyshaquib.melodrift.data.lyrics.EmbeddedLyrics
import dev.heyshaquib.melodrift.data.lyrics.LyricLine
import dev.heyshaquib.melodrift.data.lyrics.LyricsRepository
import dev.heyshaquib.melodrift.data.lyrics.LyricsSource
import dev.heyshaquib.melodrift.data.lyrics.OnlineLyricsCache
import dev.heyshaquib.melodrift.data.settings.AppSettings
import dev.heyshaquib.melodrift.data.settings.SearchHistory
import dev.heyshaquib.melodrift.data.model.EntityType
import dev.heyshaquib.melodrift.data.model.SearchHistoryEntity
import dev.heyshaquib.melodrift.ui.navigation.AppNavigator
import dev.heyshaquib.melodrift.ui.screens.LocalSearchFilter
import dev.heyshaquib.melodrift.ui.screens.LocalSearchGroup
import dev.heyshaquib.melodrift.ui.screens.LocalSearchResults
import dev.heyshaquib.melodrift.data.model.BrowseType
import dev.heyshaquib.melodrift.data.model.DetailPage
import dev.heyshaquib.melodrift.data.model.HomeShelf
import dev.heyshaquib.melodrift.data.model.LibraryPage
import dev.heyshaquib.melodrift.data.model.LibraryState
import dev.heyshaquib.melodrift.data.model.LikeStatus
import dev.heyshaquib.melodrift.data.model.PLAYLISTS_SHELF
import dev.heyshaquib.melodrift.data.model.PlaylistPrivacy
import dev.heyshaquib.melodrift.data.model.ShelfItem
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.SongMenu
import dev.heyshaquib.melodrift.data.model.UiState
import dev.heyshaquib.melodrift.data.model.UserPlaylist
import androidx.appcompat.app.AppCompatDelegate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.heyshaquib.melodrift.playback.BoundedContextRequests
import dev.heyshaquib.melodrift.playback.contextEntryKey
import dev.heyshaquib.melodrift.data.LocalGroup
import dev.heyshaquib.melodrift.data.LocalGroups
import dev.heyshaquib.melodrift.data.OfflinePlaylists
import dev.heyshaquib.melodrift.data.matchesSearch
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val initialHomeSnapshot: HomeSnapshotStore.Snapshot? =
        if (LocalMediaRepository.hasStoragePermission(app)) {
            HomeSnapshotStore.snapshotIfMatches(
                filterNonMusic = AppSettings.filterNonMusicAudio.value,
                treeUri = AppSettings.localMusicFolderUri.value,
                localeTag = currentSnapshotLocaleTag(),
            )
        } else {
            null
        }

    private val _home = MutableStateFlow<UiState<List<HomeShelf>>>(
        initialHomeSnapshot?.let { UiState.Success(it.content.shelves) } ?: UiState.Loading,
    )
    val home: StateFlow<UiState<List<HomeShelf>>> = _home.asStateFlow()

    val homeLoadingMore: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()

    private val _homeRecentlyPlayedLoading = MutableStateFlow(false)
    val homeRecentlyPlayedLoading: StateFlow<Boolean> = _homeRecentlyPlayedLoading.asStateFlow()

    private val _topPicks = MutableStateFlow<List<TopPick>?>(initialHomeSnapshot?.content?.topPicks)
    val topPicks: StateFlow<List<TopPick>?> = _topPicks.asStateFlow()
    private val _topPicksLoading = MutableStateFlow(initialHomeSnapshot == null)
    val topPicksLoading: StateFlow<Boolean> = _topPicksLoading.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _searchFilter = MutableStateFlow(LocalSearchFilter.ALL)
    val searchFilter: StateFlow<LocalSearchFilter> = _searchFilter.asStateFlow()

    val searchHistory: StateFlow<List<SearchHistoryEntity>> = SearchHistory.recent

    fun setSearchFilter(filter: LocalSearchFilter) {
        _searchFilter.value = filter
    }

    /** Increments once per search submission/clear so the UI can reset its list. */
    private val _searchScrollReset = MutableStateFlow(0)
    val searchScrollReset: StateFlow<Int> = _searchScrollReset.asStateFlow()

    /** Every track in the Local Music library, read for on-device Search. */
    private val _librarySongs = MutableStateFlow<UiState<List<Song>>>(UiState.Loading)
    val librarySongs: StateFlow<UiState<List<Song>>> = _librarySongs.asStateFlow()

    private val _localYearsByKey = MutableStateFlow<Map<String, Int>>(emptyMap())
    val localYearsByKey: StateFlow<Map<String, Int>> = _localYearsByKey.asStateFlow()

    private val _localGenresByKey = MutableStateFlow<Map<String, String>>(emptyMap())
    val localGenresByKey: StateFlow<Map<String, String>> = _localGenresByKey.asStateFlow()

    private val _localPlayCountsByKey = MutableStateFlow<Map<String, Int>>(emptyMap())
    val localPlayCountsByKey: StateFlow<Map<String, Int>> = _localPlayCountsByKey.asStateFlow()

    private val _madeForYou = MutableStateFlow<List<MadeForYouEntry>>(initialHomeSnapshot?.madeForYou.orEmpty())
    val madeForYou: StateFlow<List<MadeForYouEntry>> = _madeForYou.asStateFlow()

    /**
     * Local search results matching [query]. Null while the query is blank.
     */
    val libraryResults: StateFlow<UiState<List<Song>>?> = combine(_librarySongs, _query) { state, query ->
        val term = query.trim()
        when {
            term.isEmpty() -> null
            state is UiState.Success -> UiState.Success(state.data.filter { it.matchesSearch(term) })
            else -> state
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val localSearchResults: StateFlow<UiState<LocalSearchResults>?> = combine(
        _librarySongs,
        OfflinePlaylists.playlists,
        _query,
        LocalIndexStore.indexRevision,
    ) { state, playlists, query, _ ->
        val term = query.trim()
        if (term.isEmpty()) return@combine null
        val lower = term.lowercase(java.util.Locale.ROOT)
        val matchingPlaylists = playlists
            .filter { it.title.lowercase(java.util.Locale.ROOT).contains(lower) }
            .map { pl ->
                val countLabel = getApplication<Application>().resources.getQuantityString(
                    R.plurals.song_count_plural,
                    pl.songs.size,
                    pl.songs.size,
                )
                LocalSearchGroup(
                    browseId = pl.browseId,
                    title = pl.title,
                    subtitle = countLabel,
                    thumbnailUrl = pl.songs.firstNotNullOfOrNull { it.thumbnailUrl },
                    type = BrowseType.PLAYLIST,
                )
            }
        when (state) {
            is UiState.Success -> {
                val songs = state.data
                val ftsKeys = runCatching { LocalIndexStore.searchFts(term) }
                    .getOrDefault(emptyList())
                    .mapTo(LinkedHashSet()) { it.trackKey }
                val matchingSongs = buildList {
                    val songByKey = songs.associateBy { it.localUri ?: it.videoId }
                    ftsKeys.forEach { key -> songByKey[key]?.let(::add) }
                    songs.forEach { song ->
                        val key = song.localUri ?: song.videoId
                        val genreMatches = LocalIndexStore.track(key)?.genre
                            ?.lowercase(java.util.Locale.ROOT)
                            ?.contains(lower) == true
                        if (song.matchesSearch(term) || genreMatches) {
                            add(song)
                        }
                    }
                }.distinctBy { it.localUri ?: it.videoId }

                val matchingAlbums = LocalGroups.albumsOf("local:all", songs)
                    .filter { it.matchesQuery(lower) }
                    .map { it.toSearchGroup(BrowseType.ALBUM) }
                val matchingArtists = LocalGroups.artistsOf("local:all", songs)
                    .filter { it.matchesQuery(lower) }
                    .map { it.toSearchGroup(BrowseType.ARTIST) }
                val matchingFolders = LocalGroups.foldersOf("local:all", songs)
                    .filter { g ->
                        g.matchesQuery(lower) ||
                            g.songs.firstOrNull()?.localPath?.lowercase(java.util.Locale.ROOT)?.contains(lower) == true
                    }
                    .map { it.toSearchGroup(BrowseType.OTHER) }

                UiState.Success(
                    LocalSearchResults(
                        songs = matchingSongs,
                        albums = matchingAlbums,
                        artists = matchingArtists,
                        playlists = matchingPlaylists,
                        folders = matchingFolders,
                    ),
                )
            }
            is UiState.Error -> {
                if (matchingPlaylists.isNotEmpty()) {
                    UiState.Success(LocalSearchResults(playlists = matchingPlaylists))
                } else {
                    state
                }
            }
            UiState.Loading -> UiState.Loading
        }
    }.flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Synced lyrics for whatever is playing; null while unknown or absent. */
    private val _lyrics = MutableStateFlow<List<LyricLine>?>(null)
    val lyrics: StateFlow<List<LyricLine>?> = _lyrics.asStateFlow()

    /** Which of the four databases [lyrics] came from, for the panel's credit. */
    private val _lyricsSource = MutableStateFlow<LyricsSource?>(null)
    val lyricsSource: StateFlow<LyricsSource?> = _lyricsSource.asStateFlow()

    /**
     * Whether the lookup for the current track has finished. [lyrics] alone
     * can't tell "still looking" apart from "looked, found nothing" — both
     * are null — and the player needs that distinction to show "Lyrics not
     * available" only once it actually means that.
     */
    private val _lyricsChecked = MutableStateFlow(false)
    val lyricsChecked: StateFlow<Boolean> = _lyricsChecked.asStateFlow()

    private val _hasImportedLyrics = MutableStateFlow(false)
    val hasImportedLyrics: StateFlow<Boolean> = _hasImportedLyrics.asStateFlow()

    private var lyricsJob: Job? = null
    private val manualLyricsJobs = mutableMapOf<LyricsSource, Job>()

    private val _lyricsProviderStates = MutableStateFlow(
        LyricsSource.entries.associateWith { LyricsProviderState.NOT_FETCHED },
    )
    val lyricsProviderStates: StateFlow<Map<LyricsSource, LyricsProviderState>> =
        _lyricsProviderStates.asStateFlow()

    /** Completed hits are retained for the playing track so choosing one is instant. */
    private val lyricsProviderResults = ConcurrentHashMap<LyricsSource, LyricsRepository.Result>()

    private data class LyricsRequest(
        val videoId: String,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val album: String?,
        val localUri: String?,
        val isrc: String?,
    )

    private var currentLyricsRequest: LyricsRequest? = null
    private var lyricsGeneration = 0L
    private var lyricsRetryNonce = 0L
    private var selectedLyricsSource: LyricsSource? = null

    /**
     * What the loaded lyrics are for. Both the track *and* the settings that
     * chose them, so switching a source on or off re-runs the lookup rather
     * than leaving the last answer sitting on a player that would now find a
     * different one.
     */
    private var lyricsFor: List<Any>? = null

    /**
     * Called as the playing track changes; cheap no-op when already loaded.
     *
     * Local embedded tags and sidecar `.lrc`/`.ttml` files (plus previously cached
     * online hits in [OnlineLyricsCache]) resolve first so offline playback
     * keeps lyrics instant. Enabled online providers only race when metadata is
     * valid, duration is known, and a higher-priority or better-synced match is
     * still possible.
     */
    fun loadLyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        localUri: String? = null,
        revision: Long = LocalIndexStore.lyricsRevision.value,
    ) {
        val sources = if (AppSettings.syncedLyrics.value) {
            AppSettings.lyricsSources.value
        } else {
            emptySet()
        }
        val order = AppSettings.lyricsSourceOrder.value
        val prioritizeSyllable = AppSettings.prioritizeSyllableSync.value
        val metadataSignature = "${title.trim()}\u0000${artist.trim()}\u0000${album?.trim().orEmpty()}\u0000${localUri.orEmpty()}"
        val key = lyricsLookupKey(
            videoId = videoId,
            sources = sources,
            order = order,
            prioritizeSyllableSync = prioritizeSyllable,
            durationReady = durationMs > 0L,
            metadataSignature = metadataSignature,
            retryNonce = lyricsRetryNonce,
        ) + revision
        if (lyricsFor == key) return
        if (localUri == null && durationMs <= 0L) return

        val sameTrack = currentLyricsRequest?.videoId == videoId
        lyricsFor = key
        lyricsGeneration += 1
        val generation = lyricsGeneration
        currentLyricsRequest = LyricsRequest(
            videoId = videoId,
            title = title,
            artist = artist,
            durationMs = durationMs,
            album = album,
            localUri = localUri,
            isrc = if (sameTrack) currentLyricsRequest?.isrc else null,
        )
        if (!sameTrack || selectedLyricsSource != LyricsSource.LOCAL_FILE) {
            selectedLyricsSource = null
        }
        manualLyricsJobs.values.forEach(Job::cancel)
        manualLyricsJobs.clear()
        lyricsProviderResults.clear()
        _lyricsProviderStates.value =
            LyricsSource.entries.associateWith { LyricsProviderState.NOT_FETCHED }
        _hasImportedLyrics.value = false
        _lyrics.value = null
        _lyricsSource.value = null
        lyricsJob?.cancel()
        if (sources.isEmpty()) {
            _lyricsChecked.value = true
            return
        }
        _lyricsChecked.value = false
        lyricsJob = viewModelScope.launch {
            val app = getApplication<Application>()
            val ordered = (order + LyricsSource.offered).distinct().filter { it in sources }

            val localOptions = if (localUri != null) {
                val trackKey = localUri.ifBlank { videoId }
                val localPathHint = LocalIndexStore.track(trackKey)?.localPath
                    ?: LocalIndexStore.track(videoId)?.localPath
                EmbeddedLyrics.resolveLocalOptions(app, localUri, localPathHint)
            } else {
                null
            }
            if (!isActive || generation != lyricsGeneration) return@launch

            val isrc = if (localUri != null) {
                withContext(Dispatchers.IO) {
                    EmbeddedLyrics.readIsrc(app, localUri)
                }
            } else {
                null
            }
            if (!isActive || generation != lyricsGeneration) return@launch
            if (isrc != null) {
                currentLyricsRequest = currentLyricsRequest?.copy(isrc = isrc)
            }

            _hasImportedLyrics.value = localOptions?.imported != null

            val cachedOnline = if (durationMs > 0L) {
                withContext(Dispatchers.IO) {
                    OnlineLyricsCache.cachedResults(app, title, artist, durationMs, LyricsSource.entries.toSet())
                }
            } else {
                emptyMap()
            }
            if (!isActive || generation != lyricsGeneration) return@launch

            _lyricsProviderStates.value = LyricsSource.entries.associateWith { source ->
                if (!OnlineLyricsCache.isOnlineSource(source)) {
                    val localHit = localOptions?.forSource(source)
                    if (localHit != null) {
                        lyricsProviderResults[source] = LyricsRepository.Result(source, localHit.lines)
                        LyricsProviderState.FOUND
                    } else {
                        LyricsProviderState.NOT_FOUND
                    }
                } else {
                    val cachedHit = cachedOnline[source]
                    if (cachedHit != null) {
                        lyricsProviderResults[source] = cachedHit
                        LyricsProviderState.FOUND
                    } else {
                        LyricsProviderState.NOT_FETCHED
                    }
                }
            }

            val picked = selectedLyricsSource?.let(lyricsProviderResults::get)
            val bestReady = picked ?: pickBestLyricsResult(
                ordered = ordered,
                prioritizeSyllableSync = prioritizeSyllable,
                hasImportedOverride = localOptions?.imported != null && LyricsSource.LOCAL_FILE in sources,
            )
            if (bestReady != null) {
                showLyricsResult(bestReady)
            }

            val hasImportedOverride = localOptions?.imported != null && LyricsSource.LOCAL_FILE in sources
            val canQueryOnline = durationMs > 0L && OnlineLyricsCache.canLookup(title, artist)
            val onlineTargets = if (!canQueryOnline || hasImportedOverride || picked != null) {
                emptyList()
            } else {
                sourcesThatCanBeat(
                    current = bestReady,
                    ordered = ordered,
                    prioritizeSyllableSync = prioritizeSyllable,
                ).filter {
                    OnlineLyricsCache.isOnlineSource(it) && !lyricsProviderResults.containsKey(it)
                }
            }

            if (onlineTargets.isEmpty()) {
                val waitingForDuration = durationMs <= 0L &&
                    bestReady == null &&
                    OnlineLyricsCache.canLookup(title, artist) &&
                    ordered.any(OnlineLyricsCache::isOnlineSource)
                if (!waitingForDuration) {
                    if (bestReady == null) {
                        _lyrics.value = null
                        _lyricsSource.value = null
                    }
                    _lyricsChecked.value = true
                }
                return@launch
            }

            val result = LyricsRepository.lyrics(
                videoId = videoId,
                title = title,
                artist = artist,
                durationMs = durationMs,
                album = album,
                sources = onlineTargets.toSet(),
                order = onlineTargets,
                prioritizeSyllableSync = prioritizeSyllable,
                isrc = isrc,
                onSourceStarted = { provider -> providerStarted(generation, provider) },
                onSourceResult = { provider, hit -> providerFinished(generation, provider, hit) },
                onSourceCancelled = { provider -> providerCancelled(generation, provider) },
                onSourceError = { provider -> providerFailed(generation, provider) },
            )
            if (!isActive || generation != lyricsGeneration) return@launch

            if (result != null && selectedLyricsSource == null) {
                lyricsProviderResults[result.source] = result
                val finalBest = pickBestLyricsResult(
                    ordered = ordered,
                    prioritizeSyllableSync = prioritizeSyllable,
                    hasImportedOverride = false,
                ) ?: result
                showLyricsResult(finalBest)
            } else if (selectedLyricsSource?.let(lyricsProviderResults::get) == null && bestReady == null) {
                _lyrics.value = null
                _lyricsSource.value = null
            }
            _lyricsChecked.value = true
        }
    }

    fun retryLyrics() {
        val request = currentLyricsRequest ?: return
        lyricsRetryNonce += 1
        lyricsFor = null
        loadLyrics(
            videoId = request.videoId,
            title = request.title,
            artist = request.artist,
            durationMs = request.durationMs,
            album = request.album,
            localUri = request.localUri,
            revision = LocalIndexStore.lyricsRevision.value,
        )
    }

    private fun pickBestLyricsResult(
        ordered: List<LyricsSource>,
        prioritizeSyllableSync: Boolean,
        hasImportedOverride: Boolean,
    ): LyricsRepository.Result? {
        if (hasImportedOverride) {
            lyricsProviderResults[LyricsSource.LOCAL_FILE]?.let { return it }
        }
        var lineSynced: LyricsRepository.Result? = null
        var plain: LyricsRepository.Result? = null
        for (source in ordered) {
            val found = lyricsProviderResults[source] ?: continue
            if (found.lines.any { it.isWordSynced }) return found
            if (found.lines.any { it.timeMs > 0L }) {
                if (!prioritizeSyllableSync) return found
                if (lineSynced == null) lineSynced = found
            } else if (plain == null) {
                plain = found
            }
        }
        return lineSynced ?: plain
    }

    private fun sourcesThatCanBeat(
        current: LyricsRepository.Result?,
        ordered: List<LyricsSource>,
        prioritizeSyllableSync: Boolean,
    ): List<LyricsSource> {
        if (current == null) return ordered
        val currentIdx = ordered.indexOf(current.source).takeIf { it >= 0 } ?: ordered.size
        val currentWord = current.lines.any { it.isWordSynced }
        val currentSynced = current.lines.any { it.timeMs > 0L }
        return when {
            currentWord -> ordered.take(currentIdx)
            !currentSynced -> ordered.filter { it != current.source }
            prioritizeSyllableSync -> ordered.filter { it != current.source }
            else -> ordered.take(currentIdx)
        }
    }

    fun importLyricsForTrack(trackKey: String, uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val resolver = app.contentResolver
            val parsed = runCatching {
                val bytes = resolver.openInputStream(uri)?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (total < MAX_LYRICS_IMPORT_BYTES) {
                        val n = input.read(buf, 0, minOf(buf.size, MAX_LYRICS_IMPORT_BYTES - total))
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        total += n
                    }
                    out.toByteArray()
                } ?: return@runCatching null
                val decoded = EmbeddedLyrics.decodeLyricsBytes(bytes) ?: return@runCatching null
                val lines = EmbeddedLyrics.linesOf(decoded)?.takeIf { it.isNotEmpty() }
                    ?: return@runCatching null
                val label = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() } else null
                } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Imported lyrics"
                val format = when {
                    label.endsWith(".ttml", ignoreCase = true) ||
                        decoded.trimStart().startsWith("<tt", ignoreCase = true) ||
                        decoded.trimStart().startsWith("<?xml", ignoreCase = true) -> "ttml"
                    lines.any { it.timeMs > 0L } -> "lrc"
                    else -> "txt"
                }
                Triple(format, decoded, label)
            }.getOrNull()
            withContext(Dispatchers.Main) {
                if (parsed == null) {
                    Toast.makeText(app, R.string.lyrics_import_failed, Toast.LENGTH_SHORT).show()
                    return@withContext
                }
                val (format, raw, label) = parsed
                selectedLyricsSource = LyricsSource.LOCAL_FILE
                lyricsFor = null
                LocalIndexStore.saveImportedLyrics(trackKey, format, raw, label)
                Toast.makeText(app, app.getString(R.string.lyrics_imported, label), Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun clearImportedLyricsForTrack(trackKey: String) {
        selectedLyricsSource = null
        lyricsFor = null
        LocalIndexStore.clearImportedLyrics(trackKey)
        Toast.makeText(getApplication(), R.string.lyrics_imported_removed, Toast.LENGTH_SHORT).show()
    }

    /**
     * Selects a provider from the player drawer. Completed hits are applied
     * from memory; misses are inert; only an untouched provider goes online.
     */
    fun selectLyricsProvider(source: LyricsSource) {
        val request = currentLyricsRequest ?: return
        when (_lyricsProviderStates.value[source]) {
            LyricsProviderState.FOUND -> {
                selectedLyricsSource = source
                lyricsProviderResults[source]?.let(::showLyricsResult)
            }
            LyricsProviderState.FETCHING -> {
                // Apply it as soon as the already-running automatic attempt completes.
                selectedLyricsSource = source
            }
            LyricsProviderState.NOT_FETCHED, LyricsProviderState.ERROR, null -> {
                if (!OnlineLyricsCache.isOnlineSource(source)) return
                selectedLyricsSource = source
                fetchLyricsProvider(request, lyricsGeneration, source)
            }
            LyricsProviderState.NOT_FOUND -> Unit
        }
    }

    private fun fetchLyricsProvider(
        request: LyricsRequest,
        generation: Long,
        source: LyricsSource,
    ) {
        if (!OnlineLyricsCache.isOnlineSource(source)) return
        if (!OnlineLyricsCache.canLookup(request.title, request.artist) || request.durationMs <= 0L) {
            if (selectedLyricsSource == source) selectedLyricsSource = null
            _lyricsProviderStates.update { it + (source to LyricsProviderState.NOT_FOUND) }
            return
        }
        if (manualLyricsJobs[source]?.isActive == true) return
        manualLyricsJobs[source] = viewModelScope.launch {
            LyricsRepository.lyrics(
                videoId = request.videoId,
                title = request.title,
                artist = request.artist,
                durationMs = request.durationMs,
                album = request.album,
                sources = setOf(source),
                order = listOf(source),
                prioritizeSyllableSync = false,
                isrc = request.isrc,
                onSourceStarted = { provider -> providerStarted(generation, provider) },
                onSourceResult = { provider, result ->
                    providerFinished(generation, provider, result)
                },
                onSourceCancelled = { provider -> providerCancelled(generation, provider) },
                onSourceError = { provider -> providerFailed(generation, provider) },
            )
        }
    }

    private fun providerStarted(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsProviderStates.update { it + (source to LyricsProviderState.FETCHING) }
    }

    private fun providerFinished(
        generation: Long,
        source: LyricsSource,
        result: LyricsRepository.Result?,
    ) {
        if (generation != lyricsGeneration) return
        if (result == null) {
            _lyricsProviderStates.update { it + (source to LyricsProviderState.NOT_FOUND) }
            if (selectedLyricsSource == source) selectedLyricsSource = null
            return
        }
        lyricsProviderResults[source] = result
        _lyricsProviderStates.update { it + (source to LyricsProviderState.FOUND) }
        val request = currentLyricsRequest
        if (request != null && OnlineLyricsCache.isOnlineSource(result.source)) {
            viewModelScope.launch(Dispatchers.IO) {
                OnlineLyricsCache.put(
                    context = getApplication(),
                    title = request.title,
                    artist = request.artist,
                    durationMs = request.durationMs,
                    result = result,
                )
            }
        }
        if (selectedLyricsSource == source) showLyricsResult(result)
    }

    private fun providerFailed(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsProviderStates.update { it + (source to LyricsProviderState.ERROR) }
        if (selectedLyricsSource == source) selectedLyricsSource = null
    }

    private fun providerCancelled(generation: Long, source: LyricsSource) {
        if (generation != lyricsGeneration) return
        _lyricsProviderStates.update { states ->
            if (states[source] == LyricsProviderState.FETCHING) {
                states + (source to LyricsProviderState.NOT_FETCHED)
            } else {
                states
            }
        }
        // A tap may have selected a provider while the priority race was still
        // using it. If that race then cancels the loser, honour the tap with a
        // dedicated request instead of leaving the row stuck at "Fetching".
        if (selectedLyricsSource == source) {
            currentLyricsRequest?.let { fetchLyricsProvider(it, generation, source) }
        }
    }

    private fun showLyricsResult(result: LyricsRepository.Result) {
        _lyrics.value = result.lines
        _lyricsSource.value = result.source
        _lyricsChecked.value = true
    }

    private val _history = MutableStateFlow<UiState<List<Song>>>(UiState.Error(app.getString(R.string.history_empty)))
    val history: StateFlow<UiState<List<Song>>> = _history.asStateFlow()

    private val _library = MutableStateFlow<UiState<LibraryPage>>(
        UiState.Success(LibraryPage(emptyList(), emptyList(), emptyList())),
    )
    val library: StateFlow<UiState<LibraryPage>> = _library.asStateFlow()

    /**
     * Album / artist / playlist pages, as a stack — opening an artist from an
     * album page and pressing back returns to the album, not to search.
     */
    private val _detailStack = MutableStateFlow<List<DetailPage>>(emptyList())
    val detailStack: StateFlow<List<DetailPage>> = _detailStack.asStateFlow()

    /**
     * The app's back stack: the routes pushed over the tabs, interleaved with
     * [detailStack]. Held here so it survives a configuration change along
     * with the release pages it is ordered against.
     */
    val navigator = AppNavigator(
        detailDepth = { _detailStack.value.size },
        popDetail = ::closeDetail,
        clearDetails = ::clearDetail,
    )

    /** UI-side continuation fetches that can be handed to the playback service. */
    private val fillInJobs = mutableMapOf<String, Job>()

    private val _releaseLibrary = MutableStateFlow<Map<String, LibraryState>>(emptyMap())

    /**
     * Library state of releases that are only a card on some page — the artist
     * page's top release — keyed by browse id. They have no page of their own on
     * the stack to carry it, so it is read off the release and kept here.
     */
    val releaseLibrary: StateFlow<Map<String, LibraryState>> = _releaseLibrary.asStateFlow()

    /** Offline mode: release library state is disabled. */
    fun loadReleaseLibrary(browseId: String) = Unit

    /** Offline mode: saving online releases is disabled. */
    fun toggleReleaseLibrary(browseId: String) = Unit

    val likeStatuses: StateFlow<Map<String, LikeStatus>> =
        MutableStateFlow<Map<String, LikeStatus>>(emptyMap()).asStateFlow()

    fun likeStatusOf(videoId: String): LikeStatus =
        likeStatuses.value[videoId] ?: LikeStatus.INDIFFERENT

    /** Online ratings are disabled in offline mode; local files use [OfflinePlaylists]. */
    fun setLike(videoId: String, status: LikeStatus) = Unit

    fun toggleLike(videoId: String) = Unit

    fun toggleDislike(videoId: String): LikeStatus? = null

    fun toggleLibrary(browseId: String) = Unit

    fun toggleSubscription(browseId: String) = Unit

    private val _songMenu = MutableStateFlow<SongMenu?>(null)
    val songMenu: StateFlow<SongMenu?> = _songMenu.asStateFlow()

    fun loadSongMenu(videoId: String?) {
        _songMenu.value = null
    }

    private val _playlists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    val playlists: StateFlow<List<UserPlaylist>> = _playlists.asStateFlow()

    private val _playlistsLoading = MutableStateFlow(false)
    val playlistsLoading: StateFlow<Boolean> = _playlistsLoading.asStateFlow()

    fun loadPlaylists() = Unit

    fun addToPlaylists(
        playlists: List<UserPlaylist>,
        song: Song,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit = { _, _, _ -> },
    ) = Unit

    fun addSongsToPlaylists(
        playlists: List<UserPlaylist>,
        songs: List<Song>,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit = { _, _, _ -> },
    ) {
        if (songs.isEmpty()) onResult(0, 0, 0) else onResult(0, 0, songs.size)
    }

    fun createPlaylist(title: String, privacy: PlaylistPrivacy, song: Song? = null) {
        val name = title.trim().ifBlank { text(R.string.new_playlist) }
        OfflinePlaylists.create(name, listOfNotNull(song))
    }

    fun createPlaylist(
        title: String,
        privacy: PlaylistPrivacy,
        songs: List<Song>,
        onResult: (added: Int, alreadyThere: Int, failed: Int) -> Unit,
    ) {
        val name = title.trim().ifBlank { text(R.string.new_playlist) }
        val created = OfflinePlaylists.create(name, songs)
        onResult(created.songs.size, 0, 0)
    }

    fun createPlaylistWithVideoIds(
        title: String,
        privacy: PlaylistPrivacy,
        videoIds: List<String>,
        songs: List<Song> = emptyList(),
        /** [savedLocally] is true when the playlist went to this device. */
        onResult: ((browseId: String?, title: String, savedLocally: Boolean) -> Unit)? = null,
    ) {
        val name = title.trim().ifBlank { text(R.string.new_playlist) }
        val local = OfflinePlaylists.create(name, songs)
        onResult?.invoke(local.browseId, local.title, true)
    }

    fun removeFromPlaylist(browseId: String, song: Song) {
        if (OfflinePlaylists.isOfflinePlaylist(browseId)) {
            OfflinePlaylists.remove(browseId, song)
            reloadLocalDetail(browseId)
        }
    }

    fun addSuggestedSong(browseId: String, song: Song) = Unit

    fun renamePlaylist(playlist: UserPlaylist, title: String) {
        val browseId = playlist.browseId.let {
            if (OfflinePlaylists.isOfflinePlaylist(it)) it else OfflinePlaylists.PREFIX + playlist.playlistId
        }
        OfflinePlaylists.rename(browseId, title)
        retitleDetail(browseId, title.trim())
    }

    fun loadPlaylistEntries(playlist: UserPlaylist, onResult: (Result<List<Song>>) -> Unit) {
        val browseId = if (OfflinePlaylists.isOfflinePlaylist(playlist.browseId)) {
            playlist.browseId
        } else {
            OfflinePlaylists.PREFIX + playlist.playlistId
        }
        val local = OfflinePlaylists.get(browseId)
        if (local != null) {
            onResult(Result.success(local.songs))
        } else {
            onResult(Result.failure(IllegalStateException(text(R.string.no_tracks_here))))
        }
    }

    fun reorderPlaylist(
        playlist: UserPlaylist,
        original: List<Song>,
        reordered: List<Song>,
        onResult: (Boolean) -> Unit = {},
    ) {
        val browseId = if (OfflinePlaylists.isOfflinePlaylist(playlist.browseId)) {
            playlist.browseId
        } else {
            OfflinePlaylists.PREFIX + playlist.playlistId
        }
        val saved = OfflinePlaylists.reorder(browseId, reordered)
        if (saved) reloadLocalDetail(browseId)
        onResult(saved)
    }

    fun deletePlaylist(playlist: UserPlaylist) {
        val browseId = if (OfflinePlaylists.isOfflinePlaylist(playlist.browseId)) {
            playlist.browseId
        } else {
            OfflinePlaylists.PREFIX + playlist.playlistId
        }
        OfflinePlaylists.delete(browseId)
    }

    fun editablePlaylist(browseId: String?): UserPlaylist? {
        val local = OfflinePlaylists.get(browseId)?.takeUnless { it.isLiked } ?: return null
        return UserPlaylist(
            playlistId = local.browseId,
            title = local.title,
            subtitle = "",
            thumbnailUrl = local.songs.firstNotNullOfOrNull { it.thumbnailUrl },
        )
    }

    private val _playlistOwned = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val playlistOwned: StateFlow<Map<String, Boolean>> = _playlistOwned.asStateFlow()

    fun resolvePlaylistOwnership(browseId: String?) = Unit

    fun onLibraryShown() = Unit

    init {
        loadHome()
        viewModelScope.launch {
            OfflinePlaylists.playlists.collect { list ->
                val res = getApplication<Application>().resources
                val items = list.map { playlist ->
                    val countLabel = res.getQuantityString(
                        R.plurals.song_count_plural,
                        playlist.songs.size,
                        playlist.songs.size,
                    )
                    ShelfItem(
                        title = playlist.title,
                        subtitle = countLabel,
                        thumbnailUrl = if (playlist.isLiked) {
                            null
                        } else {
                            playlist.songs.firstNotNullOfOrNull { it.thumbnailUrl }
                        },
                        videoId = null,
                        browseId = playlist.browseId,
                    )
                }
                _library.value = UiState.Success(
                    LibraryPage(
                        likedSongs = list.firstOrNull { it.isLiked }?.songs.orEmpty(),
                        librarySongs = emptyList(),
                        shelves = listOf(HomeShelf(title = PLAYLISTS_SHELF, items = items)),
                    ),
                )
            }
        }
        viewModelScope.launch {
            OfflinePlaylists.playlists.drop(1).collect { playlists ->
                if (playlists != lastBuiltHomePlaylists) {
                    loadHome(showRefresh = false)
                }
            }
        }
        viewModelScope.launch {
            BoundedContextRequests.snapshot.collect { snapshot ->
                snapshot?.let(::applyBoundedContextSnapshot)
            }
        }
        viewModelScope.launch {
            AppSettings.filterNonMusicAudio.drop(1).collect {
                if (_detailStack.value.any { page -> page.browseId == "local:all" }) {
                    reloadLocalDetail("local:all")
                }
            }
        }
        viewModelScope.launch {
            combine(
                _librarySongs,
                OfflinePlaylists.playlists,
                LocalIndexStore.indexRevision,
                ListeningStats.changeVersion,
                LocalProfileStore.profile,
            ) { songsState, playlists, _, _, profile ->
                CatalogInputs(songsState, playlists, profile.name)
            }.collect { inputs ->
                if (inputs.songsState !is UiState.Loading) {
                    refreshLocalCatalogMetadata(inputs.songsState, inputs.playlists, inputs.ownerName)
                }
            }
        }
    }

    private data class CatalogInputs(
        val songsState: UiState<List<Song>>,
        val playlists: List<OfflinePlaylist>,
        val ownerName: String,
    )

    private suspend fun refreshLocalCatalogMetadata(
        songsState: UiState<List<Song>>,
        playlists: List<OfflinePlaylist>,
        ownerName: String,
    ) {
        val songs = (songsState as? UiState.Success)?.data.orEmpty()
        withContext(Dispatchers.IO) {
            val years = LocalIndexStore.allYearsByKey()
            val genres = LocalIndexStore.allGenresByKey()
            val stats = ListeningStats.recentTrackStats(limit = 500)
            val plays = HashMap<String, Int>(stats.size * 2)
            stats.forEach { stat ->
                if (stat.plays > 0) {
                    plays[stat.trackKey] = stat.plays
                }
            }
            val likedKeys = OfflinePlaylists.liked.value
            val cachedHome = lastBuiltHome.takeIf {
                songs == lastBuiltHomeSongs &&
                    playlists == lastBuiltHomePlaylists &&
                    likedKeys == lastBuiltHomeLikedKeys
            }
            val res = getApplication<Application>().resources
            val catalog = LocalMadeForYou.buildCatalog(
                librarySongs = songs,
                playlists = playlists,
                likedKeys = likedKeys,
                ownerName = ownerName,
                replayAllTimeTitle = res.getString(R.string.replay_all_time),
                replayYearTitle = { year -> res.getString(R.string.replay_year_title, year) },
                replaySubtitle = res.getString(R.string.melodrift_replay),
                yourStationTitle = res.getString(R.string.personal_station_title),
                discoveryTitle = res.getString(R.string.discovery_station_title),
                listenAgainTitle = res.getString(R.string.shelf_listen_again),
                forgottenFavoritesTitle = res.getString(R.string.shelf_forgotten_favorites),
                updatedTodayLabel = res.getString(R.string.updated_today),
                homeOverride = cachedHome,
            )
            if (_localYearsByKey.value != years) _localYearsByKey.value = years
            if (_localGenresByKey.value != genres) _localGenresByKey.value = genres
            if (_localPlayCountsByKey.value != plays) _localPlayCountsByKey.value = plays
            if (_madeForYou.value != catalog) _madeForYou.value = catalog
            lastBuiltHome?.let { builtHome ->
                persistHomeSnapshot(
                    content = builtHome,
                    madeForYou = catalog,
                    shelfSongs = lastBuiltHomeSongs,
                )
            }
        }
    }

    private var topPickQueues: Map<String, List<Song>> =
        initialHomeSnapshot?.content?.topPickQueues.orEmpty()
    private var snapshotSongsByKey: Map<String, Song> =
        initialHomeSnapshot?.songsByKey.orEmpty()
    private var lastHomeRefreshMs: Long = 0L
    private var homeLoadJob: Job? = null

    @Volatile
    private var lastBuiltHome: LocalHomeContent? = null

    @Volatile
    private var lastBuiltHomeSongs: List<Song> = emptyList()

    @Volatile
    private var lastBuiltPlayedStats: List<LocalPlayedTrack> = emptyList()

    @Volatile
    private var lastBuiltHomePlaylists: List<OfflinePlaylist> = emptyList()

    @Volatile
    private var lastBuiltHomeLikedKeys: Set<String> = emptySet()

    @Volatile
    private var lastBuiltGenreCount: Int = -1

    @Volatile
    private var lastBuiltBpmCount: Int = -1

    @Volatile
    private var lastBuiltHour: Int = -1

    fun songsForTopPick(pick: TopPick): List<Song> =
        topPickQueues[LocalHomeFeed.pickKey(pick)].orEmpty()

    fun resolveSong(song: Song): Song {
        val key = song.localUri ?: song.videoId
        val fromLibrary = (_librarySongs.value as? UiState.Success)?.data?.firstOrNull {
            (it.localUri ?: it.videoId) == key || it.videoId == song.videoId
        }
        val cached = fromLibrary
            ?: LocalIndexStore.resolveSong(key)
            ?: LocalIndexStore.resolveSong(song.videoId)
            ?: snapshotSongsByKey[key]
            ?: snapshotSongsByKey[song.videoId]
            ?: return song
        return cached.copy(
            playbackSource = song.playbackSource ?: cached.playbackSource,
            playbackSourceType = song.playbackSourceType ?: cached.playbackSourceType,
            playbackSourceId = song.playbackSourceId ?: cached.playbackSourceId,
            radioName = song.radioName ?: cached.radioName,
        )
    }

    fun onHomeShown() {
        if (homeLoadJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (now - lastHomeRefreshMs >= 1_500L) {
            loadHome(showRefresh = false)
        }
    }

    enum class Feed { HOME, LIBRARY }

    private val _refreshing = MutableStateFlow(emptySet<Feed>())
    val refreshing: StateFlow<Set<Feed>> = _refreshing.asStateFlow()

    fun refresh(feed: Feed) {
        when (feed) {
            Feed.HOME -> loadHome(showRefresh = true)
            Feed.LIBRARY -> {
                _refreshing.update { it + Feed.LIBRARY }
                viewModelScope.launch {
                    try {
                        val context = getApplication<Application>()
                        if (LocalMediaRepository.hasStoragePermission(context)) {
                            val songs = runCatching { LocalMediaRepository.getLocalMusic(context, forceRefresh = true) }.getOrNull()
                            if (songs != null) {
                                _librarySongs.value = if (songs.isEmpty()) {
                                    UiState.Error(text(R.string.no_local_audio_found))
                                } else {
                                    UiState.Success(songs)
                                }
                            }
                        }
                    } finally {
                        _refreshing.update { it - Feed.LIBRARY }
                    }
                }
            }
        }
    }

    /** Tapping a tab should leave any pushed page behind. */
    fun clearDetail() {
        if (_detailStack.value.isNotEmpty()) _detailStack.value = emptyList()
        navigator.onDetailStackShrunk(0)
    }

    fun loadHome(showRefresh: Boolean = false) {
        if (!showRefresh && homeLoadJob?.isActive == true) return
        if (showRefresh) {
            homeLoadJob?.cancel()
            _refreshing.update { it + Feed.HOME }
        }
        homeLoadJob = viewModelScope.launch {
            try {
                val context = getApplication<Application>()
                if (!LocalMediaRepository.hasStoragePermission(context)) {
                    _librarySongs.value = UiState.Error(text(R.string.storage_required_read))
                    lastBuiltHome = null
                    lastBuiltHomeSongs = emptyList()
                    topPickQueues = emptyMap()
                    snapshotSongsByKey = emptyMap()
                    _home.value = UiState.Success(emptyList())
                    _topPicks.value = emptyList()
                    _topPicksLoading.value = false
                    if (_madeForYou.value.isNotEmpty()) _madeForYou.value = emptyList()
                    HomeSnapshotStore.clear()
                    lastHomeRefreshMs = System.currentTimeMillis()
                    return@launch
                }

                val isColdInitialLoad = lastBuiltHome == null
                var hasCachedHomeUi = initialHomeSnapshot != null
                // Warm pass: show cached Room songs and Home shelves immediately before MediaStore scan.
                if (!showRefresh && isColdInitialLoad) {
                    val cachedSongs = withContext(Dispatchers.IO) { LocalIndexStore.awaitCachedSongs() }
                    if (cachedSongs.isNotEmpty()) {
                        hasCachedHomeUi = true
                        publishHomeContent(cachedSongs)
                        if (_librarySongs.value is UiState.Loading) {
                            _librarySongs.value = UiState.Success(cachedSongs)
                        }
                    }
                }

                // Defer cold MediaStore Binder IPC + incremental Room diff until first-frame paint,
                // queue restoration, and initial visible thumbnail decodes settle.
                if (!showRefresh && isColdInitialLoad && hasCachedHomeUi) {
                    delay(MEDIASTORE_COLD_SCAN_DEFER_MS)
                }

                // Fresh scan pass (single-flight coalesced + incremental Room diff sync).
                val freshSongs = runCatching {
                    LocalMediaRepository.getLocalMusic(context, forceRefresh = showRefresh)
                }.getOrDefault(emptyList())

                if (freshSongs.isEmpty()) {
                    HomeSnapshotStore.clear()
                    snapshotSongsByKey = emptyMap()
                } else {
                    publishHomeContent(freshSongs, forceRebuild = showRefresh)
                }
                val nextLibState = when {
                    !LocalMediaRepository.hasStoragePermission(context) ->
                        UiState.Error(text(R.string.storage_required_read))
                    freshSongs.isEmpty() ->
                        UiState.Error(text(R.string.no_local_audio_found))
                    else -> UiState.Success(freshSongs)
                }
                if (_librarySongs.value != nextLibState) {
                    _librarySongs.value = nextLibState
                }
                if (freshSongs.isEmpty()) {
                    publishHomeContent(emptyList(), forceRebuild = showRefresh)
                }
                lastHomeRefreshMs = System.currentTimeMillis()
            } finally {
                if (showRefresh) _refreshing.update { it - Feed.HOME }
            }
        }
    }

    private suspend fun publishHomeContent(songs: List<Song>, forceRebuild: Boolean = false) {
        val playedStats = withContext(Dispatchers.IO) { ListeningStats.recentTrackStats(120) }
        val playlists = OfflinePlaylists.playlists.value
        val likedKeys = OfflinePlaylists.liked.value
        val genresByKey = LocalIndexStore.allGenresByKey()
        val bpmByKey = LocalIndexStore.allBpmByKey()
        val hourOfDay = java.time.LocalTime.now().hour

        if (!forceRebuild &&
            lastBuiltHome != null &&
            songs == lastBuiltHomeSongs &&
            playedStats == lastBuiltPlayedStats &&
            playlists == lastBuiltHomePlaylists &&
            likedKeys == lastBuiltHomeLikedKeys &&
            genresByKey.size == lastBuiltGenreCount &&
            bpmByKey.size == lastBuiltBpmCount &&
            hourOfDay == lastBuiltHour
        ) {
            return
        }

        val content = withContext(Dispatchers.Default) {
            LocalHomeFeed.build(
                songs = songs,
                playedStats = playedStats,
                playlists = playlists,
                likedKeys = likedKeys,
                genresByKey = genresByKey,
                bpmByKey = bpmByKey,
                hourOfDay = hourOfDay,
            )
        }
        lastBuiltHome = content
        lastBuiltHomeSongs = songs
        lastBuiltPlayedStats = playedStats
        lastBuiltHomePlaylists = playlists
        lastBuiltHomeLikedKeys = likedKeys
        lastBuiltGenreCount = genresByKey.size
        lastBuiltBpmCount = bpmByKey.size
        lastBuiltHour = hourOfDay
        topPickQueues = content.topPickQueues
        val nextHomeState = UiState.Success(content.shelves)
        if (_home.value != nextHomeState) {
            _home.value = nextHomeState
        }
        if (_topPicks.value != content.topPicks) {
            _topPicks.value = content.topPicks
        }
        if (_topPicksLoading.value) {
            _topPicksLoading.value = false
        }
        persistHomeSnapshot(
            content = content,
            madeForYou = _madeForYou.value,
            shelfSongs = songs,
        )
    }

    private fun persistHomeSnapshot(
        content: LocalHomeContent,
        madeForYou: List<MadeForYouEntry>,
        shelfSongs: List<Song>,
    ) {
        HomeSnapshotStore.save(
            filterNonMusic = AppSettings.filterNonMusicAudio.value,
            treeUri = AppSettings.localMusicFolderUri.value,
            localeTag = currentSnapshotLocaleTag(),
            content = content,
            madeForYou = madeForYou,
            shelfSongs = shelfSongs,
        )
    }

    private fun currentSnapshotLocaleTag(): String =
        (AppCompatDelegate.getApplicationLocales().takeUnless { it.isEmpty }?.get(0)
            ?: java.util.Locale.getDefault()).toLanguageTag()

    fun refreshTopPicksIfStale() = onHomeShown()

    fun loadMoreHome() = Unit

    fun loadLibrary() = Unit

    fun loadHistory() {
        viewModelScope.launch {
            val stats = withContext(Dispatchers.IO) { ListeningStats.recentTrackStats(100) }
            val libraryByKey = (_librarySongs.value as? UiState.Success)?.data
                ?.associateBy { it.localUri ?: it.videoId }
                .orEmpty()
            val songs = stats.map { stat ->
                libraryByKey[stat.trackKey]
                    ?: LocalIndexStore.resolveSong(stat.trackKey)
                    ?: Song(
                        videoId = stat.trackKey,
                        title = stat.title,
                        artist = stat.artist,
                        thumbnailUrl = null,
                        localUri = stat.trackKey.takeIf { it.startsWith("content://") || it.startsWith("file://") },
                    )
            }
            _history.value = UiState.Success(songs)
        }
    }

    fun removeFromHistory(token: String, onSuccess: () -> Unit = {}, onFailure: (Throwable) -> Unit = {}) {
        onFailure(IllegalStateException("offline"))
    }

    fun searchFor(term: String) {
        _query.value = term
        _searchScrollReset.value += 1
        loadLibrarySongs()
    }

    fun onQueryChange(newValue: String) {
        _query.value = newValue
        if (newValue.isBlank()) {
            _searchScrollReset.value += 1
        }
    }

    fun submitSearch() {
        val trimmed = _query.value.trim()
        if (trimmed.isEmpty()) return
        SearchHistory.record(
            SearchHistoryEntity(
                id = "q:$trimmed",
                title = trimmed,
                subtitle = "",
                artworkUrl = null,
                entityType = EntityType.TRACK,
            ),
        )
        loadLibrarySongs()
    }

    fun recordSearchSong(song: Song) {
        SearchHistory.record(
            SearchHistoryEntity(
                id = song.localUri ?: song.videoId,
                title = song.title,
                subtitle = song.artist,
                artworkUrl = song.thumbnailUrl,
                entityType = EntityType.TRACK,
            ),
        )
    }

    fun recordSearchGroup(group: LocalSearchGroup) {
        val type = when (group.type) {
            BrowseType.ALBUM -> EntityType.ALBUM
            BrowseType.ARTIST -> EntityType.ARTIST
            BrowseType.PLAYLIST -> EntityType.PLAYLIST
            BrowseType.OTHER -> EntityType.OTHER
        }
        SearchHistory.record(
            SearchHistoryEntity(
                id = group.browseId,
                title = group.title,
                subtitle = group.subtitle,
                artworkUrl = group.thumbnailUrl,
                entityType = type,
            ),
        )
    }

    fun removeSearchHistory(id: String) = SearchHistory.remove(id)

    fun clearSearchHistory() = SearchHistory.clear()

    suspend fun resolvePlayFromSearch(query: String): Pair<List<Song>, String>? {
        val context = getApplication<Application>()
        val songs = (_librarySongs.value as? UiState.Success)?.data
            ?: withContext(Dispatchers.IO) {
                if (LocalMediaRepository.hasStoragePermission(context)) {
                    runCatching { LocalMediaRepository.getLocalMusic(context) }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return if (songs.isNotEmpty()) songs.shuffled() to text(R.string.local_music) else null
        }
        val lower = trimmed.lowercase(java.util.Locale.ROOT)
        OfflinePlaylists.playlists.value
            .firstOrNull { it.songs.isNotEmpty() && it.title.lowercase(java.util.Locale.ROOT).contains(lower) }
            ?.let { return it.songs to it.title }
        if (songs.isEmpty()) return null
        val songMatches = songs.filter { it.matchesSearch(trimmed) }
        val exactSong = songMatches.firstOrNull { it.title.equals(trimmed, ignoreCase = true) }
        if (exactSong != null) {
            return (listOf(exactSong) + songMatches.filterNot { it == exactSong }) to text(R.string.local_music)
        }
        LocalGroups.artistsOf("local:all", songs)
            .firstOrNull { it.title.lowercase(java.util.Locale.ROOT).contains(lower) }
            ?.let { return it.songs to it.title }
        LocalGroups.albumsOf("local:all", songs)
            .firstOrNull { it.title.lowercase(java.util.Locale.ROOT).contains(lower) }
            ?.let { return it.songs to it.title }
        if (songMatches.isNotEmpty()) {
            return songMatches to text(R.string.local_music)
        }
        return null
    }

    private fun LocalGroup.matchesQuery(lowerQuery: String): Boolean =
        title.lowercase(java.util.Locale.ROOT).contains(lowerQuery) ||
            subtitle.lowercase(java.util.Locale.ROOT).contains(lowerQuery)

    private fun LocalGroup.toSearchGroup(groupType: BrowseType): LocalSearchGroup =
        LocalSearchGroup(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnailUrl,
            type = groupType,
        )

    /**
     * Reads the Local Music folder for on-device Search. Re-read so newly
     * added files or newly granted storage permissions appear immediately.
     */
    fun loadLibrarySongs() {
        viewModelScope.launch {
            val context = getApplication<Application>()
            _librarySongs.value = if (!LocalMediaRepository.hasStoragePermission(context)) {
                UiState.Error(text(R.string.storage_required_read))
            } else {
                runCatching { LocalMediaRepository.getLocalMusic(context) }.fold(
                    onSuccess = { songs ->
                        if (songs.isEmpty()) UiState.Error(text(R.string.no_local_audio_found))
                        else UiState.Success(songs)
                    },
                    onFailure = { UiState.Error(text(R.string.no_local_audio_found)) },
                )
            }
        }
    }

    companion object {
        private const val MAX_LYRICS_IMPORT_BYTES = 2 * 1024 * 1024
        private const val MEDIASTORE_COLD_SCAN_DEFER_MS = 450L

        fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType = when {
            browseId.startsWith(LocalGroups.PREFIX) -> LocalGroups.typeOf(browseId) ?: fallback
            browseId.startsWith(OfflinePlaylists.PREFIX) -> BrowseType.PLAYLIST
            browseId.startsWith(LocalMadeForYou.PREFIX) -> BrowseType.PLAYLIST
            browseId.startsWith("UC") -> BrowseType.ARTIST
            browseId.startsWith("MPREb") || browseId.startsWith("VLOLAK") || browseId.startsWith("OLAK") -> BrowseType.ALBUM
            browseId.startsWith("VL") || browseId.startsWith("PL") -> BrowseType.PLAYLIST
            else -> fallback
        }
    }

    fun openDetail(
        browseId: String,
        title: String,
        subtitle: String = "",
        thumbnailUrl: String? = null,
        type: BrowseType = BrowseType.OTHER,
        initialSongs: List<Song> = emptyList(),
    ) {
        val resolved = browseTypeOf(browseId, type)
        if (initialSongs.isNotEmpty()) {
            if (_detailStack.value.lastOrNull()?.browseId == browseId) return
            val resolvedArt = if (LocalGroups.isArtist(browseId)) {
                LocalArtistPictureStore.resolveArtwork(title, initialSongs) ?: thumbnailUrl
            } else {
                thumbnailUrl ?: initialSongs.firstNotNullOfOrNull { it.thumbnailUrl }
            }
            _detailStack.value += DetailPage(
                browseId = browseId,
                title = title,
                subtitle = subtitle,
                thumbnailUrl = resolvedArt,
                songs = UiState.Success(initialSongs),
                type = resolved,
            )
            return
        }
        if (_detailStack.value.lastOrNull()?.let {
                it.browseId == browseId && it.songs is UiState.Loading
            } == true
        ) return
        _detailStack.value += DetailPage(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            thumbnailUrl = thumbnailUrl,
            songs = UiState.Loading,
            type = resolved,
        )
        viewModelScope.launch {
            var artwork: String? = null
            var name: String? = null
            var credit: String? = null
            OfflinePlaylists.get(browseId)?.let { name = it.title }
            val local = localPageState(browseId)
            if (local is UiState.Success) {
                if (LocalMadeForYou.isMadeForYouMix(browseId)) {
                    val mix = _madeForYou.value.firstOrNull { it.browseId == browseId }
                    if (name == null) name = mix?.title
                    if (credit == null) credit = mix?.subtitle?.ifBlank { null }
                    if (thumbnailUrl == null) artwork = mix?.firstArtworkUrl
                } else {
                    val group = LocalGroups.groupOf(browseId, local.data, LocalIndexStore.allGenresByKey())
                    if (name == null && group != null && group.title.isNotBlank()) name = group.title
                    if (thumbnailUrl == null) {
                        artwork = if (LocalGroups.isArtist(browseId)) {
                            LocalArtistPictureStore.resolveArtwork(
                                artistName = name ?: title,
                                songs = local.data,
                            )
                        } else {
                            group?.thumbnailUrl
                        }
                    }
                    if (subtitle.isBlank()) credit = group?.subtitle?.ifBlank { null }
                }
            }
            val state = local ?: UiState.Error(text(R.string.no_tracks_here))
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == browseId && it.songs is UiState.Loading) {
                    it.copy(
                        songs = state,
                        thumbnailUrl = artwork ?: it.thumbnailUrl,
                        title = name ?: it.title,
                        subtitle = credit ?: it.subtitle,
                    )
                } else {
                    it
                }
            }
        }
    }

    /**
     * Pushes one album, playlist or artist out of a device folder as a page of
     * its own, with the rows the folder already had in hand — so it opens on
     * its tracks rather than on a skeleton while the folder is read again.
     * [reloadLocalDetail] keeps it current from there, like any `local:` page.
     */
    fun openLocalGroup(group: LocalGroup) {
        if (_detailStack.value.lastOrNull()?.browseId == group.browseId) return
        val resolvedArt = if (LocalGroups.isArtist(group.browseId)) {
            LocalArtistPictureStore.resolveArtwork(group.title, group.songs) ?: group.thumbnailUrl
        } else {
            group.thumbnailUrl
        }
        _detailStack.value += DetailPage(
            browseId = group.browseId,
            title = group.title,
            subtitle = group.subtitle,
            thumbnailUrl = resolvedArt,
            songs = if (group.songs.isEmpty()) UiState.Error(text(R.string.no_tracks_here)) else UiState.Success(group.songs),
            type = group.type,
        )
    }

    fun openMadeForYouMix(entry: MadeForYouEntry) {
        if (_detailStack.value.lastOrNull()?.browseId == entry.browseId) return
        _detailStack.value += DetailPage(
            browseId = entry.browseId,
            title = entry.title,
            subtitle = entry.subtitle,
            thumbnailUrl = entry.firstArtworkUrl,
            songs = if (entry.songs.isEmpty()) UiState.Error(text(R.string.no_tracks_here)) else UiState.Success(entry.songs),
            type = BrowseType.PLAYLIST,
        )
    }

    /**
     * Opens the full [DetailPage] for a Home Top Pick card — Album for [TopPickKind.LATEST_RELEASE],
     * Artist for [TopPickKind.FEATURED_ARTIST], and Playlist for personalized stations/mixes.
     */
    fun openTopPickDetail(
        pick: TopPick,
        cardTitle: String,
        updatedTodaySubtitle: String,
        fallbackPlay: ((List<Song>) -> Unit)? = null,
    ) {
        val browseId = pick.browseId
        val queueSongs = songsForTopPick(pick)
        if (browseId == null) {
            fallbackPlay?.invoke(queueSongs)
            return
        }
        if (pick.kind == dev.heyshaquib.melodrift.data.model.TopPickKind.LATEST_RELEASE) {
            openDetail(
                browseId = browseId,
                title = pick.title.ifBlank { cardTitle },
                subtitle = pick.subtitle,
                thumbnailUrl = pick.images.firstOrNull(),
                type = BrowseType.ALBUM,
            )
            return
        }
        if (pick.kind == dev.heyshaquib.melodrift.data.model.TopPickKind.FEATURED_ARTIST) {
            openDetail(
                browseId = browseId,
                title = pick.title.ifBlank { cardTitle },
                subtitle = pick.subtitle,
                thumbnailUrl = pick.images.firstOrNull(),
                type = BrowseType.ARTIST,
                initialSongs = queueSongs,
            )
            return
        }
        val cachedMix = _madeForYou.value.firstOrNull { it.browseId == browseId }
        val resolvedSongs = queueSongs.ifEmpty { cachedMix?.songs.orEmpty() }
        openDetail(
            browseId = browseId,
            title = cardTitle,
            subtitle = cachedMix?.subtitle?.ifBlank { null } ?: updatedTodaySubtitle,
            thumbnailUrl = pick.images.firstOrNull()
                ?: cachedMix?.firstArtworkUrl
                ?: resolvedSongs.firstNotNullOfOrNull { it.thumbnailUrl },
            type = BrowseType.PLAYLIST,
            initialSongs = resolvedSongs,
        )
    }

    fun setCustomArtistPicture(artistName: String, uri: Uri) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val result = runCatching {
                val png = LocalArtistPictureStore.loadAndNormalizeUri(ctx, uri)
                LocalArtistPictureStore.setCustomPicture(artistName, png)
            }
            result.onSuccess { file ->
                val fileUri = "file://${file.absolutePath}"
                val targetId = LocalGroups.artistPageId("local:all", artistName)
                _detailStack.value = _detailStack.value.map { page ->
                    if (page.browseId.equals(targetId, ignoreCase = true) ||
                        (LocalGroups.isArtist(page.browseId) && page.title.equals(artistName, ignoreCase = true))
                    ) {
                        page.copy(thumbnailUrl = fileUri)
                    } else {
                        page
                    }
                }
            }.onFailure {
                Toast.makeText(ctx, text(R.string.artist_picture_failed), Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun removeCustomArtistPicture(artistName: String) {
        viewModelScope.launch {
            LocalArtistPictureStore.removeCustomPicture(artistName)
            val fallbackSongs = (_librarySongs.value as? UiState.Success)?.data.orEmpty()
            val targetId = LocalGroups.artistPageId("local:all", artistName)
            val fallbackArt = LocalGroups.songsOf(targetId, fallbackSongs)
                .firstNotNullOfOrNull { it.thumbnailUrl }
            _detailStack.value = _detailStack.value.map { page ->
                if (page.browseId.equals(targetId, ignoreCase = true) ||
                    (LocalGroups.isArtist(page.browseId) && page.title.equals(artistName, ignoreCase = true))
                ) {
                    page.copy(thumbnailUrl = fallbackArt)
                } else {
                    page
                }
            }
        }
    }

    /** Renames an open page in place — a device playlist, whose title is the store's. */
    fun retitleDetail(browseId: String, title: String) {
        if (title.isBlank()) return
        _detailStack.value = _detailStack.value.map { if (it.browseId == browseId) it.copy(title = title) else it }
    }

    fun reloadLocalDetail(browseId: String) {
        viewModelScope.launch {
            val state = localPageState(browseId) ?: return@launch
            _detailStack.value = _detailStack.value.map {
                if (it.browseId == browseId) {
                    it.copy(songs = state)
                } else it
            }
        }
    }

    private suspend fun localPageState(browseId: String): UiState<List<Song>>? {
        val context = getApplication<Application>()
        fun nonEmpty(songs: List<Song>, empty: () -> String): UiState<List<Song>> =
            if (songs.isEmpty()) UiState.Error(empty()) else UiState.Success(songs)

        if (OfflinePlaylists.isOfflinePlaylist(browseId)) {
            val playlist = OfflinePlaylists.get(browseId) ?: return UiState.Error(text(R.string.no_tracks_here))
            return nonEmpty(LocalMediaRepository.present(context, playlist.songs)) {
                text(if (playlist.isLiked) R.string.offline_liked_empty else R.string.offline_playlist_empty)
            }
        }
        if (LocalMadeForYou.isMadeForYouMix(browseId)) {
            val cached = _madeForYou.value.firstOrNull { it.browseId == browseId }
            if (cached != null) {
                return nonEmpty(cached.songs) { text(R.string.no_tracks_here) }
            }
            val songs = (_librarySongs.value as? UiState.Success)?.data
                ?: withContext(Dispatchers.IO) {
                    if (LocalMediaRepository.hasStoragePermission(context)) {
                        runCatching { LocalMediaRepository.getLocalMusic(context) }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                }
            val resolved = LocalMadeForYou.resolveMix(
                browseId = browseId,
                librarySongs = songs,
                playlists = OfflinePlaylists.playlists.value,
                likedKeys = OfflinePlaylists.liked.value,
                ownerName = LocalProfileStore.profile.value.name,
            )
            return nonEmpty(resolved?.songs.orEmpty()) { text(R.string.no_tracks_here) }
        }
        LocalGroups.folderOf(browseId)?.let { folderId ->
            return when (val folder = localPageState(folderId)) {
                is UiState.Success -> nonEmpty(
                    LocalGroups.songsOf(browseId, folder.data, LocalIndexStore.allGenresByKey()),
                ) { text(R.string.no_tracks_here) }
                null -> UiState.Error(text(R.string.no_tracks_here))
                else -> folder
            }
        }
        return when {
            browseId == "local:all" -> if (!LocalMediaRepository.hasStoragePermission(context)) {
                UiState.Error(text(R.string.storage_required_read))
            } else {
                nonEmpty(LocalMediaRepository.getLocalMusic(context)) { text(R.string.no_local_audio_found) }
            }
            else -> null
        }
    }

    /**
     * Applies the service-owned canonical context to its matching open page.
     */
    private fun applyBoundedContextSnapshot(snapshot: BoundedContextRequests.Snapshot) {
        val browseId = snapshot.request.source.id ?: return
        val stack = _detailStack.value
        val index = stack.indexOfLast { it.browseId == browseId }
        if (index < 0) return
        val page = stack[index]
        if (page.type != BrowseType.ALBUM && page.type != BrowseType.PLAYLIST) return
        val existing = (page.songs as? UiState.Success)?.data ?: return
        val known = existing.mapTo(HashSet()) { it.contextEntryKey() }
        val added = snapshot.songs
            .filter { known.add(it.contextEntryKey()) }
            .withArtwork(page.thumbnailUrl)
        val continuation = if (snapshot.songs.size >= existing.size) snapshot.continuationToken else page.continuation
        if (added.isEmpty() && page.continuation == continuation) return
        _detailStack.value = stack.toMutableList().also {
            it[index] = page.copy(
                songs = UiState.Success(existing + added),
                continuation = continuation,
            )
        }
    }

    fun takePlaybackContext(browseId: String): DetailPage? {
        val stack = _detailStack.value
        val index = stack.indexOfLast { it.browseId == browseId }
        if (index < 0) return null
        val mirrored = BoundedContextRequests.snapshot.value
            ?.takeIf { it.request.source.id == browseId }
        if (mirrored != null) {
            applyBoundedContextSnapshot(mirrored)
            return _detailStack.value.getOrNull(index)
        }
        return stack[index]
    }

    private fun List<Song>.withArtwork(fallback: String?): List<Song> {
        if (fallback == null) return this
        return map { if (it.thumbnailUrl == null) it.copy(thumbnailUrl = fallback) else it }
    }

    fun browseTypeOf(browseId: String, fallback: BrowseType = BrowseType.OTHER): BrowseType =
        Companion.browseTypeOf(browseId, fallback)

    fun collectSongs(
        browseId: String,
        artworkFallback: String? = null,
        onResult: (Result<List<Song>>) -> Unit,
    ) {
        viewModelScope.launch {
            val result = when (val local = localPageState(browseId)) {
                is UiState.Success -> Result.success(local.data)
                is UiState.Error -> Result.failure(IllegalStateException(local.message))
                UiState.Loading -> Result.failure(IllegalStateException(text(R.string.no_tracks_here)))
                null -> Result.failure(IllegalStateException(text(R.string.no_tracks_here)))
            }
            onResult(result.map { it.withArtwork(artworkFallback) })
        }
    }

    /** Pops one page; returns false when there was nothing to pop. */
    fun closeDetail(): Boolean {
        val stack = _detailStack.value
        if (stack.isEmpty()) return false
        _detailStack.value = stack.dropLast(1)
        navigator.onDetailStackShrunk(_detailStack.value.size)
        return true
    }

    private fun text(id: Int): String = getApplication<Application>().getString(id)
}

/**
 * What one lyrics lookup for the playing track was made under. The order and
 * the syllable preference pick a different answer from the same providers, so
 * a change in either is a new lookup, as switching a source on or off is.
 */

internal fun lyricsLookupKey(
    videoId: String,
    sources: Set<LyricsSource>,
    order: List<LyricsSource>,
    prioritizeSyllableSync: Boolean,
    durationReady: Boolean = true,
    metadataSignature: String = "",
    retryNonce: Long = 0L,
): List<Any> = listOf(
    videoId,
    sources,
    order,
    prioritizeSyllableSync,
    durationReady,
    metadataSignature,
    retryNonce,
)
