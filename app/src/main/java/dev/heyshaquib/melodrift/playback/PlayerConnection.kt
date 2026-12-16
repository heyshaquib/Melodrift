package dev.heyshaquib.melodrift.playback

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import dev.heyshaquib.melodrift.data.model.ArtistRef
import dev.heyshaquib.melodrift.data.model.NOTIFICATION_ART_PX
import dev.heyshaquib.melodrift.data.model.PlaybackSourceType
import dev.heyshaquib.melodrift.data.model.QueueEntryIdentity
import dev.heyshaquib.melodrift.data.model.QueueTier
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.artworkAt
import dev.heyshaquib.melodrift.ui.artwork.isLocalAudioArtUrl
import dev.heyshaquib.melodrift.ui.rememberIsForeground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val queueSnapshotRefreshRevision = mutableLongStateOf(0L)
private val queueTierOverrides = mutableStateMapOf<Pair<String, String>, QueueTier>()

private class QueueSnapshotRefreshListener : MediaController.Listener {
    var lastQueueRefreshRevision = Long.MIN_VALUE
    var ready = false

    override fun onExtrasChanged(controller: MediaController, extras: Bundle) {
        if (!ready) return
        val revision = extras.getLong(EXTRA_QUEUE_REFRESH_REVISION, Long.MIN_VALUE)
        val entryId = extras.getString(EXTRA_QUEUE_REFRESH_ENTRY_ID)
        val mediaId = extras.getString(EXTRA_QUEUE_REFRESH_MEDIA_ID)
        val tier = extras.getString(EXTRA_QUEUE_REFRESH_TIER)
            ?.let { runCatching { QueueTier.valueOf(it) }.getOrNull() }
        if (revision <= lastQueueRefreshRevision || entryId == null ||
            mediaId == null || tier == null
        ) return
        lastQueueRefreshRevision = revision
        queueTierOverrides[mediaId to entryId] = tier
        queueSnapshotRefreshRevision.longValue++
    }
}

/** Snapshot of playback state, driven by the MediaController. */
data class PlayerState(
    val song: Song? = null,
    val isPlaying: Boolean = false,
    /**
     * The playhead. A field rather than a value: its identity never changes, so
     * carrying it here costs no invalidation — see [PlaybackPosition].
     */
    val position: PlaybackPosition = PlaybackPosition(),
    /**
     * Left here rather than moved alongside the position: it settles once per
     * track, and [mutableStateOf] compares structurally, so the poll writing it
     * back unchanged every tick invalidates nothing.
     */
    val durationMs: Long = 0L,
    val error: String? = null,
    /** True while ExoPlayer is buffering — including our own stream-URL resolution. */
    val isLoading: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val queue: List<Song> = emptyList(),
    val queueIndex: Int = 0,
    /**
     * Whether the queue has somewhere to go either side of the current track.
     * Taken from the player rather than [queueIndex], so the wrap-around of
     * repeat-all is already accounted for.
     */
    val hasPrevious: Boolean = false,
    val hasNext: Boolean = false,
    /** True while the current item is the replacement installed by a quality upgrade. */
    val isQualityUpgraded: Boolean = false,
    /** Repeat mode for the queue view, after the session's AutoPlay edit reaches its mirror. */
    val queueRepeatMode: Int = Player.REPEAT_MODE_OFF,
    val queuePresentationPending: Boolean = false,
)

internal fun resolveQueueRepeatMode(previous: Int, controller: Int, confirmed: Int?, timelineMatches: Boolean): Int {
    if (confirmed == null) return controller
    return if (timelineMatches) confirmed else previous
}

/** Binds to [PlaybackService] for the lifetime of the composition. */
@Composable
@androidx.annotation.OptIn(UnstableApi::class)
fun rememberMediaController(): MediaController? {
    val context = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    val listener = remember(context) { QueueSnapshotRefreshListener() }

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token)
            .setListener(listener)
            .buildAsync()
        future.addListener(
            {
                val connected = runCatching { future.get() }.getOrNull()
                if (connected != null) {
                    listener.lastQueueRefreshRevision = connected.sessionExtras
                        .getLong(EXTRA_QUEUE_REFRESH_REVISION, Long.MIN_VALUE)
                    listener.ready = true
                }
                controller = connected
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            MediaController.releaseFuture(future)
            controller = null
        }
    }
    return controller
}

/** Routes the player-screen AutoPlay button through the playback service. */
fun MediaController.toggleAutoplay() {
    sendCustomCommand(
        SessionCommand(ACTION_TOGGLE_AUTOPLAY, Bundle.EMPTY),
        Bundle.EMPTY,
    )
}

/**
 * Routes Shuffle through the playback service so changing its state and
 * reordering the service-owned queue happen as one operation.
 */
fun MediaController.toggleShuffle() {
    sendCustomCommand(
        SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY),
        Bundle.EMPTY,
    )
}

