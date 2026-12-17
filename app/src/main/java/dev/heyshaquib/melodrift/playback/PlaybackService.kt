package dev.heyshaquib.melodrift.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.widget.Toast
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import dev.heyshaquib.melodrift.data.TelemetryProvenance
import dev.heyshaquib.melodrift.ui.haptics.Haptic
import dev.heyshaquib.melodrift.ui.haptics.hapticsFor
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaMetadata
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.heyshaquib.melodrift.ui.artwork.AbsentLocalArtworkException
import dev.heyshaquib.melodrift.ui.artwork.LocalArtworkResolver
import kotlinx.coroutines.guava.future
import dev.heyshaquib.melodrift.playback.audio.DspChain
import dev.heyshaquib.melodrift.playback.audio.PrecisionAudioSink
import dev.heyshaquib.melodrift.playback.dsd.DsdExtractorsFactory
import dev.heyshaquib.melodrift.playback.audio.DirectAudioProbe
import dev.heyshaquib.melodrift.playback.audio.OutputNegotiator
import dev.heyshaquib.melodrift.playback.audio.PcmEncoding
import dev.heyshaquib.melodrift.playback.audio.SourceDescriptor
import dev.heyshaquib.melodrift.playback.audio.bitperfect.AndroidIdleReleaseScheduler
import dev.heyshaquib.melodrift.playback.audio.bitperfect.BitPerfectAudioSink
import dev.heyshaquib.melodrift.playback.audio.bitperfect.BitPerfectOutput
import dev.heyshaquib.melodrift.playback.audio.bitperfect.BitPerfectRoutingSink
import dev.heyshaquib.melodrift.playback.audio.bitperfect.DacVolume
import dev.heyshaquib.melodrift.playback.audio.bitperfect.usb.UsbDirectDevices
import dev.heyshaquib.melodrift.playback.audio.bluetooth.BluetoothAudioTracker
import dev.heyshaquib.melodrift.playback.audio.bluetooth.BluetoothTelemetry
import dev.heyshaquib.melodrift.MainActivity
import dev.heyshaquib.melodrift.R
import dev.heyshaquib.melodrift.data.LocalGroups
import dev.heyshaquib.melodrift.data.LocalMediaRepository
import dev.heyshaquib.melodrift.data.OfflinePlaylists
import dev.heyshaquib.melodrift.data.localdb.LocalIndexStore
import dev.heyshaquib.melodrift.data.stats.ListeningStats
import dev.heyshaquib.melodrift.data.lyrics.EmbeddedLyrics
import dev.heyshaquib.melodrift.data.lyrics.LyricLine
import dev.heyshaquib.melodrift.data.lyrics.LyricsRepository
import dev.heyshaquib.melodrift.data.lyrics.LyricsSource
import dev.heyshaquib.melodrift.data.lyrics.OnlineLyricsCache
import dev.heyshaquib.melodrift.data.model.durationMillis
import dev.heyshaquib.melodrift.data.scrobbling.LibreFM
import dev.heyshaquib.melodrift.data.scrobbling.ListenBrainzManager
import dev.heyshaquib.melodrift.data.scrobbling.ScrobbleManager
import dev.heyshaquib.melodrift.data.scrobbling.ScrobbleRetry
import dev.heyshaquib.melodrift.data.model.NOTIFICATION_ART_PX
import dev.heyshaquib.melodrift.data.model.PlaybackSourceType
import dev.heyshaquib.melodrift.data.model.QueueEntryIdentity
import dev.heyshaquib.melodrift.data.model.BrowseItem
import dev.heyshaquib.melodrift.data.model.BrowseType
import dev.heyshaquib.melodrift.data.model.ShelfItem
import dev.heyshaquib.melodrift.data.model.artworkAt
import dev.heyshaquib.melodrift.data.model.QueueTier
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import dev.heyshaquib.melodrift.data.NerdStats
import dev.heyshaquib.melodrift.data.TrackLog
import dev.heyshaquib.melodrift.data.stats.ListeningRecorder
import dev.heyshaquib.melodrift.data.model.LikeStatus
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.settings.AppSettings
import dev.heyshaquib.melodrift.data.settings.BitPerfectMode
import dev.heyshaquib.melodrift.data.settings.EqualizerMode
import dev.heyshaquib.melodrift.data.settings.OutputPcmMode
import dev.heyshaquib.melodrift.playback.karaoke.KaraokeMasks
import dev.heyshaquib.melodrift.playback.karaoke.TrackMasks
import dev.heyshaquib.melodrift.ui.player.KaraokeStatus
import dev.heyshaquib.melodrift.ui.player.discardBlockedAutoMixAmbient
import dev.heyshaquib.melodrift.ui.player.prefetchAutoMixArtwork
import dev.heyshaquib.melodrift.widget.MediaWidget
import dev.heyshaquib.melodrift.widget.MediaWidgetSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import java.util.Locale
import java.util.UUID


/** Session command used by both the player UI and the media notification. */
const val ACTION_TOGGLE_AUTOPLAY = "dev.heyshaquib.melodrift.action.TOGGLE_AUTOPLAY"

/** Session command used by album/playlist playback to install a bounded context. */
const val ACTION_START_BOUNDED_CONTEXT = "dev.heyshaquib.melodrift.action.START_BOUNDED_CONTEXT"
const val ACTION_CLEAR_BOUNDED_CONTEXT = "dev.heyshaquib.melodrift.action.CLEAR_BOUNDED_CONTEXT"
const val EXTRA_BOUNDED_CONTEXT_SONGS = "melodrift.boundedContext.songs"
const val EXTRA_BOUNDED_CONTEXT_START_INDEX = "melodrift.boundedContext.startIndex"
const val EXTRA_BOUNDED_CONTEXT_SOURCE_TITLE = "melodrift.boundedContext.sourceTitle"
const val EXTRA_BOUNDED_CONTEXT_SOURCE_TYPE = "melodrift.boundedContext.sourceType"
const val EXTRA_BOUNDED_CONTEXT_SOURCE_ID = "melodrift.boundedContext.sourceId"
const val EXTRA_BOUNDED_CONTEXT_CONTINUATION = "melodrift.boundedContext.continuation"

/** Session command used by the media notification's and the 4×1 widget's Favorite button. */

const val ACTION_TOGGLE_FAVORITE = "dev.heyshaquib.melodrift.action.TOGGLE_FAVORITE"

/** Session command used by the media notification's and the 4×1 widget's Shuffle button. */
const val ACTION_TOGGLE_SHUFFLE = "dev.heyshaquib.melodrift.action.TOGGLE_SHUFFLE"

/** Session commands bracketing an explicit radio queue replacement. */
const val ACTION_BEGIN_RADIO_QUEUE = "dev.heyshaquib.melodrift.action.BEGIN_RADIO_QUEUE"
const val ACTION_COMMIT_RADIO_QUEUE = "dev.heyshaquib.melodrift.action.COMMIT_RADIO_QUEUE"

/** Move an existing queue occurrence without resolving or copying its media source. */
const val ACTION_QUEUE_MOVE_TO_USER = "dev.heyshaquib.melodrift.action.QUEUE_MOVE_TO_USER"
const val EXTRA_QUEUE_MOVE_INDEX = "melodrift.queueMove.index"
const val EXTRA_QUEUE_MOVE_ENTRY = "melodrift.queueMove.entry"
const val EXTRA_QUEUE_MOVE_MEDIA = "melodrift.queueMove.media"

/**
 * Play a history row again from the queue screen, keeping later history as
 * history. Takes the same index/entry/media extras as [ACTION_QUEUE_MOVE_TO_USER].
 */
const val ACTION_QUEUE_REPLAY_HISTORY = "dev.heyshaquib.melodrift.action.QUEUE_REPLAY_HISTORY"

/**
 * Background playback via Media3. A [MediaLibraryService] gives us the media
 * notification, lockscreen/Bluetooth controls, and Android Auto surface for
 * free; UI processes attach with a MediaController.
 *
 * Queue items carry local `content://` or `file://` URIs read through
 * [LocalOnlyDataSourceFactory].
 *
 * A single ExoPlayer owns the queue and backs the session for the service's
 * whole life; [CrossfadeController] rides on top of it as volume automation.
 */
