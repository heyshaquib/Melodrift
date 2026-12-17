package dev.heyshaquib.melodrift.data.stats

import android.content.Context
import android.net.Uri
import dev.heyshaquib.melodrift.BuildConfig
import dev.heyshaquib.melodrift.data.OfflinePlaylist
import dev.heyshaquib.melodrift.data.OfflinePlaylists
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import dev.heyshaquib.melodrift.data.localdb.TrackAnalysisEntity
import dev.heyshaquib.melodrift.data.localdb.TrackLyricsEntity
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.profile.LocalProfileStore
import dev.heyshaquib.melodrift.data.scrobbling.ScrobbleRetry
import dev.heyshaquib.melodrift.data.settings.AppSettings
import dev.heyshaquib.melodrift.data.settings.SearchHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64

/**
 * The whole of what this app knows about you, as one JSON file you own.
 *
 * Two errands, and they are the same errand: moving to a new phone, and being
 * able to see what is being kept. Everything Replay counts lives only on this
 * device, which is the point of it — and the flip side of that is that a factory
 * reset takes it with no way back, so there has to be a way out.
 *
 * ## What is in it
 *
 * Every preference except credentials (see [AppSettings.exportPrefs]), and every
 * month of listening. Not the audio cache, the downloads or the artwork: those
 * are megabytes that re-fetch themselves, and a backup that is mostly cache is
 * one nobody keeps.
 *
 * ## Typed values rather than a JSON object
 *
 * Preferences come off Android as `Map<String, Any?>` and go back the same way,
 * where the *type* decides which `put` is called. Written as plain JSON, `0.5`
 * comes back a Double and lands in a Float preference as a class-cast crash the
 * first time it is read — weeks later, in a settings screen, with nothing
 * pointing at the import. So each value carries its type and is parsed back into
 * exactly the type it left as, and anything unrecognised is skipped rather than
 * guessed at.
 */
object Backup {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    /** The same rules without the indentation, for copies no one reads by eye. */
    private val compactJson = Json(json) { prettyPrint = false }