/** Starts an album/playlist through the service-owned bounded context window. */
suspend fun MediaController.playBoundedContext(
    songs: List<Song>,
    startIndex: Int,
    source: QueueSource,
    continuationToken: String?,
    shuffle: Boolean = QueueShuffle.enabled.value,
) {
    val token = BoundedContextRequests.put(
        BoundedContextRequests.Request(
            songs = songs,
            startIndex = startIndex,
            source = source,
            continuationToken = continuationToken,
            shuffle = shuffle,
        ),
    )
    try {
        sendCustomCommand(
            SessionCommand(ACTION_START_BOUNDED_CONTEXT, Bundle.EMPTY),
            // Keep the existing key until the service-side command rename. The
            // value is now a process-local request token, never a Song list.
            bundleOf(EXTRA_BOUNDED_CONTEXT_SONGS to token),
        ).await()
    } catch (error: Throwable) {
        BoundedContextRequests.discard(token)
        throw error
    }
}

/** Clears the previous queue's service and restart state before starting radio. */
suspend fun MediaController.beginRadioQueue() {
    sendCustomCommand(
        SessionCommand(ACTION_BEGIN_RADIO_QUEUE, Bundle.EMPTY),
        Bundle.EMPTY,
    ).await()
}

/**
 * The credited artists, read back out of the two parallel lists they travel in.
 *
 * A `Song` is a data class and a `MediaItem`'s extras are a `Bundle`, which
 * holds scalars and collections of them — so the credits cross as their names
 * and their ids side by side rather than as the list itself. A blank id is a
 * name YouTube stated without a channel behind it, which is kept so the credit
 * still reads; it simply has no page to open.
 *
 * Shorter of the two lists wins, and they are written together, so a bundle
 * that has been through something which dropped one of them yields what is left
 * rather than a list of names with no ids or ids with no names.
 */
private fun Bundle.artistsFromBundle(): List<ArtistRef> {
    val names = getStringArrayList(ARTISTS_NAMES).orEmpty()
    val ids = getStringArrayList(ARTISTS_IDS).orEmpty()
    if (names.isEmpty() || ids.isEmpty()) return emptyList()
    return names.indices.map { index ->
        ArtistRef(name = names[index], browseId = ids.getOrNull(index)?.ifBlank { null })
    }
}

private const val ARTISTS_NAMES = "artistNames"
private const val ARTISTS_IDS = "artistIds"

fun Song.toSongBundle(): Bundle = bundleOf(
    "videoId" to videoId,
    "title" to title,
    "artist" to artist,
    "thumbnailUrl" to thumbnailUrl,
    "durationText" to durationText,
    "artistId" to artistId,
    "albumId" to albumId,
    "albumName" to albumName,
    "isVideo" to isVideo,
    "isVideoOrigin" to isVideoOrigin,
    "setVideoId" to setVideoId,
    "fromAutoplay" to fromAutoplay,
    "radioName" to radioName,
    "localUri" to localUri,
    "downloadFormat" to downloadFormat,
    "localPath" to localPath,
    "sourceQuality" to sourceQuality,
    "playbackSource" to playbackSource,
    "playbackSourceType" to playbackSourceType?.name,
    "playbackSourceId" to playbackSourceId,
    "isExplicit" to (isExplicit ?: false),
    "queueTier" to queueTier.name,
    "queueEntryId" to queueEntryId,
    // `bundleOf` has no overload for a list of strings, so the two halves of
    // the credits go in afterwards.
).apply {
    putStringArrayList(ARTISTS_NAMES, ArrayList(artists.map { it.name }))
    putStringArrayList(ARTISTS_IDS, ArrayList(artists.map { it.browseId.orEmpty() }))
}

fun songFromBundle(b: Bundle): Song {
    val queueTier = b.getString("queueTier")?.let {
        runCatching { QueueTier.valueOf(it) }.getOrNull()
    } ?: if (b.getBoolean("fromAutoplay")) QueueTier.AUTOPLAY else QueueTier.CONTEXT
    return Song(
        videoId = b.getString("videoId").orEmpty(),
        title = b.getString("title").orEmpty(),
        artist = b.getString("artist").orEmpty(),
        thumbnailUrl = b.getString("thumbnailUrl"),
        durationText = b.getString("durationText"),
        artistId = b.getString("artistId"),
        artists = b.artistsFromBundle(),
        albumId = b.getString("albumId"),
        albumName = b.getString("albumName"),
        isVideo = b.getBoolean("isVideo"),
        isVideoOrigin = b.getBoolean("isVideoOrigin"),
        setVideoId = b.getString("setVideoId"),
        radioName = b.getString("radioName"),
        localUri = b.getString("localUri"),
        downloadFormat = b.getString("downloadFormat"),
        localPath = b.getString("localPath"),
        sourceQuality = b.getString("sourceQuality"),
        playbackSource = b.getString("playbackSource"),
        playbackSourceType = b.getString("playbackSourceType")?.let { runCatching { dev.heyshaquib.melodrift.data.model.PlaybackSourceType.valueOf(it) }.getOrNull() },
        playbackSourceId = b.getString("playbackSourceId"),
        isExplicit = if (b.containsKey("isExplicit")) b.getBoolean("isExplicit") else null,
        queueTier = queueTier,
        queueEntryId = b.getString("queueEntryId"),
    )
}