@UnstableApi
class PlaybackService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null
    /** Stable identity exposed to every MediaController; delegates change on handoff. */
    private var sessionFacade: StableSessionPlayer? = null
    private val searchResults = ConcurrentHashMap<String, List<Song>>()
    private val searchBrowseResults = ConcurrentHashMap<String, List<BrowseItem>>()
    private val songCache = ConcurrentHashMap<String, Song>()

    private class ExpiredBrowseContextException :
        IllegalArgumentException("Browse context expired; reopen the folder")

    private data class AutoBrowseContext(
        val songs: List<Song>,
        val source: QueueSource,
    )

    // Each browse response retains its own order, even if another client browses later.
    private val autoBrowseContexts = LinkedHashMap<String, AutoBrowseContext>()

    private fun autoBrowseItems(
        songs: List<Song>,
        source: QueueSource,
    ): List<MediaItem> {
        if (songs.isEmpty()) return emptyList()
        val context = AutoBrowseContext(songs, source)
        val token = synchronized(autoBrowseContexts) {
            val existing = autoBrowseContexts.entries.firstOrNull { it.value == context }
            if (existing != null) {
                // Re-insert to refresh MRU order in LinkedHashMap
                autoBrowseContexts.remove(existing.key)
                autoBrowseContexts[existing.key] = context
                existing.key
            } else {
                UUID.randomUUID().toString().also { key ->
                    if (autoBrowseContexts.size >= 32) autoBrowseContexts.remove(autoBrowseContexts.keys.first())
                    autoBrowseContexts[key] = context
                }
            }
        }
        return songs.mapIndexed { index, song ->
            song.toMediaItem().buildUpon()
                .setMediaId("auto-browse:$token:$index")
                .build()
        }
    }

    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private val bluetoothTracker by lazy { BluetoothAudioTracker(this) }
    private var currentAudioInputFormat: Format? = null
    private val outputDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
            queueUndoRouteRevision++
            invalidateQueueUndo()
            // Plugging something in moves the music to it. Always — a choice
            // made an hour ago about the speaker is not a standing instruction
            // to ignore the headphones now going in, and there is no row in the
            // picker for "go back to following the system", so a stuck choice
            // would be a picker that had quietly broken the obvious behaviour.
            AudioRouting.forget()
            resumeAfterBluetoothAudioConnects(addedDevices)
            requestOutputReconfiguration()
        }
        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
            queueUndoRouteRevision++
            invalidateQueueUndo()
            // A chosen output that has been unplugged is no longer a choice.
            // Left set, its id matches nothing — and ids are reused, so it
            // would eventually match whatever device the framework hands that
            // number to next. See [AudioRouting].
            if (removedDevices.any { it.id == AudioRouting.selectedId.value }) {
                AudioRouting.forget()
            }
            removedDevices.forEach { connectedBluetoothSinks.remove(it.id) }
            requestOutputReconfiguration()
        }
    }

    /**
     * The player the session is on. Swaps with [spare] at every crossfade — see
     * [adoptPlayer] — so anything reading it must read it *now* rather than
     * capturing it.
     */
    private var player: ExoPlayer? = null

    /** Buzzes when playback pauses, resumes or moves to another track. */
    private val playbackHaptics by lazy { hapticsFor(this) }

    /**
     * Whether the listener intentionally paused playback, so a Bluetooth
     * connection must not unexpectedly resume it. Programmatic pauses (such as
     * the becoming-noisy pause on a disconnect) do not set this.
     */
    private var manuallyPaused: Boolean = false

    private fun isBluetoothAudioOutput(info: AudioDeviceInfo): Boolean =
        info.isSink && AudioRouting.kindOf(info.type) == AudioRouting.Kind.BLUETOOTH

    /**
     * Bluetooth sinks already known to be connected. Registering
     * [outputDeviceCallback] reports every device that is connected at that
     * moment as "added", so without this, opening the app with headphones
     * already paired would start the restored queue on its own.
     */
    private val connectedBluetoothSinks = HashSet<Int>()

    private fun resumeAfterBluetoothAudioConnects(added: Array<out AudioDeviceInfo>) {
        val fresh = added.filter { isBluetoothAudioOutput(it) && connectedBluetoothSinks.add(it.id) }
        if (fresh.isEmpty()) return
        if (!AppSettings.autoPlayOnBluetoothConnection.value || manuallyPaused) return
        val p = mediaSession?.player ?: return
        if (p.currentMediaItem == null) return
        if (!p.isPlaying && p.playbackState != Player.STATE_ENDED) p.play()
    }

    /**
     * The idle player. Between transitions it holds nothing; to arm one,
     * [CrossfadeController] loads it with the queue positioned on the incoming
     * track.
     */
    private var spare: ExoPlayer? = null

    private var crossfade: CrossfadeController? = null

    /**
     * What the players currently in hand were built for.
     *
     * Read at construction rather than per buffer because it decides whether
     * Media3 may open a float AudioTrack at all, which cannot be changed under
     * a running renderer. Moving the setting therefore rebuilds both players.
     */
    private var configuredFloatOutput = false
    private var outputReconfigureJob: Job? = null

    /**
     * One audio-processor set per player, because both carry per-sink state — a
     * delay line, filter memory — that two sinks cannot share.
     *
     * The `A`/`B` pair is fixed to the players that own them; [activeFilter] and
     * [spareFilter] are the *roles*, and they trade places at every handoff
     * along with the players. Everything downstream talks in roles.
     */
    private val spatialAudioProcessorA = SpatialAudioProcessor()
    private val spatialAudioProcessorB = SpatialAudioProcessor()
    private val equalizerProcessorA = EqualizerProcessor()
    private val equalizerProcessorB = EqualizerProcessor()
    private val transitionFilterA = TransitionFilterProcessor()
    private val transitionFilterB = TransitionFilterProcessor()

    /**
     * Loudness normalization, one per player like the other stages — see
     * [LoudnessProcessor] for why it stopped being a single session effect.
     * Paired to the players through [activeFilter]'s role rather than tracked
     * as roles of their own: see [activeLoudness].
     */
    private val loudnessA = LoudnessProcessor().apply { gainFor = ::loudnessGainFor }
    private val loudnessB = LoudnessProcessor().apply { gainFor = ::loudnessGainFor }
    private val karaokeA = KaraokeProcessor()
    private val karaokeB = KaraokeProcessor()
    private val karaokeMasks by lazy { KaraokeMasks(this) }
    private var karaokeTrack: TrackMasks? = null
    private var karaokeSilentTicks = 0
    private var loudnessRetryJob: Job? = null

    /** The platform audio session currently advertised to system audio tools. */
    private var advertisedAudioEffectSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    /**
     * Whether the format currently arriving at the active player's decoder
     * is Dolby Atmos (E-AC-3 JOC). Widening a JOC stream would fight the
     * object-based mix Dolby already spatializes, so the effect is forced
     * off for as long as this is true — see [applySpatialAudioEnabled].
     */
    private var activeTrackIsDolbyAtmos = false

    private var activeFilter: TransitionFilterProcessor = transitionFilterA
    private var spareFilter: TransitionFilterProcessor = transitionFilterB

    /**
     * The loudness stage on the session player. Read off [activeFilter]'s role,
     * which every handoff, version swap and rebuild already keeps right, so the
     * two can never disagree about which sink is which.
     */
    private fun activeLoudness(): LoudnessProcessor =
        if (activeFilter === transitionFilterA) loudnessA else loudnessB

    private fun spareLoudness(): LoudnessProcessor =
        if (activeFilter === transitionFilterA) loudnessB else loudnessA

    /** Karaoke's stage on the session player, by the same role as [activeLoudness]. */
    private fun activeKaraoke(): KaraokeProcessor =
        if (activeFilter === transitionFilterA) karaokeA else karaokeB

    /**
     * Points Karaoke at the session player's track. Only the session player's deck cuts:
     * under Karaoke nothing is mixed, so the spare never plays.
     */
    private fun syncKaraoke() {
        val exoPlayer = player ?: return
        val on = AppSettings.karaokeEnabled.value
        val active = activeKaraoke()
        val spare = if (active === karaokeA) karaokeB else karaokeA
        spare.enabled = false
        spare.setSources(null, null)
        active.enabled = on
        if (!on) {
            active.setSources(null, null)
            karaokeTrack = null
            karaokeSongId = null
            karaokeMasks.stop()
            return
        }
        val item = exoPlayer.currentMediaItem
        if (karaokeSongId == null) karaokeSongId = item?.mediaId
        active.levels = AppSettings.karaokeMix.value.stemLevels()
        // Nothing for the next track: Karaoke goes off when it starts (see karaokeSongId),
        // and its stems are the expensive part of the whole feature.
        val (current, upcoming) = karaokeMasks.follow(item?.karaokeItem(exoPlayer.duration), null)
        karaokeTrack = current
        active.setSources(current, upcoming)
    }

    /**
     * The song Karaoke was switched on for. Karaoke is a choice made for one song: when a
     * different one starts, [onTrackBecameCurrent] switches it off rather than carry the
     * cut on into whatever plays next. The same song again (repeat one) keeps it.
     */
    private var karaokeSongId: String? = null

    /** The sliders in the stem separator's order. */
    private fun dev.heyshaquib.melodrift.ui.player.KaraokeMix.stemLevels(): FloatArray =
        FloatArray(dev.heyshaquib.melodrift.playback.karaoke.StemSeparator.STEMS).also {
            it[dev.heyshaquib.melodrift.playback.karaoke.StemSeparator.DRUMS] = drums
            it[dev.heyshaquib.melodrift.playback.karaoke.StemSeparator.BASS] = bass
            it[dev.heyshaquib.melodrift.playback.karaoke.StemSeparator.OTHER] = other
            it[dev.heyshaquib.melodrift.playback.karaoke.StemSeparator.VOCALS] = vocals
        }

    private fun MediaItem.karaokeItem(durationMs: Long): KaraokeMasks.Item? {
        val uri = localConfiguration?.uri ?: return null
        val seconds = durationMs.takeIf { it != C.TIME_UNSET && it > 0 }?.div(1000.0) ?: 0.0
        return KaraokeMasks.Item(mediaId, uri, seconds)
    }

    /** Tells the masks where the player is and the button what Karaoke is doing. */
    private fun publishKaraoke() {
        val exoPlayer = player ?: return
        val track = karaokeTrack
        track?.playheadAt(exoPlayer.currentPosition / 1000.0)
        // A tick or two of grace: the stage only reports once audio has been through it.
        karaokeSilentTicks = if (exoPlayer.isPlaying && !activeKaraoke().running) karaokeSilentTicks + 1 else 0
        AppSettings.karaokeStatus.value = when {
            track?.failed == true -> KaraokeStatus.Failed
            karaokeSilentTicks > 2 -> KaraokeStatus.NotOnThisOutput
            track?.ready == true && !karaokeMasks.awaitingModel -> KaraokeStatus.Singing
            else -> KaraokeStatus.Preparing
        }
    }

    /** Automix's DSP analyzer — see [dev.heyshaquib.melodrift.playback.smart.TrackAnalyzer]. */
    private val trackAnalyzer by lazy { dev.heyshaquib.melodrift.playback.smart.TrackAnalyzer(this) }

    /** Shared with the crossfade's tail player, so both play only local files. */
    private var mediaSourceFactory: DefaultMediaSourceFactory? = null

    /** Last sampled position of the playing track, in seconds. */
    private var lastPositionSeconds = 0L

    /** When the current track was chosen, for the time-to-first-audio log. */
    private var trackSelectedAt: Long? = null

    /**
     * The last track that actually made a sound, which is how [recoverFrom]
     * tells "this never started" from "this died in the middle".
     *
     * Deliberately a mediaId rather than a flag that gets cleared on every
     * transition. A retry *is* a seek, so a transition fires for it — the same
     * trap [recoveries] fell into — and a flag cleared there would make a track
     * that failed twenty seconds in look like a track that never began, which is
     * precisely the case that must not be skipped past. Holding the id instead
     * means the queue moving to a different track invalidates it for free, and
     * nothing has to be cleared anywhere.
     *
     * The one thing it is deliberately wrong about: a track played earlier in
     * the session and returned to — by repeat-one, by the previous button —
     * still counts as audible, so a later failure to start it is only retried
     * and not skipped. That errs towards leaving the listener where they are,
     * which is the safe direction for a queue.
     */
    private var audibleMediaId: String? = null

    /**
     * How many tracks in a row have been skipped for a plain playback error,
     * reset the moment anything actually plays — see [MAX_CONSECUTIVE_SKIPS].
     */
    private var consecutiveErrorSkips = 0

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    /** Canonical context owner for the active local bounded album/playlist. */
    private val boundedContextRegistry = ContextRegistry { snapshot ->
        scope.launch {
            val window = boundedContextWindow ?: return@launch
            if (snapshot.contextToken != boundedContextToken) return@launch
            window.extendTo(snapshot.songs.size)
            boundedContextRequest?.let { BoundedContextRequests.publish(it, snapshot) }
            player?.let(::saveBoundedContextSnapshot)
            scheduleBoundedContextTopUp()
        }
    }

    private var boundedContextWindow: QueueWindow? = null
    private var boundedContextToken: String? = null
    private var boundedContextSource: QueueSource? = null
    private var boundedContextRequest: BoundedContextRequests.Request? = null
    private var boundedCanonicalJob: Job? = null
    private var boundedContinuationJob: Job? = null
    private var boundedTopUpJob: Job? = null
    /** Coalesced bounded edits waiting for CrossfadeController settlement. */
    private var boundedEditState = BoundedQueueEditState()

    private val localBitrateCache = ConcurrentHashMap<String, Int>()

    /** Commands exposed as the secondary buttons on the media notification. */
    private val boundedContextCommand = SessionCommand(ACTION_START_BOUNDED_CONTEXT, Bundle.EMPTY)
    private val clearBoundedContextCommand = SessionCommand(ACTION_CLEAR_BOUNDED_CONTEXT, Bundle.EMPTY)
    private val favoriteCommand = SessionCommand(ACTION_TOGGLE_FAVORITE, Bundle.EMPTY)
    private val autoplayCommand = SessionCommand(ACTION_TOGGLE_AUTOPLAY, Bundle.EMPTY)
    private val shuffleCommand = SessionCommand(ACTION_TOGGLE_SHUFFLE, Bundle.EMPTY)
    private val beginRadioQueueCommand = SessionCommand(ACTION_BEGIN_RADIO_QUEUE, Bundle.EMPTY)
    private val commitRadioQueueCommand = SessionCommand(ACTION_COMMIT_RADIO_QUEUE, Bundle.EMPTY)
    private val queueMoveToUserCommand = SessionCommand(ACTION_QUEUE_MOVE_TO_USER, Bundle.EMPTY)
    private val queueReplayHistoryCommand = SessionCommand(ACTION_QUEUE_REPLAY_HISTORY, Bundle.EMPTY)
    private val queueMoveMutex = Mutex()
    private val queueRemoveUndoCommand = SessionCommand(ACTION_QUEUE_REMOVE_WITH_UNDO, Bundle.EMPTY)
    private val queueRemoveEntriesUndoCommand = SessionCommand(ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO, Bundle.EMPTY)
    private val queueClearUndoCommand = SessionCommand(ACTION_QUEUE_CLEAR_WITH_UNDO, Bundle.EMPTY)
    private val queueUndoCommand = SessionCommand(ACTION_QUEUE_UNDO, Bundle.EMPTY)

    private data class QueueUndoFingerprint(
        val player: ExoPlayer,
        val items: List<MediaItem>,
        val currentIndex: Int,
        val repeatMode: Int,
        val playWhenReady: Boolean,
        val contextToken: String?,
        val contextRegistryToken: String?,
        val contextVersion: Long?,
        val window: QueueWindowSnapshot?,
        val edits: BoundedQueueEditState,
        val source: QueueSource?,
        val routeRevision: Long,
        val outputId: Int?,
        val selectedOutputId: Int?,
    )

    private data class QueueUndoEdit(
        val token: String,
        val before: QueueUndoFingerprint,
        val positionMs: Long,
        val removedCurrent: Boolean,
        val after: QueueUndoFingerprint,
        val expiresAt: Long,
    )

    /** Only a matching restoration event batch may bypass pruning/cursor advancement. */
    private data class QueueUndoRestoreBatch(val player: ExoPlayer, val items: List<MediaItem>, val index: Int) {
        var applying = true
        val settled = CompletableDeferred<Unit>()
        fun matches(active: ExoPlayer): Boolean = player === active &&
            active.currentMediaItemIndex == index && active.mediaItemCount == items.size &&
            items.indices.all { active.getMediaItemAt(it) === items[it] }
    }

    private var queueUndoEdit: QueueUndoEdit? = null
    private var queueUndoExpiryJob: Job? = null
    private var queueUndoRestoreBatch: QueueUndoRestoreBatch? = null
    private var queueUndoRouteRevision = 0L
    private var queueUndoInvalidationRevision = 0L
    private var queueUndoMutationSettled: CompletableDeferred<Unit>? = null

    private var autoplayLoadJob: Job? = null
    private var autoplaySeed: String? = null

    /** Index in the live queue represented by entry zero of the persisted window. */
    private var persistedQueueStart = 0

    /**
     * What AutoPlay had queued when repeat-all was switched on, held so
     * switching it off again puts back the same tracks rather than a fresh
     * mix.
     *
     * Repeat-all loops the queue as it stands, so AutoPlay's endless supply of
     * new tracks comes out of it first — see [onRepeatModeChanged]. Fetching a
     * replacement mix afterwards is the obvious thing to do and the wrong one:
     * the track that was queued next has usually been analysed for the
     * transition into it by then (see
     * [dev.heyshaquib.melodrift.playback.smart.TrackAnalyzer]), and a different track
     * in its place means that several-second decode is spent again, on a song
     * that is now much closer than it was. Turning repeat on and back off
     * should leave the queue where it found it.
     */
    private var repeatAllStash: List<MediaItem> = emptyList()

    /**
     * The track that was playing when [repeatAllStash] was taken. The stash
     * describes what came after *that* track, so it is only put back if the
     * queue has not moved on in the meantime.
     */
    private var repeatAllStashSeed: String? = null

    /**
     * The last repeat mode seen, so [onRepeatModeChanged] can tell which
     * direction the change went in: the callback reports where the player has
     * arrived, and leaving repeat-all is the half that has to restore.
     */
    private var lastRepeatMode = Player.REPEAT_MODE_OFF

    /**
     * Every song AutoPlay has offered or played this service instance, kept
     * only so "don't repeat suggestions" has something to check against once
     * a song scrolls out of the live queue or the queue itself is replaced.
     * Never persisted — a fresh process means a fresh session.
     */
    private val sessionSongHistory = mutableListOf<Song>()

    private var serviceLyricsJob: Job? = null
    private var serviceLyrics: List<LyricLine>? = null
    /** The song [serviceLyrics] belong to: the previous track's lines never time against the next one. */
    private var serviceLyricsFor: String? = null
    private var serviceLyricsPendingDuration = false
    private var lastPublishedSubtitle: String? = null
    private var lyricsTickerJob: Job? = null

    private var scrobbleManager: ScrobbleManager? = null
    private var listenBrainzSong: Song? = null
    private var listenBrainzStartMs: Long = 0L
    private var listenBrainzDurationMs: Long? = null
    private var listenBrainzAccumulatedPlayMs: Long = 0L
    private var listenBrainzLastResumeElapsedMs: Long = 0L
    private var listenBrainzSubmittedStartMs: Long = 0L

    /**
     * Everything the service books against the player it is currently on.
     *
     * A field rather than an anonymous object registered once, because the
     * session moves between two players at every crossfade — see [adoptPlayer]
     * — and this has to move with it. It is attached to exactly one player at a
     * time: the one [player] names.
     */
    private val playbackListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val activePlayer = this@PlaybackService.player ?: return
            if (player === activePlayer) updateAudioEffectSession(activePlayer)
            if (player === activePlayer) {
                queueUndoMutationSettled?.complete(Unit)
                queueUndoRestoreBatch?.takeIf { it.matches(activePlayer) }?.settled?.complete(Unit)
            }
            checkQueueUndoValidity()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            // The player this fired on, which is by definition the one the
            // session is currently pointed at.
            val exoPlayer = player ?: return
            // The only number that describes what a listener actually
            // waits through. Every other timing in this app measures one
            // leg of getting a track started — a resolve, a client walk, an
            // extraction — and a leg being fast has repeatedly turned out
            // to say nothing about whether sound arrived quickly, because
            // the legs that were measured were the ones running in the
            // background for tracks nobody was waiting on.
            if (isPlaying) {
                trackSelectedAt?.let {
                    TrackLog.d(
                        "Melodrift",
                        "TIMING first audio: ${SystemClock.elapsedRealtime() - it}ms since track selected",
                        about = exoPlayer.currentMediaItem?.mediaId,
                    )
                    trackSelectedAt = null
                }
                // Sound is out of the speaker, so whatever happens to this track
                // from here is a failure mid-song. Also the one thing that can
                // say the queue is not simply unplayable end to end.
                audibleMediaId = exoPlayer.currentMediaItem?.mediaId
                consecutiveErrorSkips = 0
            }
            savePlaybackState(exoPlayer)
            // Not strictly needed for the glyph — onPlayWhenReadyChanged has
            // already flipped that — but this is where hasNext/hasPrevious and
            // the artwork are known to be settled.
            publishWidgetState()

            // The listening record has to be told a pause happened, not merely
            // stop being told about play: its sampler measures the gap between
            // ticks, and an unclosed one across a pause is an afternoon on the
            // lock screen arriving as an afternoon of listening.
            if (!isPlaying) ListeningRecorder.onStopped()

            val currentSong = exoPlayer.currentMediaItem?.toSong()
            val currentDurationMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L }
            scrobbleManager?.onPlayerStateChanged(isPlaying, currentSong, currentDurationMs)
            if (isPlaying && currentSong != null) {
                if (listenBrainzSong?.videoId != currentSong.videoId || listenBrainzStartMs == 0L) {
                    listenBrainzSong = currentSong
                    listenBrainzStartMs = System.currentTimeMillis()
                    listenBrainzDurationMs = currentDurationMs
                    listenBrainzAccumulatedPlayMs = 0L
                    listenBrainzLastResumeElapsedMs = SystemClock.elapsedRealtime()
                    listenBrainzSubmittedStartMs = 0L
                } else {
                    if (listenBrainzDurationMs == null) listenBrainzDurationMs = currentDurationMs
                    if (listenBrainzLastResumeElapsedMs == 0L) {
                        listenBrainzLastResumeElapsedMs = SystemClock.elapsedRealtime()
                    }
                }
                submitListenBrainzPlayingNow(
                    song = currentSong,
                    positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                    durationMs = currentDurationMs,
                )
            } else {
                pauseListenBrainzProgress()
            }

            if (isPlaying) {
                startLyricsTicker()
            } else {
                stopLyricsTicker()
            }
        }

        /**
         * The one callback the home-screen widget can be driven from.
         *
         * `onIsPlayingChanged` is too late by seconds: this app resolves a
         * stream before it can buffer one, and for a YouTube track that means a
         * NewPipe extraction, all of which happens with `isPlaying` still false.
         * A widget keyed on that answers a tap on play by leaving the play glyph
         * exactly where it was — the control reads as broken, and the obvious
         * response is to tap it again. `playWhenReady` flips on the command, not
         * on the audio, which is what the media notification shows too.
         */
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // A pause or resume the listener asked for, or one that arrived
            // from a headset, the notification or audio focus. The queue
            // running out is not a pause: the next track is about to arrive.
            if (reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                playbackHaptics.playPlayback(if (playWhenReady) Haptic.Resume else Haptic.Pause)
            }
            // The audio controller may use an end-of-item hold to hand off late.
            if (!playWhenReady && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                crossfade?.cancelAutoMixVisual()
            }
            publishWidgetState(playing = playWhenReady)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                invalidateQueueUndo()
                updateLyricSubtitle()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            invalidateQueueUndo()
            // The player this fired on, which is by definition the one the
            // session is currently pointed at.
            val exoPlayer = player ?: return

            // A skip someone asked for: a headset button or the notification
            // (an in-app press has already buzzed, and the gate in playPlayback
            // drops this echo of it). Not the queue moving on by itself or a
            // repeat-one loop: a buzz at the end of every song is the phone
            // vibrating on the desk for no one. The first item of a freshly
            // loaded playlist is not a change.
            if (!isQueueUndoRestoring(exoPlayer) &&
                mediaItem != null &&
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
            ) {
                playbackHaptics.playPlayback(Haptic.TrackChange)
            }

            // No crossfade case to allow for here any more. A blended advance
            // never reaches this callback — the incoming track starts as the
            // *first* item of the other player — so it is booked by
            // [adoptPlayer] instead, and what is left arriving here is only ever
            // ExoPlayer moving the queue on by itself, a repeat, or a skip.
            onTrackBecameCurrent(
                mediaItem,
                previousEnded = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
                reason = reason,
            )
            // Prune consumed USER_QUEUE entries when playback enters CONTEXT,
            // keeping the timeline clean and ensuring REPEAT_MODE_ALL loops only CONTEXT items.
            if (!isQueueUndoRestoring(exoPlayer)) QueueCoordinator.consumePlayedUserQueue(exoPlayer)

            autoplayLoadJob?.cancel()
            autoplayLoadJob = null
            autoplaySeed = null
            loadAutoplayForCurrentTrack()
            refreshCustomLayouts()
        }

        /**
         * A failed stream is not a failed track: nothing else in this
         * service ever calls [Player.prepare] again, so before this
         * existed a single read error left the player in `STATE_IDLE` for
         * good. The notification kept the song on it, the play button kept
         * being pressed, and nothing happened — which is exactly what a
         * broken app looks like from the outside.
         */
        override fun onPlayerError(error: PlaybackException) {
            crossfade?.cancelAutoMixVisual()
            // The player this fired on, which is by definition the one the
            // session is currently pointed at.
            val exoPlayer = player ?: return
            recoverFrom(error, exoPlayer)
        }

        // Nothing follows the last track, so there is no transition to
        // pause on — the queue simply runs out and the timer is spent.
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_IDLE) crossfade?.cancelAutoMixVisual()
            if (state == Player.STATE_READY) {
                val readySong = player?.currentMediaItem?.toSong()
                val readyDuration = player?.duration?.takeIf { it != C.TIME_UNSET && it > 0L }
                if (readyDuration != null && listenBrainzSong?.videoId == readySong?.videoId && listenBrainzDurationMs == null) {
                    listenBrainzDurationMs = readyDuration
                }
                scrobbleManager?.onDurationKnown(readySong, readyDuration)
                if (serviceLyricsPendingDuration) {
                    serviceLyricsPendingDuration = false
                    loadLyricsForCurrentTrack()
                }
            }
            // The player this fired on, which is by definition the one the
            // session is currently pointed at.
            if (state == Player.STATE_ENDED) {
                pauseListenBrainzProgress()
                submitListenBrainzIfEligible(endedNaturally = true, targetScope = scope)
                listenBrainzSong = null
                listenBrainzStartMs = 0L
                listenBrainzDurationMs = null
                listenBrainzAccumulatedPlayMs = 0L
                listenBrainzLastResumeElapsedMs = 0L
                ListeningRecorder.onTrackTransition(previousEnded = true)
                SleepTimer.cancel()
                lastPositionSeconds = 0
                // A missed/empty AutoPlay response can let the last queued
                // track finish before anything is appended. There will be no
                // item transition to run the ordinary refill path, so give the
                // still-enabled empty queue another chance here.
                refreshAutoplayIfQueueEmpty()
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            invalidateQueueUndo()
            val previous = lastRepeatMode
            lastRepeatMode = repeatMode
            // Repeat-one makes the "next" track this one again.
            player?.let { activeLoudness().nextMediaId = nextMediaIdOf(it) }
            // Repeat-all loops the queue as it stands; AutoPlay's tracks are the
            // opposite of that — an endless supply of new ones — so they come
            // back out first, and native REPEAT_MODE_ALL then wraps a plain
            // queue exactly as it should. [loadAutoplayForCurrentTrack] leaves
            // it alone for as long as repeat-all stays on.
            //
            // Done here rather than in the UI that used to do it because this is
            // the only place that sees the *previous* mode, and taking the
            // tracks back is only half the job: they have to go in again when
            // the loop ends, or a listener who cycles repeat on and straight
            // back off is left with a queue that simply stops after the playing
            // track.
            when {
                repeatMode == Player.REPEAT_MODE_ALL -> {
                    stashAutoplayTracks()
                    // A bounded context may retain physical history before its
                    // final current item. Materialise the logical next cycle
                    // before native repeat-all can wrap into that history.
                    // The scheduler defers this append while crossfade owns
                    // the players and applies it at settlement.
                    if (boundedContextWindow != null) scheduleBoundedContextTopUp()
                }
                previous == Player.REPEAT_MODE_ALL -> restoreAutoplayTracks()
            }
            // Turning repeat-all back off can leave the current item at the end
            // of the queue, which is the same trigger as a normal transition.
            loadAutoplayForCurrentTrack()
        }

        /**
         * AutoPlay appends to the queue after the transition that ran it
         * dry, so the track to read ahead for often only exists once the
         * timeline has changed.
         */
        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // The player this fired on, which is by definition the one the
            // session is currently pointed at.
            val exoPlayer = player ?: return
            // The new track's subtitle now, not on the next lyric tick: that ticker only
            // runs while playing, so a change while paused kept the previous track's line.
            updateLyricSubtitle()
            checkQueueUndoValidity()
            syncKaraoke()
            // A queue edit can change what follows gaplessly, and the loudness
            // stage switches to that track on its own at the boundary.
            activeLoudness().nextMediaId = nextMediaIdOf(exoPlayer)
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                crossfade?.checkAutoMixVisualTimeline(exoPlayer)
                saveQueueSnapshot(exoPlayer)
                refreshCustomLayouts()
                // Queue edits can remove AutoPlay's whole tail while leaving
                // its old seed memoized. Detect that state at its source and
                // make the current track eligible for a fresh load.
                refreshAutoplayIfQueueEmpty()
            }
        }
    }

    /** Registered alongside [playbackListener], and moved with it. */
    private val formatListener = object : AnalyticsListener {
        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
        ) {
            val formatMediaId = eventTime.mediaId()
            val measured = format.measure()
            val khz = measured.sampleRateHz
                ?.let { "%.1fkHz".format(Locale.ROOT, it / 1000.0) } ?: "?kHz"
            val kbps = format.bitrate.takeIf { it > 0 }
                ?.let { "${it / 1000}kbps" } ?: "bitrate n/a"
            val depth = measured.bitDepth?.let { "${it}-bit" } ?: "?-bit"
            val channels = measured.channels?.let { "${it}ch" } ?: "?ch"
            TrackLog.i(
                "DECODE",
                "$formatMediaId <- ${format.sampleMimeType} $khz $kbps $depth $channels",
                about = formatMediaId,
            )
            activeTrackIsDolbyAtmos = NerdStats.isDolbyAtmosMime(format.sampleMimeType)
            applySpatialAudioEnabled()
            publishNerdStats()
            currentAudioInputFormat = format
            applyOutputRoute()
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            AudioOutputStatus.publishDecoder(decoderName)
            TrackLog.i(
                "AUDIO_OUT",
                "decoder=$decoderName initialized in ${initializationDurationMs}ms",
                about = eventTime.mediaId(),
            )
        }

        override fun onAudioTrackInitialized(
            eventTime: AnalyticsListener.EventTime,
            audioTrackConfig: AudioSink.AudioTrackConfig,
        ) {
            AudioOutputStatus.publishAudioTrack(
                encoding = audioTrackConfig.encoding,
                sampleRateHz = audioTrackConfig.sampleRate,
                bufferSize = audioTrackConfig.bufferSize,
            )
            TrackLog.i(
                "AUDIO_OUT",
                "AudioTrack ${audioTrackConfig.sampleRate}Hz encoding=${audioTrackConfig.encoding}",
                about = eventTime.mediaId(),
            )
        }

    }

    /**
     * Which track an analytics event is about, taken off the event's own window.
     *
     * The player has moved on by the time some of these arrive — a format
     * change for the outgoing track lands after the transition — so its
     * `currentMediaItem` names the wrong one. The event carries the timeline it
     * was raised against, which does not.
     */
    private fun AnalyticsListener.EventTime.mediaId(): String? = timeline
        .takeIf { windowIndex < it.windowCount }
        ?.getWindow(windowIndex, Timeline.Window())
        ?.mediaItem
        ?.mediaId

    override fun onCreate() {
        super.onCreate()

        // First, because everything below assumes it is standing up fresh and
        // one of the two ways this service starts does not give it that.
        //
        // A cold start runs in a new process, where the session-scoped state
        // these two hold is empty anyway. A *warm* one doesn't: closing the app
        // destroys the service while Android keeps the process to reuse, so
        // without this a second service inherits the first one's idea of what
        // was playing and what has already been asked about. That cost the
        // reported bug all three of its symptoms — a badge reading "Lossless"
        // over a player holding no bytes, and a track that had been upgraded to
        // FLAC playing its cached Opus with no second look, permanently, because
        // its id was still recorded as answered. Both are documented where the
        // state lives.
        NerdStats.forgetLastSession()
        localBitrateCache.clear()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .setChannelName(R.string.playback_channel_name)
                .build()
                .apply { setSmallIcon(R.drawable.ic_notification_logo) },
        )

        // Both the player screen and notification route their Shuffle command
        // here. Observe its state so either surface's icon follows the queue
        // edit once that single service-side transaction has completed.
        scope.launch {
            QueueShuffle.enabled
                .collectLatest { enabled ->
                    refreshCustomLayouts()
                    publishWidgetState()
                    activeSessionPlayer?.onShuffleChanged(enabled)
                }
        }
        // A device file's heart, liked from the app, the notification or a widget.
        scope.launch {
            OfflinePlaylists.liked
                .map { liked -> player?.currentMediaItem?.toSong()?.localUri?.let { it in liked } }
                .distinctUntilChanged()
                .collectLatest {
                    refreshCustomLayouts()
                    publishWidgetState()
                }
        }

        bluetoothTracker.start()
        scope.launch {
            // A codec change (LDAC 24-bit ↔ SBC) can flip float output on or off,
            // which needs a sink rebuild, not just a route refresh. Any other real
            // change — codec name, sample rate — still refreshes the route, so the
            // readout follows it; only the update timestamp is ignored, and the
            // list of codecs the headphones offer, which changes nothing that
            // plays (the pipeline reads that from [LosslessOutput] instead).
            bluetoothTracker.telemetry
                .map { it.copy(lastUpdatedMs = 0L, selectableCodecs = emptyList()) }
                .distinctUntilChanged()
                .collect { requestOutputReconfiguration() }
        }
        // DsdExtractorsFactory: the stock extractors plus DSF/DFF, which Media3
        // cannot open at all. A DSD file leaves the extractor as float PCM.
        mediaSourceFactory = DefaultMediaSourceFactory(
            LocalOnlyDataSourceFactory(this),
            DsdExtractorsFactory(),
        )

        configuredFloatOutput = shouldEnableFloatOutput()
        val exoPlayer = buildPlayer(
            spatialAudioProcessorA,
            equalizerProcessorA,
            transitionFilterA,
            loudnessA,
            karaokeA,
            ownsSession = true,
        )
        val sparePlayer = buildPlayer(
            spatialAudioProcessorB,
            equalizerProcessorB,
            transitionFilterB,
            loudnessB,
            karaokeB,
            ownsSession = false,
        )
        player = exoPlayer
        spare = sparePlayer
        // Both sinks feed the same session id, so the system equalizer and any
        // other effect attached to the app applies to whichever player happens
        // to be audible. Without it a crossfade would audibly change EQ halfway
        // through, and again at every handoff.
        sparePlayer.audioSessionId = exoPlayer.audioSessionId
        audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.filter(::isBluetoothAudioOutput)
            ?.mapTo(connectedBluetoothSinks) { it.id }
        audioManager?.registerAudioDeviceCallback(outputDeviceCallback, null)
        applyOutputRoute()

        AppSettings.audioSessionId.value = exoPlayer.audioSessionId
        applySettings(exoPlayer)
        applySettings(sparePlayer)
        observeSettings()
        watchSleepTimer()
        val restored = restoreBoundedQueueOrLast(exoPlayer)
        if (restored) {
            publishWidgetState()
        } else {
            MediaWidgetSnapshot.save(this, MediaWidgetSnapshot.EMPTY)
            MediaWidget.refresh(this)
        }
        // History pings fire once a track is actually audible — both when
        // playback starts and when the queue moves on while already playing.
        lastRepeatMode = exoPlayer.repeatMode
        exoPlayer.addListener(playbackListener)
        loadAutoplayForCurrentTrack()

        // Only the analytics listener reports the format the audio renderer was
        // configured with. Treated as a trigger rather than a source: the
        // publisher reads the format off the player, so it can't go stale
        // against the track the bitrate is looked up for.
        exoPlayer.addAnalyticsListener(formatListener)

        reportProgress()

        val controller = createCrossfadeController()
        crossfade = controller
        QueueShuffle.isCrossfadeTransitioning = { crossfade?.isTransitioning() == true }
        controller.start()

        val initialSessionPlayer = newSessionPlayer(exoPlayer, controller)
        val facade = StableSessionPlayer(initialSessionPlayer)
        sessionFacade = facade
        StableSessionPlayer.running = facade
        mediaSession = MediaLibrarySession.Builder(
            this,
            facade,
            MediaLibraryCallback(),
        )
            .setId(SESSION_ID)
            .setSessionActivity(sessionActivity())
            .setSessionExtras(transportSlotReservations())
            .setBitmapLoader(CacheBitmapLoader(MelodriftBitmapLoader(this)))
            .build()
        refreshCustomLayouts()
    }

    /**
     * Keeps Previous and Next in their places even while there is nowhere to go.
     *
     * Without these, Media3 converts the custom layout by moving its first
     * button into the Back slot when Previous is unavailable, and into the
     * Forward slot when Next is: on the last song of a queue, or a single song
     * opened from a link, that was Favorite, sitting exactly where Next was.
     * System UI follows the same two keys when it lays out the platform
     * session. Phones whose panels hold their button positions turned a tap on
     * "Next" into a Like on YouTube Music. With them set, an unavailable
     * Previous or Next just leaves its slot empty or disabled.
     *
     * Queue edits copy [MediaSession.getSessionExtras] before adding to them,
     * so these stay set for the life of the session.
     */
    private fun transportSlotReservations() = Bundle().apply {
        putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV, true)
        putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT, true)
    }

    /** The active deck's wrapper, behind the session's stable facade. */
    private val activeSessionPlayer: SessionPlayer?
        get() = sessionFacade?.current as? SessionPlayer

    private fun newSessionPlayer(player: Player, crossfade: CrossfadeController) = SessionPlayer(
        player,
        crossfade,
        onUserIntent = ::invalidateQueueUndo,
        onQueueUndoRouteChanged = { queueUndoRouteRevision++; invalidateQueueUndo() },
        onManualPlaybackState = { playing -> manuallyPaused = !playing },
        onShuffleRequest = ::toggleShuffleFromSession,
        onPrewarmArtwork = { urls ->
            scope.launch(Dispatchers.IO) {
                LocalArtworkResolver.warmPresence(this@PlaybackService, urls)
            }
        },
    ) { lastPublishedSubtitle }

    /**
     * Moves the controller-visible facade to the new deck. MediaSession keeps
     * the same Player object, so commands at the handoff boundary resolve
     * against the current delegate rather than a demoted SessionPlayer.
     */
    private fun switchSessionPlayer(player: Player, crossfade: CrossfadeController) {
        val next = newSessionPlayer(player, crossfade)
        updateLyricSubtitle()
        val facade = sessionFacade
        if (facade != null) {
            facade.switchTo(next)
        } else {
            val replacement = StableSessionPlayer(next)
            sessionFacade = replacement
            StableSessionPlayer.running = replacement
            mediaSession?.player = replacement
        }
    }

    private var autoMixArtworkJob: Job? = null
    private var autoMixArtworkGeneration: Long? = null

    private fun allowsAutoMixArtwork(generation: Long, mini: Boolean = false): Boolean =
        AppSettings.autoMixArtwork.value.allows(AppSettings.smartFadeEnabled.value, generation, mini)

    private fun allowsAnyAutoMixArtwork(generation: Long): Boolean =
        allowsAutoMixArtwork(generation) || allowsAutoMixArtwork(generation, mini = true)

    private fun prefetchAutoMixIncoming(item: MediaItem) {
        autoMixArtworkJob?.cancel()
        val coverGeneration = AutoMixVisualFeed.state.value?.takeIf {
            it.phase == AutoMixVisualPhase.ARMED && allowsAnyAutoMixArtwork(it.generation)
        }?.generation
        autoMixArtworkGeneration = coverGeneration
        if (coverGeneration == null) return
        autoMixArtworkJob = scope.launch {
            val song = item.toSong()
            try {
                val artUrl = song.thumbnailUrl
                if (artUrl != null) {
                    prefetchAutoMixArtwork(
                        this@PlaybackService, artUrl, coverGeneration,
                        prepareCover = { allowsAutoMixArtwork(it) },
                        prepareMiniCover = { allowsAutoMixArtwork(it, mini = true) },
                    ) { generation ->
                        AutoMixVisualFeed.pending(generation)?.phase == AutoMixVisualPhase.ARMED
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Melodrift", "AutoMix artwork prefetch failed", e)
            }
        }
    }

    private fun createCrossfadeController() = CrossfadeController(
            scope,
            active = { requireNotNull(player) },
            standby = { requireNotNull(spare) },
            onHandoff = ::adoptPlayer,
            analysisFor = { item -> trackAnalyzer.analysisFor(item.mediaId) },
            requestAnalysis = { item, durationMs ->
                item.localConfiguration?.uri?.let { uri ->
                    trackAnalyzer.request(item.mediaId, uri, durationMs / 1000.0)
                }
            },
            // "Incoming" and "outgoing" here are session roles, not players:
            // the session player's sink and the spare's. The controller maps
            // its two tracks onto them according to which side of the
            // mid-blend handoff it is on — so these read the role fields fresh
            // on every call rather than closing over an instance that will
            // have changed hands.
            filters = object : TransitionFilters {
                override fun incoming(lowPassHz: Float, highPassHz: Float) =
                    activeFilter.setCutoffs(lowPassHz, highPassHz)

                override fun outgoing(lowPassHz: Float, highPassHz: Float) =
                    spareFilter.setCutoffs(lowPassHz, highPassHz)

                override fun incomingLeadMs(): Long = activeFilter.leadUs / 1000

                override fun outgoingLeadMs(): Long = spareFilter.leadUs / 1000

                override fun incomingEcho(delaySeconds: Float, send: Float, dry: Float) =
                    activeFilter.setEcho(delaySeconds, send, dry)

                override fun outgoingEcho(delaySeconds: Float, send: Float, dry: Float) =
                    spareFilter.setEcho(delaySeconds, send, dry)

                override fun parkEchoes() {
                    transitionFilterA.parkEcho()
                    transitionFilterB.parkEcho()
                }
            },
            analysisRunningFor = { item -> trackAnalyzer.isAnalysing(item.mediaId) },
            // The standby is still the spare when this runs — it only becomes
            // the session player at the handoff — so the incoming track is
            // levelled on its own sink before it renders a frame, and the
            // outgoing track keeps its own gain for the rest of the blend.
            onArmIncoming = { item, nextId -> spareLoudness().track(item.mediaId, nextId) },
            onArmAutoMixIncoming = ::prefetchAutoMixIncoming,
            // Both sinks, not a role: the trim is about what the pair sums to.
            onBlendHeadroom = { trim ->
                loudnessA.setBlendTrim(trim)
                loudnessB.setBlendTrim(trim)
            },
            onSettled = {
                if (boundedEditState.hasPendingEdits) {
                    scope.launch {
                        applyDeferredBoundedQueueEdit()
                    }
                }
            },
            versionSwapActive = { false },
            nextStreamReady = { true },
            mixWaveform = { item, durationMs, from, to, bins ->
                item.localConfiguration?.uri?.let { uri ->
                    trackAnalyzer.mixWaveform(item.mediaId, uri, durationMs / 1000.0, from, to, bins)
                }
            },
            // Each sink's loop-mix port rides on its transition filter, so the
            // player and the port trade roles together at every handoff.
            loopPortOf = { target ->
                when {
                    target === player -> activeFilter.loop
                    target === spare -> spareFilter.loop
                    else -> null
                }
            },
            loopRegion = { item, durationMs, from, to, rate ->
                item.localConfiguration?.uri?.let { uri ->
                    trackAnalyzer.loopRegion(item.mediaId, uri, durationMs / 1000.0, from, to, rate)
                }
            },
            syncedLines = ::loopMixLyrics,
            loudnessGain = ::loudnessGainFor,
            onMixPositionJump = { wrapped -> activeSessionPlayer?.announceMixPosition(wrapped) },
        )

    /**
     * A track's synced lyrics for the loop mix, which lets a loop be vouched
     * instrumental by when its lines are sung rather than by the vocal model.
     * Only with synced lyrics switched on, and never for longer than
     * [LOOP_MIX_LYRICS_TIMEOUT_MS]: the mask stands in for whatever doesn't come.
     */
    private suspend fun loopMixLyrics(item: MediaItem, durationMs: Long): List<LyricLine>? {
        if (!AppSettings.syncedLyrics.value || durationMs <= 0L) return null
        val song = item.toSong()
        return kotlinx.coroutines.withTimeoutOrNull(LOOP_MIX_LYRICS_TIMEOUT_MS) {
            resolveServiceSyncedLyrics(song = song, durationMs = durationMs)
        }
    }

    /** Whether Like is offered for [item] (local files or downloads liked into [OfflinePlaylists]). */
    private fun canLike(item: MediaItem?): Boolean =
        item != null && item.toSong().localUri != null

    /** Whether [item] is liked in [OfflinePlaylists]. */
    private fun isLiked(item: MediaItem?): Boolean {
        val song = item?.toSong() ?: return false
        return song.localUri != null && OfflinePlaylists.isLiked(song)
    }

    /** Favorite and Shuffle: the only actions shown on the phone notification. */
    private fun notificationButtons(): List<CommandButton> {
        val liked = isLiked(player?.currentMediaItem)
        // The icon constant tells controllers like Android Auto what the button
        // means; the custom drawable swaps Material's sharp star for the
        // player's rounded one on the notification itself.
        val favorite = if (!canLike(player?.currentMediaItem)) null else CommandButton.Builder(
            if (liked) CommandButton.ICON_STAR_FILLED else CommandButton.ICON_STAR_UNFILLED,
        )
            .setCustomIconResId(if (liked) R.drawable.ic_notification_star_filled else R.drawable.ic_notification_star)
            .setSessionCommand(favoriteCommand)
            .setDisplayName("Favorite")
            .build()
        val shuffleEnabled = QueueShuffle.enabled.value
        val shuffle = CommandButton.Builder(
            if (shuffleEnabled) {
                CommandButton.ICON_SHUFFLE_ON
            } else {
                CommandButton.ICON_SHUFFLE_OFF
            },
        )
            // The player's own crossed strands, as with the star above; Previous
            // and Next follow it through res/drawable-anydpi-v4/media3_icon_*.
            .setCustomIconResId(
                if (shuffleEnabled) R.drawable.ic_notification_shuffle else R.drawable.ic_notification_shuffle_off,
            )
            .setSessionCommand(shuffleCommand)
            .setDisplayName(if (shuffleEnabled) "Shuffle off" else "Shuffle on")
            .build()
        return listOfNotNull(favorite, shuffle)
    }

    /** Pushes the current button state (Favorite and Shuffle) to every surface. */
    private fun refreshCustomLayouts() {
        val session = mediaSession ?: return
        val buttons = notificationButtons()
        session.setCustomLayout(buttons)
        // The broadcast reaches the notification controller and the platform
        // session too, but only this per-controller call republishes the
        // platform playback state straight away.
        session.getMediaNotificationControllerInfo()?.let { session.setCustomLayout(it, buttons) }
    }

    private fun queueUndoFingerprint(): QueueUndoFingerprint? {
        val raw = player ?: return null
        val context = boundedContextRegistry.snapshot()
        return QueueUndoFingerprint(
            player = raw,
            items = (0 until raw.mediaItemCount).map(raw::getMediaItemAt),
            currentIndex = raw.currentMediaItemIndex,
            repeatMode = raw.repeatMode,
            playWhenReady = raw.playWhenReady,
            contextToken = boundedContextToken,
            contextRegistryToken = context?.contextToken,
            contextVersion = context?.version,
            window = boundedContextWindow?.snapshot(),
            edits = boundedEditState,
            source = boundedContextSource,
            routeRevision = queueUndoRouteRevision,
            outputId = resolveActiveOutputDevice()?.id,
            selectedOutputId = AudioRouting.selectedId.value,
        )
    }

    private fun invalidateQueueUndo() {
        queueUndoInvalidationRevision++
        queueUndoEdit = null
        queueUndoExpiryJob?.cancel()
        queueUndoExpiryJob = null
        QueueScreenUndo.clear()
    }

    private fun checkQueueUndoValidity() {
        val edit = queueUndoEdit ?: return
        if (SystemClock.elapsedRealtime() >= edit.expiresAt ||
            crossfade?.isTransitioning() == true ||
            queueUndoFingerprint() != edit.after
        ) invalidateQueueUndo()
    }

    private fun isQueueUndoRestoring(raw: ExoPlayer): Boolean = queueUndoRestoreBatch?.let {
        it.player === raw && (it.applying || it.matches(raw))
    } == true

    private suspend fun settleQueueUndoEdit(): Boolean = withTimeoutOrNull(5_000L) {
        if (crossfade?.isTransitioning() == true) crossfade?.onSkipRequested()
        while (crossfade?.isTransitioning() == true) delay(16L)
        true
    } ?: false

    private fun queueEntryIdentities(args: Bundle): List<QueueEntryIdentity>? {
        val mediaIds = args.getStringArrayList(EXTRA_QUEUE_BULK_MEDIA_IDS) ?: return null
        val entryIds = args.getStringArrayList(EXTRA_QUEUE_BULK_ENTRY_IDS) ?: return null
        val hasEntryIds = args.getBooleanArray(EXTRA_QUEUE_BULK_ENTRY_ID_PRESENT) ?: return null
        val occurrences = args.getIntArray(EXTRA_QUEUE_BULK_OCCURRENCES) ?: return null
        if (mediaIds.isEmpty() || mediaIds.size != entryIds.size ||
            mediaIds.size != hasEntryIds.size || mediaIds.size != occurrences.size
        ) return null
        if (mediaIds.indices.any {
                mediaIds[it].isBlank() || occurrences[it] < 0 ||
                    (hasEntryIds[it] && entryIds[it].isEmpty()) ||
                    (!hasEntryIds[it] && entryIds[it].isNotEmpty())
            }
        ) return null
        return mediaIds.indices.map { index ->
            QueueEntryIdentity(
                mediaIds[index],
                entryIds[index].takeIf { hasEntryIds[index] },
                occurrences[index],
            )
        }
    }

    private fun resolveQueueEntryIndices(
        before: QueueUndoFingerprint,
        identities: List<QueueEntryIdentity>,
        window: QueueWindow?,
    ): List<Int> {
        val candidates = HashMap<Pair<String, String?>, MutableList<Int>>()
        before.items.forEachIndexed { index, item ->
            candidates.getOrPut(item.mediaId to item.queueEntryId) { mutableListOf() } += index
        }
        val requested = HashSet<QueueEntryIdentity>()
        val indices = mutableListOf<Int>()
        identities.forEach { identity ->
            if (!requested.add(identity)) return@forEach
            // Keyed by both ids, so the row found is that entry's occurrence.
            val index = candidates[identity.mediaId to identity.queueEntryId]
                ?.getOrNull(identity.occurrence) ?: return@forEach
            val item = before.items[index]
            if (index > before.currentIndex && item.queueTier == QueueTier.CONTEXT) {
                val canonicalIndex = item.canonicalIndex
                val cycleId = item.contextCycleId
                if (window == null || canonicalIndex == null || cycleId == null ||
                    !window.exclude(QueueWindowEntry(canonicalIndex, cycleId))
                ) return@forEach
            }
            indices += index
        }
        return indices.sorted()
    }

    private fun sameQueueUndoRoute(
        before: QueueUndoFingerprint,
        current: QueueUndoFingerprint,
    ): Boolean = before.player === current.player &&
        before.contextToken == current.contextToken &&
        before.contextRegistryToken == current.contextRegistryToken &&
        before.source == current.source &&
        before.routeRevision == current.routeRevision &&
        before.outputId == current.outputId &&
        before.selectedOutputId == current.selectedOutputId

    private suspend fun finishQueueUndoRemoval(
        before: QueueUndoFingerprint,
        raw: ExoPlayer,
        oldPosition: Long,
        removedCurrent: Boolean,
        mutationSettled: CompletableDeferred<Unit>,
        removedCount: Int,
        messageForCount: (Int) -> String,
    ): Boolean {
        saveQueueSnapshotImmediately(raw)
        val synchronousAfter = queueUndoFingerprint() ?: return true
        val settlingRevision = queueUndoInvalidationRevision
        // Complete the transition's own bounded refill before publishing the baseline.
        // External intent, navigation, route/party/source changes still reject the inverse.
        boundedTopUpJob?.join()
        val settled = withTimeoutOrNull(1_000L) { mutationSettled.await(); true } ?: false
        if (queueUndoMutationSettled === mutationSettled) queueUndoMutationSettled = null
        if (!settled) return true
        delay(1L)
        val after = queueUndoFingerprint() ?: return true
        if (queueUndoInvalidationRevision != settlingRevision ||
            after != synchronousAfter.copy(items = after.items, window = after.window, edits = after.edits) ||
            after.edits.contextGeneration != synchronousAfter.edits.contextGeneration ||
            !isQueueUndoSubsequence(synchronousAfter.items, after.items)
        ) return true
        val token = UUID.randomUUID().toString()
        val edit = QueueUndoEdit(
            token, before, oldPosition, removedCurrent, after,
            SystemClock.elapsedRealtime() + 4_500L,
        )
        queueUndoEdit = edit
        QueueScreenUndo.publish(QueueUndoNotice(token, messageForCount(removedCount)))
        queueUndoExpiryJob = scope.launch {
            while (queueUndoEdit === edit) {
                delay(minOf(100L, (edit.expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(1L)))
                checkQueueUndoValidity()
            }
        }
        return true
    }

    private suspend fun removeQueueEntriesWithUndo(args: Bundle): Boolean {
        val requested = queueUndoFingerprint() ?: return false
        val identities = queueEntryIdentities(args) ?: return false
        if (!settleQueueUndoEdit()) return false
        val before = queueUndoFingerprint() ?: return false
        if (!sameQueueUndoRoute(requested, before)) return false
        if (before.window != null &&
            (before.contextToken != before.contextRegistryToken || boundedContextWindow == null)
        ) return false

        val contextWindow = before.window?.let { QueueWindow.restore(it) }
        val indices = resolveQueueEntryIndices(before, identities, contextWindow)
        if (indices.isEmpty()) return false
        val raw = before.player
        val oldPosition = raw.currentPosition.coerceAtLeast(0L)
        val removedCurrent = before.currentIndex in indices
        invalidateQueueUndo()
        boundedContextWindow = contextWindow
        val mutationSettled = CompletableDeferred<Unit>()
        queueUndoMutationSettled = mutationSettled
        try {
            var end = indices.size
            while (end > 0) {
                var start = end - 1
                while (start > 0 && indices[start - 1] == indices[start] - 1) start--
                raw.removeMediaItems(indices[start], indices[end - 1] + 1)
                end = start
            }
        } catch (error: Exception) {
            queueUndoMutationSettled = null
            boundedContextWindow = before.window?.let { QueueWindow.restore(it) }
            throw error
        }
        val removedCount = before.items.size - raw.mediaItemCount
        if (removedCount <= 0) {
            queueUndoMutationSettled = null
            boundedContextWindow = before.window?.let { QueueWindow.restore(it) }
            return false
        }
        return finishQueueUndoRemoval(
            before = before,
            raw = raw,
            oldPosition = oldPosition,
            removedCurrent = removedCurrent,
            mutationSettled = mutationSettled,
            removedCount = removedCount,
            messageForCount = { count ->
                resources.getQuantityString(R.plurals.queue_removed_count, count, count)
            },
        )
    }

    /** Same native remove/clear semantics as before; only this command records an inverse. */
    private suspend fun removeQueueWithUndo(args: Bundle, clear: Boolean): Boolean {
        val requested = queueUndoFingerprint() ?: return false
        val requestedIndex = args.getInt(EXTRA_QUEUE_MOVE_INDEX, -1)
        if (!clear) {
            val item = requested.items.getOrNull(requestedIndex) ?: return false
            if (item.mediaId != args.getString(EXTRA_QUEUE_MOVE_MEDIA) ||
                item.queueEntryId != args.getString(EXTRA_QUEUE_MOVE_ENTRY)
            ) return false
        }
        if (!settleQueueUndoEdit() || queueUndoFingerprint() != requested) return false
        val before = queueUndoFingerprint() ?: return false
        if (before.window != null && before.contextToken != before.contextRegistryToken) return false
        val raw = before.player
        val indices = if (clear) {
            (before.currentIndex + 1 until before.items.size).filter {
                before.items[it].queueTier == QueueTier.USER_QUEUE
            }
        } else listOf(requestedIndex)
        if (indices.isEmpty()) return false
        val oldPosition = raw.currentPosition.coerceAtLeast(0L)
        val removedCurrent = before.currentIndex in indices
        invalidateQueueUndo()
        val mutationSettled = CompletableDeferred<Unit>()
        queueUndoMutationSettled = mutationSettled
        try {
            if (clear) QueueCoordinator.clearUserQueue(raw) else raw.removeMediaItem(requestedIndex)
        } catch (error: Exception) {
            queueUndoMutationSettled = null
            throw error
        }
        if (raw.mediaItemCount == before.items.size) {
            queueUndoMutationSettled = null
            boundedContextWindow = before.window?.let { QueueWindow.restore(it) }
            return false
        }
        val removedCount = before.items.size - raw.mediaItemCount
        return finishQueueUndoRemoval(
            before = before,
            raw = raw,
            oldPosition = oldPosition,
            removedCurrent = removedCurrent,
            mutationSettled = mutationSettled,
            removedCount = removedCount,
            messageForCount = {
                if (clear) getString(R.string.queue_cleared)
                else getString(
                    R.string.queue_removed_song,
                    before.items[requestedIndex].mediaMetadata.title?.toString().orEmpty(),
                )
            },
        )
    }

    /** Whether reinsertion alone can recover the snapshot without touching the decoder/clock. */
    private fun isQueueUndoSubsequence(held: List<MediaItem>, original: List<MediaItem>): Boolean {
        var next = 0
        original.forEach { if (next < held.size && held[next] === it) next++ }
        return next == held.size
    }

    private suspend fun undoQueueEdit(args: Bundle): Boolean {
        checkQueueUndoValidity()
        val edit = queueUndoEdit ?: return false
        if (args.getString(EXTRA_QUEUE_UNDO_TOKEN) != edit.token) return false
        if (!settleQueueUndoEdit()) return false
        checkQueueUndoValidity()
        if (queueUndoEdit !== edit) return false
        val raw = player ?: return false
        val before = edit.before
        val restoredWindow = before.window?.let { QueueWindow.restore(it) }
        val reinsertOnly = !edit.removedCurrent &&
            isQueueUndoSubsequence(edit.after.items, before.items)
        val position = if (edit.removedCurrent) edit.positionMs else raw.currentPosition.coerceAtLeast(0L)
        invalidateQueueUndo() // Consume before any callbacks: an inverse is never itself undoable.
        boundedTopUpJob?.cancel()
        boundedTopUpJob = null
        boundedContextWindow = restoredWindow
        boundedEditState = before.edits
        val batch = QueueUndoRestoreBatch(raw, before.items, before.currentIndex)
        queueUndoRestoreBatch = batch
        try {
            if (reinsertOnly) {
                var index = 0
                while (index < before.items.size) {
                    if (index < raw.mediaItemCount && raw.getMediaItemAt(index) === before.items[index]) {
                        index++
                    } else {
                        val start = index
                        val nextHeld = if (index < raw.mediaItemCount) raw.getMediaItemAt(index) else null
                        while (index < before.items.size && before.items[index] !== nextHeld) index++
                        raw.addMediaItems(start, before.items.subList(start, index))
                    }
                }
            } else {
                // Never use the session wrapper's indexed seek: that is a semantic jump.
                raw.setMediaItems(before.items, before.currentIndex, position)
                raw.prepare()
                raw.playWhenReady = before.playWhenReady
            }
            // Keep the guard through the queued onEvents batch, not just the setters.
            batch.applying = false
            val settled = withTimeoutOrNull(1_000L) { batch.settled.await(); true } ?: false
            if (!settled) return false
            if (!batch.matches(raw) || player !== raw) return false
            saveQueueSnapshotImmediately(raw)
            return true
        } finally {
            if (queueUndoRestoreBatch === batch) queueUndoRestoreBatch = null
        }
    }

    /**
     * A queue-screen tap on a history row. Outside a party and a bounded
     * context, the row is played again at the playhead (see
     * [QueueCoordinator.replayFromHistory]). A bounded context's cursor follows
     * its CONTEXT rows' source order and a party's queue is the server's, so
     * there it stays the plain backward seek it always was. False means the
     * row could not be found or the caller should fall back to that seek.
     */
    private suspend fun replayFromHistory(args: Bundle): Boolean {
        val before = mediaSession?.player ?: return false
        val requestedIndex = args.getInt(EXTRA_QUEUE_MOVE_INDEX, -1)
        val entryId = args.getString(EXTRA_QUEUE_MOVE_ENTRY)
        val mediaId = args.getString(EXTRA_QUEUE_MOVE_MEDIA)
        val candidates = (0 until before.mediaItemCount).filter { index ->
            val candidate = before.getMediaItemAt(index)
            candidate.mediaId == mediaId && candidate.queueEntryId == entryId
        }
        val originalIndex = if (entryId != null) {
            candidates.singleOrNull() ?: candidates.firstOrNull { it == requestedIndex }
        } else candidates.firstOrNull { it == requestedIndex }
        if (originalIndex == null || originalIndex >= before.currentMediaItemIndex) return false
        val original = before.getMediaItemAt(originalIndex)
        if (boundedContextWindow != null && original.queueTier == QueueTier.CONTEXT) return false
        val contextGeneration = boundedEditState.contextGeneration
        // A standby owns a snapshot of the old running order. Settle it before
        // editing, then reacquire the player in case the handoff adopted it.
        if (!settleQueueUndoEdit() || boundedEditState.contextGeneration != contextGeneration) return false
        val activePlayer = activeSessionPlayer ?: return false
        val from = (0 until activePlayer.mediaItemCount)
            .filter { activePlayer.getMediaItemAt(it) === original }.singleOrNull() ?: return false
        if (!activePlayer.replayFromHistory(from)) return false
        player?.let(::saveQueueSnapshotImmediately)
        return true
    }

    private suspend fun moveQueueEntryToUser(args: Bundle): Boolean {
        val before = mediaSession?.player ?: return false
        val requestedIndex = args.getInt(EXTRA_QUEUE_MOVE_INDEX, -1)
        val entryId = args.getString(EXTRA_QUEUE_MOVE_ENTRY)
        val mediaId = args.getString(EXTRA_QUEUE_MOVE_MEDIA)
        val candidates = (0 until before.mediaItemCount).filter { index ->
            val candidate = before.getMediaItemAt(index)
            candidate.mediaId == mediaId && candidate.queueEntryId == entryId
        }
        val originalIndex = if (entryId != null) {
            candidates.singleOrNull() ?: candidates.firstOrNull { it == requestedIndex }
        } else candidates.firstOrNull { it == requestedIndex }
        if (originalIndex == null || originalIndex == before.currentMediaItemIndex) return false
        val original = before.getMediaItemAt(originalIndex)
        val wasHistory = originalIndex < before.currentMediaItemIndex
        val contextGeneration = boundedEditState.contextGeneration
        // A standby owns a snapshot of the old running order. Settle it before
        // editing, then reacquire the player in case the handoff adopted it.
        if (!settleQueueUndoEdit() || boundedEditState.contextGeneration != contextGeneration) return false
        val activePlayer = mediaSession?.player ?: return false
        val from = (0 until activePlayer.mediaItemCount)
            .filter { activePlayer.getMediaItemAt(it) === original }.singleOrNull() ?: return false
        if (from == activePlayer.currentMediaItemIndex ||
            (from < activePlayer.currentMediaItemIndex) != wasHistory
        ) return false
        val item = activePlayer.getMediaItemAt(from)
        val timeline = (0 until activePlayer.mediaItemCount).map { activePlayer.getMediaItemAt(it).toSong() }
        val insertion = QueueCoordinator.findUserQueueInsertionIndex(
            timeline = timeline,
            currentIndex = activePlayer.currentMediaItemIndex,
            isNext = AppSettings.swipeToPlayNext.value,
        )
        val target = if (from < insertion) insertion - 1 else insertion
        if (item.queueTier == QueueTier.USER_QUEUE && from == target) return false
        val window = boundedContextWindow
        if (!wasHistory && item.queueTier == QueueTier.CONTEXT && window != null) {
            if (boundedContextToken == null ||
                boundedContextRegistry.snapshot()?.contextToken != boundedContextToken
            ) return false
            val canonicalIndex = item.canonicalIndex ?: return false
            val cycleId = item.contextCycleId ?: return false
            // The canonical index identifies this source occurrence, even when
            // other source positions have the same media id. Filtering this
            // cycle prevents refill/refresh from recreating the promoted row.
            val excluded = window.snapshot().excludedEntries
            val lastPlannedOccurrence = cycleId > window.cycleId &&
                (0 until window.canonicalSize).none { index ->
                    index != canonicalIndex && QueueWindowEntry(index, cycleId) !in excluded
                }
            // Materialization and commit admit only the immediately following
            // cycle. Retain its last source occurrence rather than strand refill;
            // the move still succeeds, so this one occurrence can appear twice.
            if (!lastPlannedOccurrence &&
                !window.exclude(QueueWindowEntry(canonicalIndex, cycleId))
            ) return false
        }
        // This is the session's native player, not a controller round-trip through
        // resolveMediaItems: retain canonical metadata, URI, and occurrence identity.
        activePlayer.replaceMediaItem(from, QueueShuffle.withQueueMetadata(item, newTier = QueueTier.USER_QUEUE))
        if (from != target) activePlayer.moveMediaItem(from, target)
        if (from == target) {
            val entryId = item.queueEntryId
            if (entryId != null) {
                mediaSession?.let { session ->
                    val extras = Bundle(session.sessionExtras)
                    val revision = extras.getLong(EXTRA_QUEUE_REFRESH_REVISION, 0L) + 1L
                    extras.putLong(EXTRA_QUEUE_REFRESH_REVISION, revision)
                    extras.putString(EXTRA_QUEUE_REFRESH_ENTRY_ID, entryId)
                    extras.putString(EXTRA_QUEUE_REFRESH_MEDIA_ID, item.mediaId)
                    extras.putString(EXTRA_QUEUE_REFRESH_TIER, QueueTier.USER_QUEUE.name)
                    session.setSessionExtras(extras)
                }
            }
        }
        player?.let(::saveQueueSnapshotImmediately)
        return true
    }

    private fun toggleShuffleFromSession() {
        crossfade?.cancelAutoMixVisual()
        val window = boundedContextWindow
        if (window != null) {
            val target = !(boundedEditState.desiredShuffle ?: window.isShuffleEnabled)
            boundedEditState = BoundedQueueEdits.requestShuffle(
                boundedEditState,
                desiredShuffle = target,
            )
            if (crossfade?.isTransitioning() != true) applyDeferredBoundedQueueEdit()
            return
        }
        player?.let(QueueShuffle::toggle)
        refreshCustomLayouts()
    }

    /**
     * Latest desired shuffle state wins. Nothing logical is mutated until the
     * actual crossfade settlement callback; thus the outgoing and standby
     * queues cannot be based on different generations of the logical order.
     */
    private fun applyDeferredBoundedQueueEdit() {
        val exoPlayer = player ?: return
        val window = boundedContextWindow ?: return
        if (crossfade?.isTransitioning() == true) return
        val settlement = BoundedQueueEdits.settle(
            state = boundedEditState,
            settledGeneration = boundedEditState.contextGeneration,
        )
        val edit = settlement.edit ?: return
        boundedEditState = settlement.state
        boundedContextAnchor(exoPlayer)?.let { anchor ->
            if (window.currentCanonicalIndex != anchor) window.jumpTo(anchor)
        }
        if (edit.desiredShuffle != null) {
            window.setShuffle(edit.desiredShuffle, shuffleSeed = Random.nextLong())
            QueueShuffle.setEnabled(edit.desiredShuffle)
            AppSettings.setShuffleEnabled(edit.desiredShuffle)
            replaceBoundedUpcoming(exoPlayer, window)
        }
        if (edit.refresh) replaceBoundedUpcoming(exoPlayer, window)
        if (edit.topUp) {
            applyBoundedContextTopUp()
        }
        refreshCustomLayouts()
    }

    /** Replace only the bounded upcoming tail, retaining current/history and tiers. */
    private fun replaceBoundedUpcoming(exoPlayer: ExoPlayer, window: QueueWindow) {
        val snapshot = boundedContextRegistry.snapshot() ?: return
        if (snapshot.contextToken != boundedContextToken) return
        window.extendTo(snapshot.songs.size)
        val from = exoPlayer.currentMediaItemIndex + 1
        if (from < 0) return
        val existing = (from until exoPlayer.mediaItemCount).map(exoPlayer::getMediaItemAt)
        val users = existing.filter { it.queueTier == QueueTier.USER_QUEUE }
        val autoplay = existing.filter { it.queueTier == QueueTier.AUTOPLAY }
        val existingContext = existing.filter { it.queueTier == QueueTier.CONTEXT }
            .associateBy { QueueWindowEntry(it.canonicalIndex ?: -1, it.contextCycleId ?: window.cycleId) }
        val context = BoundedQueuePlanner.physicalUpcoming(
            window = window,
            repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL &&
                BoundedQueuePlanner.canRepeat(snapshot.continuationState),
        ).map { entry ->
            existingContext[entry] ?: boundedMediaItem(
                snapshot.songs[entry.canonicalIndex], entry.canonicalIndex, entry.cycleId,
            )
        }
        QueueShuffle.replaceChanged(exoPlayer, from, exoPlayer.mediaItemCount, users + context + autoplay)
    }

    /**
     * Installs the first bounded window for an album/playlist request.  The
     * complete list stays in [boundedContextRegistry]; only the bounded plan is
     * converted to Media3 items.  This command is intentionally handled by the
     * service so the physical edit uses the raw ExoPlayer and never trips the
     * PartySync user-intent path.
     */
    private fun startBoundedContext(args: Bundle) {
        val requestToken = args.getString(EXTRA_BOUNDED_CONTEXT_SONGS) ?: return
        val request = BoundedContextRequests.take(requestToken) ?: return
        val result = prepareBoundedContext(request) ?: return
        val exoPlayer = player ?: return
        crossfade?.cancelAutoMixVisual()
        exoPlayer.setMediaItems(result.mediaItems, result.startIndex, result.startPositionMs)
        saveBoundedContextSnapshot(exoPlayer)
        exoPlayer.prepare()
        exoPlayer.play()
    }

    // Must run on the player/application thread. Does not set the player's queue.
    private fun prepareBoundedContext(
        request: BoundedContextRequests.Request,
    ): MediaSession.MediaItemsWithStartPosition? {
        val exoPlayer = player ?: return null
        BoundedContextPersistence.clearImmediately()
        boundedEditState = BoundedQueueEdits.invalidateContext(boundedEditState)

        val source = request.source
        val requestedSongs = request.songs
            .map { it.copy(
                queueTier = QueueTier.CONTEXT,
                playbackSource = source.title,
                playbackSourceType = source.type,
                playbackSourceId = source.id,
            ) }
        if (requestedSongs.isEmpty()) return null

        val requestedIndex = request.startIndex
            .coerceIn(requestedSongs.indices)
        val selectedKey = requestedSongs[requestedIndex].contextEntryKey()
        val contextToken = "${source.type.name}:${source.id.orEmpty()}:${UUID.randomUUID()}"
        val registered = boundedContextRegistry.register(
            contextToken = contextToken,
            sourceKey = "${source.type.name}:${source.id.orEmpty()}",
            browseId = source.id,
            songs = requestedSongs,
            continuationToken = request.continuationToken,
        )
        val selectedIndex = registered.songs.indexOfFirst { it.contextEntryKey() == selectedKey }
            .takeIf { it >= 0 } ?: 0
        val shuffle = request.shuffle
        // A fresh seed per start: the default one is fixed, which gave the
        // same album the same "shuffled" order every time it was played.
        val window = QueueWindow(registered.songs.size, shuffleSeed = Random.nextLong())
            .startAt(selectedIndex, shuffle)

        boundedContinuationJob?.cancel()
        boundedContextWindow = window
        boundedContextToken = contextToken
        boundedContextSource = source
        boundedContextRequest = request
        BoundedContextRequests.publish(request, registered)

        val currentIndex = exoPlayer.currentMediaItemIndex
        val upcoming = if (currentIndex in 0 until exoPlayer.mediaItemCount) {
            (currentIndex + 1 until exoPlayer.mediaItemCount).map { exoPlayer.getMediaItemAt(it) }
        } else {
            emptyList()
        }
        val userQueue = upcoming.filter { it.queueTier == QueueTier.USER_QUEUE }.map(MediaItem::toSong)
        // The old queue's AutoPlay tail is not carried over, as the flat path
        // in [QueueTimeline.buildContextQueue] does not: it was suggested for
        // the music being replaced, and with ten of them already waiting at the
        // end [loadAutoplayForCurrentTrack] never asks for this context's own.
        repeatAllStash = emptyList()
        repeatAllStashSeed = null
        val repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL
        val plan = BoundedQueuePlanner.buildInitialPlan(
            contextSnapshot = registered,
            selectedIndex = selectedIndex,
            queueWindow = window,
            preservedUserQueue = userQueue,
            repeatAll = repeatAll,
        )

        // Off the main thread: this is the one step here that scales with the
        // whole list, and [toMediaItem] stats every downloaded track. Shuffle
        // toggled before it lands reads the player's own rows, then this replaces them.
        boundedCanonicalJob?.cancel()
        QueueShuffle.clearCanonicalContext()
        boundedCanonicalJob = scope.launch(Dispatchers.Default) {
            val canonicalItems = registered.songs.mapIndexed { index, song ->
                val canonical = song.copy(queueEntryId = "context:$contextToken:$index")
                QueueShuffle.withQueueMetadata(
                    canonical.toMediaItem(),
                    newEntryId = canonical.queueEntryId,
                    newCanonicalIndex = index,
                    newTier = QueueTier.CONTEXT,
                )
            }
            if (isActive) QueueShuffle.setCanonicalContext(canonicalItems)
        }

        val items = boundedMediaItems(plan, window)
        val start = plan.history.size
        startBoundedContinuationLoading(contextToken)
        return MediaSession.MediaItemsWithStartPosition(
            ImmutableList.copyOf(items), start.coerceIn(items.indices), 0L,
        )
    }

    /** Clears local bounded state before a non-context queue replaces the player. */
    private fun clearBoundedContext() {
        boundedEditState = BoundedQueueEdits.invalidateContext(boundedEditState)
        boundedContextRequest?.handoffToken?.let(BoundedContextRequests::discard)
        boundedCanonicalJob?.cancel()
        boundedCanonicalJob = null
        boundedContinuationJob?.cancel()
        boundedContinuationJob = null
        boundedTopUpJob?.cancel()
        boundedTopUpJob = null
        boundedContextRegistry.register(
            contextToken = "cleared:${UUID.randomUUID()}",
            sourceKey = "cleared",
            browseId = null,
            songs = emptyList(),
            continuationToken = null,
        )
        BoundedContextPersistence.clearImmediately()
        boundedContextWindow = null
        boundedContextToken = null
        boundedContextSource = null
        boundedContextRequest = null
        QueueShuffle.clearCanonicalContext()
    }

    private fun startBoundedContinuationLoading(contextToken: String) {
        boundedContinuationJob?.cancel()
    }

    private fun scheduleBoundedContextTopUp() {
        if (player?.let(::isQueueUndoRestoring) == true) return
        if (boundedContextWindow == null || boundedContextToken == null) return
        boundedEditState = BoundedQueueEdits.requestTopUp(boundedEditState)
        if (boundedTopUpJob?.isActive == true) return
        boundedTopUpJob = scope.launch {
            if (crossfade?.isTransitioning() == true) {
                return@launch
            }
            applyBoundedContextTopUp()
            boundedEditState = boundedEditState.copy(topUpPending = false)
        }
    }

    private fun applyBoundedContextTopUp() {
        val exoPlayer = player ?: return
        val window = boundedContextWindow ?: return
        val snapshot = boundedContextRegistry.snapshot() ?: return
        if (snapshot.contextToken != boundedContextToken) return
        window.extendTo(snapshot.songs.size)
        val currentIndex = boundedContextAnchor(exoPlayer) ?: window.currentCanonicalIndex ?: return
        if (window.currentCanonicalIndex != currentIndex) {
            window.jumpTo(currentIndex)
        }
        val now = exoPlayer.currentMediaItemIndex
        val afterCurrent = if (now in 0 until exoPlayer.mediaItemCount) {
            (now + 1 until exoPlayer.mediaItemCount).map { exoPlayer.getMediaItemAt(it) }
        } else emptyList()
        val existingEntries = afterCurrent
            .filter { it.queueTier == QueueTier.CONTEXT }
            .mapNotNull { item ->
                val canonicalIndex = QueueShuffle.getCanonicalIndex(item) ?: return@mapNotNull null
                QueueWindowEntry(canonicalIndex, item.contextCycleId ?: window.cycleId)
            }
        val repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL &&
            BoundedQueuePlanner.canRepeat(snapshot.continuationState)
        val additions = BoundedQueuePlanner.topUpEntries(
            window = window,
            materialized = existingEntries,
            repeatAll = repeatAll,
        )
        if (additions.isEmpty()) return
        val autoplayIndex = (now + 1 until exoPlayer.mediaItemCount)
            .firstOrNull { exoPlayer.getMediaItemAt(it).queueTier == QueueTier.AUTOPLAY }
            ?: exoPlayer.mediaItemCount
        val items = additions.map { entry ->
            boundedMediaItem(snapshot.songs[entry.canonicalIndex], entry.canonicalIndex, entry.cycleId)
        }
        exoPlayer.addMediaItems(autoplayIndex, items)
    }

    private fun boundedContextAnchor(exoPlayer: ExoPlayer): Int? {
        val current = exoPlayer.currentMediaItem
        if (current?.queueTier == QueueTier.CONTEXT) {
            QueueShuffle.getCanonicalIndex(current)?.let { return it }
        }
        val currentIndex = exoPlayer.currentMediaItemIndex
        for (index in currentIndex - 1 downTo 0) {
            val item = exoPlayer.getMediaItemAt(index)
            if (item.queueTier == QueueTier.CONTEXT) {
                QueueShuffle.getCanonicalIndex(item)?.let { return it }
            }
        }
        return null
    }

    private fun syncBoundedContextCursor(exoPlayer: ExoPlayer, mediaItem: MediaItem?) {
        if (isQueueUndoRestoring(exoPlayer)) return
        val window = boundedContextWindow ?: return
        if (mediaItem?.queueTier != QueueTier.CONTEXT) return
        val canonicalIndex = QueueShuffle.getCanonicalIndex(mediaItem) ?: return
        val cycle = mediaItem.contextCycleId
        if (cycle != null) {
            window.commit(QueueWindowEntry(canonicalIndex, cycle))
        } else if (window.currentCanonicalIndex != canonicalIndex) {
            window.jumpTo(canonicalIndex)
        }
    }

    private fun boundedMediaItems(plan: BoundedContextPlan, window: QueueWindow): List<MediaItem> {
        val canonical = plan.canonicalContext
        val history = plan.history.map { song ->
            boundedMediaItem(song, canonical.indexOfFirst { it.contextEntryKey() == song.contextEntryKey() }, window.cycleId)
        }
        val current = boundedMediaItem(plan.current, plan.currentCanonicalIndex, window.cycleId)
        val user = plan.userQueue.map { it.copy(queueEntryId = it.queueEntryId ?: UUID.randomUUID().toString()).toMediaItem() }
        val context = plan.contextUpcoming.map { entry ->
            boundedMediaItem(canonical[entry.canonicalIndex], entry.canonicalIndex, entry.cycleId)
        }
        val autoplay = plan.autoplay.map { it.copy(queueEntryId = it.queueEntryId ?: UUID.randomUUID().toString()).toMediaItem() }
        return history + listOf(current) + user + context + autoplay
    }

    private fun boundedMediaItem(song: Song, canonicalIndex: Int, cycleId: Long): MediaItem {
        val entry = song.copy(
            queueTier = QueueTier.CONTEXT,
            queueEntryId = "window:${UUID.randomUUID()}",
        )
        return QueueShuffle.withQueueMetadata(
            entry.toMediaItem(),
            newEntryId = entry.queueEntryId,
            newCanonicalIndex = canonicalIndex,
            newTier = QueueTier.CONTEXT,
            newContextCycleId = cycleId,
        )
    }

    private fun toggleAutoplayFromNotification() {
        val enabled = !AppSettings.autoplay.value
        AppSettings.setAutoplay(enabled)
        if (enabled) {
            autoplayLoadJob?.cancel()
            autoplayLoadJob = null
            autoplaySeed = null
            loadAutoplayForCurrentTrack()
        } else {
            autoplayLoadJob?.cancel()
            autoplayLoadJob = null
            autoplaySeed = null
            dropAutoplayTracksFromQueue()
            // Switching AutoPlay off is the listener saying they don't want
            // those tracks; leaving a stash behind would put them back the next
            // time repeat-all ended.
            repeatAllStash = emptyList()
            repeatAllStashSeed = null
        }
        refreshCustomLayouts()
    }

    /**
     * Tops the queue back up to [MAX_QUEUED_AUTOPLAY] AutoPlay-suggested tracks
     * ahead of whatever is currently playing. Run on every track change rather
     * than only once the queue runs dry, so a freshly played suggestion is
     * replaced by a new one appended after the ones still waiting instead of
     * everything arriving in one burst at the end of the queue.
     */
    private fun loadAutoplayForCurrentTrack() {
        val exoPlayer = player ?: return
        if (isQueueUndoRestoring(exoPlayer)) return
        if (!AppSettings.autoplay.value || exoPlayer.repeatMode == Player.REPEAT_MODE_ALL) {
            return
        }
        if (boundedContextWindow != null && !boundedAutoplayEligible(exoPlayer)) {
            return
        }
        val current = exoPlayer.currentMediaItem?.toSong() ?: return
        if (AppSettings.dontRepeatSuggestions.value) sessionSongHistory += current
        val queuedAutoplay = (exoPlayer.currentMediaItemIndex + 1 until exoPlayer.mediaItemCount)
            .count { exoPlayer.getMediaItemAt(it).fromAutoplay }
        val needed = MAX_QUEUED_AUTOPLAY - queuedAutoplay
        if (needed <= 0) return
        if (autoplaySeed == current.videoId) return
        autoplaySeed = current.videoId
        autoplayLoadJob = scope.launch {
            var remaining = needed
            var emptyRefreshesRemaining = MAX_AUTOPLAY_EMPTY_REFRESHES
            // Which song seeds the radio: this one first, then — when its radio
            // has nothing new left — the songs before it, one further back each
            // time, as the web player's watchdog does.
            var seedBack = 0
            while (isActive) {
                val activePlayer = player ?: return@launch
                if (!AppSettings.autoplay.value ||
                    activePlayer.repeatMode == Player.REPEAT_MODE_ALL ||
                    activePlayer.currentMediaItem?.mediaId != current.videoId
                ) {
                    return@launch
                }
                val queueSongs = (0 until activePlayer.mediaItemCount)
                    .map { activePlayer.getMediaItemAt(it).toSong() }
                val existing = if (AppSettings.dontRepeatSuggestions.value) {
                    queueSongs + sessionSongHistory
                } else {
                    queueSongs
                }
                val seedSong = if (seedBack == 0) {
                    current
                } else {
                    val at = activePlayer.currentMediaItemIndex - seedBack
                    if (at >= 0) activePlayer.getMediaItemAt(at).toSong() else current
                }
                val result = loadAutoplayTracks(existing, seedSong, remaining)
                val resolved = result.getOrElse {
                    TrackLog.w(
                        "Melodrift",
                        "notification autoplay failed: ${it.message}",
                        about = current.videoId,
                    )
                    emptyList()
                }
                val latestPlayer = player ?: return@launch
                if (!AppSettings.autoplay.value ||
                    latestPlayer.repeatMode == Player.REPEAT_MODE_ALL ||
                    latestPlayer.currentMediaItem?.mediaId != current.videoId
                ) {
                    return@launch
                }
                if (resolved.isNotEmpty()) {
                    // The queue may have changed while the radio request
                    // was out — a station landing behind it is the usual
                    // case — so check against what is queued now, not the
                    // snapshot the batch was picked against.
                    val queuedNow = (0 until latestPlayer.mediaItemCount)
                        .map { latestPlayer.getMediaItemAt(it).toSong() }
                    val room = MAX_QUEUED_AUTOPLAY -
                        (latestPlayer.currentMediaItemIndex + 1 until latestPlayer.mediaItemCount)
                            .count { latestPlayer.getMediaItemAt(it).fromAutoplay }
                    val fresh = resolved
                        .filterNot { song -> queuedNow.any { QueueBuilder.isSameRecording(it, song) } }
                        .take(room.coerceAtLeast(0))
                    if (fresh.isNotEmpty()) latestPlayer.addMediaItems(fresh.map { it.toMediaItem() })
                    if (AppSettings.dontRepeatSuggestions.value) sessionSongHistory += resolved
                    return@launch
                }

                // Empty and failed responses used to leave [autoplaySeed]
                // latched to this track, suppressing every later callback and
                // leaving AutoPlay visibly on with no queue. While the current
                // item is genuinely the end of the queue, make a delayed fresh
                // request. Keep it bounded: a radio with no usable unique songs
                // must not turn into a permanent background polling loop: it
                // asks again every [AUTOPLAY_WATCHDOG_MS] only while this song
                // plays at the end of the queue, and stops with it.
                val at = latestPlayer.currentMediaItemIndex
                if (at < 0 || at != latestPlayer.mediaItemCount - 1) return@launch
                if (emptyRefreshesRemaining-- > 0) {
                    delay(AUTOPLAY_EMPTY_REFRESH_DELAY_MS)
                } else {
                    delay(AUTOPLAY_WATCHDOG_MS)
                    // Paused: wait for play rather than asking on behalf of nobody.
                    while (isActive && player?.playWhenReady == false) delay(AUTOPLAY_WATCHDOG_MS)
                    // This song's radio came back with nothing new: seed from an earlier one.
                    seedBack = if (at - (seedBack + 1) >= 0) seedBack + 1 else 0
                }
                remaining = MAX_QUEUED_AUTOPLAY
            }
        }
    }

    /** AutoPlay tracks ahead of the current one as of the last queue edit. */
    private var autoplayAheadSeen = 0

    /** Re-arms AutoPlay when an external queue edit empties or shrinks its tail. */
    private fun refreshAutoplayIfQueueEmpty() {
        val exoPlayer = player ?: return
        if (isQueueUndoRestoring(exoPlayer)) return
        val aheadNow = (exoPlayer.currentMediaItemIndex + 1 until exoPlayer.mediaItemCount)
            .count { exoPlayer.getMediaItemAt(it).fromAutoplay }
        // Removing some of AutoPlay's tracks leaves a non-empty tail, which the
        // empty-tail check below misses; a shrunken tail needs topping up too.
        val tailShrank = aheadNow < autoplayAheadSeen
        autoplayAheadSeen = aheadNow
        if (!autoplayQueueNeedsRefresh(
                enabled = AppSettings.autoplay.value,
                repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
                currentIndex = exoPlayer.currentMediaItemIndex,
                itemCount = exoPlayer.mediaItemCount,
                loadInProgress = autoplayLoadJob?.isActive == true,
            ) && !(tailShrank && aheadNow < MAX_QUEUED_AUTOPLAY &&
                AppSettings.autoplay.value &&
                exoPlayer.repeatMode != Player.REPEAT_MODE_ALL &&
                autoplayLoadJob?.isActive != true)
        ) {
            return
        }
        autoplayLoadJob = null
        autoplaySeed = null
        loadAutoplayForCurrentTrack()
    }

    private fun boundedAutoplayEligible(exoPlayer: ExoPlayer): Boolean {
        val window = boundedContextWindow ?: return true
        val snapshot = boundedContextRegistry.snapshot() ?: return false
        if (snapshot.contextToken != boundedContextToken) return false
        boundedContextAnchor(exoPlayer)?.let { anchor ->
            if (window.currentCanonicalIndex != anchor) window.jumpTo(anchor)
        }
        return BoundedQueuePlanner.autoplayEligible(
            window = window,
            continuationState = snapshot.continuationState,
            repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
        )
    }

    /**
     * Takes back what AutoPlay queued and hasn't played yet — what switching
     * AutoPlay off means for a queue it has already been extending. Removed
     * from the bottom up so the indexes ahead of each removal still hold, and
     * handed back in queue order for the one caller that intends to put them
     * in again.
     */
    private fun dropAutoplayTracksFromQueue(): List<MediaItem> {
        val exoPlayer = player ?: return emptyList()
        val dropped = mutableListOf<MediaItem>()
        for (index in exoPlayer.mediaItemCount - 1 downTo exoPlayer.currentMediaItemIndex + 1) {
            val item = exoPlayer.getMediaItemAt(index)
            if (!item.fromAutoplay) continue
            dropped += item
            exoPlayer.removeMediaItem(index)
        }
        return dropped.reversed()
    }

    /** Clears the queue's AutoPlay tail for the duration of repeat-all, keeping it to put back. */
    private fun stashAutoplayTracks() {
        val exoPlayer = player ?: return
        // Only ever taken once per stretch of repeat-all: cycling
        // OFF -> ALL -> ONE -> OFF sets the mode three times, and the second
        // and third of those must not overwrite a full stash with the empty
        // queue tail the first one left behind.
        if (repeatAllStash.isNotEmpty()) return
        val dropped = dropAutoplayTracksFromQueue()
        if (dropped.isEmpty()) return
        repeatAllStash = dropped
        repeatAllStashSeed = exoPlayer.currentMediaItem?.mediaId
    }

    /**
     * Puts the stashed AutoPlay tracks back when repeat-all ends.
     *
     * Refused, rather than forced, in the cases where the stash no longer
     * describes the queue: AutoPlay switched off while the loop ran, or the
     * loop played on past the track the stash was taken behind. Both leave
     * [loadAutoplayForCurrentTrack] to fill the queue the ordinary way.
     */
    private fun restoreAutoplayTracks() {
        val exoPlayer = player ?: return
        val stashed = repeatAllStash
        val seed = repeatAllStashSeed
        repeatAllStash = emptyList()
        repeatAllStashSeed = null
        // The seed is stale now either way, so the queue can be topped up again
        // for this track — without this the guard in [loadAutoplayForCurrentTrack]
        // reads a track it has already loaded for and returns, which is how a
        // queue whose stash was refused ended up with nothing after it at all.
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        if (stashed.isEmpty() || !AppSettings.autoplay.value) return
        if (exoPlayer.currentMediaItem?.mediaId != seed) return
        // A track the listener queued by hand during the loop is not queued
        // twice for having been in the mix before it.
        val present = (0 until exoPlayer.mediaItemCount)
            .mapTo(mutableSetOf()) { exoPlayer.getMediaItemAt(it).mediaId }
        val restored = stashed.filter { it.mediaId !in present }
        if (restored.isEmpty()) return
        exoPlayer.addMediaItems(restored)
    }

    /**
     * Both players, built identically. Only [ownsSession] differs, and only at
     * construction — it moves at every handoff, see [setSessionOwner].
     *
     * They share the media source factory, so whichever one is arming reads from
     * the same on-disk cache the other is playing out of rather than
     * re-resolving a stream URL for audio that is already local.
     */
    private fun buildPlayer(
        spatial: SpatialAudioProcessor,
        equalizer: EqualizerProcessor,
        filter: TransitionFilterProcessor,
        loudness: LoudnessProcessor,
        karaoke: KaraokeProcessor,
        ownsSession: Boolean,
    ): ExoPlayer = ExoPlayer.Builder(this)
        .setRenderersFactory(silenceSkippingRenderers(spatial, equalizer, filter, loudness, karaoke))
        .setMediaSourceFactory(requireNotNull(mediaSourceFactory))
        .setLoadControl(farBufferingLoadControl())
        .setAudioAttributes(AUDIO_ATTRIBUTES, /* handleAudioFocus = */ ownsSession)
        .setHandleAudioBecomingNoisy(ownsSession)
        // Keeps the CPU awake while this player is playing. Normal output gets
        // that from Android's audio server, but direct USB and AAudio exclusive
        // feed the DAC from this process, and without it a screen-off phone
        // suspends mid-track and the stream underruns.
        .setWakeMode(C.WAKE_MODE_LOCAL)
        // Back restarts the track once you're this far into it; only a
        // press before that steps to the previous one.
        .setMaxSeekToPreviousPositionMs(BACK_RESTARTS_AFTER_MS)
        .build()

    /**
     * Moves the session onto the player the crossfade has just started the
     * incoming track on. This is the whole of the handoff: no seek, no
     * re-buffer, and no audio rendered twice.
     *
     * Order matters in one place — focus is released on the outgoing player
     * *before* the incoming one asks for it, so the app never holds two focus
     * requests at once and never briefly holds none.
     */
    private fun adoptPlayer(outgoing: ExoPlayer, incoming: ExoPlayer) {
        setSessionOwner(outgoing, owns = false)
        setSessionOwner(incoming, owns = true)

        outgoing.removeListener(playbackListener)
        outgoing.removeAnalyticsListener(formatListener)
        // The fields move before the listeners are attached, so anything the
        // first callback reads already describes the new arrangement.
        player = incoming
        spare = outgoing
        val heldFilter = activeFilter
        activeFilter = spareFilter
        spareFilter = heldFilter
        incoming.addListener(playbackListener)
        incoming.addAnalyticsListener(formatListener)
        val format = incoming.audioFormat
        activeTrackIsDolbyAtmos = NerdStats.isDolbyAtmosMime(format?.sampleMimeType)
        currentAudioInputFormat = format
        applySpatialAudioEnabled()
        publishNerdStats()
        applyOutputRoute()

        switchSessionPlayer(incoming, requireNotNull(crossfade))

        // The queue moving on used to arrive here as an item transition on the
        // one player that owned the queue. It cannot any more — the incoming
        // track started as its own player's *first* item, which fires on a
        // player nothing was listening to yet — so the bookkeeping that hung off
        // that callback is driven explicitly instead. Without this the crossfade
        // would silently stop scrobbling, stop writing history, stop honouring
        // "sleep after this song" and stop reading ahead.
        onTrackBecameCurrent(
            incoming.currentMediaItem,
            previousEnded = true,
            reason = Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
            alreadyAudible = true,
        )
        // A blended advance never reaches the listener-driven prune above: do
        // it here so consumed USER_QUEUE rows cannot be replayed by repeat-all.
        QueueCoordinator.consumePlayedUserQueue(incoming)

        // A crossfade starts the incoming item on the player that was idle, so
        // it never delivers onMediaItemTransition to playbackListener. Keep
        // AutoPlay's refill on the same track-change path as the ordinary
        // player transition: otherwise the initial suggestions are consumed
        // one by one and a long background session eventually runs dry.
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        loadAutoplayForCurrentTrack()
    }

    /**
     * Only one player may handle audio focus at a time.
     *
     * Two focus-handling players in one process fight each other: the standby
     * taking focus as it starts would have Media3 pause the player that lost it,
     * cutting the outgoing track dead instead of fading it. Focus follows the
     * session, and so does "becoming noisy" — unplugging headphones should pause
     * the song you are listening to, which is whichever one the session is on.
     */
    private fun setSessionOwner(target: ExoPlayer, owns: Boolean) {
        target.setAudioAttributes(AUDIO_ATTRIBUTES, /* handleAudioFocus = */ owns)
        target.setHandleAudioBecomingNoisy(owns)
    }

    /**
     * Publishes the standard music-session lifecycle used by system and
     * third-party audio controllers. Keep the session open while playback is
     * preparing as well as while it is audible, so an effect can attach before
     * the first decoded buffer reaches the output device.
     */
    private fun updateAudioEffectSession(activePlayer: ExoPlayer) {
        val sessionId = activePlayer.audioSessionId
        val shouldAdvertise = activePlayer.playWhenReady &&
            (activePlayer.playbackState == Player.STATE_BUFFERING ||
                activePlayer.playbackState == Player.STATE_READY) &&
            sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId > 0

        if (!shouldAdvertise) {
            closeAudioEffectSession()
            return
        }
        if (advertisedAudioEffectSessionId == sessionId) return

        closeAudioEffectSession()
        advertisedAudioEffectSessionId = sessionId
        sendBroadcast(
            Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            },
        )
    }

    private fun closeAudioEffectSession() {
        val sessionId = advertisedAudioEffectSessionId
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) return

        advertisedAudioEffectSessionId = C.AUDIO_SESSION_ID_UNSET
        sendBroadcast(
            Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
            },
        )
    }

    /**
     * Where a tap on the session lands. Media3 uses this both as the media
     * notification's contentIntent and as the session activity handed to the
     * platform MediaSession.
     *
     * This is not cosmetic on One UI: Samsung's Now Bar / Live Notification
     * chip is a launcher for the session, so a session that advertises nowhere
     * to go is skipped and only the plain shade notification survives. Same
     * reason the notification itself was previously un-tappable.
     */
    private fun sessionActivity(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            // MainActivity is singleTask, so this resumes the existing task
            // rather than stacking a second copy of the UI.
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun onTrackBecameCurrent(
        mediaItem: MediaItem?,
        previousEnded: Boolean,
        reason: Int,
        alreadyAudible: Boolean = false,
    ) {
        val exoPlayer = player ?: return
        // Another song: Karaoke goes off, and [syncKaraoke] below takes the cut out.
        if (AppSettings.karaokeEnabled.value && karaokeSongId != null && mediaItem?.mediaId != karaokeSongId) {
            AppSettings.karaokeEnabled.value = false
        }
        syncKaraoke()
        syncBoundedContextCursor(exoPlayer, mediaItem)
        if (boundedContextWindow != null) {
            saveBoundedContextSnapshot(exoPlayer)
        }
        currentAudioInputFormat = null
        NerdStats.onTrackTransition(mediaItem?.mediaId)
        AudioOutputStatus.onTrackTransition()
        mediaItem?.mediaId?.let { id ->
            resolveLocalBitrate(id, mediaItem)
        }

        activeTrackIsDolbyAtmos = false
        applySpatialAudioEnabled()

        setupLoudness(mediaItem?.mediaId)

        // Keep a real, bounded history in the player rather than merely hiding
        // old rows in Compose. MediaController mirrors the playlist across the
        // session boundary, persistence snapshots it, and crossfade duplicates
        // it onto the standby player, so letting completed entries accumulate
        // made every one of those paths progressively more expensive.
        val expiredHistory = queueHistoryTrimCount(exoPlayer.currentMediaItemIndex)
        if (expiredHistory > 0 && !isQueueUndoRestoring(exoPlayer)) {
            if (boundedContextWindow != null) {
                // In bounded mode the logical QueueWindow owns repeat/cycle
                // state. The player timeline only retains the recent history;
                // rotating expired rows would reintroduce them ahead of the
                // logical cursor and make a cycle look unconsumed.
                exoPlayer.removeMediaItems(0, expiredHistory)
            } else if (exoPlayer.repeatMode == Player.REPEAT_MODE_ALL) {
                // Repeat-all still means the whole queue. Rotate history that
                // has fallen out of the visible 25-song window to the end
                // instead of deleting it; it becomes upcoming again in the
                // same order and the loop can continue indefinitely.
                exoPlayer.rotateExpiredHistory(expiredHistory)
            } else {
                exoPlayer.removeMediaItems(0, expiredHistory)
            }
        }
        scheduleBoundedContextTopUp()
        val becameCurrent = mediaItem?.mediaId
        if (becameCurrent == null || becameCurrent != retryingMediaId) {
            recoveries.clear()
        }
        retryingMediaId = null

        trackSelectedAt = if (alreadyAudible) null else SystemClock.elapsedRealtime()
        if (alreadyAudible) {
            TrackLog.d(
                "Melodrift",
                "TIMING first audio: 0ms, the crossfade covered it",
                about = mediaItem?.mediaId,
            )
            audibleMediaId = mediaItem?.mediaId
            consecutiveErrorSkips = 0
        }
        TrackLog.d(
            "Melodrift",
            "TIMING track selected: ${mediaItem?.mediaId} (reason=$reason)",
            about = mediaItem?.mediaId,
        )

        lastPositionSeconds = 0

        // Local listening record, which needs the transition even when the track
        // id doesn't change: repeat-one plays the same song again, and without
        // this the second play through is a continuation of the first and is
        // never counted.
        ListeningRecorder.onTrackTransition(previousEnded = previousEnded)
        ListeningRecorder.onStopped()

        scrobbleManager?.onSongStop()
        pauseListenBrainzProgress()
        submitListenBrainzIfEligible(endedNaturally = previousEnded, targetScope = scope)

        val newSong = mediaItem?.toSong()
        val durationMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L }
        val activeNow = exoPlayer.isPlaying || alreadyAudible
        if (activeNow && newSong != null) {
            scrobbleManager?.onSongStart(newSong, durationMs)
            listenBrainzSong = newSong
            listenBrainzStartMs = System.currentTimeMillis()
            listenBrainzDurationMs = durationMs
            listenBrainzAccumulatedPlayMs = 0L
            listenBrainzLastResumeElapsedMs = SystemClock.elapsedRealtime()
            listenBrainzSubmittedStartMs = 0L
            submitListenBrainzPlayingNow(
                song = newSong,
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                durationMs = durationMs,
            )
        } else {
            listenBrainzSong = newSong
            listenBrainzStartMs = 0L
            listenBrainzDurationMs = durationMs
            listenBrainzAccumulatedPlayMs = 0L
            listenBrainzLastResumeElapsedMs = 0L
            listenBrainzSubmittedStartMs = 0L
        }

        NerdStats.current.value = null

        // "Sleep after this song": the queue moving on by itself is the
        // moment the track the user meant has finished. REPEAT counts
        // too, or the timer would never fire with repeat-one on.
        if (previousEnded && SleepTimer.afterTrack.value) {
            pauseActiveForSleep()
            SleepTimer.cancel()
        }
        savePlaybackState(exoPlayer)
        // Covers crossfades too: a blended advance never reaches
        // onMediaItemTransition, and [adoptPlayer] calls this handler by hand.
        publishWidgetState()
        loadLyricsForCurrentTrack()
        if (exoPlayer.isPlaying) startLyricsTicker()
    }

    /**
     * How many times each track has been picked up off the floor, so a file
     * that fails the same way every time stops rather than loops. Reset when
     * the queue genuinely moves on, not when a track merely re-prepares.
     */
    private val recoveries = mutableMapOf<String, Int>()

    /**
     * The track [recoverFrom] is about to seek-and-prepare, so that the
     * transition its own retry may fire can be told from the queue moving on or
     * the listener asking again — see [onTrackBecameCurrent].
     */
    private var retryingMediaId: String? = null

    /** Retries a failed local file briefly or moves past an unreadable item. */
    private fun recoverFrom(error: PlaybackException, player: ExoPlayer) {
        val item = player.currentMediaItem ?: return
        val mediaId = item.mediaId
        val position = player.currentPosition.coerceAtLeast(0L)
        val attempts = recoveries.getOrDefault(mediaId, 0) + 1
        recoveries[mediaId] = attempts
        TrackLog.w(
            "Melodrift",
            "playback failed for $mediaId at ${position}ms (${error.errorCodeName}), attempt $attempts",
            error,
            about = mediaId,
        )
        val givingUp = attempts > MAX_RECOVERIES || error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
        val neverStarted = audibleMediaId != mediaId
        scope.launch(TrackLog.about(mediaId)) {
            delay(RECOVERY_DELAY_MS)
            if (givingUp) {
                skipReason(error, neverStarted, attempts)?.let { reason ->
                    withContext(Dispatchers.Main) { skipPastUnplayable(mediaId, reason) }
                }
                return@launch
            }
            withContext(Dispatchers.Main) {
                val active = this@PlaybackService.player ?: return@withContext
                if (active.currentMediaItem?.mediaId != mediaId) return@withContext
                TrackLog.d("Melodrift", "retrying $mediaId from ${position}ms")
                retryingMediaId = mediaId
                active.seekTo(active.currentMediaItemIndex, position)
                active.prepare()
            }
        }
    }

    private fun skipReason(
        error: PlaybackException,
        neverStarted: Boolean,
        attempts: Int,
    ): String? {
        if (!neverStarted) return null
        if (consecutiveErrorSkips >= MAX_CONSECUTIVE_SKIPS) {
            TrackLog.w(
                "Melodrift",
                "$MAX_CONSECUTIVE_SKIPS tracks in a row failed to start — stopping here",
            )
            return null
        }
        consecutiveErrorSkips++
        return "failed to start after $attempts attempts (${error.errorCodeName})"
    }

    private fun skipPastUnplayable(mediaId: String, reason: String) {
        val exoPlayer = player ?: return
        if (exoPlayer.currentMediaItem?.mediaId != mediaId) return
        if (!exoPlayer.hasNextMediaItem()) {
            TrackLog.w("Melodrift", "$reason — and nothing after it in the queue", about = mediaId)
            return
        }
        TrackLog.w("Melodrift", "$reason — skipping to the next track", about = mediaId)
        exoPlayer.seekToNextMediaItem()
        exoPlayer.prepare()
    }

    /**
     * Depth, rate and channel count for one stream, taken from the stream.
     *
     * Kept as a value rather than read field-by-field off [Format] because
     * for some containers the fields are not all in the same place — see
     * [measure].
     */
    private class Measured(
        val sampleRateHz: Int?,
        val channels: Int?,
        val bitDepth: Int?,
    ) {
        /**
         * What the samples cost per second once decoded, in kbps.
         *
         * `16-bit · 44.1 kHz · stereo` is 1411, `24-bit · 96 kHz · stereo` is
         * 4608 — the figures Tidal, Qobuz and Apple Music all put next to a
         * lossless track, and the only bitrate that means anything for one.
         * A FLAC's *compressed* rate is a property of how compressible that
         * particular recording was, so two copies of the same master at the
         * same quality report different numbers and the comparison the reader
         * is trying to make doesn't survive it.
         *
         * Null unless all three are known: two thirds of this product is not
         * a bitrate.
         */
        val pcmBitrateKbps: Int?
            get() {
                val depth = bitDepth ?: return null
                val rate = sampleRateHz ?: return null
                val ch = channels ?: return null
                return (depth.toLong() * rate * ch / 1000).toInt().takeIf { it > 0 }
            }
    }

    /**
     * What the renderer was handed, with the gaps its container left filled in
     * from the stream's own header.
     *
     * A container is free not to state any of this, and one in use here
     * doesn't: Tidal's FLAC arrives inside MP4, whose audio sample entry
     * carries the sample rate as a 16.16 fixed-point field and is written
     * zero, the escape the FLAC-in-ISOBMFF spec allows precisely because the
     * real figure lives in the `dfLa` box below it. Media3 passes that box
     * through as initialization data without folding it back into the
     * `Format`, so `sampleRate` reached the stats line as 0 and `pcmEncoding`
     * as unset — `audio/flac 0.0kHz ?-bit`, on a track that is plain
     * 16-bit/44.1kHz and displayed as such everywhere else.
     *
     * Every figure here still comes from the bytes being decoded. This is not
     * a fallback to what a source claimed; it is the same stream read at the
     * one layer that always states it, because a FLAC frame cannot be decoded
     * without it.
     */
    private fun Format.measure(): Measured {
        val streamInfo = flacStreamInfo()
        // The renderer's PCM encoding first: it is the one that would show a
        // 24-bit master being truncated on the way to the sink, which is the
        // whole reason the figure is on screen. STREAMINFO describes the file,
        // so it can only answer what the file holds.
        //
        // Float is the exception, and has to be, because it is a carrier
        // rather than a measurement. `MediaCodecAudioRenderer.getMediaFormat`
        // asks the decoder for float output whenever the sink reports it can
        // take one, so a plain 16-bit/44.1kHz file comes back through this
        // path reading 32-bit exactly as readily as a master does — and then
        // gets called Hi-Res Lossless, and wears the shine under the
        // transport, on the strength of the container it happened to travel
        // in. Nothing about a float buffer says how many bits were in the
        // samples poured into it, so it is not asked.
        val rendererDepth = if (pcmEncoding == C.ENCODING_PCM_FLOAT) null else bitDepthOf(pcmEncoding)
        return Measured(
            sampleRateHz = sampleRate.takeIf { it > 0 } ?: streamInfo?.sampleRateHz,
            channels = channelCount.takeIf { it > 0 } ?: streamInfo?.channels,
            bitDepth = rendererDepth ?: streamInfo?.bitDepth,
        )
    }

    /** Sample rate, channel count and bit depth as a FLAC STREAMINFO block states them. */
    private class FlacStreamInfo(val sampleRateHz: Int, val channels: Int, val bitDepth: Int)

    /**
     * The STREAMINFO block carried in this format's initialization data, for a
     * FLAC stream that has one.
     *
     * The offset is found rather than assumed. Media3 hands the block over
     * with a `fLaC` marker in front of it from both the MP4 and the raw path,
     * but that is its business and not something worth depending on, so all
     * three shapes — marker, bare block header, bare body — are recognised by
     * looking for the header itself: a metadata block type of 0 (STREAMINFO)
     * followed by a 24-bit length of 34.
     */
    private fun Format.flacStreamInfo(): FlacStreamInfo? {
        if (sampleMimeType != MimeTypes.AUDIO_FLAC) return null
        val data = initializationData.firstOrNull() ?: return null
        fun byteAt(i: Int) = data[i].toInt() and 0xFF
        fun headerAt(i: Int) = data.size > i + 3 &&
            (byteAt(i) and 0x7F) == 0 &&
            byteAt(i + 1) == 0 && byteAt(i + 2) == 0 && byteAt(i + 3) == STREAM_INFO_BYTES
        val body = when {
            data.size >= 4 && String(data, 0, 4, Charsets.US_ASCII) == "fLaC" ->
                if (headerAt(4)) 8 else 4
            headerAt(0) -> 4
            else -> 0
        }
        if (data.size < body + STREAM_INFO_BYTES) return null
        fun at(i: Int) = byteAt(body + i)
        // STREAMINFO opens with two 16-bit block sizes and two 24-bit frame
        // sizes — ten bytes — and then packs, without alignment, a 20-bit
        // sample rate, a 3-bit channel count and a 5-bit sample depth, the
        // last two both stored one less than they mean.
        val sampleRate = (at(10) shl 12) or (at(11) shl 4) or (at(12) shr 4)
        val channels = ((at(12) shr 1) and 0x07) + 1
        val bitDepth = (((at(12) and 0x01) shl 4) or (at(13) shr 4)) + 1
        return FlacStreamInfo(sampleRate, channels, bitDepth).takeIf { sampleRate > 0 }
    }

    /**
     * Publishes what the decoder is really being fed, for "stats for nerds"
     * and for the quality badge above it.
     *
     * Everything the badge is decided on is measured off the stream in hand —
     * see [Measured] and [NerdStats.Snapshot.isLossless]. What a source said
     * it was about to send is carried alongside as [NerdStats.Snapshot.claimed]
     * and used for nothing but the mismatch note, because a claim is the one
     * thing that stays true after the stream it described has stopped playing.
     *
     * Bitrate is the awkward one. A lossless stream gets the rate its samples
     * decode to, which is a product of three figures already measured and is
     * the number a listener can compare between tracks. A lossy one gets the
     * container's, when the container states it — YouTube's WebM and MP4 do
     * not, so [Format.bitrate] arrives as `NO_VALUE` and the honest figure is
     * whatever named this stream instead. The source's own figure comes ahead
     * of YouTube's because a track can have both: one resolved through YouTube
     * and then upgraded to a module stream mid-song has a stale 160 sitting in
     * [NerdStats.pickedBitrateKbps] describing audio that stopped playing
     * several seconds ago. Anything still unknown is left null for the UI to
     * omit — better a shorter line than a made-up number.
     */
    private fun isLocalPlayback(mediaId: String, mediaItem: MediaItem?): Boolean {
        if (mediaId.startsWith("content://") || mediaId.startsWith("file://") || mediaId.startsWith("/")) {
            return true
        }
        val uri = mediaItem?.localConfiguration?.uri
        if (uri != null && (uri.scheme == "file" || uri.scheme == "content")) {
            return true
        }
        val requestUri = mediaItem?.requestMetadata?.mediaUri
        if (requestUri != null && (requestUri.scheme == "file" || requestUri.scheme == "content")) {
            return true
        }
        val extras = mediaItem?.mediaMetadata?.extras
        val localUri = extras?.getString(EXTRA_LOCAL_URI)
        if (!localUri.isNullOrBlank() && (localUri.startsWith("content://") || localUri.startsWith("file://"))) {
            return true
        }
        val localPath = extras?.getString(EXTRA_LOCAL_PATH)
        if (!localPath.isNullOrBlank()) {
            return true
        }
        return false
    }

    private fun currentSourceName(mediaId: String?, mediaItem: MediaItem?): String? {
        val id = mediaId ?: return null
        return if (isLocalPlayback(id, mediaItem)) "Local Storage" else "Unknown"
    }

    private fun resolveLocalUri(mediaId: String, mediaItem: MediaItem?): Uri? {
        val directUriStr = when {
            mediaId.startsWith("content://") || mediaId.startsWith("file://") -> mediaId
            mediaId.startsWith("/") -> "file://$mediaId"
            else -> null
        }
        if (directUriStr != null) return Uri.parse(directUriStr)

        val localConfigUri = mediaItem?.localConfiguration?.uri
        if (localConfigUri != null && (localConfigUri.scheme == "file" || localConfigUri.scheme == "content")) {
            return localConfigUri
        }

        val requestUri = mediaItem?.requestMetadata?.mediaUri
        if (requestUri != null && (requestUri.scheme == "file" || requestUri.scheme == "content")) {
            return requestUri
        }

        val extras = mediaItem?.mediaMetadata?.extras
        val localUriStr = extras?.getString(EXTRA_LOCAL_URI)
        if (!localUriStr.isNullOrBlank()) {
            return Uri.parse(localUriStr)
        }

        val localPath = extras?.getString(EXTRA_LOCAL_PATH)
        if (!localPath.isNullOrBlank()) {
            return Uri.fromFile(java.io.File(localPath))
        }

        return null
    }

    private fun resolveLocalBitrate(mediaId: String, mediaItem: MediaItem?) {
        if (!isLocalPlayback(mediaId, mediaItem)) return
        if (localBitrateCache.containsKey(mediaId)) return

        val uri = resolveLocalUri(mediaId, mediaItem) ?: return
        scope.launch(Dispatchers.IO) {
            val kbps = runCatching {
                val retriever = MediaMetadataRetriever()
                var bps: Long? = null
                var durMs: Long? = null
                try {
                    retriever.setDataSource(this@PlaybackService, uri)
                    bps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()
                    durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                } finally {
                    retriever.release()
                }

                if (bps != null && bps > 0) {
                    ((bps + 500L) / 1000L).toInt()
                } else if (durMs != null && durMs > 0) {
                    val sizeBytes = when (uri.scheme) {
                        "file" -> uri.path?.let { java.io.File(it).length() }
                        "content" -> contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
                        else -> null
                    }
                    if (sizeBytes != null && sizeBytes > 0) {
                        ((sizeBytes * 8000L) / durMs / 1000L).toInt().takeIf { it > 0 }
                    } else null
                } else null
            }.getOrNull()

            if (kbps != null && kbps > 0) {
                localBitrateCache[mediaId] = kbps
                withContext(Dispatchers.Main) {
                    if (player?.currentMediaItem?.mediaId == mediaId) {
                        publishNerdStats()
                    }
                }
            }
        }
    }

    private fun publishNerdStats() {
        val player = player ?: return
        val format = player.audioFormat
        val mediaId = player.currentMediaItem?.mediaId
        val generation = NerdStats.currentGeneration
        val measured = format?.measure()
        // DSD reaches the renderer already decimated to PCM (DsdExtractor), so
        // its sample mime is `audio/raw`; the extractor leaves `dsd64` and the
        // like in `codecs`, and that is the name worth showing — with the DSD
        // stream's own bitrate and rate (2.8224 MHz for DSD64) rather than the
        // 176.4 kHz PCM it became.
        val dsd = format?.codecs?.takeIf { it.startsWith("dsd") }
        val dsdRateHz = dsd?.removePrefix("dsd")?.toIntOrNull()?.times(44_100)
        val isLossless = dsd != null || NerdStats.isLosslessMime(format?.sampleMimeType)
        val isRawPcm = NerdStats.isRawPcm(format?.sampleMimeType)
        val pcmDataRate = measured?.pcmBitrateKbps

        val (bitrate, provenance) = when {
            format?.averageBitrate != null && format.averageBitrate > 0 ->
                Pair((format.averageBitrate + 500) / 1000, TelemetryProvenance.AUTHORITATIVE)
            format?.bitrate != null && format.bitrate > 0 ->
                Pair((format.bitrate + 500) / 1000, TelemetryProvenance.AUTHORITATIVE)
            mediaId != null && localBitrateCache.containsKey(mediaId) ->
                Pair(localBitrateCache[mediaId], TelemetryProvenance.AUTHORITATIVE)
            dsd == null && isRawPcm && pcmDataRate != null ->
                Pair(pcmDataRate, TelemetryProvenance.DERIVED)
            else -> Pair(null, TelemetryProvenance.UNKNOWN)
        }

        NerdStats.publish(NerdStats.Snapshot(
            mimeType = dsd?.let { "audio/$it" } ?: format?.sampleMimeType,
            bitrateKbps = bitrate,
            bitrateProvenance = provenance,
            pcmDataRateKbps = if (isLossless) pcmDataRate else null,
            sampleRateHz = dsdRateHz ?: measured?.sampleRateHz,
            channels = measured?.channels,
            bitDepth = if (dsd != null) 1 else if (isLossless) measured?.bitDepth else null,
            claimed = null,
            sourceName = currentSourceName(mediaId, player.currentMediaItem),
            container = when (format?.containerMimeType) {
                "audio/x-dsf" -> "DSF"
                "audio/x-dff" -> "DFF"
                else -> null
            },
            mediaId = mediaId,
        ), expectedGeneration = generation)
    }

    /** Serialize only the bounded window needed for a future cold-start resume. */
    private fun saveQueueSnapshot(player: ExoPlayer) {
        if (player.mediaItemCount == 0) {
            persistedQueueStart = 0
            LastPlayed.clear()
            BoundedContextPersistence.clear()
            return
        }
        val range = LastPlayed.window(player.mediaItemCount, player.currentMediaItemIndex)
        if (range.isEmpty()) return
        persistedQueueStart = range.first
        LastPlayed.saveQueue(
            songs = range.map { player.getMediaItemAt(it).toSong() },
            index = player.currentMediaItemIndex - range.first,
        )
        saveBoundedContextSnapshot(player)
        savePlaybackState(player)
    }

    /** Make the newly installed radio queue the durable cold-start boundary. */
    private fun saveQueueSnapshotImmediately(player: ExoPlayer) {
        if (player.mediaItemCount == 0) {
            persistedQueueStart = 0
            LastPlayed.clearImmediately()
            BoundedContextPersistence.clearImmediately()
            return
        }
        val range = LastPlayed.window(player.mediaItemCount, player.currentMediaItemIndex)
        persistedQueueStart = range.first
        LastPlayed.saveQueueImmediately(
            songs = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toSong() },
            index = player.currentMediaItemIndex,
            positionMs = player.currentPosition,
        )
        saveBoundedContextSnapshot(player, immediately = true)
    }

    /** Capture logical state and only the materialized bounded projection. */
    private fun saveBoundedContextSnapshot(player: ExoPlayer, immediately: Boolean = false) {
        val window = boundedContextWindow ?: return
        val context = boundedContextRegistry.snapshot() ?: return
        val source = boundedContextSource ?: return
        if (context.contextToken != boundedContextToken || context.songs.isEmpty()) return
        val currentIndex = safeCurrentIndex(player.currentMediaItemIndex, player.mediaItemCount)
        val range = LastPlayed.window(player.mediaItemCount, currentIndex)
        if (range.isEmpty()) return
        val entries = range.map { index ->
            val item = player.getMediaItemAt(index)
            BoundedContextPersistence.Entry(
                song = item.toSong(),
                canonicalIndex = if (item.queueTier == QueueTier.CONTEXT) item.canonicalIndex else null,
                cycleId = if (item.queueTier == QueueTier.CONTEXT) item.contextCycleId else null,
            )
        }
        val state = BoundedContextPersistence.State(
            context = context,
            source = source,
            window = window.snapshot(),
            entries = entries,
            currentIndex = currentIndex - range.first,
            positionMs = player.currentPosition,
        )
        if (immediately) BoundedContextPersistence.saveImmediately(state) else BoundedContextPersistence.save(state)
    }

    /** Drop every service-side reference that could resurrect the former queue. */
    private fun beginRadioQueue() {
        crossfade?.onSkipRequested()
        clearBoundedContext()
        autoplayLoadJob?.cancel()
        autoplayLoadJob = null
        autoplaySeed = null
        repeatAllStash = emptyList()
        repeatAllStashSeed = null
        sessionSongHistory.clear()
        persistedQueueStart = 0
        LastPlayed.clearImmediately()
    }

    /** Persist index and position without touching or serializing queue contents. */
    private fun savePlaybackState(player: ExoPlayer) {
        if (player.mediaItemCount == 0) return
        if (boundedContextWindow != null) {
            BoundedContextPersistence.savePlaybackState(
                currentEntryId = player.currentMediaItem?.queueEntryId,
                positionMs = player.currentPosition,
            )
        }
        LastPlayed.savePlaybackState(
            index = player.currentMediaItemIndex - persistedQueueStart,
            positionMs = player.currentPosition,
        )
    }

    /** Restore the bounded queue without preparing or resolving a stream. */
    private fun restoreLastQueue(player: ExoPlayer): Boolean {
        val last = LastPlayed.load() ?: return false
        persistedQueueStart = 0
        player.setMediaItems(last.songs.map { it.toMediaItem() }, last.index, last.positionMs)
        return true
    }

    /**
     * Restore the logical bounded context first, falling back to the unchanged
     * LastPlayed physical snapshot when the new record is absent or unsafe.
     */
    private fun restoreBoundedQueueOrLast(player: ExoPlayer): Boolean {
        val persisted = BoundedContextPersistence.load()
        if (persisted != null && restoreBoundedQueue(player, persisted)) return true
        if (persisted != null) BoundedContextPersistence.clearImmediately()
        return restoreLastQueue(player)
    }

    private fun restoreBoundedQueue(
        exoPlayer: ExoPlayer,
        persisted: BoundedContextPersistence.State,
    ): Boolean {
        val projected = BoundedContextPersistence.restoreProjection(
            persisted,
            repeatAll = exoPlayer.repeatMode == Player.REPEAT_MODE_ALL,
        ) ?: return false
        val restoredWindow = runCatching { QueueWindow.restore(projected.window) }.getOrNull()
            ?: return false
        if (restoredWindow.canonicalSize != projected.context.songs.size) return false
        val restoredCurrent = restoredWindow.currentCanonicalIndex ?: return false
        if (projected.currentIndex !in projected.entries.indices) return false

        val restoredContext = runCatching {
            boundedContextRegistry.restore(projected.context)
        }.getOrNull() ?: return false
        if (restoredContext.songs.isEmpty()) return false

        val contextToken = restoredContext.contextToken
        val canonicalMediaItems = restoredContext.songs.mapIndexed { index, song ->
            val canonical = song.copy(queueEntryId = "context:$contextToken:$index")
            QueueShuffle.withQueueMetadata(
                canonical.toMediaItem(),
                newEntryId = canonical.queueEntryId,
                newCanonicalIndex = index,
                newTier = QueueTier.CONTEXT,
            )
        }
        QueueShuffle.setCanonicalContext(canonicalMediaItems)

        val items = projected.entries.map { entry ->
            val canonicalIndex = entry.canonicalIndex
            if (canonicalIndex == null) {
                entry.song.toMediaItem()
            } else {
                boundedMediaItem(
                    entry.song.copy(queueTier = QueueTier.CONTEXT),
                    canonicalIndex,
                    entry.cycleId ?: restoredWindow.cycleId,
                )
            }
        }
        if (items.size != projected.entries.size) return false

        boundedContextWindow = restoredWindow
        boundedContextToken = contextToken
        boundedContextSource = persisted.source
        boundedContextRequest = BoundedContextRequests.restore(
            BoundedContextRequests.Request(
                songs = restoredContext.songs,
                startIndex = restoredCurrent,
                source = persisted.source,
                continuationToken = restoredContext.continuationToken,
                shuffle = restoredWindow.isShuffleEnabled,
            ),
        )
        boundedEditState = BoundedQueueEdits.invalidateContext(boundedEditState)
        persistedQueueStart = 0
        exoPlayer.setMediaItems(items, projected.currentIndex, projected.positionMs)
        startBoundedContinuationLoading(contextToken)
        return true
    }

    /**
     * PCM sample depth the renderer settled on, in bits.
     *
     * This is the figure that decides whether a hi-res file is being played as
     * one. A 24-bit FLAC whose renderer reports 16-bit PCM has been truncated
     * somewhere between the decoder and the sink, and no other number on the
     * stats line would show it — the sample rate and the codec both survive
     * that unharmed.
     *
     * `ENCODING_INVALID` and `NO_VALUE` mean the renderer hasn't said, which is
     * common for pass-through and for formats decoded straight to float, and
     * is reported as unknown rather than as a failure.
     */
    private fun bitDepthOf(pcmEncoding: Int): Int? = when (pcmEncoding) {
        C.ENCODING_PCM_8BIT -> 8
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 16
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> 32
        C.ENCODING_PCM_FLOAT -> 32
        else -> null
    }

    /**
     * Tell the home-screen widgets what is playing.
     *
     * Kept out of [saveQueue] even though every caller does both: that one also
     * runs from the per-second sampler in [reportProgress], and pushing a bitmap
     * to the launcher once a second would be a lot of work to redraw the same
     * picture.
     *
     * [playing] overrides what the player reports, for the one caller that knows
     * better than it does — teardown, where the player is still nominally set to
     * play right up to the moment it is released.
     */
    private fun publishWidgetState(playing: Boolean? = null) {
        val exoPlayer = player
        val song = exoPlayer?.currentMediaItem?.toSong()
        if (song == null) {
            // Clearing the queue is a real state: do not leave the launcher
            // and the watch showing the last track's controls forever.
            MediaWidgetSnapshot.save(this, MediaWidgetSnapshot.EMPTY)
            return
        }
        val liked = (if (song.localUri != null) OfflinePlaylists.isLiked(song) else null)
            ?: MediaWidgetSnapshot.load(this).takeIf { it.mediaId == song.videoId }?.isLiked
            ?: false
        val reported: Player = mediaSession?.player ?: exoPlayer
        val snapshot = MediaWidgetSnapshot(
            mediaId = song.videoId,
            title = song.title,
            artist = song.artist,
            artworkUrl = song.thumbnailUrl,
            // playWhenReady, not isPlaying — see MediaWidgetSnapshot.isPlaying.
            // Through the session player, which answers for Cast or the watch
            // while one of them is the speaker.
            isPlaying = playing ?: reported.playWhenReady,
            hasPrevious = exoPlayer.hasPreviousMediaItem(),
            hasNext = exoPlayer.hasNextMediaItem(),
            isLiked = liked,
            canLike = canLike(exoPlayer.currentMediaItem),
            shuffleEnabled = QueueShuffle.enabled.value,
        )
        MediaWidgetSnapshot.save(this, snapshot)
        MediaWidget.refresh(this)
    }

    /** Samples listening stats, widget/playback state, and nerd stats while playing. */
    private fun reportProgress() {
        scope.launch {
            while (isActive) {
                val player = this@PlaybackService.player
                if (player != null && player.isPlaying) {
                    lastPositionSeconds = player.currentPosition / 1000
                    player.currentMediaItem?.toSong()?.let {
                        ListeningRecorder.onSample(it, player.duration)
                    }
                    savePlaybackState(player)
                    publishNerdStats()
                }
                delay(PROGRESS_SAMPLE_MS)
            }
        }
    }

    /**
     * Pause when the sleep timer runs out.
     *
     * `collectLatest` is what makes re-setting the timer work: the pending wait
     * is cancelled and restarted on the new deadline instead of both firing.
     */
    /**
     * Pauses through the session wrapper, so a sleep timer stops whichever
     * destination is actually sounding: the phone, Cast, or the watch.
     */
    private fun pauseActiveForSleep() {
        sleepPauseTarget(mediaSession?.player, player)?.pause()
    }

    private fun watchSleepTimer() {
        scope.launch {
            SleepTimer.deadline.collectLatest { deadline ->
                if (deadline == null) return@collectLatest
                // The player this timer turned down, if it did. Only that one
                // is turned back up: the crossfade owns both players' volume
                // the rest of the time, and resetting it whenever a timer is
                // cancelled or reset would cut into a fade it is running.
                var faded: ExoPlayer? = null
                try {
                    val fadeDurationMs = if (AppSettings.sleepTimerFadeOut.value) SleepTimer.FADE_OUT_DURATION_MS else 0L
                    val totalRemaining = deadline - SystemClock.elapsedRealtime()
                    val waitBeforeFade = (totalRemaining - fadeDurationMs).coerceAtLeast(0L)
                    if (waitBeforeFade > 0) delay(waitBeforeFade)

                    val remainingBeforeFade = deadline - SystemClock.elapsedRealtime()
                    if (fadeDurationMs > 0 && remainingBeforeFade > 0) {
                        val fadeStart = SystemClock.elapsedRealtime()
                        val actualDuration = remainingBeforeFade.coerceAtMost(fadeDurationMs)
                        while (true) {
                            val elapsed = SystemClock.elapsedRealtime() - fadeStart
                            val remaining = (actualDuration - elapsed).coerceAtLeast(0L)
                            player?.let {
                                it.volume = SleepTimer.calculateFadeVolume(remaining, actualDuration, true)
                                faded = it
                            }
                            if (elapsed >= actualDuration) break
                            delay(100L)
                        }
                    }

                    pauseActiveForSleep()
                    SleepTimer.cancel()
                } finally {
                    faded?.volume = 1f
                }
            }
        }
    }

    /**
     * Buffers as far ahead as a whole track rather than a rolling window.
     *
     * Media3's audio default stops loading at 13 buffer segments — around 830kB,
     * or 40 seconds of a 160kbps stream — and everything past that is fetched
     * only as playback consumes it. Since the data source writes through to
     * [AudioCache], how far ahead the player loads is also how much of the
     * track ends up on disk, and a seek past the buffered part is the one that
     * has to wait on the network.
     *
     * This matters for the track playback *starts* on. Everything after it is
     * on disk in full before it is reached, read ahead while it was still the
     * queued track — a first track has had no such chance.
     *
     * The byte ceiling is what governs; the duration is set past any song so
     * that it never becomes the binding constraint.
     *
     * Two further departures from the defaults, both about how long the
     * listener waits for sound:
     *
     *  - **Back buffer.** Media3 keeps nothing behind the playhead, so a seek
     *    *backwards* drops the buffer and reloads, while a seek forwards lands
     *    in samples already held. Half a minute of history closes that gap for
     *    the seek people actually make — nudging back a few seconds to catch a
     *    lyric — and it is deliberately no longer than that. The byte ceiling
     *    above counts *everything* the player holds, history included, so a
     *    back buffer wide enough to keep a whole track would spend the entire
     *    read-ahead budget on audio already heard: past the ceiling, loading
     *    stops, and since every second played moves a second from the front of
     *    the buffer to the back, the total never falls again and it never
     *    restarts. Read-ahead collapses and the track stalls every couple of
     *    seconds for the rest of its length. Seeking further back than this
     *    window is a disk read anyway, not a network one — [AudioCache] has
     *    written every byte already played.
     *  - **Thresholds to (re)start playback.** The defaults — 2.5s of audio
     *    before starting, 5s before resuming after a rebuffer — are sized for
     *    streaming video over a network that might stall again. Here the bytes
     *    are usually already on disk, so those seconds are spent waiting on a
     *    buffer that fills instantly and are simply dead air after a seek.
     *    Resuming is given more room than starting: a stall means the network
     *    is genuinely struggling, and coming back with a second of audio in
     *    hand only buys the next stall.
     */
    private fun farBufferingLoadControl() = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,
            /* maxBufferMs = */ FAR_BUFFER_MS,
            /* bufferForPlaybackMs = */ START_PLAYBACK_MS,
            /* bufferForPlaybackAfterRebufferMs = */ RESUME_PLAYBACK_MS,
        )
        .setTargetBufferBytes(FAR_BUFFER_BYTES)
        .setBackBuffer(/* backBufferDurationMs = */ BACK_BUFFER_MS, /* retainBackBufferFromKeyframe = */ true)
        .build()

    /**
     * Renderers whose audio sink only skips silence worth skipping.
     *
     * Media3's stock threshold is 100ms, which eats the breaths, rests and
     * pre-chorus beats *inside* a song — the setting reads as "make the music
     * sound rushed" rather than "trim dead air". A second-long floor leaves
     * musical pauses alone and still collapses the run-in and run-out of a
     * track. Everything else about the chain stays default, so
     * `skipSilenceEnabled` keeps driving it as before.
     */
    private fun silenceSkippingRenderers(
        spatial: SpatialAudioProcessor,
        equalizer: EqualizerProcessor,
        transition: TransitionFilterProcessor,
        loudness: LoudnessProcessor,
        karaoke: KaraokeProcessor,
    ) = object : FfmpegFallbackRenderersFactory(this) {
        init {
            // Do not force PCM_FLOAT onto an OEM speaker mixer merely because
            // the preference asks for it. The selected route must advertise
            // the format; otherwise Media3 uses its stable PCM16 path.
            //
            // Which way this cuts is worth stating, because it reads backwards:
            // float is what *preserves* a hi-res source rather than what
            // embellishes it, since it is the only AudioTrack encoding Media3
            // will open that carries a 24-bit sample intact.
            setEnableAudioFloatOutput(configuredFloatOutput)
            // c2.sec.flac.decoder produces one extra 232.2ms timestamp
            // advance per decoded buffer when Media3 requests float PCM.
            // Decode FLAC through the platform software codec on affected Samsung devices.
            setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                val selector = if (mimeType == MimeTypes.AUDIO_FLAC) {
                    MediaCodecSelector.PREFER_SOFTWARE
                } else {
                    MediaCodecSelector.DEFAULT
                }
                val candidates = selector.getDecoderInfos(
                    mimeType,
                    requiresSecureDecoder,
                    requiresTunnelingDecoder,
                )
                if (mimeType == MimeTypes.AUDIO_FLAC) {
                    candidates.filterNot { AudioOutputPolicy.isUnsafeFloatFlacDecoder(it.name) }
                } else {
                    candidates
                }
            }
        }

        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink {
            val defaultSink = DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                // Speed handled by the AudioTrack itself on a float-capable
                // route, rather than by Sonic. `DefaultAudioSink.configure`
                // appends `audioProcessorChain.getAudioProcessors()` — which is
                // where Sonic lives — only on its 16-bit branch; the float
                // branch gets the format converter and nothing else. With the
                // stock flag, changing speed on a float route therefore left
                // the audio playing at 1x while `getMediaDuration` went on
                // scaling, so the position clock drifted away from the sound.
                // AudioTrack's own playback params work on either branch.
                //
                // Silence skipping is in that same dropped chain and has no
                // such escape hatch; the equaliser screen says so, and the
                // equaliser itself is unaffected because it runs upstream in
                // [PrecisionAudioSink], not here.
                .setEnableAudioOutputPlaybackParameters(
                    enableAudioTrackPlaybackParams || enableFloatOutput,
                )
                .setAudioProcessorChain(
                    DefaultAudioSink.DefaultAudioProcessorChain(
                        emptyArray<AudioProcessor>(),
                        SilenceSkippingAudioProcessor(
                            MIN_SILENCE_US,
                            SilenceSkippingAudioProcessor.DEFAULT_SILENCE_RETENTION_RATIO,
                            SilenceSkippingAudioProcessor.DEFAULT_MAX_SILENCE_TO_KEEP_DURATION_US,
                            SilenceSkippingAudioProcessor.DEFAULT_MIN_VOLUME_TO_KEEP_PERCENTAGE,
                            SilenceSkippingAudioProcessor.DEFAULT_SILENCE_THRESHOLD_LEVEL,
                        ),
                        SonicAudioProcessor(),
                    ),
                )
                .build()

            // Transition filtering last of the three: widening is a
            // property of the track, and a bass swap that ran before it
            // would have its own low end fed back in by the crossfeed —
            // or, once the equaliser is in the chain, by whatever the
            // listener's low band was set to. The equaliser sits between
            // them for the same reason: it belongs to the listener and
            // the whole session, while the transition filter belongs to
            // one handoff and has to have the last word on it.
            val dspChain = DspChain(spatial, equalizer, transition, loudness, karaoke)
            val precision = PrecisionAudioSink(
                delegate = defaultSink,
                dspChain = dspChain,
                enableFloatOutput = enableFloatOutput,
                preferredOutputEncodingProvider = { format -> resolvePreferredOutputEncoding(format) },
                // Which of the two sinks the listener can hear, told by the
                // role its transition filter currently holds — [activeFilter]
                // and [spareFilter] trade places at every handoff. Only the
                // audible one writes telemetry, so the idle player's reset
                // cannot publish "not exact" over the playing track's verdict.
                isAudible = { transition === activeFilter },
            )
            // In front of everything above: a track the bit-perfect output can
            // carry skips the DSP chain and Media3's sink altogether.
            return BitPerfectRoutingSink(precision, BitPerfectAudioSink(BitPerfectOutput.forContext(context), idleScheduler = AndroidIdleReleaseScheduler()))
        }
    }

    /**
     * Push current settings onto a player. Called for both: whichever one is
     * idle right now is the one the next transition will start a song on, so it
     * cannot be left on stale settings.
     */
    private fun applySettings(player: ExoPlayer) {
        player.skipSilenceEnabled = AppSettings.skipSilence.value
        player.setPlaybackSpeed(AppSettings.playbackSpeed.value)
        // Restore persisted shuffle and repeat states on startup. Assign both
        // values: Android can destroy and recreate the service while retaining
        // this process, so QueueShuffle's process-wide object may still hold
        // the previous service instance's value. Only assigning `true` made a
        // stale enabled state consume the first tap meant to enable Shuffle.
        QueueShuffle.setEnabled(AppSettings.shuffleEnabled.value)
        // ExoPlayer's own shuffle stays off: the app shuffles by reordering the
        // queue, and this mode would play that queue in a hidden random order.
        player.shuffleModeEnabled = false
        // The session reports the app's shuffle to controllers (see
        // SessionPlayer.getShuffleModeEnabled), and a controller predicting
        // Next walks the timeline's shuffle order. Unshuffled, that order is
        // the queue itself, which is what the app's shuffle plays.
        player.setShuffleOrder(ShuffleOrder.UnshuffledShuffleOrder(player.mediaItemCount))
        player.repeatMode = AppSettings.repeatMode.value
    }

    /**
     * What the pipeline last reported, for when the live [Format] carries no
     * usable rate or channel count of its own. Guessing 48 kHz here is what made
     * a 176.4 kHz stream negotiate itself down, so the real last-known value is
     * worth reaching for before giving up.
     */
    private fun lastReportedSampleRateHz(): Int? {
        val status = AudioOutputStatus.current.value
        return NerdStats.current.value?.sampleRateHz?.takeIf { it > 0 }
            ?: status.actualSampleRateHz?.takeIf { it > 0 }
            ?: status.negotiationResult?.output?.sampleRateHz?.takeIf { it > 0 }
    }

    private fun lastReportedChannelCount(): Int? {
        val status = AudioOutputStatus.current.value
        return NerdStats.current.value?.channels?.takeIf { it > 0 }
            ?: status.negotiationResult?.output?.channelCount?.takeIf { it > 0 }
    }

    /**
     * Applies the user's USB-DAC preference through the public Android routing
     * API. This does not bypass the system USB driver: it intentionally lets
     * Android negotiate only formats the connected DAC actually advertises.
     */
    private fun applyOutputRoute() {
        val manager = audioManager ?: return
        val usb = preferredUsbDevice()
        val chosen = AudioRouting.infoFor(manager, AudioRouting.selectedId.value)
        val preferred = chosen ?: usb.takeIf { AppSettings.preferUsbDac.value }
        eachPlayer { it.setPreferredAudioDevice(preferred) }

        val activeDevice = resolveActiveOutputDevice()
        val routeKind = resolveActiveRouteKind(activeDevice)

        val format = currentAudioInputFormat
        val measured by lazy(LazyThreadSafetyMode.NONE) { format?.measure() }
        val sampleRate = format?.sampleRate?.takeIf { it > 0 }
            ?: measured?.sampleRateHz?.takeIf { it > 0 }
            ?: lastReportedSampleRateHz()
        val channels = format?.channelCount?.takeIf { it > 0 }
            ?: measured?.channels?.takeIf { it > 0 }
            ?: lastReportedChannelCount()
            ?: 2
        val directSupport = if (sampleRate != null) {
            DirectAudioProbe.probeDirectSupport(
                audioManager = manager,
                sampleRateHz = sampleRate,
                channelCount = channels,
                activeDevice = activeDevice,
            )
        } else {
            DirectAudioProbe.DirectSupport.NONE
        }
        val btTelemetry = if (routeKind == AudioRouting.Kind.BLUETOOTH) bluetoothTracker.telemetry.value else null

        AudioOutputStatus.publish(
            manager = manager,
            requestedPcmMode = AppSettings.outputPcmMode.value,
            preferred = activeDevice,
            floatEnabled = shouldEnableFloatOutput(),
            routeKind = routeKind,
            directSupport = directSupport,
            bluetoothTelemetry = btTelemetry,
            systemMixerRateHz = if (routeKind == AudioRouting.Kind.USB) 48000 else null,
        )

        if (format != null) {
            resolvePreferredOutputEncoding(format)
        }
    }

    private fun resolvePreferredOutputEncoding(format: Format): PcmEncoding? {
        val manager = audioManager ?: return null
        val activeDevice = resolveActiveOutputDevice()
        val routeKind = resolveActiveRouteKind(activeDevice)

        if (routeKind == AudioRouting.Kind.PHONE) {
            return PcmEncoding.PCM_16BIT
        }

        val inputFormat = currentAudioInputFormat ?: format
        val measuredFormat = format.measure()
        val measuredInput by lazy(LazyThreadSafetyMode.NONE) {
            if (inputFormat === format) measuredFormat else inputFormat.measure()
        }

        // No rate from the stream and none ever reported means nothing is known
        // yet: negotiating against a guessed rate would publish that guess as
        // fact. Leave the encoding to the sink's own fallback instead.
        val sampleRate = format.sampleRate.takeIf { it > 0 }
            ?: inputFormat.sampleRate.takeIf { it > 0 }
            ?: measuredFormat.sampleRateHz?.takeIf { it > 0 }
            ?: measuredInput.sampleRateHz?.takeIf { it > 0 }
            ?: lastReportedSampleRateHz()
            ?: return null

        val channels = format.channelCount.takeIf { it > 0 }
            ?: inputFormat.channelCount.takeIf { it > 0 }
            ?: measuredFormat.channels?.takeIf { it > 0 }
            ?: measuredInput.channels?.takeIf { it > 0 }
            ?: lastReportedChannelCount()
            ?: 2
        val bitDepth = measuredFormat.bitDepth
            ?: measuredInput.bitDepth
            ?: NerdStats.current.value?.bitDepth ?: when (inputFormat.pcmEncoding) {
            C.ENCODING_PCM_32BIT -> 32
            C.ENCODING_PCM_24BIT -> 24
            C.ENCODING_PCM_FLOAT -> 32
            else -> when (format.pcmEncoding) {
                C.ENCODING_PCM_32BIT -> 32
                C.ENCODING_PCM_24BIT -> 24
                C.ENCODING_PCM_FLOAT -> 32
                else -> 16
            }
        }

        val sourceEncoding = if (inputFormat.sampleMimeType != null && inputFormat.sampleMimeType != "audio/raw") {
            inputFormat.sampleMimeType!!
        } else {
            format.sampleMimeType ?: "audio/raw"
        }

        val source = SourceDescriptor(
            encoding = sourceEncoding,
            sampleRateHz = sampleRate,
            channelCount = channels,
            bitDepth = bitDepth,
        )

        val directSupport = DirectAudioProbe.probeDirectSupport(
            audioManager = manager,
            sampleRateHz = sampleRate,
            channelCount = channels,
            activeDevice = activeDevice,
        )
        val btTelemetry = if (routeKind == AudioRouting.Kind.BLUETOOTH) bluetoothTracker.telemetry.value else null

        val advertisedEncodings = activeDevice?.encodings?.toList() ?: emptyList()
        val advertisedSampleRates = activeDevice?.sampleRates?.toList() ?: emptyList()

        val negotiation = OutputNegotiator.negotiate(
            source = source,
            decoderName = AudioOutputStatus.current.value.decoderName,
            sampleRateHz = sampleRate,
            channelCount = channels,
            routeKind = routeKind,
            deviceName = activeDevice?.productName?.toString()?.ifBlank { null } ?: "System default",
            advertisedEncodings = advertisedEncodings,
            advertisedSampleRates = advertisedSampleRates,
            requestedMode = AppSettings.outputPcmMode.value,
            directSupport = directSupport,
            bluetoothTelemetry = btTelemetry,
            delegateSupportsFloat = shouldEnableFloatOutput(),
            // Never, on any route. `DefaultAudioSink.configure` inserts either
            // `ToFloatPcmAudioProcessor` or `ToInt16PcmAudioProcessor` for every
            // linear-PCM input encoding, so there is no packed-24-bit AudioTrack
            // to be had through it however loudly the device advertises one.
            // Claiming otherwise here selected a 24-bit path that Media3 then
            // silently re-converted, costing an extra quantization and leaving
            // this readout naming a bit depth that was never written.
            delegateSupportsPcm24 = false,
            knownSystemMixerRateHz = if (routeKind == AudioRouting.Kind.USB) 48000 else null,
        )

        AudioOutputStatus.publishNegotiation(negotiation)

        return negotiation.output.encoding
    }

    private fun requestOutputReconfiguration(rebuild: Boolean = false) {
        outputReconfigureJob?.cancel()
        outputReconfigureJob = scope.launch {
            // Replacing two renderers during a blend would cut one half of it.
            // Wait for the short transition to settle, then swap the engine.
            while (crossfade?.isTransitioning() == true) delay(50)
            val requestedFloat = shouldEnableFloatOutput()
            if (requestedFloat == configuredFloatOutput && !rebuild) {
                applyOutputRoute()
            } else {
                rebuildPlayersForOutput(requestedFloat)
            }
        }
    }

    /**
     * Rebuilds Media3's immutable AudioSink configuration without restarting
     * the app or service. Queue, item, position and play state are transferred
     * to the replacement player; the old AudioTrack is released only after the
     * MediaSession points at the new one.
     */
    private fun rebuildPlayersForOutput(enableFloat: Boolean) {
        val oldActive = player ?: return
        val oldSpare = spare ?: return
        val items = List(oldActive.mediaItemCount) { oldActive.getMediaItemAt(it) }
        val index = oldActive.currentMediaItemIndex.takeIf { it != C.INDEX_UNSET } ?: 0
        val position = oldActive.currentPosition.coerceAtLeast(0L)
        val playWhenReady = oldActive.playWhenReady
        val repeatMode = oldActive.repeatMode

        oldActive.playWhenReady = false
        crossfade?.release()
        oldActive.removeListener(playbackListener)
        oldActive.removeAnalyticsListener(formatListener)

        configuredFloatOutput = enableFloat
        activeFilter = transitionFilterA
        spareFilter = transitionFilterB
        val newActive = buildPlayer(
            spatialAudioProcessorA,
            equalizerProcessorA,
            transitionFilterA,
            loudnessA,
            karaokeA,
            ownsSession = true,
        )
        val newSpare = buildPlayer(
            spatialAudioProcessorB,
            equalizerProcessorB,
            transitionFilterB,
            loudnessB,
            karaokeB,
            ownsSession = false,
        )
        player = newActive
        spare = newSpare
        newSpare.audioSessionId = newActive.audioSessionId
        AppSettings.audioSessionId.value = newActive.audioSessionId
        applySettings(newActive)
        applySettings(newSpare)
        newActive.repeatMode = repeatMode
        applyEqualizer()
        applySpatialAudioEnabled()
        if (items.isNotEmpty()) {
            newActive.setMediaItems(items, index.coerceIn(items.indices), position)
            // By hand, because the listener is attached below this: the
            // transition `setMediaItems` fires lands before anything is
            // listening, so the ordinary setup path in [onTrackBecameCurrent]
            // never runs for the track the rebuild resumes on.
            setupLoudness(items.getOrNull(index.coerceIn(items.indices))?.mediaId)
        }
        newActive.addListener(playbackListener)
        newActive.addAnalyticsListener(formatListener)

        val newCrossfade = createCrossfadeController()
        crossfade = newCrossfade
        newCrossfade.start()
        switchSessionPlayer(newActive, newCrossfade)
        applyOutputRoute()
        if (items.isNotEmpty()) newActive.prepare()
        // Retire both old focus owners before the new one starts playing.
        retireThenStart(oldActive, oldSpare, newActive, playWhenReady)
        TrackLog.i(
            "AUDIO_OUT",
            "live output switch: ${if (enableFloat) "PCM_FLOAT" else "PCM_16BIT"}",
            about = newActive.currentMediaItem?.mediaId,
        )
    }

    private fun preferredUsbDevice(): AudioDeviceInfo? = audioManager
        ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        ?.firstOrNull { device ->
            device.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                device.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }

    private fun resolveActiveOutputDevice(): AudioDeviceInfo? {
        val manager = audioManager ?: return null
        val infos = runCatching { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull() ?: return null
        val chosen = AudioRouting.infoFor(manager, AudioRouting.selectedId.value)
        val preferred = chosen ?: preferredUsbDevice().takeIf { AppSettings.preferUsbDac.value }
        return preferred ?: AudioRouting.activeOf(infos, null)
    }

    private fun resolveActiveRouteKind(device: AudioDeviceInfo?): AudioRouting.Kind {
        if (device == null) return AudioRouting.Kind.PHONE
        return AudioRouting.kindOf(device.type) ?: AudioRouting.Kind.PHONE
    }

    private fun shouldEnableFloatOutput(): Boolean {
        val activeDevice = resolveActiveOutputDevice()
        val routeKind = resolveActiveRouteKind(activeDevice)
        val advertisesFloat = activeDevice?.encodings?.contains(AudioFormat.ENCODING_PCM_FLOAT) == true
        val directFloatSupported = audioManager?.let { mgr ->
            DirectAudioProbe.probeDirectSupport(mgr, 48000, 2, activeDevice).supportsFloat
        } ?: false
        // Worth knowing which way this cuts for a hi-res stream: with float
        // off, Media3 downconverts *every* input encoding to 16-bit, because
        // float and 16-bit are the only two linear-PCM tracks its sink can
        // open. Float is what carries a 24-bit sample to the hardware intact,
        // so "32-bit float" in Output precision is the setting that preserves
        // a hi-res source, not the one that embellishes it.
        return AudioOutputPolicy.shouldUseFloatOutput(
            requestedMode = AppSettings.outputPcmMode.value,
            routeKind = routeKind,
            advertisesPcmFloat = advertisesFloat || directFloatSupported,
            bluetoothCodecBitDepth = bluetoothCodecBitDepth(routeKind),
        )
    }

    /** The negotiated A2DP bit depth, only when Android actually reported it. */
    private fun bluetoothCodecBitDepth(routeKind: AudioRouting.Kind): Int? {
        if (routeKind != AudioRouting.Kind.BLUETOOTH) return null
        val telemetry = bluetoothTracker.telemetry.value
        return telemetry.bitDepth.takeIf { telemetry.isConnected && telemetry.isAuthoritative }
    }

    /** Runs [body] against both players, in whichever roles they currently hold. */
    private inline fun eachPlayer(body: (ExoPlayer) -> Unit) {
        player?.let(body)
        spare?.let(body)
    }

    private fun observeSettings() {
        scope.launch {
            AppSettings.autoMixArtwork.collect {
                if (autoMixArtworkGeneration?.let { !allowsAnyAutoMixArtwork(it) } == true) {
                    autoMixArtworkJob?.cancel()
                    autoMixArtworkGeneration = null
                }
                discardBlockedAutoMixAmbient { allowsAutoMixArtwork(it) }
            }
        }
        scope.launch {
            AppSettings.smartFadeEnabled.collect { enabled ->
                if (!enabled) crossfade?.cancelAutoMixVisual()
            }
        }
        // Karaoke on and off, its sliders, and the playhead tick while active.
        scope.launch {
            combine(AppSettings.karaokeEnabled, AppSettings.karaokeMix) { _, _ -> }.collectLatest {
                syncKaraoke()
                while (AppSettings.karaokeEnabled.value) {
                    publishKaraoke()
                    delay(KARAOKE_TICK_MS)
                }
                AppSettings.karaokeStatus.value = KaraokeStatus.Off
            }
        }
        // A phone found too slow for Karaoke on its first song: off, and the button says why.
        scope.launch {
            dev.heyshaquib.melodrift.playback.karaoke.KaraokeDevice.unsupported.collect { unsupported ->
                if (unsupported) AppSettings.karaokeEnabled.value = false
            }
        }
        scope.launch {
            AppSettings.skipSilence.collect { on -> eachPlayer { it.skipSilenceEnabled = on } }
        }
        scope.launch {
            AppSettings.preferUsbDac.drop(1).collect { requestOutputReconfiguration() }
        }
        scope.launch {
            AudioRouting.selectedId.drop(1).collect { requestOutputReconfiguration() }
        }
        scope.launch {
            AppSettings.outputPcmMode.drop(1).collect { requestOutputReconfiguration() }
        }
        // Direct USB needs Android's permission to the DAC, asked for when the
        // mode is chosen and again whenever a DAC is attached; an answer, an
        // attach or a detach all send the playing track back to be re-routed.
        UsbDirectDevices.init(this)
        BitPerfectOutput.watch(this)
        scope.launch {
            var available = false
            DacVolume.level.collect { level ->
                val now = level != null
                activeSessionPlayer?.onDacVolumeChanged(routeChanged = now != available)
                available = now
            }
        }
        UsbDirectDevices.onChanged = {
            BitPerfectOutput.refreshReady(this)
            scope.launch {
                if (AppSettings.bitPerfectMode.value == BitPerfectMode.USB_DIRECT) {
                    UsbDirectDevices.requestPermission(this@PlaybackService)
                    requestOutputReconfiguration(rebuild = true)
                }
            }
        }
        scope.launch {
            // The sinks decide per format, so the playing track only moves on
            // or off the exclusive output when its sink is configured again.
            AppSettings.bitPerfectMode.collect { mode ->
                BitPerfectOutput.refreshReady(this@PlaybackService)
                if (mode == BitPerfectMode.USB_DIRECT) UsbDirectDevices.requestPermission(this@PlaybackService)
            }
        }
        scope.launch {
            AppSettings.bitPerfectMode.drop(1).collect { requestOutputReconfiguration(rebuild = true) }
        }
        scope.launch {
            AppSettings.usbAllowFixedVolume.drop(1).collect {
                if (AppSettings.bitPerfectMode.value == BitPerfectMode.USB_DIRECT) {
                    requestOutputReconfiguration(rebuild = true)
                }
            }
        }
        scope.launch {
            AppSettings.convertForLimitedDac.drop(1).collect {
                if (AppSettings.bitPerfectMode.value != BitPerfectMode.OFF) {
                    requestOutputReconfiguration(rebuild = true)
                }
            }
        }
        scope.launch {
            // Not applied to a player mid-transition: [CrossfadeController]
            // stacks a beatmatch stretch on top of this setting, and writing the
            // raw value over it would drop the incoming track back to its own
            // tempo halfway through a blend. The controller re-reads the setting
            // when it restores the rate, so the change still lands.
            AppSettings.playbackSpeed.collect { speed ->
                if (crossfade?.isTransitioning() == true) return@collect
                crossfade?.applyPlaybackSpeed(speed) ?: eachPlayer { it.setPlaybackSpeed(speed) }
            }
        }
        scope.launch {
            lyricsSettingChanges(
                AppSettings.syncedLyrics,
                AppSettings.lyricsSources,
                AppSettings.lyricsSourceOrder,
                AppSettings.prioritizeSyllableSync,
            ).collect {
                crossfade?.invalidateLyrics()
                loadLyricsForCurrentTrack()
            }
        }
        scope.launch {
            LocalIndexStore.lyricsRevision.drop(1).collect {
                crossfade?.invalidateLyrics()
                loadLyricsForCurrentTrack()
                updateLyricSubtitle()
            }
        }
        scope.launch {
            combine<Any, LibrefmScrobbleSnapshot>(
                listOf(
                    AppSettings.librefmEnabled,
                    AppSettings.librefmScrobbleEnabled,
                    AppSettings.librefmNowPlaying,
                    AppSettings.librefmPrimaryArtistOnly,
                    AppSettings.librefmSessionKey,
                    AppSettings.librefmEndpoint,
                    AppSettings.scrobbleMinDuration,
                    AppSettings.scrobbleDelayPercent,
                    AppSettings.scrobbleDelaySeconds,
                ),
            ) { values ->
                LibrefmScrobbleSnapshot(
                    librefmEnabled = values[0] as Boolean,
                    scrobbleEnabled = values[1] as Boolean,
                    nowPlaying = values[2] as Boolean,
                    primaryArtistOnly = values[3] as Boolean,
                    sessionKey = values[4] as String,
                    endpoint = values[5] as String,
                    minDuration = values[6] as Int,
                    delayPercent = values[7] as Float,
                    delaySeconds = values[8] as Int,
                )
            }.collectLatest { snapshot ->
                val shouldEnable = AppSettings.scrobblingAvailable &&
                    snapshot.librefmEnabled &&
                    snapshot.scrobbleEnabled &&
                    snapshot.sessionKey.isNotBlank()

                if (!shouldEnable) {
                    scrobbleManager?.destroy()
                    scrobbleManager = null
                    return@collectLatest
                }

                runCatching {
                    LibreFM.configure(
                        endpoint = snapshot.endpoint.ifBlank { LibreFM.DEFAULT_API_ENDPOINT },
                        apiKey = AppSettings.librefmApiKey.value.ifBlank { LibreFM.DEFAULT_CLIENT_KEY },
                        secret = AppSettings.librefmSecret.value.ifBlank { LibreFM.DEFAULT_CLIENT_SECRET },
                        sessionKey = snapshot.sessionKey,
                    )
                }
                val manager = scrobbleManager ?: ScrobbleManager(scope).also {
                    scrobbleManager = it
                }
                manager.minSongDuration = snapshot.minDuration
                manager.scrobbleDelayPercent = snapshot.delayPercent
                manager.scrobbleDelaySeconds = snapshot.delaySeconds
                manager.useNowPlaying = snapshot.nowPlaying
                manager.usePrimaryArtistOnly = snapshot.primaryArtistOnly

                player?.let { exoPlayer ->
                    if (exoPlayer.isPlaying) {
                        manager.onPlayerStateChanged(
                            isPlaying = true,
                            song = exoPlayer.currentMediaItem?.toSong(),
                            durationMs = exoPlayer.duration.takeIf { it != C.TIME_UNSET && it > 0L },
                        )
                    }
                }
                ScrobbleRetry.flushAsync()
            }
        }
        scope.launch {
            AppSettings.spatialAudio.collect { applySpatialAudioEnabled() }
        }
        scope.launch {
            AppSettings.loudnessNormalization.collect {
                setupLoudness(player?.currentMediaItem?.mediaId)
            }
        }
        scope.launch {
            // Same route the player's output caption reads, so "on speaker"
            // means the same thing here as there.
            combine(
                AppSettings.loudnessOffOnSpeaker,
                AudioOutputStatus.current.map { it.routeKind == AudioRouting.Kind.PHONE }.distinctUntilChanged(),
            ) { off, onSpeaker -> off && onSpeaker }
                .distinctUntilChanged()
                .drop(1)
                .collect { setupLoudness(player?.currentMediaItem?.mediaId) }
        }
        scope.launch {
            // Explicit <Any, _>: these flows have mixed element types, and
            // letting the reified vararg combine() infer T lands on an
            // intersection type. Nothing is read out of the array — the
            // equaliser reads the settings it wants directly — because seven
            // sources of one curve is seven chances to destructure them in the
            // wrong order.
            combine<Any, Unit>(
                AppSettings.equalizerEnabled,
                AppSettings.equalizerMode,
                AppSettings.equalizerToneX,
                AppSettings.equalizerToneY,
                AppSettings.equalizerFocused,
                AppSettings.equalizerBalance,
                AppSettings.equalizerBands,
            ) { }.collect { applyEqualizer() }
        }
    }

    /**
     * Renders the equaliser settings into a curve and hands it to both
     * processors.
     *
     * Both, and not just the audible one, for the reason [applySettings] gives:
     * the idle player is the one the next transition starts a song on, and a
     * blend whose two halves were equalised differently would sweep the curve in
     * over the crossfade.
     *
     * The curve is built here rather than in the processor because working out
     * the make-up attenuation walks the whole response ([EqCurve]), and the
     * audio thread is the one place that must not do that.
     */
    private fun applyEqualizer() {
        val enabled = AppSettings.equalizerEnabled.value
        val curve = when (AppSettings.equalizerMode.value) {
            EqualizerMode.DYNAMIC -> toneCurve(
                x = AppSettings.equalizerToneX.value,
                y = AppSettings.equalizerToneY.value,
                focused = AppSettings.equalizerFocused.value,
            )
            EqualizerMode.MANUAL -> manualCurve(AppSettings.equalizerBands.value)
        }
        val balance = AppSettings.equalizerBalance.value
        equalizerProcessorA.setTuning(enabled, curve, balance)
        equalizerProcessorB.setTuning(enabled, curve, balance)
    }

    /**
     * The effective spatial-audio state: the user's toggle, unless the
     * active player's decoder is currently on a Dolby Atmos (E-AC-3 JOC)
     * stream, in which case it's forced off. [activeTrackIsDolbyAtmos] only
     * ever describes the active player — see [formatListener] — so both
     * processors are kept in lockstep rather than tracking a role swap.
     */
    private fun applySpatialAudioEnabled() {
        val enabled = AppSettings.spatialAudio.value && !activeTrackIsDolbyAtmos
        spatialAudioProcessorA.enabled = enabled
        spatialAudioProcessorB.enabled = enabled
    }

    /**
     * The linear gain [LoudnessProcessor] applies to [mediaId]: YouTube's own
     * normalization figure — see
     * [dev.heyshaquib.melodrift.data.innertube.StreamResolver.loudnessDbFor] —
     * bounded the way the platform effect this replaced was, or exactly 1 when
     * nothing is known yet or the setting is off.
     *
     * Called on the audio thread, so it only reads things that are safe there:
     * a StateFlow value and a ConcurrentHashMap.
     *
     * A track substituted to JioSaavn or an addon still carries a figure here
     * as long as it was queued from YouTube, because [StreamResolver] resolves
     * the YouTube stream alongside the substitute lookup rather than only when
     * one fails — see [StreamResolver.loudnessDbFor]'s own doc.
     */
    private fun loudnessGainFor(mediaId: String): Float = loudnessGainMb(mediaId)
        ?.let { 10.0.pow(it / 2000.0).toFloat() }
        ?: 1f

    private fun loudnessGainMb(mediaId: String?): Int? {
        if (!AppSettings.loudnessNormalization.value) return null
        if (AppSettings.loudnessOffOnSpeaker.value &&
            AudioOutputStatus.current.value.routeKind == AudioRouting.Kind.PHONE
        ) return null
        val id = mediaId?.takeIf { it.isNotBlank() } ?: return null
        return LocalLoudnessResolver.gainMb(id)
    }

    /**
     * Points the session player's loudness stage at [mediaId] and the track
     * queued after it, and publishes the figure for the pipeline readout.
     */
    private fun setupLoudness(mediaId: String?) {
        val exoPlayer = player ?: return
        val nextId = nextMediaIdOf(exoPlayer)
        activeLoudness().track(mediaId, nextId)
        publishLoudnessFor(mediaId)
        LocalLoudnessResolver.ensureResolved(this, mediaId, nextId) { resolvedId ->
            scope.launch(Dispatchers.Main) {
                if (player?.currentMediaItem?.mediaId == resolvedId) {
                    publishLoudnessFor(resolvedId)
                }
            }
        }
    }

    /** The track [exoPlayer] will move onto gaplessly, if any. */
    private fun nextMediaIdOf(exoPlayer: ExoPlayer): String? {
        val next = exoPlayer.nextMediaItemIndex
        if (next == C.INDEX_UNSET || next !in 0 until exoPlayer.mediaItemCount) return null
        return exoPlayer.getMediaItemAt(next).mediaId
    }

    private fun publishLoudnessFor(mediaId: String?) {
        val id = mediaId?.takeIf { it.isNotBlank() }
        val info = LocalLoudnessResolver.loudnessInfo(id)
        val activeMb = loudnessGainMb(id)
        val gainDb = activeMb?.let { it / 100f }
        AudioOutputStatus.publishLoudness(gainDb = gainDb, lufs = info?.lufs)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    /**
     * Called by Android when the user swipes this app's task away from the
     * recent apps screen.
     *
     * When [AppSettings.stopOnTaskRemoved] is on we stop the player and let the
     * service die naturally; otherwise we leave it running in the background so
     * music continues past the swipe, which is the default Android behaviour for
     * a foreground-service-backed media session.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        if (AppSettings.stopOnTaskRemoved.value) {
            crossfade?.cancelAutoMixVisual()
            // Both, or a swipe-away mid-crossfade leaves the outgoing track
            // playing on its own out of a service that is on its way out.
            eachPlayer { it.stop() }
            stopSelf()
        }
    }


    override fun onDestroy() {
        crossfade?.cancelAutoMixVisual()
        invalidateQueueUndo()
        queueUndoRestoreBatch = null
        queueUndoMutationSettled = null
        closeAudioEffectSession()
        bluetoothTracker.stop()
        audioManager?.unregisterAudioDeviceCallback(outputDeviceCallback)
        player?.let {
            saveQueueSnapshot(it)
            savePlaybackState(it)
        }
        // And to leave the widgets showing a play button. Nothing else reports a
        // swipe-away, so a widget left on the home screen would sit there with a
        // pause glyph on a service that no longer exists.
        publishWidgetState(playing = false)
        lyricsTickerJob?.cancel()
        lyricsTickerJob = null
        serviceLyricsJob?.cancel()
        serviceLyricsJob = null
        serviceLyrics = null
        serviceLyricsFor = null
        serviceLyricsPendingDuration = false
        pauseListenBrainzProgress()
        submitListenBrainzIfEligible(
            endedNaturally = false,
            targetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        )
        scrobbleManager?.destroy()
        scrobbleManager = null
        listenBrainzSong = null
        listenBrainzStartMs = 0L
        listenBrainzDurationMs = null
        listenBrainzAccumulatedPlayMs = 0L
        listenBrainzLastResumeElapsedMs = 0L
        trackAnalyzer.release()
        karaokeMasks.stop()
        ListeningRecorder.resetSession()
        ListeningRecorder.onStopped()
        scope.cancel()
        QueueShuffle.isCrossfadeTransitioning = null
        crossfade?.release()
        crossfade = null
        mediaSession?.release()
        mediaSession = null
        if (StableSessionPlayer.running === sessionFacade) StableSessionPlayer.running = null
        player?.removeListener(playbackListener)
        player?.removeAnalyticsListener(formatListener)
        player?.release()
        player = null
        // Released too, and not conditionally: mid-crossfade it is holding a
        // decoder and an open audio track of its own, and the service going away
        // is not a reason to leave either behind.
        spare?.release()
        spare = null
        AudioOutputStatus.reset()
        NerdStats.forgetLastSession()
        localBitrateCache.clear()
        super.onDestroy()
    }

    private fun loadLyricsForCurrentTrack() {
        val currentSong = player?.currentMediaItem?.toSong() ?: run {
            serviceLyricsPendingDuration = false
            serviceLyrics = null
            serviceLyricsFor = null
            stopLyricsTicker()
            return
        }

        if (!AppSettings.syncedLyrics.value) {
            serviceLyricsPendingDuration = false
            serviceLyrics = null
            serviceLyricsFor = null
            stopLyricsTicker()
            return
        }

        val initialDurationMs = player?.duration?.takeIf { it != C.TIME_UNSET && it > 0L }
            ?: currentSong.durationMillis()
        serviceLyricsPendingDuration = false
        serviceLyricsJob?.cancel()
        serviceLyricsJob = scope.launch(Dispatchers.IO) {
            val lines = resolveServiceSyncedLyrics(
                song = currentSong,
                durationMs = initialDurationMs,
                onProvisional = { provisional ->
                    withContext(Dispatchers.Main) {
                        if (!isActive || player?.currentMediaItem?.mediaId != currentSong.videoId) {
                            return@withContext
                        }
                        serviceLyrics = provisional
                        serviceLyricsFor = currentSong.videoId
                        updateLyricSubtitle()
                    }
                },
                onWaitingForDuration = {
                    withContext(Dispatchers.Main) {
                        if (isActive && player?.currentMediaItem?.mediaId == currentSong.videoId) {
                            serviceLyricsPendingDuration = true
                        }
                    }
                },
            )
            withContext(Dispatchers.Main) {
                if (!isActive || player?.currentMediaItem?.mediaId != currentSong.videoId) {
                    return@withContext
                }
                serviceLyrics = lines
                serviceLyricsFor = currentSong.videoId
                // Paused too: a track chosen while paused shows its own first line now, not on Play.
                updateLyricSubtitle()
            }
        }
    }

    private suspend fun resolveServiceSyncedLyrics(
        song: Song,
        durationMs: Long,
        onProvisional: (suspend (List<LyricLine>) -> Unit)? = null,
        onWaitingForDuration: (suspend () -> Unit)? = null,
    ): List<LyricLine>? {
        val allowed = AppSettings.lyricsSources.value
        val ordered = (AppSettings.lyricsSourceOrder.value + LyricsSource.offered)
            .distinct()
            .filter { it in allowed && it != LyricsSource.GENIUS }
        if (ordered.isEmpty()) return null
        val prioritizeSyllable = AppSettings.prioritizeSyllableSync.value

        val localUri = song.localUri
        val trackKey = localUri?.ifBlank { song.videoId } ?: song.videoId
        val localPathHint = LocalIndexStore.track(trackKey)?.localPath
            ?: LocalIndexStore.track(song.videoId)?.localPath
        val localOptions = localUri?.let {
            EmbeddedLyrics.resolveLocalOptions(this@PlaybackService, it, localPathHint)
        }
        if (localOptions?.imported != null && LyricsSource.LOCAL_FILE in allowed) {
            return localOptions.imported.lines.takeIf(EmbeddedLyrics::isSynced)
        }

        val cachedOnline = if (durationMs > 0L) {
            OnlineLyricsCache.cachedResults(
                context = this@PlaybackService,
                title = song.title,
                artist = song.artist,
                durationMs = durationMs,
                allowed = ordered.toSet(),
            )
        } else {
            emptyMap()
        }

        val readyResults = LinkedHashMap<LyricsSource, LyricsRepository.Result>()
        for (source in ordered) {
            val hit = if (!OnlineLyricsCache.isOnlineSource(source)) {
                localOptions?.forSource(source)?.let { LyricsRepository.Result(source, it.lines) }
            } else {
                cachedOnline[source]
            }
            if (hit != null && EmbeddedLyrics.isSynced(hit.lines)) {
                readyResults[source] = hit
            }
        }

        fun bestSyncedIn(map: Map<LyricsSource, LyricsRepository.Result>): LyricsRepository.Result? {
            var lineSynced: LyricsRepository.Result? = null
            for (source in ordered) {
                val found = map[source] ?: continue
                if (!prioritizeSyllable || found.lines.any { it.isWordSynced }) return found
                if (lineSynced == null) lineSynced = found
            }
            return lineSynced
        }

        val bestReady = bestSyncedIn(readyResults)
        if (bestReady != null) {
            onProvisional?.invoke(bestReady.lines)
        }

        val beatCandidates = if (bestReady == null) {
            ordered
        } else {
            val bestIdx = ordered.indexOf(bestReady.source).takeIf { it >= 0 } ?: ordered.size
            val bestWord = bestReady.lines.any { it.isWordSynced }
            if (prioritizeSyllable && !bestWord) {
                ordered.filter { it != bestReady.source }
            } else {
                ordered.take(bestIdx)
            }
        }.filter { OnlineLyricsCache.isOnlineSource(it) && it !in cachedOnline }

        if (beatCandidates.isEmpty()) return bestReady?.lines
        if (!OnlineLyricsCache.canLookup(song.title, song.artist)) return bestReady?.lines
        if (durationMs <= 0L) {
            if (bestReady == null) onWaitingForDuration?.invoke()
            return bestReady?.lines
        }

        val isrc = localUri?.let {
            EmbeddedLyrics.readIsrc(this@PlaybackService, it)
        }
        val fetched = LyricsRepository.lyrics(
            videoId = song.videoId,
            title = song.title,
            artist = song.artist,
            durationMs = durationMs,
            album = song.albumName,
            sources = beatCandidates.toSet(),
            order = beatCandidates,
            prioritizeSyllableSync = prioritizeSyllable,
            isrc = isrc,
            onSourceResult = { _, hit ->
                if (hit != null && OnlineLyricsCache.isOnlineSource(hit.source)) {
                    OnlineLyricsCache.put(
                        context = this@PlaybackService,
                        title = song.title,
                        artist = song.artist,
                        durationMs = durationMs,
                        result = hit,
                    )
                }
            },
        )
        if (fetched != null && EmbeddedLyrics.isSynced(fetched.lines)) {
            readyResults[fetched.source] = fetched
        }
        return bestSyncedIn(readyResults)?.lines
    }

    private fun startLyricsTicker() {
        if (lyricsTickerJob?.isActive == true) return
        lyricsTickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                updateLyricSubtitle()
                delay(500L)
            }
        }
    }

    private fun stopLyricsTicker() {
        lyricsTickerJob?.cancel()
        lyricsTickerJob = null
        updateLyricSubtitle()
    }

    private fun updateLyricSubtitle() {
        val exoPlayer = player ?: return
        val currentSong = exoPlayer.currentMediaItem?.toSong() ?: return
        val lines = serviceLyrics?.takeIf { serviceLyricsFor == currentSong.videoId }
        val rawPos = crossfade?.loopPositionMs() ?: exoPlayer.currentPosition
        val offsetMs = LocalIndexStore.effectiveLyricOffsetMs(
            currentSong.localUri ?: currentSong.videoId,
            AppSettings.lyricsOffsetMs.value,
        )
        val pos = (rawPos - offsetMs.toLong()).coerceAtLeast(0L)
        val subtitleText = if (lines != null && lines.isNotEmpty() && AppSettings.syncedLyrics.value) {
            val idx = lines.indexOfLast { it.timeMs <= pos }
            val currentLine = lines.getOrNull(idx)
            if (currentLine != null && !currentLine.isGap && currentLine.text.isNotBlank()) {
                "♪ ${currentLine.text}"
            } else {
                currentSong.artist
            }
        } else {
            currentSong.artist
        }

        if (subtitleText != lastPublishedSubtitle) {
            lastPublishedSubtitle = subtitleText
            // buildUpon() off the metadata that's already playing, not a fresh
            // Builder() — a synced lyric line can advance every second or two,
            // and re-stating setArtworkUri() on every tick made media3 treat
            // the cover as newly changed that often, racing its own artwork
            // decode/cache against the legacy MediaSession broadcast and
            // crashing with "cannot use a recycled source in createBitmap".
            // Carrying the existing artwork field forward keeps that field
            // untouched while still firing onMediaMetadataChanged for the
            // subtitle itself.
            exoPlayer.playlistMetadata = exoPlayer.mediaMetadata
                .buildUpon()
                .setSubtitle(subtitleText)
                .build()
        }
    }

    /**
     * What the MediaSession, and so every control surface, actually talks to.
     *
     * Two behaviours are grafted onto the player here rather than left to
     * ExoPlayer's defaults:
     *
     * **Back restarts the track.** ExoPlayer already implements
     * restart-then-skip in [Player.seekToPrevious], gated on
     * `maxSeekToPreviousPosition`. External surfaces don't use it:
     * [DefaultMediaNotificationProvider] binds its previous button to
     * `COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM`, which skips unconditionally. So
     * that command is redirected rather than left to behave differently
     * depending on which back button was pressed.
     *
     * **A skip cancels the crossfade.** Blending is for a track running out,
     * not for one being changed: told to move on, the listener wants the song
     * they were on to stop, not to keep playing over the one they asked for.
     * So every skip tells [CrossfadeController] to drop whatever is in flight
     * and then moves the queue plainly.
     *
     * Command availability is deliberately untouched — mutating it through a
     * [ForwardingPlayer] means intercepting listener callbacks too. The one
     * consequence is the first track of a queue, where ExoPlayer withholds
     * `COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM` for want of a previous item: back
     * stays inert on those surfaces, exactly as it already was. In the app it
     * restarts, since that path asks for `COMMAND_SEEK_TO_PREVIOUS`.
     */
    private class SessionPlayer(
        player: Player,
        private val crossfade: CrossfadeController,
        private val onUserIntent: () -> Unit,
        private val onQueueUndoRouteChanged: () -> Unit,
        /** Reports whether playback was just started (true) or paused (false) by the user. */
        private val onManualPlaybackState: (Boolean) -> Unit = {},
        /** Flips the app's own shuffle — the queue edit in [QueueShuffle]. */
        private val onShuffleRequest: () -> Unit,
        private val onPrewarmArtwork: (List<String>) -> Unit = {},
        private val getSubtitle: () -> String?,
    ) : ForwardingPlayer(player) {

        private val listeners = CopyOnWriteArraySet<Player.Listener>()

        private companion object {
            /**
             * A DAC on direct USB output, whose volume is its own hardware
             * attenuator: remote, as far as Android's volume keys are
             * concerned, since the music stream no longer reaches it.
             */
            val DAC_DEVICE: DeviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
                .setMinVolume(0)
                .setMaxVolume(100)
                .build()

            @Suppress("DEPRECATION")
            val DEVICE_VOLUME_COMMANDS = intArrayOf(
                Player.COMMAND_GET_DEVICE_VOLUME,
                Player.COMMAND_SET_DEVICE_VOLUME,
                Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
                Player.COMMAND_ADJUST_DEVICE_VOLUME,
                Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
            )
        }

        /** The DAC's own volume stands in for the device's when direct USB DAC output is active. */
        private val dac: Boolean get() = DacVolume.level.value != null

        private fun dacVolume(): Int = ((DacVolume.level.value ?: 0f) * 100).roundToInt()

        override fun getAvailableCommands(): Player.Commands =
            if (dac) super.getAvailableCommands().buildUpon().addAll(*DEVICE_VOLUME_COMMANDS).build()
            else super.getAvailableCommands()

        override fun isCommandAvailable(command: Int): Boolean =
            (dac && command in DEVICE_VOLUME_COMMANDS) || super.isCommandAvailable(command)

        /**
         * The DAC volume came or went ([routeChanged]), or moved. Told by the
         * service, since this wrapper is replaced at every handoff.
         */
        fun onDacVolumeChanged(routeChanged: Boolean) {
            if (routeChanged) {
                val commands = availableCommands
                listeners.forEach { it.onAvailableCommandsChanged(commands) }
                val events = Player.Events(FlagSet.Builder().add(Player.EVENT_AVAILABLE_COMMANDS_CHANGED).build())
                listeners.forEach { it.onEvents(this, events) }
                onQueueUndoRouteChanged()
                val info = getDeviceInfo()
                listeners.forEach { it.onDeviceInfoChanged(info) }
                val infoEvents = Player.Events(FlagSet.Builder().add(Player.EVENT_DEVICE_INFO_CHANGED).build())
                listeners.forEach { it.onEvents(this, infoEvents) }
            }
            val volume = getDeviceVolume()
            val muted = isDeviceMuted()
            listeners.forEach { it.onDeviceVolumeChanged(volume, muted) }
            val events = Player.Events(FlagSet.Builder().add(Player.EVENT_DEVICE_VOLUME_CHANGED).build())
            listeners.forEach { it.onEvents(this, events) }
        }

        override fun addListener(listener: Player.Listener) {
            listeners += listener
            super.addListener(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            listeners -= listener
            super.removeListener(listener)
        }

        // During a loop mix the song loops and follows the tempo ramp, so its
        // playhead is the mix's own, not the player's: the seek bar, the
        // lyrics and every controller read it here.
        override fun getCurrentPosition() =
            crossfade.loopPositionMs() ?: super.getCurrentPosition()

        override fun getContentPosition() =
            crossfade.loopPositionMs() ?: super.getContentPosition()

        private var lastMixPositionMs = C.TIME_UNSET

        /**
         * Re-anchors every controller on the loop mix's playhead. A wrap is a
         * deliberate jump back, announced as one (the lyrics follow it); a
         * re-anchor through the ramp is reported moving forward, so nothing
         * reads it as a seek.
         */
        fun announceMixPosition(wrapped: Boolean) {
            val now = currentPosition
            val before = if (wrapped && lastMixPositionMs != C.TIME_UNSET) lastMixPositionMs else (now - 1).coerceAtLeast(0L)
            lastMixPositionMs = now
            fun info(position: Long) = Player.PositionInfo(
                null,
                currentMediaItemIndex,
                currentMediaItem,
                null,
                currentPeriodIndex,
                position,
                position,
                C.INDEX_UNSET,
                C.INDEX_UNSET,
            )
            val old = info(before)
            val new = info(now)
            listeners.forEach { it.onPositionDiscontinuity(old, new, Player.DISCONTINUITY_REASON_INTERNAL) }
            val events = Player.Events(FlagSet.Builder().add(Player.EVENT_POSITION_DISCONTINUITY).build())
            listeners.forEach { it.onEvents(this, events) }
        }

        override fun getDeviceInfo(): DeviceInfo =
            if (dac) DAC_DEVICE else super.getDeviceInfo()

        override fun getDeviceVolume(): Int =
            if (dac) dacVolume() else super.getDeviceVolume()

        override fun isDeviceMuted(): Boolean = if (dac) false else super.isDeviceMuted()

        override fun setDeviceVolume(volume: Int, flags: Int) {
            if (dac) DacVolume.set(volume / 100f) else super.setDeviceVolume(volume, flags)
        }

        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override fun setDeviceVolume(volume: Int) {
            if (dac) DacVolume.set(volume / 100f) else super.setDeviceVolume(volume)
        }

        override fun increaseDeviceVolume(flags: Int) {
            if (dac) DacVolume.step(+1) else super.increaseDeviceVolume(flags)
        }

        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override fun increaseDeviceVolume() {
            if (dac) DacVolume.step(+1) else super.increaseDeviceVolume()
        }

        override fun decreaseDeviceVolume(flags: Int) {
            if (dac) DacVolume.step(-1) else super.decreaseDeviceVolume(flags)
        }

        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override fun decreaseDeviceVolume() {
            if (dac) DacVolume.step(-1) else super.decreaseDeviceVolume()
        }

        override fun setDeviceMuted(muted: Boolean, flags: Int) {
            if (!dac) super.setDeviceMuted(muted, flags)
        }

        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override fun setDeviceMuted(muted: Boolean) {
            if (!dac) super.setDeviceMuted(muted)
        }

        override fun play() {
            onUserIntent()
            onManualPlaybackState(true)
            super.play()
        }

        override fun pause() {
            onAutoMixInterruptingIntent()
            onManualPlaybackState(false)
            super.pause()
        }

        override fun stop() {
            crossfade.cancelAutoMixVisual()
            onUserIntent()
            onManualPlaybackState(false)
            super.stop()
        }

        /**
         * A shuffle button outside the app — a car, a Bluetooth headset,
         * Android Auto, another app's controller — asks for ExoPlayer's own
         * shuffle mode. That mode plays the queue in a hidden random order while
         * the queue and the app's button still show it in order, so it is never
         * passed down: the request becomes the app's shuffle instead, which
         * rearranges the queue itself (see [QueueShuffle]).
         */
        override fun setShuffleModeEnabled(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled != QueueShuffle.enabled.value) onShuffleRequest()
        }

        /**
         * The app's shuffle, not ExoPlayer's (always off): what an outside
         * controller draws its button from. Reporting ExoPlayer's left a car
         * showing shuffle off, so its next tap asked for "on" again and shuffle
         * could be turned on from the car but never off.
         */
        override fun getShuffleModeEnabled(): Boolean = QueueShuffle.enabled.value

        /** [QueueShuffle] changed; tell the controllers, which never hear it from ExoPlayer. */
        fun onShuffleChanged(enabled: Boolean) {
            listeners.forEach { it.onShuffleModeEnabledChanged(enabled) }
            val events = Player.Events(FlagSet.Builder().add(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED).build())
            listeners.forEach { it.onEvents(this, events) }
        }

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) onUserIntent() else onAutoMixInterruptingIntent()
            onManualPlaybackState(playWhenReady)
            super.setPlayWhenReady(playWhenReady)
        }

        private fun onAutoMixInterruptingIntent() {
            crossfade.cancelAutoMixVisual()
            onUserIntent()
        }

        override fun seekTo(positionMs: Long) {
            onAutoMixInterruptingIntent()
            super.seekTo(positionMs)
        }

        override fun seekBack() {
            onAutoMixInterruptingIntent()
            super.seekBack()
        }

        override fun seekForward() {
            onAutoMixInterruptingIntent()
            super.seekForward()
        }

        override fun seekToPrevious() {
            onAutoMixInterruptingIntent()
            super.seekToPrevious()
        }

        override fun seekToDefaultPosition() {
            onAutoMixInterruptingIntent()
            super.seekToDefaultPosition()
        }

        override fun seekToDefaultPosition(mediaItemIndex: Int) {
            onAutoMixInterruptingIntent()
            super.seekToDefaultPosition(mediaItemIndex)
        }

        override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) {
            onAutoMixInterruptingIntent()
            prewarmLocalArtwork(mediaItems)
            super.setMediaItems(mediaItems, resetPosition)
        }

        override fun setMediaItems(
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ) {
            onAutoMixInterruptingIntent()
            prewarmLocalArtwork(mediaItems, startIndex)
            super.setMediaItems(mediaItems, startIndex, startPositionMs)
        }

        override fun addMediaItems(index: Int, mediaItems: List<MediaItem>) {
            onAutoMixInterruptingIntent()
            prewarmLocalArtwork(mediaItems)
            super.addMediaItems(index, mediaItems)
        }

        override fun addMediaItems(mediaItems: List<MediaItem>) {
            onAutoMixInterruptingIntent()
            prewarmLocalArtwork(mediaItems)
            super.addMediaItems(mediaItems)
        }

        override fun removeMediaItem(index: Int) {
            onAutoMixInterruptingIntent()
            super.removeMediaItem(index)
        }

        override fun removeMediaItems(fromIndex: Int, toIndex: Int) {
            onAutoMixInterruptingIntent()
            super.removeMediaItems(fromIndex, toIndex)
        }

        override fun moveMediaItem(currentIndex: Int, newIndex: Int) {
            onAutoMixInterruptingIntent()
            super.moveMediaItem(currentIndex, newIndex)
        }

        override fun moveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int) {
            onAutoMixInterruptingIntent()
            super.moveMediaItems(fromIndex, toIndex, newIndex)
        }

        override fun replaceMediaItems(
            fromIndex: Int,
            toIndex: Int,
            mediaItems: List<MediaItem>,
        ) {
            onAutoMixInterruptingIntent()
            prewarmLocalArtwork(mediaItems)
            super.replaceMediaItems(fromIndex, toIndex, mediaItems)
        }

        private fun prewarmLocalArtwork(mediaItems: List<MediaItem>, startIndex: Int = 0) {
            if (mediaItems.isEmpty()) return
            val idx = startIndex.coerceIn(0, mediaItems.lastIndex)
            val window = buildList {
                add(mediaItems[idx])
                if (idx + 1 < mediaItems.size) add(mediaItems[idx + 1])
                if (idx - 1 >= 0) add(mediaItems[idx - 1])
            }.mapNotNull { it.resolvedArtworkUrl() }
            if (window.isNotEmpty()) onPrewarmArtwork(window)
        }

        override fun clearMediaItems() {
            onAutoMixInterruptingIntent()
            super.clearMediaItems()
        }

        override fun getMediaMetadata(): MediaMetadata {
            val base = wrappedPlayer.mediaMetadata
            // Nothing queued, nothing to caption: the last track's line stays with it.
            val subtitle = getSubtitle()?.takeIf { wrappedPlayer.currentMediaItem != null }
            return if (!subtitle.isNullOrBlank()) {
                base.buildUpon().setSubtitle(subtitle).build()
            } else {
                base
            }
        }

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            onUserIntent()
            crossfade.onSkipRequested()
            if (mediaItemIndex !in 0 until wrappedPlayer.mediaItemCount) return
            if (mediaItemIndex <= wrappedPlayer.currentMediaItemIndex) {
                wrappedPlayer.seekTo(mediaItemIndex, positionMs)
                return
            }
            // A direct choice of a later queue row bypasses items between
            // current and target (and an AutoPlay row, even the next one,
            // becomes the new context). The in-app queue tap lands here too (as a
            // controller seek), so the notification, Auto, Wear and the app
            // all follow the one plan in [QueueTimeline.computeJumpOrder] —
            // in particular, bypassed USER_QUEUE rows are re-pinned after the
            // target rather than left behind the playhead, where
            // [QueueCoordinator.consumePlayedUserQueue] would delete them.
            QueueCoordinator.jumpToQueueItem(
                wrappedPlayer,
                mediaItemIndex,
                positionMs = positionMs,
                play = false,
            )
        }

        /**
         * The queue screen's history tap: [QueueCoordinator.replayFromHistory]
         * on the native player, so the moved row keeps its source and metadata.
         * Not a [seekTo] override, which every surface shares and which keeps
         * an earlier index a plain backward seek.
         */
        fun replayFromHistory(index: Int): Boolean {
            if (index !in 0 until wrappedPlayer.currentMediaItemIndex) return false
            onUserIntent()
            crossfade.onSkipRequested()
            return QueueCoordinator.replayFromHistory(wrappedPlayer, index)
        }

        override fun seekToPreviousMediaItem() {
            onUserIntent()
            crossfade.onSkipRequested()
            wrappedPlayer.seekToPrevious()
        }

        override fun seekToNextMediaItem() {
            onUserIntent()
            crossfade.onSkipRequested()
            wrappedPlayer.seekToNextMediaItem()
        }

        override fun seekToNext() {
            onUserIntent()
            crossfade.onSkipRequested()
            wrappedPlayer.seekToNext()
        }
    }

    /**
     * Handles browsing and content resolution for Android Auto and other MediaBrowser clients.
     */
    private inner class MediaLibraryCallback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            if (!isControllerAllowed(
                    packageName = controller.packageName,
                    ownPackage = packageName,
                    trusted = controller.isTrusted,
                    automotive = session.isAutomotiveController(controller),
                    autoCompanion = session.isAutoCompanionController(controller),
                    mediaControlGranted = holdsMediaControlGrant(controller),
                )
            ) {
                return MediaSession.ConnectionResult.reject()
            }
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(favoriteCommand)
                .add(boundedContextCommand)
                .add(clearBoundedContextCommand)
                .add(autoplayCommand)
                .add(shuffleCommand)
                .add(beginRadioQueueCommand)
                .add(commitRadioQueueCommand)
                .add(queueMoveToUserCommand)
                .add(queueReplayHistoryCommand)
                .add(queueRemoveUndoCommand)
                .add(queueRemoveEntriesUndoCommand)
                .add(queueClearUndoCommand)
                .add(queueUndoCommand)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                ACTION_QUEUE_REMOVE_WITH_UNDO, ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO,
                ACTION_QUEUE_CLEAR_WITH_UNDO, ACTION_QUEUE_UNDO -> {
                    val editArgs = Bundle(args)
                    return scope.future {
                        queueMoveMutex.withLock {
                            val success = when (customCommand.customAction) {
                                ACTION_QUEUE_UNDO -> undoQueueEdit(editArgs)
                                ACTION_QUEUE_REMOVE_ENTRIES_WITH_UNDO ->
                                    removeQueueEntriesWithUndo(editArgs)
                                else -> removeQueueWithUndo(
                                    editArgs,
                                    customCommand.customAction == ACTION_QUEUE_CLEAR_WITH_UNDO,
                                )
                            }
                            SessionResult(if (success) SessionResult.RESULT_SUCCESS else SessionError.ERROR_INVALID_STATE)
                        }
                    }
                }
                ACTION_QUEUE_MOVE_TO_USER -> {
                    val moveArgs = Bundle(args)
                    return scope.future {
                        queueMoveMutex.withLock {
                            SessionResult(
                                if (moveQueueEntryToUser(moveArgs)) SessionResult.RESULT_SUCCESS
                                else SessionError.ERROR_INVALID_STATE,
                            )
                        }
                    }
                }
                ACTION_QUEUE_REPLAY_HISTORY -> {
                    val replayArgs = Bundle(args)
                    return scope.future {
                        queueMoveMutex.withLock {
                            SessionResult(
                                if (replayFromHistory(replayArgs)) SessionResult.RESULT_SUCCESS
                                else SessionError.ERROR_INVALID_STATE,
                            )
                        }
                    }
                }
                ACTION_START_BOUNDED_CONTEXT -> startBoundedContext(args)
                ACTION_CLEAR_BOUNDED_CONTEXT -> clearBoundedContext()
                ACTION_TOGGLE_AUTOPLAY -> toggleAutoplayFromNotification()
                ACTION_TOGGLE_SHUFFLE -> toggleShuffleFromSession()
                ACTION_BEGIN_RADIO_QUEUE -> beginRadioQueue()
                ACTION_COMMIT_RADIO_QUEUE -> player?.let(::saveQueueSnapshotImmediately)
                ACTION_TOGGLE_FAVORITE -> session.player.currentMediaItem
                    ?.takeIf(::canLike)
                    ?.let { item -> OfflinePlaylists.toggleLike(item.toSong()) }
                else -> return Futures.immediateFuture(
                    SessionResult(SessionError.ERROR_NOT_SUPPORTED),
                )
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val isRecent = params?.isRecent == true ||
                params?.extras?.getBoolean("android.service.media.extra.RECENT") == true ||
                params?.extras?.getBoolean("androidx.media.MediaBrowserCompat.EXTRA_RECENT") == true

            val rootId = if (isRecent) MEDIA_LOCAL_MUSIC_ID else MEDIA_ROOT_ID
            val rootExtras = buildContentStyleBundle(
                CONTENT_STYLE_GRID_ITEM_HINT_VALUE,
                CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
            )
            val rootItem = MediaItem.Builder()
                .setMediaId(rootId)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(getString(R.string.app_name))
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .setExtras(rootExtras)
                        .build(),
                )
                .build()
            val rootParams = LibraryParams.Builder()
                .setExtras(rootExtras)
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(rootItem, rootParams))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
            val isGridFolder = parentId == MEDIA_ROOT_ID ||
                parentId == MEDIA_PLAYLISTS_ID ||
                parentId == MEDIA_ALBUMS_ID ||
                parentId == MEDIA_ARTISTS_ID
            val items: List<MediaItem> = when (parentId) {
                MEDIA_ROOT_ID -> listOf(
                    createFolderItem(MEDIA_LOCAL_MUSIC_ID, getString(R.string.local_music), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    createFolderItem(MEDIA_RECENTLY_PLAYED_ID, getString(R.string.auto_recent), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                    createFolderItem(MEDIA_ALBUMS_ID, getString(R.string.albums), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, isGrid = true),
                    createFolderItem(MEDIA_ARTISTS_ID, getString(R.string.artists), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS, isGrid = true),
                    createFolderItem(MEDIA_LIKED_ID, getString(R.string.auto_liked), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                    createFolderItem(MEDIA_PLAYLISTS_ID, getString(R.string.playlists), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, isGrid = true),
                )
                MEDIA_RECENTLY_PLAYED_ID -> {
                    val recents = ListeningStats.recentTrackStats(MAX_AUTO_PAGE_SIZE).mapNotNull { stat ->
                        LocalIndexStore.resolveSong(stat.trackKey) ?: run {
                            val localUri = stat.trackKey.takeIf { it.startsWith("content://") || it.startsWith("file://") }
                            val localArtists = if (localUri != null) {
                                dev.heyshaquib.melodrift.data.LocalGroups.artistRefs(stat.artist)
                            } else {
                                emptyList()
                            }
                            Song(
                                videoId = stat.trackKey,
                                title = stat.title,
                                artist = stat.artist,
                                thumbnailUrl = null,
                                artistId = localArtists.firstOrNull()?.browseId,
                                artists = localArtists,
                                localUri = localUri,
                            )
                        }
                    }
                    recents.forEach { songCache[it.videoId] = it }
                    if (recents.isNotEmpty()) {
                        autoBrowseItems(recents, QueueSource(getString(R.string.auto_recent), PlaybackSourceType.HISTORY))
                    } else {
                        listOf(
                            createInfoItem(
                                "msg:empty_recent",
                                getString(R.string.auto_empty_recent_title),
                                getString(R.string.auto_empty_recent_subtitle),
                            ),
                        )
                    }
                }
                MEDIA_ALBUMS_ID -> {
                    val local = LocalMediaRepository.getLocalMusic(this@PlaybackService)
                    val albums = LocalGroups.albumsOf("local:all", local)
                    if (albums.isNotEmpty()) {
                        albums.map { album ->
                            createGridPlaylistItem(
                                mediaId = "auto_album:${album.browseId}",
                                title = album.title,
                                subtitle = album.subtitle,
                                artworkUrl = album.thumbnailUrl,
                                mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS,
                            )
                        }
                    } else {
                        listOf(
                            createInfoItem(
                                "msg:empty_albums",
                                getString(R.string.auto_empty_albums_title),
                                getString(R.string.auto_empty_albums_subtitle),
                            ),
                        )
                    }
                }
                MEDIA_ARTISTS_ID -> {
                    val local = LocalMediaRepository.getLocalMusic(this@PlaybackService)
                    val artists = LocalGroups.artistsOf("local:all", local)
                    if (artists.isNotEmpty()) {
                        artists.map { artist ->
                            createGridPlaylistItem(
                                mediaId = "auto_artist:${artist.browseId}",
                                title = artist.title,
                                subtitle = artist.subtitle,
                                artworkUrl = artist.thumbnailUrl,
                                mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS,
                            )
                        }
                    } else {
                        listOf(
                            createInfoItem(
                                "msg:empty_artists",
                                getString(R.string.auto_empty_artists_title),
                                getString(R.string.auto_empty_artists_subtitle),
                            ),
                        )
                    }
                }
                MEDIA_LIKED_ID -> {
                    val liked = OfflinePlaylists.get(OfflinePlaylists.PREFIX + OfflinePlaylists.LIKED_ID)?.songs.orEmpty()
                    liked.forEach { songCache[it.videoId] = it }
                    if (liked.isNotEmpty()) {
                        autoBrowseItems(liked, QueueSource(getString(R.string.auto_liked), PlaybackSourceType.BROWSE, OfflinePlaylists.PREFIX + OfflinePlaylists.LIKED_ID))
                    } else {
                        listOf(
                            createInfoItem(
                                "msg:empty_liked",
                                getString(R.string.auto_empty_liked_title),
                                getString(R.string.auto_empty_liked_subtitle),
                            ),
                        )
                    }
                }
                MEDIA_PLAYLISTS_ID -> {
                    val playlists = OfflinePlaylists.playlists.value.filterNot { it.isLiked }
                    if (playlists.isNotEmpty()) {
                        playlists.map { pl ->
                            createGridPlaylistItem(
                                mediaId = "offline_playlist:${pl.id}",
                                title = pl.title,
                                subtitle = "${pl.songs.size}",
                                artworkUrl = pl.songs.firstNotNullOfOrNull { it.thumbnailUrl },
                            )
                        }
                    } else {
                        listOf(
                            createInfoItem(
                                "msg:empty_playlists",
                                getString(R.string.auto_empty_playlists_title),
                                getString(R.string.auto_empty_playlists_subtitle),
                            ),
                        )
                    }
                }
                MEDIA_LOCAL_MUSIC_ID -> {
                    val local = LocalMediaRepository.getLocalMusic(this@PlaybackService)
                    local.forEach { songCache[it.videoId] = it }
                    if (local.isNotEmpty()) {
                        autoBrowseItems(local, QueueSource(getString(R.string.local_music), PlaybackSourceType.BROWSE, parentId))
                    } else {
                        listOf(
                            createInfoItem(
                                "msg:empty_local",
                                getString(R.string.auto_empty_offline_title),
                                getString(R.string.auto_empty_offline_subtitle),
                            ),
                        )
                    }
                }
                else -> {
                    when {
                        parentId.startsWith("offline_playlist:") -> {
                            val id = parentId.removePrefix("offline_playlist:")
                            val pl = OfflinePlaylists.get(OfflinePlaylists.PREFIX + id)
                            val songs = pl?.songs.orEmpty()
                            songs.forEach { songCache[it.videoId] = it }
                            if (songs.isNotEmpty()) {
                                autoBrowseItems(
                                    songs,
                                    QueueSource(pl?.title ?: getString(R.string.playlists), PlaybackSourceType.BROWSE, OfflinePlaylists.PREFIX + id),
                                )
                            } else {
                                emptyList()
                            }
                        }
                        parentId.startsWith("auto_album:") -> {
                            val browseId = parentId.removePrefix("auto_album:")
                            val local = LocalMediaRepository.getLocalMusic(this@PlaybackService)
                            val group = LocalGroups.groupOf(browseId, local)
                            val songs = group?.songs.orEmpty()
                            songs.forEach { songCache[it.videoId] = it }
                            if (songs.isNotEmpty()) {
                                autoBrowseItems(songs, QueueSource(group?.title ?: getString(R.string.albums), PlaybackSourceType.BROWSE, browseId))
                            } else {
                                emptyList()
                            }
                        }
                        parentId.startsWith("auto_artist:") -> {
                            val browseId = parentId.removePrefix("auto_artist:")
                            val local = LocalMediaRepository.getLocalMusic(this@PlaybackService)
                            val group = LocalGroups.groupOf(browseId, local)
                            val songs = group?.songs.orEmpty()
                            songs.forEach { songCache[it.videoId] = it }
                            if (songs.isNotEmpty()) {
                                autoBrowseItems(songs, QueueSource(group?.title ?: getString(R.string.artists), PlaybackSourceType.BROWSE, browseId))
                            } else {
                                emptyList()
                            }
                        }
                        else -> {
                            val cachedSong = songCache[parentId]
                            if (cachedSong != null) listOf(cachedSong.toMediaItem()) else emptyList()
                        }
                    }
                }
            }
            val returnParams = LibraryParams.Builder().setExtras(
                buildContentStyleBundle(
                    if (isGridFolder) CONTENT_STYLE_GRID_ITEM_HINT_VALUE else CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
                    CONTENT_STYLE_LIST_ITEM_HINT_VALUE,
                ),
            ).build()
            LibraryResult.ofItemList(ImmutableList.copyOf(paginate(items, page, pageSize)), returnParams)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = scope.future(Dispatchers.IO) {
            if (mediaId.startsWith("auto-browse:")) {
                val selection = runCatching { autoBrowseSelection(mediaId) }.getOrNull()
                if (selection != null) {
                    val (context, index) = selection
                    return@future LibraryResult.ofItem(
                        context.songs[index].toMediaItem().buildUpon().setMediaId(mediaId).build(), null,
                    )
                }
            }
            val item = when (mediaId) {
                MEDIA_ROOT_ID -> MediaItem.Builder()
                    .setMediaId(MEDIA_ROOT_ID)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(getString(R.string.app_name))
                            .setIsBrowsable(true)
                            .setIsPlayable(false)
                            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                            .build(),
                    ).build()
                MEDIA_PLAYLISTS_ID -> createFolderItem(MEDIA_PLAYLISTS_ID, getString(R.string.playlists), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS, isGrid = true)
                MEDIA_LIKED_ID -> createFolderItem(MEDIA_LIKED_ID, getString(R.string.auto_liked), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS)
                MEDIA_LOCAL_MUSIC_ID -> createFolderItem(MEDIA_LOCAL_MUSIC_ID, getString(R.string.local_music))
                MEDIA_RECENTLY_PLAYED_ID -> createFolderItem(MEDIA_RECENTLY_PLAYED_ID, getString(R.string.auto_recent))
                MEDIA_ALBUMS_ID -> createFolderItem(MEDIA_ALBUMS_ID, getString(R.string.albums), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS, isGrid = true)
                MEDIA_ARTISTS_ID -> createFolderItem(MEDIA_ARTISTS_ID, getString(R.string.artists), mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS, isGrid = true)
                else -> {
                    if (mediaId.startsWith("msg:")) {
                        createInfoItem(
                            mediaId,
                            getString(R.string.auto_unavailable_title),
                            getString(R.string.auto_unavailable_subtitle),
                        )
                    } else if (mediaId.startsWith("offline_playlist:")) {
                        val id = mediaId.removePrefix("offline_playlist:")
                        val pl = OfflinePlaylists.get(OfflinePlaylists.PREFIX + id)
                        createGridPlaylistItem(
                            mediaId = mediaId,
                            title = pl?.title ?: getString(R.string.playlists),
                            mediaType = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
                        )
                    } else if (mediaId.startsWith("auto_album:") || mediaId.startsWith("auto_artist:")) {
                        val isAlbum = mediaId.startsWith("auto_album:")
                        val browseId = mediaId.substringAfter(':')
                        val title = LocalGroups.groupOf(browseId, LocalMediaRepository.getLocalMusic(this@PlaybackService))?.title
                            ?: getString(if (isAlbum) R.string.albums else R.string.artists)
                        createGridPlaylistItem(
                            mediaId = mediaId,
                            title = title,
                            mediaType = if (isAlbum) MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS else MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS,
                        )
                    } else {
                        val cached = songCache[mediaId]
                        cached?.toMediaItem() ?: createInfoItem(
                            "msg:unavailable|$mediaId",
                            getString(R.string.auto_unavailable_title),
                            getString(R.string.auto_unavailable_subtitle),
                        )
                    }
                }
            }
            LibraryResult.ofItem(item, null)
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future(Dispatchers.IO) {
            val activePlayer = player
            if (activePlayer != null && activePlayer.mediaItemCount > 0) {
                val count = activePlayer.mediaItemCount
                val currentIndex = activePlayer.currentMediaItemIndex.coerceIn(0, count - 1)
                val window = LastPlayed.window(count, currentIndex)
                val currentItems = window.map { activePlayer.getMediaItemAt(it) }
                val startIndex = currentIndex - window.first
                val startPositionMs = activePlayer.currentPosition.coerceAtLeast(0L)
                return@future MediaSession.MediaItemsWithStartPosition(
                    ImmutableList.copyOf(currentItems),
                    startIndex,
                    startPositionMs,
                )
            }

            val localSongs = LocalMediaRepository.getLocalMusic(this@PlaybackService)
            if (localSongs.isNotEmpty()) {
                val items = localSongs.take(BoundedQueuePlanner.MAX_PHYSICAL_CONTEXT).map { it.toMediaItem() }
                return@future MediaSession.MediaItemsWithStartPosition(
                    ImmutableList.copyOf(items),
                    0,
                    0L,
                )
            }

            MediaSession.MediaItemsWithStartPosition(
                ImmutableList.of(),
                0,
                0L,
            )
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> = scope.future(Dispatchers.IO) {
            val (songs, browses) = searchAll(query)
            storeSearchResults(query, songs, browses)
            session.notifySearchResultChanged(browser, query, songs.size + browses.size, params)
            LibraryResult.ofVoid(params)
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future(Dispatchers.IO) {
            val cachedSongs = searchResults[query]
            val cachedBrowses = searchBrowseResults[query]
            val (songs, browses) = if (cachedSongs != null || cachedBrowses != null) {
                cachedSongs.orEmpty() to cachedBrowses.orEmpty()
            } else {
                searchAll(query).also { storeSearchResults(query, it.first, it.second) }
            }
            songs.forEach { songCache[it.videoId] = it }
            val items = songs.map { it.toMediaItem() } + browses.map(::browseItemToGridItem)
            LibraryResult.ofItemList(ImmutableList.copyOf(paginate(items, page, pageSize)), params)
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future(Dispatchers.IO) {
            val selected = (if (startIndex in mediaItems.indices) mediaItems[startIndex] else null)
                ?: mediaItems.singleOrNull()
                ?: mediaItems.firstOrNull { it.mediaId.startsWith("auto-browse:") }
            if (selected?.mediaId?.startsWith("auto-browse:") == true) {
                val (context, index) = try {
                    autoBrowseSelection(selected.mediaId)
                } catch (expired: ExpiredBrowseContextException) {
                    withContext(Dispatchers.Main) {
                        mediaSession.sendError(
                            controller,
                            SessionError(SessionError.ERROR_BAD_VALUE, "Reopen the folder and select the track again"),
                        )
                    }
                    throw expired
                }
                return@future withContext(Dispatchers.Main) {
                    val token = BoundedContextRequests.put(
                        BoundedContextRequests.Request(
                            songs = context.songs,
                            startIndex = index,
                            source = context.source,
                            continuationToken = null,
                            shuffle = QueueShuffle.enabled.value,
                        ),
                    )
                    val request = checkNotNull(BoundedContextRequests.take(token))
                    val result = prepareBoundedContext(request)
                    if (result == null) {
                        BoundedContextRequests.discard(token)
                        error("Player unavailable or browse context contains no playable tracks")
                    }
                    MediaSession.MediaItemsWithStartPosition(
                        result.mediaItems, result.startIndex, startPositionMs.coerceAtLeast(0L),
                    )
                }
            }
            val resolved = resolveMediaItems(mediaItems)
            val validIndex = startIndex.coerceIn(0, (resolved.size - 1).coerceAtLeast(0))
            MediaSession.MediaItemsWithStartPosition(
                ImmutableList.copyOf(resolved),
                validIndex,
                startPositionMs.coerceAtLeast(0L),
            )
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = scope.future(Dispatchers.IO) {
            resolveMediaItems(mediaItems)
        }

        private fun autoBrowseSelection(mediaId: String): Pair<AutoBrowseContext, Int> {
            val parts = mediaId.split(':')
            require(parts.size == 3 && parts[0] == "auto-browse") { "Invalid browse id" }
            val context = synchronized(autoBrowseContexts) { autoBrowseContexts[parts[1]] }
            if (context == null) throw ExpiredBrowseContextException()
            val index = parts[2].toIntOrNull()
            require(index != null && index in context.songs.indices) { "Invalid browse index" }
            return context to index
        }

        private suspend fun resolveMediaItems(mediaItems: List<MediaItem>): List<MediaItem> {
            val resolved = mutableListOf<MediaItem>()
            for (item in mediaItems) {
                val id = item.mediaId
                val searchQuery = item.requestMetadata.searchQuery
                when {
                    id.startsWith("auto-browse:") -> {
                        val selection = runCatching { autoBrowseSelection(id) }.getOrNull()
                        if (selection != null) {
                            val (context, index) = selection
                            resolved.add(context.songs[index].toMediaItem())
                        }
                    }
                    !searchQuery.isNullOrBlank() -> {
                        val (songs, _) = searchAll(searchQuery)
                        songs.forEach { songCache[it.videoId] = it }
                        resolved.addAll(songs.map { it.toMediaItem() })
                    }
                    id.startsWith("offline_playlist:") -> {
                        val plId = id.removePrefix("offline_playlist:")
                        val songs = OfflinePlaylists.get(OfflinePlaylists.PREFIX + plId)?.songs.orEmpty()
                        songs.forEach { songCache[it.videoId] = it }
                        resolved.addAll(songs.map { it.toMediaItem() })
                    }
                    id.startsWith("auto_album:") || id.startsWith("auto_artist:") -> {
                        val browseId = id.substringAfter(':')
                        val local = LocalMediaRepository.getLocalMusic(this@PlaybackService)
                        val songs = LocalGroups.groupOf(browseId, local)?.songs.orEmpty()
                        songs.forEach { songCache[it.videoId] = it }
                        resolved.addAll(songs.map { it.toMediaItem() })
                    }
                    id == MEDIA_RECENTLY_PLAYED_ID -> {
                        val recents = ListeningStats.recentTrackStats(MAX_AUTO_PAGE_SIZE).mapNotNull { stat ->
                            LocalIndexStore.resolveSong(stat.trackKey)
                        }
                        recents.forEach { songCache[it.videoId] = it }
                        resolved.addAll(recents.map { it.toMediaItem() })
                    }
                    id == MEDIA_LIKED_ID -> {
                        val songs = OfflinePlaylists.get(OfflinePlaylists.PREFIX + OfflinePlaylists.LIKED_ID)?.songs.orEmpty()
                        songs.forEach { songCache[it.videoId] = it }
                        resolved.addAll(songs.map { it.toMediaItem() })
                    }
                    id == MEDIA_PLAYLISTS_ID -> {
                        val first = OfflinePlaylists.playlists.value.firstOrNull { !it.isLiked }
                        val songs = first?.songs.orEmpty()
                        songs.forEach { songCache[it.videoId] = it }
                        resolved.addAll(songs.map { it.toMediaItem() })
                    }
                    id == MEDIA_ROOT_ID || id == MEDIA_LOCAL_MUSIC_ID -> {
                        val local = LocalMediaRepository.getLocalMusic(this@PlaybackService)
                        local.forEach { songCache[it.videoId] = it }
                        resolved.addAll(local.map { it.toMediaItem() })
                    }
                    songCache.containsKey(id) -> {
                        resolved.add(songCache[id]!!.toMediaItem())
                    }
                    item.localConfiguration != null -> {
                        resolved.add(item)
                    }
                    item.requestMetadata.mediaUri != null -> {
                        val uri = item.requestMetadata.mediaUri!!
                        if (uri.scheme == "content" || uri.scheme == "file") {
                            resolved.add(item.buildUpon().setUri(uri).build())
                        }
                    }
                    else -> {
                        val cached = songCache[id]
                        if (cached != null) {
                            resolved.add(cached.toMediaItem())
                        } else {
                            val song = item.toSong()
                            if (song.localUri != null) resolved.add(song.toMediaItem())
                        }
                    }
                }
            }
            return if (resolved.isEmpty()) mediaItems else resolved
        }
    }

    private fun buildContentStyleBundle(browsableHint: Int, playableHint: Int): Bundle =
        Bundle().apply {
            putInt(EXTRA_CONTENT_STYLE_BROWSABLE_HINT, browsableHint)
            putInt(EXTRA_CONTENT_STYLE_PLAYABLE_HINT, playableHint)
            putInt(EXTRA_CONTENT_STYLE_BROWSABLE_HINT_AX, browsableHint)
            putInt(EXTRA_CONTENT_STYLE_PLAYABLE_HINT_AX, playableHint)
            putInt(EXTRA_CONTENT_STYLE_BROWSABLE_HINT_LEGACY, browsableHint)
            putInt(EXTRA_CONTENT_STYLE_PLAYABLE_HINT_LEGACY, playableHint)
            putInt("android.media.extras.CONTENT_STYLE_BROWSABLE_HINT", browsableHint)
            putInt("android.media.extras.CONTENT_STYLE_PLAYABLE_HINT", playableHint)
            putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", browsableHint)
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", playableHint)
            putBoolean(EXTRA_CONTENT_STYLE_SUPPORTED, true)
            putBoolean(EXTRA_CONTENT_STYLE_SUPPORTED_AX, true)
        }

    private fun <T> paginate(items: List<T>, page: Int, pageSize: Int): List<T> {
        if (page < 0 || pageSize <= 0 || items.isEmpty()) return emptyList()
        val safePageSize = pageSize.coerceAtMost(MAX_AUTO_PAGE_SIZE)
        val fromLong = page.toLong() * safePageSize.toLong()
        if (fromLong >= items.size.toLong()) return emptyList()
        val from = fromLong.toInt()
        val to = (fromLong + safePageSize).coerceAtMost(items.size.toLong()).toInt()
        return items.subList(from, to)
    }

    private fun createGridPlaylistItem(
        mediaId: String,
        title: String,
        subtitle: String? = null,
        artworkUrl: String? = null,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(mediaId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(artworkUrl?.artworkAt(NOTIFICATION_ART_PX)?.let(Uri::parse))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(mediaType)
                .setExtras(buildContentStyleBundle(CONTENT_STYLE_GRID_ITEM_HINT_VALUE, CONTENT_STYLE_LIST_ITEM_HINT_VALUE))
                .build(),
        )
        .build()

    private suspend fun searchAll(query: String): Pair<List<Song>, List<BrowseItem>> {
        val safeQuery = query.trim().take(MAX_AUTO_SEARCH_QUERY_CHARS)
        if (safeQuery.isEmpty()) return emptyList<Song>() to emptyList()
        val local = LocalMediaRepository.getLocalMusic(this@PlaybackService)
        val songs = local
            .filter {
                val trackKey = it.localUri ?: it.videoId
                val genreMatch = LocalIndexStore.track(trackKey)?.genre?.contains(safeQuery, ignoreCase = true) == true
                it.title.contains(safeQuery, ignoreCase = true) ||
                    it.artist.contains(safeQuery, ignoreCase = true) ||
                    (it.albumName?.contains(safeQuery, ignoreCase = true) == true) ||
                    genreMatch
            }
            .distinctBy { it.videoId }
        val playlistBrowses = OfflinePlaylists.playlists.value
            .filter { !it.isLiked && it.title.contains(safeQuery, ignoreCase = true) }
            .map { pl ->
                BrowseItem(
                    browseId = "offline_playlist:${pl.id}",
                    title = pl.title,
                    subtitle = "${pl.songs.size}",
                    thumbnailUrl = pl.songs.firstNotNullOfOrNull { it.thumbnailUrl },
                    type = BrowseType.PLAYLIST,
                )
            }
        val albumBrowses = LocalGroups.albumsOf("local:all", local)
            .filter { it.title.contains(safeQuery, ignoreCase = true) || it.subtitle.contains(safeQuery, ignoreCase = true) }
            .map { album ->
                BrowseItem(
                    browseId = "auto_album:${album.browseId}",
                    title = album.title,
                    subtitle = album.subtitle,
                    thumbnailUrl = album.thumbnailUrl,
                    type = BrowseType.ALBUM,
                )
            }
        val artistBrowses = LocalGroups.artistsOf("local:all", local)
            .filter { it.title.contains(safeQuery, ignoreCase = true) }
            .map { artist ->
                BrowseItem(
                    browseId = "auto_artist:${artist.browseId}",
                    title = artist.title,
                    subtitle = artist.subtitle,
                    thumbnailUrl = artist.thumbnailUrl,
                    type = BrowseType.ARTIST,
                )
            }
        return songs to (artistBrowses + albumBrowses + playlistBrowses)
    }

    private fun storeSearchResults(query: String, songs: List<Song>, browses: List<BrowseItem>) {
        while (searchResults.size >= MAX_AUTO_SEARCH_CACHE_ENTRIES) {
            val key = searchResults.keys.firstOrNull() ?: break
            searchResults.remove(key)
            searchBrowseResults.remove(key)
        }
        searchResults[query] = songs
        searchBrowseResults[query] = browses
        songs.forEach { songCache[it.videoId] = it }
    }

    private fun browseItemToGridItem(item: BrowseItem): MediaItem = createGridPlaylistItem(
        mediaId = item.browseId,
        title = item.title,
        subtitle = item.subtitle,
        artworkUrl = item.thumbnailUrl,
        mediaType = when (item.type) {
            BrowseType.ALBUM -> MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS
            BrowseType.ARTIST -> MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS
            else -> MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS
        },
    )

    private fun createFolderItem(
        mediaId: String,
        title: String,
        subtitle: String? = null,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
        isGrid: Boolean = false,
    ): MediaItem {
        val style = if (isGrid) CONTENT_STYLE_GRID_ITEM_HINT_VALUE else CONTENT_STYLE_LIST_ITEM_HINT_VALUE
        val extras = buildContentStyleBundle(style, CONTENT_STYLE_LIST_ITEM_HINT_VALUE)
        return MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(if (isGrid && mediaType == MediaMetadata.MEDIA_TYPE_FOLDER_MIXED) MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS else mediaType)
                    .setExtras(extras)
                    .build(),
            )
            .build()
    }

    private fun MediaItem.withGridStyle(): MediaItem {
        val currentExtras = mediaMetadata.extras ?: Bundle()
        val newExtras = Bundle(currentExtras).apply {
            putInt(EXTRA_CONTENT_STYLE_BROWSABLE_HINT, CONTENT_STYLE_GRID_ITEM_HINT_VALUE)
            putInt(EXTRA_CONTENT_STYLE_PLAYABLE_HINT, CONTENT_STYLE_GRID_ITEM_HINT_VALUE)
            putInt(EXTRA_CONTENT_STYLE_BROWSABLE_HINT_AX, CONTENT_STYLE_GRID_ITEM_HINT_VALUE)
            putInt(EXTRA_CONTENT_STYLE_PLAYABLE_HINT_AX, CONTENT_STYLE_GRID_ITEM_HINT_VALUE)
            putInt(EXTRA_CONTENT_STYLE_BROWSABLE_HINT_LEGACY, CONTENT_STYLE_GRID_ITEM_HINT_VALUE)
            putInt(EXTRA_CONTENT_STYLE_PLAYABLE_HINT_LEGACY, CONTENT_STYLE_GRID_ITEM_HINT_VALUE)
            putInt("android.media.extras.CONTENT_STYLE_BROWSABLE_HINT", CONTENT_STYLE_GRID_ITEM_HINT_VALUE)
            putInt("android.media.extras.CONTENT_STYLE_PLAYABLE_HINT", CONTENT_STYLE_GRID_ITEM_HINT_VALUE)
            putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", CONTENT_STYLE_GRID_ITEM_HINT_VALUE)
            putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", CONTENT_STYLE_GRID_ITEM_HINT_VALUE)
            putBoolean(EXTRA_CONTENT_STYLE_SUPPORTED, true)
            putBoolean(EXTRA_CONTENT_STYLE_SUPPORTED_AX, true)
        }
        return buildUpon()
            .setMediaMetadata(
                mediaMetadata.buildUpon()
                    .setIsBrowsable(true)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS)
                    .setExtras(newExtras)
                    .build(),
            )
            .build()
    }

    private fun createInfoItem(mediaId: String, title: String, subtitle: String? = null): MediaItem =
        MediaItem.Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setIsBrowsable(false)
                    .setIsPlayable(false)
                    .setExtras(buildContentStyleBundle(CONTENT_STYLE_LIST_ITEM_HINT_VALUE, CONTENT_STYLE_LIST_ITEM_HINT_VALUE))
                    .build(),
            )
            .build()

    private fun pauseListenBrainzProgress() {
        val started = listenBrainzLastResumeElapsedMs
        if (started > 0L) {
            listenBrainzAccumulatedPlayMs += (SystemClock.elapsedRealtime() - started).coerceAtLeast(0L)
            listenBrainzLastResumeElapsedMs = 0L
        }
    }

    private fun submitListenBrainzPlayingNow(song: Song, positionMs: Long, durationMs: Long?) {
        val lbEnabled = AppSettings.scrobblingAvailable && AppSettings.listenBrainzEnabled.value
        val lbToken = AppSettings.listenBrainzToken.value
        if (!lbEnabled || lbToken.isBlank()) return
        if (!ListenBrainzManager.isScrobbleableTrack(song.title, song.artist)) return
        val primaryOnly = AppSettings.listenBrainzPrimaryArtistOnly.value
        scope.launch {
            ListenBrainzManager.submitPlayingNow(lbToken, song, positionMs, durationMs, primaryOnly)
        }
    }

    private fun submitListenBrainzIfEligible(
        endedNaturally: Boolean,
        targetScope: CoroutineScope,
    ) {
        val song = listenBrainzSong ?: return
        val startMs = listenBrainzStartMs
        if (startMs <= 0L || listenBrainzSubmittedStartMs == startMs) return
        val lbEnabled = AppSettings.scrobblingAvailable && AppSettings.listenBrainzEnabled.value
        val lbToken = AppSettings.listenBrainzToken.value
        if (!lbEnabled || lbToken.isBlank()) return
        if (!ListenBrainzManager.isScrobbleableTrack(song.title, song.artist)) return

        val resolvedDurationMs = listenBrainzDurationMs?.takeIf { it > 0L } ?: song.durationMillis()
        val minDurationMs = AppSettings.scrobbleMinDuration.value * 1000L
        if (resolvedDurationMs in 1L..minDurationMs) return

        val playedMs = listenBrainzAccumulatedPlayMs
        val thresholdMs = if (resolvedDurationMs > 0L) {
            minOf(resolvedDurationMs / 2L, 240_000L)
        } else {
            240_000L
        }
        val eligible = if (endedNaturally) {
            val naturalFloorMs = if (resolvedDurationMs > 0L) minOf(10_000L, resolvedDurationMs / 2L) else 10_000L
            playedMs >= naturalFloorMs
        } else {
            playedMs >= thresholdMs
        }
        if (!eligible) return

        listenBrainzSubmittedStartMs = startMs
        val endMs = System.currentTimeMillis()
        val durationForSubmit = resolvedDurationMs.takeIf { it > 0L }
        val primaryOnly = AppSettings.listenBrainzPrimaryArtistOnly.value
        targetScope.launch {
            ScrobbleRetry.submitListenBrainz(
                song = song,
                startMs = startMs,
                endMs = endMs,
                durationMs = durationForSubmit,
                primaryArtistOnly = primaryOnly,
            )
        }
    }

    private data class LibrefmScrobbleSnapshot(
        val librefmEnabled: Boolean,
        val scrobbleEnabled: Boolean,
        val nowPlaying: Boolean,
        val primaryArtistOnly: Boolean,
        val sessionKey: String,
        val endpoint: String,
        val minDuration: Int,
        val delayPercent: Float,
        val delaySeconds: Int,
    )

    private companion object {
        /** How often Karaoke's masks hear the playhead and its button its status. */
        const val KARAOKE_TICK_MS = 250L
        const val MEDIA_ROOT_ID = "root"
        const val MEDIA_PLAYLISTS_ID = "playlists"
        const val MEDIA_LIKED_ID = "liked"
        const val MEDIA_LOCAL_MUSIC_ID = "local_music"
        const val MEDIA_RECENTLY_PLAYED_ID = "recent"
        const val MEDIA_ALBUMS_ID = "albums"
        const val MEDIA_ARTISTS_ID = "artists"
        const val MAX_AUTO_PAGE_SIZE = 50
        const val MAX_AUTO_SEARCH_QUERY_CHARS = 200
        const val MAX_AUTO_SEARCH_CACHE_ENTRIES = 20

        val ROOT_CHILDREN: List<String> = listOf(
            MEDIA_LOCAL_MUSIC_ID,
            MEDIA_RECENTLY_PLAYED_ID,
            MEDIA_ALBUMS_ID,
            MEDIA_ARTISTS_ID,
            MEDIA_LIKED_ID,
            MEDIA_PLAYLISTS_ID,
        )

        // Android Auto Content Style Hints
        const val EXTRA_CONTENT_STYLE_SUPPORTED = "android.media.browse.extra.CONTENT_STYLE_SUPPORTED"
        const val EXTRA_CONTENT_STYLE_SUPPORTED_AX = "androidx.media.contentstyle.CONTENT_STYLE_SUPPORTED"
        const val EXTRA_CONTENT_STYLE_BROWSABLE_HINT = "android.media.browse.extra.CONTENT_STYLE_BROWSABLE_HINT"
        const val EXTRA_CONTENT_STYLE_PLAYABLE_HINT = "android.media.browse.extra.CONTENT_STYLE_PLAYABLE_HINT"
        const val EXTRA_CONTENT_STYLE_BROWSABLE_HINT_AX = "androidx.media.contentstyle.CONTENT_STYLE_BROWSABLE_HINT"
        const val EXTRA_CONTENT_STYLE_PLAYABLE_HINT_AX = "androidx.media.contentstyle.CONTENT_STYLE_PLAYABLE_HINT"
        const val EXTRA_CONTENT_STYLE_BROWSABLE_HINT_LEGACY = "androidx.media.utils.CONTENT_STYLE_BROWSABLE_HINT"
        const val EXTRA_CONTENT_STYLE_PLAYABLE_HINT_LEGACY = "androidx.media.utils.CONTENT_STYLE_PLAYABLE_HINT"
        const val CONTENT_STYLE_LIST_ITEM_HINT_VALUE = 1
        const val CONTENT_STYLE_GRID_ITEM_HINT_VALUE = 4

        val AUDIO_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        /** Length of a FLAC STREAMINFO block, which the format fixes at 34 bytes. */
        const val STREAM_INFO_BYTES = 34

        const val CHANNEL_ID = "melodrift_playback"
        const val SESSION_ID = "MelodriftPlayback"

        /** How often played-seconds are sampled off the player. */
        const val PROGRESS_SAMPLE_MS = 5_000L

        /** Bounds on a track's normalization gain, in millibels. */
        const val MIN_LOUDNESS_GAIN_MB = -1500
        const val MAX_LOUDNESS_GAIN_MB = 300

        /** Shortest gap "skip silence" is allowed to touch. */
        const val MIN_SILENCE_US = 1_000_000L

        /** How long the loop mix waits for a song's synced lyrics before planning on the vocal mask. */
        const val LOOP_MIX_LYRICS_TIMEOUT_MS = 10_000L

        /** Past any song, so the byte ceiling is what stops loading. */
        const val FAR_BUFFER_MS = 15 * 60 * 1000

        /** ~6 minutes at 160kbps: a whole track, for all but the longest. */
        const val FAR_BUFFER_BYTES = 8 * 1024 * 1024

        /**
         * A short nudge backwards, and no more: this shares the byte ceiling
         * above with the read-ahead it would otherwise starve.
         */
        const val BACK_BUFFER_MS = 30 * 1000

        /** Enough to cover the decoder's own latency, not seconds of dead air. */
        const val START_PLAYBACK_MS = 500

        /** More room after a stall than at the start — see the load control. */
        const val RESUME_PLAYBACK_MS = 2_000

        /** How many times one track is picked up off the floor — see [recoverFrom]. */
        const val MAX_RECOVERIES = 2

        /** How many tracks in a row may be skipped for a plain playback error. */
        const val MAX_CONSECUTIVE_SKIPS = 4

        /** Pause before retrying a local file open error. */
        const val RECOVERY_DELAY_MS = 350L

        /** Avoid hammering the radio endpoint while an empty AutoPlay queue heals. */
        const val AUTOPLAY_EMPTY_REFRESH_DELAY_MS = 2_000L

        /** One quick fresh request first; then the watchdog below. */
        const val MAX_AUTOPLAY_EMPTY_REFRESHES = 1

        const val AUTOPLAY_WATCHDOG_MS = 15_000L
    }
}

/**
 * The stock renderers, plus FFmpeg after the MediaCodec one.
 *
 * FFmpeg comes last so it only gets a track no platform decoder takes: AC-4
 * and Dolby Digital (Plus, Atmos) on phones without Dolby's own decoder. Atmos
 * then plays as its 5.1 bed, folded down to stereo — the object layer needs
 * Dolby's decoder, which is the only thing that can read it. Same sink as the
 * MediaCodec renderer, so the DSP chain and the precision path see no
 * difference between the two.
 *
 * ALAC goes to FFmpeg on every device, because MediaCodec is never offered
 * it ([withoutUnreliablePlatformDecoders]). AC-4 tries the platform decoder
 * first, Dolby's where the phone has it, and falls to FFmpeg only where none
 * claims it. Samsung ships no ALAC codec, which is where FFmpeg
 * was proved; Qualcomm vendor images ship `c2.qti.alac.sw.decoder`, which
 * released itself on its first input buffer (realme RMX3842, Android 16) and
 * misreports position on the tracks it does play. A codec that fails mid-
 * playback is never retried on the next renderer — the track just falls to
 * YouTube — so the only fix is not to start there. Nothing is given up: the
 * vendor codec is software as well, and lossless decoders agree to the bit.
 *
 * Shared by the real players and the upgrade audition, which must be able to
 * decode whatever it is auditioning or it can never prove it — and with the
 * same decoder, or the proof is of something else.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private open class FfmpegFallbackRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            withoutUnreliablePlatformDecoders(mediaCodecSelector),
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
        out.add(FfmpegAudioRenderer(eventHandler, eventListener, audioSink))
    }
}

/**
 * [selector] with no decoders for ALAC, so `MediaCodecAudioRenderer` reports
 * it unsupported and the track selector hands it to FFmpeg — unless this
 * build's FFmpeg cannot decode it (an ABI it was not built for), where a
 * vendor codec is still better than none. Wraps rather than replaces, so a
 * subclass's own selector (the FLAC one) keeps working underneath.
 *
 * AC-4 is deliberately not excluded: it goes to Android's own AC-4 decoder
 * for Dolby, which is what renders its Atmos. The platform decoders that
 * claim ALAC misbehave mid-track, and a codec that fails mid-playback is
 * never retried on the next renderer — that reasoning never covered AC-4's
 * Dolby decoder.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private fun withoutUnreliablePlatformDecoders(selector: MediaCodecSelector) =
    MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        if (mimeType == MimeTypes.AUDIO_ALAC && ffmpegDecodesAlac) {
            emptyList()
        } else {
            selector.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
        }
    }

/**
 * Asked once per process, and only when such a track is first looked at: the
 * native library then loads on the playback thread, as it did before, rather
 * than on the main thread while a player is built.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private fun supportsFfmpegFormat(mimeType: String): Boolean = FfmpegLibrary.supportsFormat(mimeType)

private val ffmpegDecodesAlac by lazy { supportsFfmpegFormat(MimeTypes.AUDIO_ALAC) }

/**
 * Every lyric setting the service's lyrics depend on, emitting once per real
 * change. The order and the syllable preference pick a different answer from
 * the same providers, so each of them is a reload as much as the switch is.
 */
internal fun lyricsSettingChanges(
    synced: Flow<Boolean>,
    sources: Flow<Set<LyricsSource>>,
    order: Flow<List<LyricsSource>>,
    prioritizeSyllableSync: Flow<Boolean>,
): Flow<List<Any>> = combine(synced, sources, order, prioritizeSyllableSync) { s, src, o, p ->
    listOf(s, src, o, p)
}.distinctUntilChanged()

/** The session wrapper when present, because it routes pause to the active speaker. */
internal fun sleepPauseTarget(sessionPlayer: Player?, localPlayer: Player?): Player? = sessionPlayer ?: localPlayer

/** A valid index even when the player is empty. */
internal fun safeCurrentIndex(current: Int, count: Int): Int =
    if (count <= 0) 0 else current.coerceIn(0, count - 1)

/** Releases old focus owners before starting the replacement player. */
internal fun retireThenStart(oldActive: ExoPlayer, oldSpare: ExoPlayer, newActive: ExoPlayer, playWhenReady: Boolean) {
    oldActive.release()
    oldSpare.release()
    newActive.playWhenReady = playWhenReady
}

/**
 * Whether the user or the platform has granted [controller] media control: an
 * enabled notification listener (Dynamic Island, edge panel and game-booster
 * apps reach the session through getActiveSessions, which requires it) or a
 * holder of MEDIA_CONTENT_CONTROL / STATUS_BAR_SERVICE.
 *
 * Media3 computes the same thing for [MediaSession.ControllerInfo.isTrusted],
 * but it first calls PackageManager.getApplicationInfo on the caller, which
 * throws under Android 11+ package visibility (we declare no <queries>), so
 * every third-party controller comes back untrusted. The listener list and a
 * uid permission check need no package visibility.
 */
@androidx.annotation.OptIn(UnstableApi::class)
private fun Context.holdsMediaControlGrant(controller: MediaSession.ControllerInfo): Boolean {
    if (controller.packageName in NotificationManagerCompat.getEnabledListenerPackages(this)) return true
    // pid is not exposed on ControllerInfo; the check is uid based. Never pass our own pid.
    return listOf(
        "android.permission.MEDIA_CONTENT_CONTROL",
        "android.permission.STATUS_BAR_SERVICE",
    ).any { checkPermission(it, -1, controller.uid) == PackageManager.PERMISSION_GRANTED }
}

/** System/companion controllers that legitimately drive the media session. */
private val TRUSTED_CONTROLLER_PACKAGES = setOf(
    "android",
    "com.android.systemui",
    "com.android.bluetooth",
    "com.google.android.gms",
    "com.google.android.googlequicksearchbox",
    "com.google.android.projection.gearhead",
)

/**
 * Only this app, its system media surfaces, the automotive/assistant
 * controllers, and apps the user granted media control (notification access)
 * may connect. A random installed app must not be able to browse
 * the library or send transport/custom commands.
 */
internal fun isControllerAllowed(
    packageName: String,
    ownPackage: String,
    trusted: Boolean,
    automotive: Boolean,
    autoCompanion: Boolean,
    mediaControlGranted: Boolean = false,
): Boolean = packageName == ownPackage ||
    trusted ||
    mediaControlGranted ||
    automotive ||
    autoCompanion ||
    packageName in TRUSTED_CONTROLLER_PACKAGES

/**
 * Offline-strict Media3 [BitmapLoader] that resolves local `/albumart` track URIs using the same
 * tag/sidecar fallback chain as Coil and avoids returning `null` inside [ListenableFuture] results
 * (which causes Media3's `SizeLimitedBitmapLoader` to throw `Bitmap.getWidth()` NPEs).
 */
@androidx.annotation.OptIn(UnstableApi::class)
private class MelodriftBitmapLoader(context: Context) : BitmapLoader {
    private val appContext = context.applicationContext
    private val executor = DataSourceBitmapLoader.DEFAULT_EXECUTOR_SERVICE.get()
    private val fallback = DataSourceBitmapLoader.Builder(appContext)
        .setExecutorService(executor)
        .setDataSourceFactory(LocalOnlyDataSourceFactory(appContext))
        .setMaximumOutputDimension(NOTIFICATION_ART_PX)
        .build()

    override fun supportsMimeType(mimeType: String): Boolean = fallback.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = fallback.decodeBitmap(data)

    override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap>? {
        val data = metadata.artworkData
        if (data != null) return decodeBitmap(data)
        val uri = metadata.artworkUri
            ?: metadata.extras?.getString(EXTRA_ARTWORK_URL)?.let(Uri::parse)
            ?: return null
        if (LocalArtworkResolver.isKnownMissing(uri)) return null
        return loadBitmap(uri)
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        if (LocalArtworkResolver.isLocalAudioArtUri(uri)) {
            return executor.submit<Bitmap> {
                LocalArtworkResolver.resolveBitmap(appContext, uri, NOTIFICATION_ART_PX)
                    ?: throw AbsentLocalArtworkException
            }
        }
        return fallback.loadBitmap(uri)
    }
}