    /** A suggested filename, dated so successive exports don't collide. */
    fun suggestedName(): String =
        "melodrift-backup-${DateTimeFormatter.ofPattern("yyyy-MM-dd").format(
            Instant.now().atZone(ZoneId.systemDefault()),
        )}.json"

    /**
     * Writes a backup to [target], a document the user picked.
     *
     * Through the content resolver rather than a [java.io.File] because the
     * destination is wherever they chose — Drive, a USB stick, a folder this app
     * has no path to and no permission for. The picker grants access to that one
     * document and nothing else, which is the correct amount.
     */
    suspend fun exportTo(context: Context, target: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(target, "wt")
                ?.use { writeTo(it, pretty = true) }
                ?: error("Couldn't open that file for writing")
        }
    }

    /**
     * Writes a backup into [out], returning how many months of listening it
     * held. [out] is left open: the caller owns it.
     *
     * Streamed rather than built as one String and then copied to bytes, which
     * held the whole file in memory twice over — fine at a few hundred KB, an
     * out-of-memory waiting to happen in a background worker once Replay has
     * years in it. [pretty] is for a file someone may open and read; the Drive
     * copy is compressed and never read by a person, so it goes without.
     */
    @OptIn(ExperimentalSerializationApi::class)
    suspend fun writeTo(out: OutputStream, pretty: Boolean): Int = withContext(Dispatchers.IO) {
        val buckets = ListeningStats.exportAll()
        val playlists = OfflinePlaylists.playlists.value.map { playlist ->
            BackupPlaylist(
                id = playlist.id,
                title = playlist.title,
                songs = playlist.songs.map { song ->
                    val indexed = song.localUri?.let { LocalIndexStore.track(it) }
                    BackupPlaylistSong(
                        title = song.title,
                        artist = song.artist,
                        albumName = song.albumName,
                        durationText = song.durationText,
                        thumbnailUrl = song.thumbnailUrl,
                        localUri = song.localUri ?: song.videoId,
                        localPath = song.localPath ?: indexed?.localPath,
                        dateAddedSeconds = song.localDateAddedSeconds,
                        dateModifiedSeconds = song.localDateModifiedSeconds,
                        trackNumber = song.trackNumber,
                        metadataHash = indexed?.metadataHash,
                    )
                },
            )
        }
        val lyrics = runCatching {
            LocalIndexStore.exportLyricsEntries().map { entry ->
                BackupLyrics(
                    trackKey = entry.trackKey,
                    importedFormat = entry.importedFormat,
                    importedRaw = entry.importedRaw,
                    importedLabel = entry.importedLabel,
                    importedAtMs = entry.importedAtMs,
                    lyricOffsetMs = entry.lyricOffsetMs,
                )
            }
        }.getOrDefault(emptyList())
        val analysis = runCatching {
            LocalIndexStore.exportAnalysisEntries().map { entry ->
                BackupAnalysis(
                    trackKey = entry.trackKey,
                    replayGainTrackDb = entry.replayGainTrackDb,
                    replayGainAlbumDb = entry.replayGainAlbumDb,
                    replayGainPeak = entry.replayGainPeak,
                    r128TrackGainDb = entry.r128TrackGainDb,
                    iTunNormDb = entry.iTunNormDb,
                    measuredLufs = entry.measuredLufs,
                    measuredPeakLinear = entry.measuredPeakLinear,
                    recommendedGainDb = entry.recommendedGainDb,
                    bpm = entry.bpm,
                    musicalKey = entry.musicalKey,
                    genreTag = entry.genreTag,
                    bitrateBps = entry.bitrateBps,
                    sampleRateHz = entry.sampleRateHz,
                    channelCount = entry.channelCount,
                    codecName = entry.codecName,
                    bitDepth = entry.bitDepth,
                )
            }
        }.getOrDefault(emptyList())
        val (localProfile, avatarBytes) = LocalProfileStore.readAvatarBytesSnapshot()
        val exportedProfile = if (localProfile.hasIdentity) {
            BackupProfile(
                name = localProfile.name,
                photoPngBase64 = avatarBytes?.let { Base64.getEncoder().encodeToString(it) },
                nameEditedMs = localProfile.nameEditedMs,
                photoEditedMs = localProfile.photoEditedMs,
            )
        } else {
            null
        }
        val file = BackupFile(
            versionName = BuildConfig.VERSION_NAME,
            exportedAt = Instant.now().toString(),
            settings = AppSettings.exportPrefs().mapNotNull { (key, value) ->
                PrefValue.of(value)?.let { key to it }
            }.toMap(),
            listening = buckets,
            playlists = playlists,
            lyrics = lyrics,
            analysis = analysis,
            profile = exportedProfile,
        )
        (if (pretty) json else compactJson).encodeToStream(BackupFile.serializer(), file, out)
        out.flush()
        buckets.size
    }

    /**
     * Reads [source] and replaces this device's settings and listening with it.
     *
     * Validated before anything is written: a file that isn't one of ours, or is
     * from a schema this build can't read, is refused whole. A half-applied
     * import is worse than a refused one — it leaves settings from two devices
     * mixed together with nothing to say which came from where.
     */
    suspend fun importFrom(context: Context, source: Uri): Result<Summary> = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(source)
                ?.use { readFrom(it) }
                ?: error("Couldn't open that file")
        }
    }

    /**
     * Reads a backup from [input] and applies it, under the same all-or-nothing
     * rule as [importFrom]: everything is parsed and checked before anything on
     * this device is touched. [input] is left open: the caller owns it.
     */
    @OptIn(ExperimentalSerializationApi::class)
    suspend fun readFrom(input: InputStream): Summary = withContext(Dispatchers.IO) {
        val file = runCatching { json.decodeFromStream(BackupFile.serializer(), input) }
            .getOrElse { error("That doesn't look like a Melodrift backup") }
        require(file.app == APP_TAG) { "That backup is from another app" }
        require(file.version <= SCHEMA_VERSION) {
            "That backup was written by a newer version of Melodrift"
        }

        ListeningStats.importAll(file.listening)
        AppSettings.importPrefs(file.settings.mapValues { it.value.decoded() })
        file.profile?.let { restoredProfile ->
            val rawPhoto = restoredProfile.photoPngBase64
                ?.takeIf { it.isNotBlank() }
                ?.let { encoded -> runCatching { Base64.getDecoder().decode(encoded) }.getOrNull() }
            runCatching {
                LocalProfileStore.restoreFromBackup(
                    name = restoredProfile.name,
                    rawPhotoBytes = rawPhoto,
                    nameEditedMs = restoredProfile.nameEditedMs,
                    photoEditedMs = restoredProfile.photoEditedMs,
                )
            }
        }
        // Shares AppSettings' preference file, so it has already been
        // overwritten by the line above — it just doesn't know yet.
        SearchHistory.reload()
        ScrobbleRetry.flushAsync()
        if (file.playlists.isNotEmpty()) {
            val restored = file.playlists.map { pl ->
                OfflinePlaylist(
                    id = pl.id,
                    title = pl.title,
                    songs = pl.songs.map { row ->
                        Song(
                            videoId = row.localUri,
                            title = row.title,
                            artist = row.artist,
                            thumbnailUrl = row.thumbnailUrl,
                            durationText = row.durationText,
                            albumName = row.albumName,
                            localUri = row.localUri,
                            localPath = row.localPath,
                            localDateAddedSeconds = row.dateAddedSeconds,
                            localDateModifiedSeconds = row.dateModifiedSeconds,
                            trackNumber = row.trackNumber,
                        )
                    },
                )
            }
            OfflinePlaylists.restoreFromDatabase(restored)
        }
        if (file.lyrics.isNotEmpty()) {
            runCatching {
                LocalIndexStore.importLyricsEntries(
                    file.lyrics.map {
                        TrackLyricsEntity(
                            trackKey = it.trackKey,
                            importedFormat = it.importedFormat,
                            importedRaw = it.importedRaw,
                            importedLabel = it.importedLabel,
                            importedAtMs = it.importedAtMs,
                            lyricOffsetMs = it.lyricOffsetMs,
                        )
                    },
                )
            }
        }
        if (file.analysis.isNotEmpty()) {
            runCatching {
                LocalIndexStore.importAnalysisEntries(
                    file.analysis.map {
                        TrackAnalysisEntity(
                            trackKey = it.trackKey,
                            replayGainTrackDb = it.replayGainTrackDb,
                            replayGainAlbumDb = it.replayGainAlbumDb,
                            replayGainPeak = it.replayGainPeak,
                            r128TrackGainDb = it.r128TrackGainDb,
                            iTunNormDb = it.iTunNormDb,
                            measuredLufs = it.measuredLufs,
                            measuredPeakLinear = it.measuredPeakLinear,
                            recommendedGainDb = it.recommendedGainDb,
                            bpm = it.bpm,
                            musicalKey = it.musicalKey,
                            genreTag = it.genreTag,
                            bitrateBps = it.bitrateBps,
                            sampleRateHz = it.sampleRateHz,
                            channelCount = it.channelCount,
                            codecName = it.codecName,
                            bitDepth = it.bitDepth,
                        )
                    },
                )
            }
        }
        dev.heyshaquib.melodrift.data.HomeSnapshotStore.clear()
        Summary(
            months = file.listening.size,
            settings = file.settings.size,
            from = file.versionName,
            at = file.exportedAt,
        )
    }

    /** What an import turned out to contain, for the line shown afterwards. */
    data class Summary(
        val months: Int,
        val settings: Int,
        val from: String,
        val at: String,
    )

    private const val APP_TAG = "melodrift"

    /**
     * Bump when the shape below stops being readable by an older build. A file
     * from a *newer* schema is refused rather than partially read; one from an
     * older schema is read as-is, since every field has a default.
     */
    private const val SCHEMA_VERSION = 2

    @Serializable
    data class BackupFile(
        val app: String = APP_TAG,
        val version: Int = SCHEMA_VERSION,
        /** Which build wrote it — for the reader, not for any logic here. */
        val versionName: String = "",
        val exportedAt: String = "",
        val settings: Map<String, PrefValue> = emptyMap(),
        val listening: List<StoredBucket> = emptyList(),
        val playlists: List<BackupPlaylist> = emptyList(),
        val lyrics: List<BackupLyrics> = emptyList(),
        val analysis: List<BackupAnalysis> = emptyList(),
        val profile: BackupProfile? = null,
    )

    @Serializable
    data class BackupProfile(
        val name: String = "",
        val photoPngBase64: String? = null,
        val nameEditedMs: Long? = null,
        val photoEditedMs: Long? = null,
    )

    @Serializable
    data class BackupPlaylist(
        val id: String,
        val title: String,
        val songs: List<BackupPlaylistSong> = emptyList(),
    )

    @Serializable
    data class BackupPlaylistSong(
        val title: String,
        val artist: String,
        val albumName: String? = null,
        val durationText: String? = null,
        val thumbnailUrl: String? = null,
        val localUri: String,
        val localPath: String? = null,
        val dateAddedSeconds: Long? = null,
        val dateModifiedSeconds: Long? = null,
        val trackNumber: Int? = null,
        val metadataHash: String? = null,
    )

    @Serializable
    data class BackupLyrics(
        val trackKey: String,
        val importedFormat: String? = null,
        val importedRaw: String? = null,
        val importedLabel: String? = null,
        val importedAtMs: Long? = null,
        val lyricOffsetMs: Int? = null,
    )

    @Serializable
    data class BackupAnalysis(
        val trackKey: String,
        val replayGainTrackDb: Float? = null,
        val replayGainAlbumDb: Float? = null,
        val replayGainPeak: Float? = null,
        val r128TrackGainDb: Float? = null,
        val iTunNormDb: Float? = null,
        val measuredLufs: Float? = null,
        val measuredPeakLinear: Float? = null,
        val recommendedGainDb: Float? = null,
        val bpm: Double? = null,
        val musicalKey: String? = null,
        val genreTag: String? = null,
        val bitrateBps: Int? = null,
        val sampleRateHz: Int? = null,
        val channelCount: Int? = null,
        val codecName: String? = null,
        val bitDepth: Int? = null,
    )

    /** One preference, with the type it has to be restored as. */
    @Serializable
    data class PrefValue(
        val type: String,
        val value: String? = null,
        val values: List<String> = emptyList(),
    ) {
        fun decoded(): Any? = when (type) {
            BOOLEAN -> value?.toBooleanStrictOrNull()
            INT -> value?.toIntOrNull()
            LONG -> value?.toLongOrNull()
            FLOAT -> value?.toFloatOrNull()
            STRING -> value
            STRING_SET -> values.toSet()
            else -> null
        }

        companion object {
            /**
             * Numbers go out as strings on purpose. JSON has one number type and
             * every parser picks its own Kotlin type back off it, which is
             * exactly the ambiguity this whole class exists to remove.
             */
            fun of(value: Any?): PrefValue? = when (value) {
                is Boolean -> PrefValue(BOOLEAN, value.toString())
                is Int -> PrefValue(INT, value.toString())
                is Long -> PrefValue(LONG, value.toString())
                is Float -> PrefValue(FLOAT, value.toString())
                is String -> PrefValue(STRING, value)
                is Set<*> -> PrefValue(STRING_SET, values = value.filterIsInstance<String>())
                else -> null
            }

            private const val BOOLEAN = "bool"
            private const val INT = "int"
            private const val LONG = "long"
            private const val FLOAT = "float"
            private const val STRING = "string"
            private const val STRING_SET = "stringSet"
        }
    }
}