/** Flushes the current radio queue to disk before reporting that it started. */
suspend fun MediaController.commitRadioQueue() {
    sendCustomCommand(
        SessionCommand(ACTION_COMMIT_RADIO_QUEUE, Bundle.EMPTY),
        Bundle.EMPTY,
    ).await()
}


/** A queue-screen swipe moves this occurrence rather than adding a second copy. */
suspend fun MediaController.moveQueueEntryToUser(index: Int, song: Song): Boolean =
    try {
        sendCustomCommand(
            SessionCommand(ACTION_QUEUE_MOVE_TO_USER, Bundle.EMPTY),
            bundleOf(
                EXTRA_QUEUE_MOVE_INDEX to index,
                EXTRA_QUEUE_MOVE_ENTRY to song.queueEntryId,
                EXTRA_QUEUE_MOVE_MEDIA to song.videoId,
            ),
        ).await().resultCode == SessionResult.RESULT_SUCCESS
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

/**
 * A queue-screen tap on a history row: played again at the playhead, keeping
 * later history as history. False when the service left the queue as it was
 * (a party, a bounded context, a row that moved): seek to it instead.
 */
suspend fun MediaController.replayFromHistory(index: Int, song: Song): Boolean =
    try {
        sendCustomCommand(
            SessionCommand(ACTION_QUEUE_REPLAY_HISTORY, Bundle.EMPTY),
            bundleOf(
                EXTRA_QUEUE_MOVE_INDEX to index,
                EXTRA_QUEUE_MOVE_ENTRY to song.queueEntryId,
                EXTRA_QUEUE_MOVE_MEDIA to song.videoId,
            ),
        ).await().resultCode == SessionResult.RESULT_SUCCESS
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

/** Only queue-screen removals enter the service's transient Undo history. */
suspend fun MediaController.removeQueueItemWithUndo(index: Int, song: Song): Boolean =
    acknowledgedQueueEdit(
        ACTION_QUEUE_REMOVE_WITH_UNDO,
        bundleOf(
            EXTRA_QUEUE_MOVE_INDEX to index,
            EXTRA_QUEUE_MOVE_ENTRY to song.queueEntryId,
            EXTRA_QUEUE_MOVE_MEDIA to song.videoId,
        ),
    )

suspend fun MediaController.removeQueueEntriesWithUndo(entries: List<QueueEntryIdentity>): Boolean {
    if (entries.isEmpty()) return false
    val args = Bundle().apply {
        putStringArrayList(EXTRA_QUEUE_BULK_MEDIA_IDS, ArrayList(entries.map { it.mediaId }))
        putStringArrayList(EXTRA_QUEUE_BULK_ENTRY_IDS, ArrayList(entries.map { it.queueEntryId.orEmpty() }))
        putBooleanArray(EXTRA_QUEUE_BULK_ENTRY_ID_PRESENT, entries.map { it.queueEntryId != null }.toBooleanArray())
        putIntArray(EXTRA_QUEUE_BULK_OCCURRENCES, entries.map { it.occurrence }.toIntArray())
    }
    return acknowledgedQueueEdit(ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO, args)
}

suspend fun MediaController.clearUserQueueWithUndo(): Boolean =
    acknowledgedQueueEdit(ACTION_QUEUE_CLEAR_WITH_UNDO, Bundle.EMPTY)

suspend fun MediaController.undoQueueEdit(token: String): Boolean =
    acknowledgedQueueEdit(ACTION_QUEUE_UNDO, bundleOf(EXTRA_QUEUE_UNDO_TOKEN to token))

private suspend fun MediaController.acknowledgedQueueEdit(action: String, args: Bundle): Boolean =
    try {
        sendCustomCommand(SessionCommand(action, Bundle.EMPTY), args).await().resultCode ==
            SessionResult.RESULT_SUCCESS
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

/** Mirrors the controller into Compose state, polling position while playing. */
@Composable
@androidx.annotation.OptIn(UnstableApi::class)
fun rememberPlayerState(controller: MediaController?): PlayerState {
    val position = remember { PlaybackPosition() }
    var state by remember { mutableStateOf(PlayerState(position = position)) }
    val queueRefreshRevision = queueSnapshotRefreshRevision.longValue

    DisposableEffect(controller, queueRefreshRevision) {
        val player = controller ?: return@DisposableEffect onDispose {}

        // A MediaController reads each item across the session boundary. Keep
        // the converted queue until its timeline actually changes; playback,
        // buffering, repeat and metadata events do not require another O(n)
        // walk over a large playlist.
        var queueSnapshot = emptyList<Song>()

        // Set when the timeline change was the *contents* changing, which is the
        // only kind this has to convert again.
        //
        // `EVENT_TIMELINE_CHANGED` on its own is not that question. It also
        // fires for `TIMELINE_CHANGE_REASON_SOURCE_UPDATE`, which every track
        // raises as its source is prepared and reports its real duration — the
        // running order is identical, only the window it describes has filled
        // in. Rebuilding on those meant a thousand-track queue converted a
        // thousand songs out of the session for every track it loaded, on the
        // main thread, for as long as the queue kept playing.
        var queueChanged = false
        var authoritativeQueueChange = false
        val session = StableSessionPlayer.running

        fun queuePresentation(mirroredIndex: Int): Pair<Int, Boolean> {
            val confirmed = session?.takeIf { it === StableSessionPlayer.running }
            // MediaController masks setRepeatMode immediately, before the service stashes/restores
            // the AutoPlay tail. Use the session's mode, and don't pair the new mode with the old tail.
            val current = confirmed?.currentMediaItem
            val mirrored = queueSnapshot.getOrNull(mirroredIndex)
            val entryId = current?.queueEntryId
            val sameAnchor = confirmed != null &&
                confirmed.currentMediaItemIndex == mirroredIndex &&
                current?.mediaId == mirrored?.videoId &&
                (entryId == null || mirrored?.queueEntryId == null || entryId == mirrored.queueEntryId)
            val pending = sameAnchor && confirmed.mediaItemCount != queueSnapshot.size
            // A late mirror event from a rapid ALL -> ONE cycle can carry the obsolete empty tail
            // even if the mode is already correct. Keep the coherent view until the mirror catches up.
            val mode = resolveQueueRepeatMode(state.queueRepeatMode, player.repeatMode, confirmed?.repeatMode, !pending)
            return mode to pending
        }

        fun sync(
            error: String? = null,
            rebuildQueue: Boolean = false,
            refreshCurrentQueueItem: Boolean = false,
        ) {
            val item = player.currentMediaItem
            if (rebuildQueue) {
                queueSnapshot = (0 until player.mediaItemCount)
                    .map { player.getMediaItemAt(it).toSong() }
                    .map { song ->
                        val override = song.queueEntryId?.let { queueTierOverrides[song.videoId to it] }
                        if (override == null) song else song.copy(queueTier = override)
                    }
            } else if (refreshCurrentQueueItem && item != null) {
                val index = player.currentMediaItemIndex
                if (index in queueSnapshot.indices) {
                    queueSnapshot = queueSnapshot.toMutableList().also { it[index] = item.toSong() }
                }
            }
            // Synced here too, so seeking while paused or buffering still moves
            // the scrubber (the poll loop only runs on play).
            val playing = player.isPlaying
            val index = player.currentMediaItemIndex
            val (queueRepeat, queuePending) = queuePresentation(index)
            position.report(player.currentPosition.coerceAtLeast(0L), isPlaying = playing)
            state = state.copy(
                song = item?.toSong(),
                isPlaying = playing,
                durationMs = player.duration.coerceAtLeast(0L),
                error = error,
                isLoading = player.playbackState == Player.STATE_BUFFERING,
                repeatMode = player.repeatMode,
                queueRepeatMode = queueRepeat,
                queuePresentationPending = queuePending,
                queue = queueSnapshot,
                queueIndex = index,
                hasPrevious = player.hasPreviousMediaItem(),
                hasNext = player.hasNextMediaItem(),
                isQualityUpgraded = false,
            )
        }

        val listener = object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                // The count guard is belt and braces: a playlist change is the
                // only reason the queue can be a different length, so if it is,
                // this must convert it again whatever the reason claims.
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED ||
                    timeline.windowCount != queueSnapshot.size
                ) {
                    queueChanged = true
                    authoritativeQueueChange = true
                } else if (timeline.windowCount > 0 && queueSnapshot.isNotEmpty()) {
                    val window = Timeline.Window()
                    for (i in 0 until timeline.windowCount) {
                        timeline.getWindow(i, window)
                        val item = window.mediaItem
                        val entryId = item.mediaMetadata.extras?.getString(EXTRA_QUEUE_ENTRY_ID)
                            ?: mediaItemEntryIds[item]
                        if (item.mediaId != queueSnapshot[i].videoId ||
                            (entryId != null && entryId != queueSnapshot[i].queueEntryId) ||
                            item.queueTier != queueSnapshot[i].queueTier
                        ) {
                            queueChanged = true
                            break
                        }
                    }
                }
            }
            // Every jump the player makes — a seek, a skip, a repeat starting
            // over, a stretch of silence skipped — is announced here, ahead of
            // the `onEvents` that reports where it landed. It is the only thing
            // the lyrics accept as a reason to go backwards; see PlaybackPosition.
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                // Except a loop mix re-anchoring the playhead through its tempo
                // ramp: reported moving forward, and only a reading to correct
                // towards, not a jump. Its loop wraps go backwards and count.
                val reanchor = reason == Player.DISCONTINUITY_REASON_INTERNAL &&
                    newPosition.positionMs > oldPosition.positionMs
                if (!reanchor) position.seeks++
            }
            override fun onEvents(p: Player, events: Player.Events) {
                if (authoritativeQueueChange) queueTierOverrides.clear()
                authoritativeQueueChange = false
                val rebuildQueue = queueChanged.also { queueChanged = false }
                sync(
                    error = state.error,
                    rebuildQueue = rebuildQueue,
                    refreshCurrentQueueItem = events.contains(Player.EVENT_MEDIA_METADATA_CHANGED),
                )
            }
            override fun onPlayerErrorChanged(error: androidx.media3.common.PlaybackException?) {
                sync(error?.let { "Playback failed: ${it.errorCodeName}" })
            }
        }
        val repeatListener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.contains(Player.EVENT_REPEAT_MODE_CHANGED) || events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                    // A repeat-only acknowledgement need not notify the controller again: its
                    // optimistic value is already equal. Re-project against the last mirrored queue.
                    val (mode, pending) = queuePresentation(state.queueIndex)
                    if (mode != state.queueRepeatMode || pending != state.queuePresentationPending) {
                        state = state.copy(queueRepeatMode = mode, queuePresentationPending = pending)
                    }
                }
            }
        }
        player.addListener(listener)
        session?.addListener(repeatListener)
        sync(rebuildQueue = true)
        onDispose {
            player.removeListener(listener)
            session?.removeListener(repeatListener)
        }
    }

    // Only while the app is on screen. The poll exists to move a scrubber, and
    // a scrubber behind a locked screen is not being read — but the loop is a
    // plain `delay`, so without this it went on making two binder round-trips a
    // second to the media session for the whole time the phone was in a pocket.
    // Nothing is lost by stopping: `sync` above runs on the controller's own
    // events, and the first thing that happens on the way back is a fresh read.
    val foreground = rememberIsForeground()
    LaunchedEffect(controller, state.isPlaying, foreground) {
        while (controller != null && state.isPlaying && foreground) {
            position.report(controller.currentPosition.coerceAtLeast(0L), isPlaying = controller.isPlaying)
            val duration = controller.duration.coerceAtLeast(0L)
            if (duration != state.durationMs) state = state.copy(durationMs = duration)
            delay(500)
        }
    }
    return state
}

