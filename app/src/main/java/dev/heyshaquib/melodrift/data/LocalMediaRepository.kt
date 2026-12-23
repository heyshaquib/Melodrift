package dev.heyshaquib.melodrift.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import dev.heyshaquib.melodrift.data.DebugLog as Log
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import dev.heyshaquib.melodrift.data.localdb.MetadataFingerprint
import dev.heyshaquib.melodrift.data.localdb.TrackEntity
import dev.heyshaquib.melodrift.data.model.ArtistRef
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.settings.AppSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

object LocalMediaRepository {

    private const val TAG = "Melodrift"
    private const val MIN_LOCAL_MUSIC_DURATION_MS = 30_000L

    // `mp4` only ever reaches this list as an audio row — MediaStore files a
    // video .mp4 under Video, not Audio — so it is the audio-only MP4s Dolby
    // and Apple music downloads come as (AC-4, E-AC-3, ALAC). `dsf`/`dff` are
    // DSD, which DsdExtractor plays.
    private val localMusicExtensions = setOf(
        "mp3", "m4a", "mp4", "flac", "ogg", "opus", "aac", "webm", "dsf", "dff",
    )

    private val nonMusicPathSegments = listOf(
        "/alarms/",
        "/notifications/",
        "/ringtones/",
        "/podcasts/",
        "/audiobooks/",
        "/recordings/",
        "/voice recorder/",
        "/sound_recorder/",
        "/call_rec/",
        "/whatsapp voice notes/",
    )

    /** Check if storage/audio permission is granted to query device local music. */
    fun hasStoragePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Retrieves all songs in the `Music/Melodrift` directory, combining app downloads
     * with any local audio files present in that folder.
     *
     * The download record is the better source for a title and a credit — it
     * holds what the catalogue row said, not what a scanner guessed off a
     * filename — but it only started carrying the album at all recently, and
     * an album page's rows never name their own release. So whatever the media
     * scanner read off each file is collected alongside and used to fill the
     * gaps, which is what keeps the Albums tab from being empty for everything
     * downloaded before that field existed.
     */
    /** Downloads removed in offline-only mode. */
    suspend fun getDownloadedSongs(@Suppress("UNUSED_PARAMETER") context: Context): List<Song> = emptyList()

    /**
     * The parts of a scanner row worth reading back — everything else about a
     * download is better known from the record that made it.
     */
    private class ScannedTags(
        val albumName: String?,
        val artworkUrl: String?,
        val dateAddedSeconds: Long?,
        val dateModifiedSeconds: Long?,
    )

    /** What MediaStore writes into a column it has nothing for. */
    private fun String?.cleanTag(): String? =
        takeUnless { it.isNullOrBlank() || it == "<unknown>" }

    /**
     * A way for a build to look beyond MediaStore — the Android TV app reads USB
     * drives MediaStore does not index. Handed what MediaStore found (nothing,
     * without the storage permission) and returns the list to use. Null on the
     * phone, where MediaStore is the whole story.
     */
    @Volatile
    var extraLocalMusic: (suspend (Context, List<Song>) -> List<Song>)? = null

    private data class ScanKey(
        val permitted: Boolean,
        val filterNonMusic: Boolean,
        val treeUri: String,
    )

    private data class CachedScan(
        val key: ScanKey,
        val songs: List<Song>,
        val completedAtMs: Long,
    )

    private const val RECENT_SCAN_TTL_MS = 2_000L
    private val scanMutex = Mutex()
    private var inFlightKey: ScanKey? = null
    private var inFlightDeferred: CompletableDeferred<List<Song>>? = null

    @Volatile
    private var recentScan: CachedScan? = null