/**
 * The inverse of [toMediaItem], as far as a MediaItem can carry a [Song].
 *
 * It has to round-trip the fields used by the live queue UI and playback
 * service. A field dropped here disappears as soon as a Song passes through
 * Media3, because controllers and service helpers read it back through this.
 */
fun MediaItem.toSong() = Song(
    videoId = mediaId,
    title = mediaMetadata.title?.toString().orEmpty(),
    artist = mediaMetadata.artist?.toString().orEmpty(),
    thumbnailUrl = resolvedArtworkUrl(),
    durationText = mediaMetadata.extras?.getString(EXTRA_DURATION),
    artistId = mediaMetadata.extras?.getString(EXTRA_ARTIST_ID),
    artists = mediaMetadata.extras?.artistsFromBundle() ?: emptyList(),
    albumId = mediaMetadata.extras?.getString(EXTRA_ALBUM_ID),
    albumName = mediaMetadata.albumTitle?.toString(),
    isExplicit = mediaMetadata.extras?.takeIf { it.containsKey(EXTRA_EXPLICIT) }
        ?.getBoolean(EXTRA_EXPLICIT),
    isVideo = mediaMetadata.extras?.getBoolean(EXTRA_IS_VIDEO) == true,
    isVideoOrigin = mediaMetadata.extras?.getBoolean(EXTRA_VIDEO_ORIGIN) == true ||
        mediaMetadata.extras?.getBoolean(EXTRA_IS_VIDEO) == true,
    setVideoId = mediaMetadata.extras?.getString(EXTRA_SET_VIDEO_ID),
    sourceQuality = mediaMetadata.extras?.getString(EXTRA_SOURCE_QUALITY),
    sourceHiRes = mediaMetadata.extras?.getBoolean(EXTRA_SOURCE_HI_RES) == true,
    queueTier = this.queueTier,
    queueEntryId = this.queueEntryId,
    radioName = mediaMetadata.extras?.getString(EXTRA_RADIO_NAME),
    playbackSource = mediaMetadata.extras?.getString(EXTRA_PLAYBACK_SOURCE),
    playbackSourceType = mediaMetadata.extras?.getString(EXTRA_PLAYBACK_SOURCE_TYPE)
        ?.let { runCatching { PlaybackSourceType.valueOf(it) }.getOrNull() },
    playbackSourceId = mediaMetadata.extras?.getString(EXTRA_PLAYBACK_SOURCE_ID),
    localUri = mediaMetadata.extras?.getString(EXTRA_LOCAL_URI),
    localPath = mediaMetadata.extras?.getString(EXTRA_LOCAL_PATH),
)

internal val mediaItemTiers = java.util.Collections.synchronizedMap(java.util.WeakHashMap<MediaItem, QueueTier>())
internal val mediaItemEntryIds = java.util.Collections.synchronizedMap(java.util.WeakHashMap<MediaItem, String>())
internal val mediaItemCanonicalIndices = java.util.Collections.synchronizedMap(java.util.WeakHashMap<MediaItem, Int>())

/** @see Song.fromAutoplay */
val MediaItem.fromAutoplay: Boolean
    get() = queueTier == QueueTier.AUTOPLAY

/** @see Song.queueTier */
val MediaItem.queueTier: QueueTier
    get() {
        val tierFromExtras = when (mediaMetadata.extras?.getString(EXTRA_QUEUE_TIER)) {
            "USER_QUEUE" -> QueueTier.USER_QUEUE
            "CONTEXT" -> QueueTier.CONTEXT
            "AUTOPLAY" -> QueueTier.AUTOPLAY
            else -> if (mediaMetadata.extras?.getBoolean(EXTRA_FROM_AUTOPLAY) == true) {
                QueueTier.AUTOPLAY
            } else {
                null
            }
        }
        return tierFromExtras ?: mediaItemTiers[this] ?: QueueTier.CONTEXT
    }

/** @see Song.queueEntryId */
val MediaItem.queueEntryId: String?
    get() = mediaMetadata.extras?.getString(EXTRA_QUEUE_ENTRY_ID) ?: mediaItemEntryIds[this]