    /**
     * Queries MediaStore for all audio files available on the device, coalescing
     * overlapping scans and skipping redundant scans within [RECENT_SCAN_TTL_MS].
     */
    suspend fun getLocalMusic(
        context: Context,
        forceRefresh: Boolean = false,
    ): List<Song> {
        val permitted = hasStoragePermission(context)
        val filterNonMusic = AppSettings.filterNonMusicAudio.value
        val treeUri = AppSettings.localMusicFolderUri.value
        val key = ScanKey(permitted = permitted, filterNonMusic = filterNonMusic, treeUri = treeUri)

        if (!forceRefresh && extraLocalMusic == null) {
            val cached = recentScan
            if (cached != null &&
                cached.key == key &&
                System.currentTimeMillis() - cached.completedAtMs <= RECENT_SCAN_TTL_MS
            ) {
                return cached.songs
            }
        }

        val existing: CompletableDeferred<List<Song>>? = scanMutex.withLock {
            if (!forceRefresh && inFlightKey == key) {
                inFlightDeferred
            } else {
                null
            }
        }
        if (existing != null) return existing.await()

        val mine = CompletableDeferred<List<Song>>()
        scanMutex.withLock {
            inFlightKey = key
            inFlightDeferred = mine
        }
        return try {
            val result = scanLocalMusicUncached(context, permitted, filterNonMusic, treeUri)
            if (extraLocalMusic == null) {
                recentScan = CachedScan(key = key, songs = result, completedAtMs = System.currentTimeMillis())
            }
            mine.complete(result)
            result
        } catch (t: Throwable) {
            mine.completeExceptionally(t)
            throw t
        } finally {
            scanMutex.withLock {
                if (inFlightDeferred === mine) {
                    inFlightDeferred = null
                    inFlightKey = null
                }
            }
        }
    }

    private suspend fun scanLocalMusicUncached(
        context: Context,
        permitted: Boolean,
        filterNonMusic: Boolean,
        treeUri: String,
    ): List<Song> = withContext(Dispatchers.IO) {
        if (!permitted) {
            return@withContext extraLocalMusic?.invoke(context, emptyList()) ?: emptyList()
        }

        val songs = mutableListOf<Song>()
        val indexedEntities = mutableListOf<TrackEntity>()
        val scanTimestampMs = System.currentTimeMillis()
        // This scan runs over every audio file on the device, which includes
        // whatever this app has downloaded into Music/Melodrift alongside
        // everything else — but by content URI, the only thing MediaStore
        // offers here, that download is indistinguishable from a file the
        // user copied on by hand. Reversing [Downloads.saved] hands a
        // downloaded track its real YouTube id back, which is what lets
        // PlaybackTracker recognise it as a video worth registering a play
        // for — a content URI fails its id check on purpose, since most rows
        // here really are just local files with nothing to sync.
        val videoIdByUri = emptyMap<String, String>()

        val selection = if (filterNonMusic) {
            buildString {
                append("${MediaStore.Audio.Media.IS_MUSIC} != 0")
                // A duration of 0 or NULL is the scanner failing to read one,
                // not a short clip — fragmented MP4 (how ALAC downloads often
                // come) reads as 0, high-rate DSD as NULL — so it is let
                // through to the extension and path checks rather than
                // dropped as too short.
                append(
                    " AND (${MediaStore.Audio.Media.DURATION} >= ?" +
                        " OR ${MediaStore.Audio.Media.DURATION} <= 0" +
                        " OR ${MediaStore.Audio.Media.DURATION} IS NULL)",
                )
                append(" AND ${MediaStore.Audio.Media.IS_ALARM} = 0")
                append(" AND ${MediaStore.Audio.Media.IS_NOTIFICATION} = 0")
                append(" AND ${MediaStore.Audio.Media.IS_RINGTONE} = 0")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    append(" AND ${MediaStore.Audio.Media.IS_PODCAST} = 0")
                }
            }
        } else {
            "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        }
        val selectionArgs = if (filterNonMusic) {
            arrayOf(MIN_LOCAL_MUSIC_DURATION_MS.toString())
        } else {
            null
        }
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        runCatching {
            val cursor = context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                audioProjection(),
                selection,
                selectionArgs,
                sortOrder,
            )
            if (cursor != null) {
                try {
                    val columns = AudioColumns(cursor)
                    val chosen = if (treeUri.isBlank()) null else selectedFolder(treeUri)
                    while (cursor.moveToNext()) {
                        val displayName = cursor.getString(columns.displayName).orEmpty()
                        val durationMs = cursor.getLong(columns.duration)
                        val path = cursor.getString(columns.data)

                        if (filterNonMusic && !isEligibleLocalMusic(durationMs, displayName, path)) continue
                        if (treeUri.isNotBlank() && !isInFolder(path, chosen)) continue

                        val (song, entity) = columns.songAndEntity(cursor, videoIdByUri, scanTimestampMs)
                        songs.add(song)
                        indexedEntities.add(entity)
                    }
                } finally {
                    cursor.close()
                }
            }
        }.onFailure { Log.w(TAG, "Failed scanning device local music: ${it.message}") }