/** Public metadata keys for queue categorization and immutable queue entry identity. */
const val EXTRA_QUEUE_TIER = "melodrift.queueTier"
const val EXTRA_QUEUE_ENTRY_ID = "melodrift.queueEntryId"
const val EXTRA_CANONICAL_INDEX = "melodrift.canonicalIndex"
const val EXTRA_QUEUE_REFRESH_REVISION = "melodrift.queueRefresh.revision"
const val EXTRA_QUEUE_REFRESH_ENTRY_ID = "melodrift.queueRefresh.entryId"
const val EXTRA_QUEUE_REFRESH_MEDIA_ID = "melodrift.queueRefresh.mediaId"
const val EXTRA_QUEUE_REFRESH_TIER = "melodrift.queueRefresh.tier"

/** Provenance index within the canonical collection (0-based). */
val MediaItem.canonicalIndex: Int?
    get() {
        val extras = mediaMetadata.extras
        if (extras != null && extras.containsKey(EXTRA_CANONICAL_INDEX)) {
            val idx = extras.getInt(EXTRA_CANONICAL_INDEX, -1)
            if (idx >= 0) return idx
        }
        return mediaItemCanonicalIndices[this]
    }

/**
 * Marks a queue entry as AutoPlay's rather than the user's. Carried on the
 * MediaItem so it survives the trip through the session — the queue belongs to
 * the player, and the UI only ever sees it back through a MediaController.
 */
private const val EXTRA_FROM_AUTOPLAY = "melodrift.fromAutoplay"

/** @see Song.radioName */
private const val EXTRA_RADIO_NAME = "melodrift.radioName"

/** @see Song.playbackSource */
private const val EXTRA_PLAYBACK_SOURCE = "melodrift.playbackSource"
private const val EXTRA_PLAYBACK_SOURCE_TYPE = "melodrift.playbackSourceType"
private const val EXTRA_PLAYBACK_SOURCE_ID = "melodrift.playbackSourceId"

/**
 * The artist and album pages this track hangs under, when they are known.
 *
 * Carried so they survive the round trip through the session: the player's own
 * menu backfills them with a lookup when they are missing (see MainActivity's
 * `links`), but a queue restored after a restart, or a track read back by the
 * service, has only what the item carries.
 */
private const val EXTRA_ARTIST_ID = "melodrift.artistId"
private const val EXTRA_ALBUM_ID = "melodrift.albumId"

/** @see Song.setVideoId */
private const val EXTRA_SET_VIDEO_ID = "melodrift.setVideoId"

/** @see Song.localUri */
internal const val EXTRA_LOCAL_URI = "melodrift.localUri"

/** @see Song.localPath */
internal const val EXTRA_LOCAL_PATH = "melodrift.localPath"

/** Full artwork URI carried out of [MediaMetadata.artworkUri] for local files so platform MediaSession doesn't probe ungrantable `/albumart` URIs. */
internal const val EXTRA_ARTWORK_URL = "melodrift.artworkUrl"

internal fun MediaItem.resolvedArtworkUrl(): String? =
    mediaMetadata.artworkUri?.toString() ?: mediaMetadata.extras?.getString(EXTRA_ARTWORK_URL)

/**
 * How long the track runs, as the row that queued it said.
 *
 * On the item rather than left to [MediaMetadata.durationMs] because that field
 * is the *player's* to state, and the player takes its own figure from the
 * decoder. This one is the claim a cross-source match is made on — see
 * [TrackMatcher] — and the two disagree often enough that overwriting either
 * with the other loses information. Carried so that [toSong] can give it back
 * to the live queue and matching code.
 */
private const val EXTRA_DURATION = "melodrift.durationText"
private const val EXTRA_EXPLICIT = "melodrift.explicit"

/**
 * @see Song.sourceQuality — carried so an addon row rebuilt from the queue
 * (a restore, a reorder) keeps the `&mix=` its first item had; see
 * [SourceResolver.MIX_PARAM].
 */
private const val EXTRA_SOURCE_QUALITY = "melodrift.sourceQuality"
private const val EXTRA_SOURCE_HI_RES = "melodrift.sourceHiRes"
private const val EXTRA_IS_VIDEO = "melodrift.isVideo"
private const val EXTRA_VIDEO_ORIGIN = "melodrift.isVideoOrigin"

/** Set only on the replacement item produced by [QualityUpgrade]. */
const val EXTRA_QUALITY_UPGRADED = "melodrift.qualityUpgraded"

/** Whether this item was selected from a music-video row, even after conversion. */
val MediaItem.isVideoOrigin: Boolean
    get() = mediaMetadata.extras?.getBoolean(EXTRA_VIDEO_ORIGIN) == true ||
        mediaMetadata.extras?.getBoolean(EXTRA_IS_VIDEO) == true

fun MediaController.autoplaySectionStart(): Int = autoplaySectionStart(
    fromAutoplay = (0 until mediaItemCount).map { getMediaItemAt(it).fromAutoplay },
    currentIndex = currentMediaItemIndex,
)

/**
 * Custom scheme; PlaybackService resolves the real stream URL at play time.
 *
 * A video-tagged [Song] plays using the video's own audio by default. The
 * player can explicitly replace just the current item with a catalogue match.
 */
/**
 * MP4-family containers (m4a/aac/amr/wma/...) store their header or trailing
 * metadata in a way that needs backward seeking to parse, which the
 * content:// route (ContentDataSource) doesn't reliably support — the same
 * bytes read fine as a plain file. Formats like flac/mp3/ogg/webm already
 * seek correctly through content:// and are left alone.
 */
private val DIRECT_FILE_URI_EXTENSIONS = setOf(
    "m4a", "m4b", "m4p", "mp4", "aac", "3ga", "3gp", "3gpp",
    "alac", "amr", "awb", "wma", "aif", "aiff", "ac3", "dts",
    // DSF keeps its tags at the end, so the extractor reads the tail first and
    // seeks back to the audio; DFF walks every chunk to the end before it
    // starts, and seeks back the same way.
    "dsf", "dff",
)

private fun resolvePlaybackUri(uriString: String, localPath: String?): String {
    if (localPath.isNullOrBlank() || !uriString.startsWith("content://")) return uriString
    val ext = localPath.substringAfterLast('.', "").lowercase(Locale.ROOT)
    if (ext !in DIRECT_FILE_URI_EXTENSIONS) return uriString
    val file = File(localPath)
    return if (file.exists() && file.canRead()) Uri.fromFile(file).toString() else uriString
}

/**
 * The `&n=&a=&d=` tail every playback URI carries: what this track is, in the
 * terms [dev.heyshaquib.melodrift.data.sources.TrackMatcher] compares recordings on.
 *
 * The runtime is the one of the three that can rule a candidate *out* on its
 * own, and it is only ever a hint here — a row that never carried a duration
 * simply omits it and the match is made on title and artist alone, as it was
 * before.
 */