        if (LocalIndexStore.isInitialized()) {
            LocalIndexStore.syncMediaStoreScan(indexedEntities)
        }

        extraLocalMusic?.invoke(context, songs) ?: songs
    }

    private fun audioProjection(): Array<String> = buildList {
        add(MediaStore.Audio.Media._ID)
        add(MediaStore.Audio.Media.DISPLAY_NAME)
        add(MediaStore.Audio.Media.TITLE)
        add(MediaStore.Audio.Media.ARTIST)
        add(MediaStore.Audio.Media.ALBUM)
        add(MediaStore.Audio.Media.DURATION)
        add(MediaStore.Audio.Media.DATA)
        add(MediaStore.Audio.Media.DATE_ADDED)
        add(MediaStore.Audio.Media.DATE_MODIFIED)
        add(MediaStore.Audio.Media.TRACK)
        add(MediaStore.Audio.Media.SIZE)
        add(MediaStore.Audio.Media.MIME_TYPE)
        add(MediaStore.Audio.Media.YEAR)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            add(MediaStore.Audio.Media.GENRE)
            add(MediaStore.Audio.Media.BITRATE)
        }
    }.toTypedArray()

    /**
     * Where [audioProjection]'s columns landed in one cursor, looked up once
     * rather than per row — and the one reading of a row into a [Song], so a
     * file opened from a file manager comes out exactly as the same file does
     * in Local Music. That sameness is what lets a like or a playlist entry
     * made from either be found from the other.
     */
    private class AudioColumns(cursor: Cursor) {
        val id = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val displayName = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
        val title = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artist = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val album = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
        val duration = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val data = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
        val dateAdded = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
        val dateModified = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
        val track = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
        val size = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
        val mimeType = cursor.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
        val year = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
        val genre = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.GENRE) else -1
        val bitrate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE) else -1

        fun song(cursor: Cursor, videoIdByUri: Map<String, String>): Song =
            songAndEntity(cursor, videoIdByUri, System.currentTimeMillis()).first

        fun songAndEntity(
            cursor: Cursor,
            videoIdByUri: Map<String, String>,
            scanTimestampMs: Long,
        ): Pair<Song, TrackEntity> {
            val rowId = cursor.getLong(id)
            val name = cursor.getString(displayName).orEmpty()
            val durationMs = cursor.getLong(duration)
            val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, rowId).toString()
            val songTitle = cursor.getString(title).cleanTag()?.removeAudioExtension()
                ?: name.substringBeforeLast('.').takeIf { it.isNotBlank() }
                ?: "Track $rowId"
            val artistRaw = cursor.getString(artist).cleanTag() ?: "Unknown Artist"
            val albumName = cursor.getString(album).cleanTag()
            val localPath = cursor.getString(data)
            val dateAddedSecs = cursor.getLong(dateAdded)
            val dateModifiedSecs = cursor.getLong(dateModified)
            val trackNumber = if (track >= 0 && !cursor.isNull(track)) {
                trackNumberFromMediaStore(cursor.getInt(track))
            } else {
                null
            }
            val fileSize = if (size >= 0 && !cursor.isNull(size)) cursor.getLong(size).takeIf { it > 0L } else null
            val mime = if (mimeType >= 0 && !cursor.isNull(mimeType)) cursor.getString(mimeType).cleanTag() else null
            val yearVal = if (year >= 0 && !cursor.isNull(year)) cursor.getInt(year).takeIf { it > 0 } else null
            val genreVal = if (genre >= 0 && !cursor.isNull(genre)) cursor.getString(genre).cleanTag() else null
            val bitrateVal = if (bitrate >= 0 && !cursor.isNull(bitrate)) cursor.getInt(bitrate).takeIf { it > 0 } else null

            val artistRefs = LocalGroups.artistRefs(artistRaw)
            val primaryArtistId = artistRefs.firstOrNull()?.browseId
            val albumBrowseId = albumName?.let { LocalGroups.albumPageId("local:all", it) }
            val thumb = trackArtworkUrl(contentUri)
            val durText = durationMs.takeIf { it > 0 }?.let { formatDuration(it) }

            val song = Song(
                videoId = videoIdByUri[contentUri] ?: contentUri,
                title = songTitle,
                artist = artistRaw,
                thumbnailUrl = thumb,
                durationText = durText,
                artistId = primaryArtistId,
                artists = artistRefs,
                albumId = albumBrowseId,
                albumName = albumName,
                localUri = contentUri,
                localPath = localPath,
                localDateAddedSeconds = dateAddedSecs,
                localDateModifiedSeconds = dateModifiedSecs,
                trackNumber = trackNumber,
            )
            val entity = TrackEntity(
                trackKey = contentUri,
                mediaStoreId = rowId,
                localUri = contentUri,
                localPath = localPath,
                displayName = name.takeIf { it.isNotBlank() },
                fileSizeBytes = fileSize,
                title = songTitle,
                artist = artistRaw,
                albumName = albumName,
                genre = genreVal,
                durationMs = durationMs,
                durationText = durText,
                trackNumber = trackNumber,
                year = yearVal,
                mimeType = mime,
                bitrateBps = bitrateVal,
                sampleRateHz = null,
                channelCount = null,
                dateAddedSeconds = dateAddedSecs,
                dateModifiedSeconds = dateModifiedSecs,
                thumbnailUrl = thumb,
                metadataHash = MetadataFingerprint.computeHash(
                    title = songTitle,
                    artist = artistRaw,
                    albumName = albumName,
                    durationMs = durationMs,
                    fileSizeBytes = fileSize,
                ),
                lastSeenScanMs = scanTimestampMs,
                present = true,
            )
            return song to entity
        }
    }

    /**
     * The cover for one track, not its album. MediaStore files every untagged
     * song under an album named after its folder ("Music", "Download"), so
     * `audio/albumart/<albumId>` handed every one of them the first file's
     * picture. `audio/media/<id>/albumart` reads the art embedded in that very
     * file, falling back to a cover image in its folder as the album URI did.
     * Plain string work, so the unit tests' stub Uri never gets in the way.
     */
    internal fun trackArtworkUrl(contentUri: String): String = "$contentUri/albumart"

    /**
     * Which of [songs] still have a file behind them, in their order — for an
     * offline playlist, whose record outlives a file deleted from under it.
     *
     * One MediaStore query for every row it indexes, by id, rather than a
     * listing of the whole device; a `file://` row is asked of the disk. Rows
     * this can't check — another provider's, or every row while the storage
     * permission is missing — are kept: hiding a track because it couldn't be
     * looked at would empty a playlist over a permission prompt.
     */
    suspend fun present(context: Context, songs: List<Song>): List<Song> = withContext(Dispatchers.IO) {
        val mediaIds = songs.mapNotNull { it.localUri?.mediaStoreAudioId() }
        val existing = HashSet<Long>()
        val canAsk = mediaIds.isNotEmpty() && runCatching {
            mediaIds.distinct().chunked(500).forEach { chunk ->
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Audio.Media._ID),
                    "${MediaStore.Audio.Media._ID} IN (${chunk.joinToString(",")})",
                    null,
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) existing += cursor.getLong(0)
                }
            }
        }.isSuccess
        // MediaStore only answers for files this app may see. Without the
        // permission its silence is not an answer, except for this app's own
        // downloads, which it always sees.
        val trustMissing = canAsk && hasStoragePermission(context)
        songs.filter { song ->
            val uri = song.localUri ?: return@filter false
            val id = uri.mediaStoreAudioId()
            when {
                id != null -> id in existing || !trustMissing
                uri.startsWith("file://") -> uri.toUri().path?.let { File(it).exists() } != false
                else -> true
            }
        }
    }

    /** The row id of a `content://media/…/audio/media/<id>` uri, else null. */
    private fun String.mediaStoreAudioId(): Long? {
        if (!startsWith("content://media/")) return null
        val uri = toUri()
        val segments = uri.pathSegments
        if (segments.size < 2 || segments[segments.size - 2] != "media" || "audio" !in segments) return null
        return segments.last().toLongOrNull()
    }

    /**
     * A file another app handed over to be played — "Open with" from a file
     * manager, a tap on an attachment.
     *
     * Read as Local Music would read it whenever MediaStore indexes it, so a
     * heart or a playlist entry made from here is the same entry the Local
     * Music folder shows; otherwise off the file's own tags, under the name
     * the sending app gave it.
     */
    suspend fun songFromUri(context: Context, uri: Uri): Song = withContext(Dispatchers.IO) {
        mediaStoreRow(context, uri)?.let { return@withContext it }
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Audio"
        buildSongFromUri(context, uri.toString(), name)
    }

    /** The MediaStore row behind [uri], when there is one this app may read. */
    private fun mediaStoreRow(context: Context, uri: Uri): Song? = runCatching {
        val resolver = context.contentResolver
        val (target, selection, args) = when {
            uri.scheme == "file" -> {
                val path = uri.path ?: return@runCatching null
                Triple(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "${MediaStore.Audio.Media.DATA} = ?", arrayOf(path))
            }
            uri.authority == MediaStore.AUTHORITY -> Triple(uri, null, null)
            // A documents-provider uri (most file managers) names the same
            // file MediaStore does under another id; API 29 can translate.
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && DocumentsContract.isDocumentUri(context, uri) ->
                Triple(MediaStore.getMediaUri(context, uri) ?: return@runCatching null, null, null)
            else -> return@runCatching null
        }
        val cursor = resolver.query(target, audioProjection(), selection, args, null)
            ?: return@runCatching null
        try {
            if (!cursor.moveToFirst()) return@runCatching null
            val videoIdByUri = emptyMap<String, String>()
            AudioColumns(cursor).song(cursor, videoIdByUri)
        } finally {
            cursor.close()
        }
    }.getOrNull()

    /** Human-readable path for the folder setting without exposing provider internals. */
    fun selectedFolderLabel(treeUri: String): String? = selectedFolder(treeUri)?.label

    internal fun isInSelectedFolder(path: String?, treeUri: String): Boolean {
        if (treeUri.isBlank()) return true
        return isInFolder(path, selectedFolder(treeUri))
    }

    private fun isInFolder(path: String?, folder: SelectedFolder?): Boolean {
        if (folder == null) return false
        val candidate = path?.normalizedPath() ?: return false
        return candidate == folder.absolutePath || candidate.startsWith("${folder.absolutePath}/")
    }

    private data class SelectedFolder(val absolutePath: String, val label: String)

    private fun selectedFolder(treeUri: String): SelectedFolder? = runCatching {
        val documentId = DocumentsContract.getTreeDocumentId(treeUri.toUri())
        if (documentId.startsWith("raw:")) {
            val path = documentId.removePrefix("raw:").normalizedPath()
            return@runCatching SelectedFolder(path, path.substringAfterLast('/'))
        }
        val volume = documentId.substringBefore(':')
        val relative = documentId.substringAfter(':', "").trim('/')
        val volumeRoot = if (volume.equals("primary", ignoreCase = true)) {
            "/storage/emulated/0"
        } else {
            "/storage/$volume"
        }
        SelectedFolder(
            absolutePath = listOf(volumeRoot, relative).filter { it.isNotBlank() }.joinToString("/").normalizedPath(),
            label = relative.ifBlank { volume },
        )
    }.getOrNull()

    private fun String.normalizedPath(): String =
        replace('\\', '/').trimEnd('/').lowercase(Locale.ROOT)

    /**
     * MediaStore's `IS_MUSIC` flag is advisory and often includes notification
     * sounds, voice notes and recorder output. Keep this second gate independent
     * of scanner metadata so the same bad rows stay out across Android vendors.
     */
    internal fun isEligibleLocalMusic(durationMs: Long, displayName: String, path: String?): Boolean {
        if (durationMs in 1 until MIN_LOCAL_MUSIC_DURATION_MS) return false

        val fileName = path?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: displayName
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (extension !in localMusicExtensions) return false

        val normalizedPath = path
            ?.replace('\\', '/')
            ?.lowercase(Locale.ROOT)
            ?: return true
        return nonMusicPathSegments.none(normalizedPath::contains)
    }

    private fun String.removeAudioExtension(): String {
        val extension = substringAfterLast('.', "").lowercase(Locale.ROOT)
        return if (extension in localMusicExtensions || extension == "wav") {
            substringBeforeLast('.').ifBlank { this }
        } else {
            this
        }
    }

    private fun isAudioFileName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.endsWith(".mp3") || lower.endsWith(".m4a") ||
            lower.endsWith(".flac") || lower.endsWith(".wav") ||
            lower.endsWith(".ogg") || lower.endsWith(".opus") ||
            lower.endsWith(".aac") || lower.endsWith(".webm") ||
            lower.endsWith(".3gp")
    }

    /**
     * A song built from a file in the downloads folder the app has no record of
     * — one copied in by hand, or left behind by an install whose record is
     * gone. The file's own tags are the only thing there is to go on; [scanned]
     * fills in what the retriever couldn't read, since the media scanner and
     * `MediaMetadataRetriever` do not agree on every container.
     */
    private fun buildSongFromUri(
        context: Context,
        uriStr: String,
        fileName: String,
        scanned: ScannedTags? = null,
    ): Song {
        var title = fileName.substringBeforeLast(".")
        var artist = "Unknown Artist"
        var albumName: String? = null
        var durationText: String? = null
        var trackNumber: Int? = null
        var embeddedArt: String? = null

        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uriStr.toUri())
                val metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                val metaArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                val metaAlbum = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                val metaDur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                val metaTrack = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)

                if (metaTitle.cleanTag() != null) title = metaTitle.cleanTag()!!
                if (metaArtist.cleanTag() != null) artist = metaArtist.cleanTag()!!
                albumName = metaAlbum.cleanTag()
                if (metaDur != null && metaDur > 0) durationText = formatDuration(metaDur)
                trackNumber = trackNumberFromTag(metaTrack)
                // The cover is in the file; nothing else will say so for a file
                // MediaStore doesn't index. Media3 reads it for the notification,
                // and only this makes the player show it too (#1352).
                if (scanned?.artworkUrl == null) {
                    embeddedArt = cachedEmbeddedArt(File(context.cacheDir, EMBEDDED_ART_DIR), uriStr, retriever.embeddedPicture)
                }
            } finally {
                retriever.release()
            }
        }

        val artistRefs = LocalGroups.artistRefs(artist)
        val effectiveAlbum = albumName ?: scanned?.albumName
        return Song(
            videoId = uriStr,
            title = title,
            artist = artist,
            thumbnailUrl = scanned?.artworkUrl ?: embeddedArt,
            durationText = durationText,
            artistId = artistRefs.firstOrNull()?.browseId,
            artists = artistRefs,
            albumId = effectiveAlbum?.let { LocalGroups.albumPageId("local:all", it) },
            albumName = effectiveAlbum,
            localUri = uriStr,
            localDateAddedSeconds = scanned?.dateAddedSeconds,
            localDateModifiedSeconds = scanned?.dateModifiedSeconds,
            trackNumber = trackNumber,
        )
    }

    /**
     * MediaStore packs the disc into the same int (`disc * 1000 + track`), so
     * 1003 is disc 1 track 3 rather than track 1003. Unpacks it; null when the
     * scanner wrote nothing usable.
     */
    internal fun trackNumberFromMediaStore(raw: Int?): Int? {
        if (raw == null || raw <= 0) return null
        val track = if (raw >= 1000) raw % 1000 else raw
        return track.takeIf { it in 1..999 }
    }

    /**
     * [picture] kept as a file under [dir], one per source [key], for Coil to
     * load like any other cover. Null when there is no picture, or it can't be
     * written. Written once: the same file opened again reuses it.
     *
     * ponytail: lives in the cache, so Android may clear it; a like or playlist
     * entry saved from here then shows no cover until the file is opened again.
     */
    internal fun cachedEmbeddedArt(dir: File, key: String, picture: ByteArray?): String? {
        if (picture == null || picture.isEmpty()) return null
        return runCatching {
            dir.mkdirs()
            val file = File(dir, "${key.hashCode().toUInt()}-${picture.size}.img")
            if (!file.exists()) file.writeBytes(picture)
            "file://${file.absolutePath}"
        }.getOrNull()
    }

    private const val EMBEDDED_ART_DIR = "embedded_art"

    /**
     * `CD_TRACK_NUMBER` arrives as `"3"` or `"3/12"`. Takes the head; null when
     * it isn't a number.
     */
    internal fun trackNumberFromTag(raw: String?): Int? {
        val head = raw?.substringBefore('/')?.trim() ?: return null
        return head.toIntOrNull()?.takeIf { it in 1..999 }
    }

    private fun formatDuration(ms: Long): String {
        val totalSecs = ms / 1000
        val minutes = totalSecs / 60
        val secs = totalSecs % 60
        return String.format(Locale.ROOT, "%d:%02d", minutes, secs)
    }
}