fun Song.toMediaItem(): MediaItem {
    val offlineUri = localUri
    val uriString = offlineUri
        ?: if (videoId.startsWith("content://") || videoId.startsWith("file://")) videoId else ""
    val resolvedArtUrl = artworkAt(NOTIFICATION_ART_PX)
    // Android 16's MediaProvider throws UnsupportedOperationException on checkUriPermission for
    // content://.../audio/media/<id>/albumart, so keep local art URIs in extras for Coil and
    // MelodriftBitmapLoader while Notification/MediaSessionCompat receive the decoded Bitmap directly.
    val publishableArtUri = resolvedArtUrl
        ?.takeUnless { isLocalAudioArtUrl(it) || it.startsWith("file://") }
        ?.toUri()
    return MediaItem.Builder()
        .setMediaId(videoId)
        .setUri(resolvePlaybackUri(uriString, localPath))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(albumName)
            .setArtworkUri(publishableArtUri)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .apply {
                if (queueTier != QueueTier.CONTEXT || queueEntryId != null || fromAutoplay ||
                    offlineUri != null || durationText != null ||
                    artistId != null || albumId != null || setVideoId != null ||
                    isExplicit != null || isVideo || isVideoOrigin || radioName != null ||
                    sourceQuality != null || resolvedArtUrl != null ||
                    playbackSource != null || playbackSourceType != null || playbackSourceId != null
                ) {
                    setExtras(
                        bundleOf(
                            EXTRA_QUEUE_TIER to queueTier.name,
                            EXTRA_QUEUE_ENTRY_ID to queueEntryId,
                            EXTRA_FROM_AUTOPLAY to fromAutoplay,
                            EXTRA_RADIO_NAME to radioName,
                            EXTRA_PLAYBACK_SOURCE to playbackSource,
                            EXTRA_PLAYBACK_SOURCE_TYPE to playbackSourceType?.name,
                            EXTRA_PLAYBACK_SOURCE_ID to playbackSourceId,
                            EXTRA_LOCAL_URI to offlineUri,
                            EXTRA_LOCAL_PATH to localPath,
                            EXTRA_ARTWORK_URL to resolvedArtUrl,
                            EXTRA_DURATION to durationText,
                            EXTRA_ARTIST_ID to artistId,
                            EXTRA_ALBUM_ID to albumId,
                            EXTRA_SET_VIDEO_ID to setVideoId,
                            EXTRA_EXPLICIT to isExplicit,
                            EXTRA_IS_VIDEO to isVideo,
                            EXTRA_VIDEO_ORIGIN to isVideoOrigin,
                            EXTRA_SOURCE_QUALITY to sourceQuality,
                            EXTRA_SOURCE_HI_RES to sourceHiRes,
                        ),
                    )
                }
            }
            .build(),
    )
    .build()
    .also { item ->
        queueEntryId?.let { mediaItemEntryIds[item] = it }
        mediaItemTiers[item] = queueTier
    }
}

fun mediaIdIn(uri: Uri): String? = uri.toString().takeIf {
    it.startsWith("content://") || it.startsWith("file://")
}

/**
 * Replaces the queue with [songs] and starts it.
 *
 * Suspending because of the mapping: [toMediaItem] is not the cheap struct copy
 * it looks like — it builds a URI and a metadata bundle per track, and asks
 * [Downloads] whether the file it has on record for the track is still on disk,
 * which is a `stat` per downloaded song. One track's worth of that is nothing.
 * A playlist's worth is hundreds of milliseconds of it, and run inline it lands
 * on the frame that handles the tap, so the page freezes before the music
 * starts. Built off the main thread and handed to the player back on it, which
 * is where Media3 requires the call to be made.
 */
suspend fun MediaController.playSongs(songs: List<Song>, startIndex: Int) {
    if (songs.isEmpty()) return
    sendCustomCommand(
        SessionCommand(ACTION_CLEAR_BOUNDED_CONTEXT, Bundle.EMPTY),
        Bundle.EMPTY,
    ).await()
    // A queue started while shuffle is on goes in shuffled rather than being
    // played out of order — see [QueueShuffle]. The track the user picked still
    // leads, so it ends up at the top instead of at [startIndex].
    val shuffled = QueueShuffle.enabled.value
    val items = withContext(Dispatchers.Default) {
        val songsWithIds = songs.map { song ->
            if (song.queueEntryId == null) song.copy(queueEntryId = java.util.UUID.randomUUID().toString()) else song
        }
        val contextEntries = songsWithIds.filter { it.queueTier == QueueTier.CONTEXT }
        val canonicalIndexMap = contextEntries.mapIndexed { idx, s -> s.queueEntryId!! to idx }.toMap()

        val queue = if (shuffled) {
            QueueShuffle.startingOrder(songsWithIds, startIndex.coerceIn(songsWithIds.indices))
        } else {
            songsWithIds
        }
        val mediaItems = queue.map { song ->
            val item = song.toMediaItem()
            val cIndex = if (song.queueTier == QueueTier.CONTEXT) {
                canonicalIndexMap[song.queueEntryId]
            } else null
            if (cIndex != null) QueueShuffle.withQueueMetadata(item, newCanonicalIndex = cIndex) else item
        }

        val canonicalMediaItems = contextEntries.mapIndexed { idx, s ->
            QueueShuffle.withQueueMetadata(s.toMediaItem(), newCanonicalIndex = idx)
        }
        QueueShuffle.setCanonicalContext(canonicalMediaItems)

        mediaItems
    }
    setMediaItems(items, queueStartIndex(startIndex, items.size, shuffled), 0L)
    prepare()
    play()
}

/**
 * The selected track is moved to the head when a new queue is shuffled, so
 * playback must begin there rather than at its index in the unshuffled list.
 */
internal fun queueStartIndex(requestedIndex: Int, itemCount: Int, shuffled: Boolean): Int =
    if (shuffled) 0 else requestedIndex.coerceIn(0, itemCount - 1)
