package dev.heyshaquib.melodrift.data.scrobbling

import dev.heyshaquib.melodrift.data.DebugLog as Log
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.durationMillis
import dev.heyshaquib.melodrift.data.primaryArtist
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Playback threshold timer for Libre.fm / GNU FM scrobbling.
 *
 * Tracks [lastDurationSeconds] across pause/resume cycles and delayed `STATE_READY`
 * metadata delivery so Open-With tracks still scrobble reliably once prepared.
 */
class ScrobbleManager(
    private val scope: CoroutineScope,
    var minSongDuration: Int = LibreFM.DEFAULT_SCROBBLE_MIN_SONG_DURATION,
    var scrobbleDelayPercent: Float = LibreFM.DEFAULT_SCROBBLE_DELAY_PERCENT,
    var scrobbleDelaySeconds: Int = LibreFM.DEFAULT_SCROBBLE_DELAY_SECONDS,
) {
    private var scrobbleJob: Job? = null
    private var scrobbleRemainingMillis: Long = 0L
    private var scrobbleTimerStartedAt: Long = 0L
    private var songStartedAt: Long = 0L
    private var songStarted = false
    private var songScrobbled = false
    private var currentSongId: String? = null
    private var lastDurationSeconds: Int = 0

    var useNowPlaying = true
    var usePrimaryArtistOnly = false

    fun destroy() {
        scrobbleJob?.cancel()
        scrobbleJob = null
        scrobbleRemainingMillis = 0L
        scrobbleTimerStartedAt = 0L
        songStartedAt = 0L
        songStarted = false
        songScrobbled = false
        currentSongId = null
        lastDurationSeconds = 0
    }

    fun onSongStart(
        song: Song?,
        durationMs: Long? = null,
    ) {
        if (song == null || !ListenBrainzManager.isScrobbleableTrack(song.title, song.artist)) return
        songStartedAt = System.currentTimeMillis() / 1000L
        songStarted = true
        songScrobbled = false
        currentSongId = song.videoId
        lastDurationSeconds = 0
        startScrobbleTimer(song, durationMs)
        if (useNowPlaying) {
            updateNowPlaying(song, durationMs)
        }
    }

    fun onDurationKnown(
        song: Song?,
        durationMs: Long?,
    ) {
        if (song == null || durationMs == null || durationMs <= 0L) return
        if (!songStarted || songScrobbled || currentSongId != song.videoId) return
        if (lastDurationSeconds > 0 || scrobbleJob != null) return
        startScrobbleTimer(song, durationMs)
        if (useNowPlaying && ListenBrainzManager.isScrobbleableTrack(song.title, song.artist)) {
            updateNowPlaying(song, durationMs)
        }
    }

    fun onSongResume(song: Song) {
        if (!ListenBrainzManager.isScrobbleableTrack(song.title, song.artist)) return
        resumeScrobbleTimer(song)
    }

    fun onSongPause() {
        pauseScrobbleTimer()
    }

    fun onSongStop() {
        stopScrobbleTimer()
        songStarted = false
        songScrobbled = false
        currentSongId = null
        lastDurationSeconds = 0
    }

    private fun resolvedDurationSeconds(song: Song, durationMs: Long?): Int {
        val fromPlayer = durationMs?.takeIf { it > 0L }?.div(1000L)?.toInt() ?: 0
        if (fromPlayer > 0) return fromPlayer
        return (song.durationMillis() / 1000L).toInt().coerceAtLeast(0)
    }

    private fun startScrobbleTimer(
        song: Song,
        durationMs: Long? = null,
    ) {
        scrobbleJob?.cancel()
        scrobbleJob = null
        val durationSeconds = resolvedDurationSeconds(song, durationMs)
        if (durationSeconds <= 0) return
        lastDurationSeconds = durationSeconds

        if (durationSeconds <= minSongDuration) return

        val thresholdMs = (durationSeconds * 1000L * scrobbleDelayPercent).roundToLong()
        scrobbleRemainingMillis = min(thresholdMs, scrobbleDelaySeconds * 1000L)

        if (scrobbleRemainingMillis <= 0L) {
            scrobbleSong(song, durationSeconds)
            return
        }
        scrobbleTimerStartedAt = System.currentTimeMillis()
        scrobbleJob = scope.launch {
            delay(scrobbleRemainingMillis)
            scrobbleSong(song, durationSeconds)
            scrobbleJob = null
        }
    }

    private fun pauseScrobbleTimer() {
        scrobbleJob?.cancel()
        scrobbleJob = null
        if (scrobbleTimerStartedAt != 0L) {
            val elapsed = System.currentTimeMillis() - scrobbleTimerStartedAt
            scrobbleRemainingMillis = (scrobbleRemainingMillis - elapsed).coerceAtLeast(0L)
            scrobbleTimerStartedAt = 0L
        }
    }

    private fun resumeScrobbleTimer(song: Song) {
        if (songScrobbled || scrobbleRemainingMillis <= 0L) return
        scrobbleJob?.cancel()
        val durationSeconds = lastDurationSeconds.takeIf { it > 0 }
            ?: (song.durationMillis() / 1000L).toInt().coerceAtLeast(0)
        scrobbleTimerStartedAt = System.currentTimeMillis()
        scrobbleJob = scope.launch {
            delay(scrobbleRemainingMillis)
            scrobbleSong(song, durationSeconds)
            scrobbleJob = null
        }
    }

    private fun stopScrobbleTimer() {
        scrobbleJob?.cancel()
        scrobbleJob = null
        scrobbleRemainingMillis = 0L
        scrobbleTimerStartedAt = 0L
    }

    private fun scrobbleSong(song: Song, durationSeconds: Int) {
        if (songScrobbled) return
        if (!ListenBrainzManager.isScrobbleableTrack(song.title, song.artist)) return
        songScrobbled = true
        scrobbleRemainingMillis = 0L
        scrobbleTimerStartedAt = 0L
        val scrobbleArtist = song.artist.forScrobble()
        scope.launch {
            runCatching {
                ScrobbleRetry.submitLibreFm(
                    artist = scrobbleArtist,
                    track = song.title,
                    album = song.albumName,
                    durationSeconds = durationSeconds.takeIf { it > 0 },
                    timestampSeconds = songStartedAt,
                )
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                Log.e(TAG, "Failed to queue Libre.fm scrobble: ${song.title}", throwable)
            }
        }
    }

    private fun updateNowPlaying(song: Song, durationMs: Long? = null) {
        if (!ListenBrainzManager.isScrobbleableTrack(song.title, song.artist)) return
        val scrobbleArtist = song.artist.forScrobble()
        val durationSeconds = resolvedDurationSeconds(song, durationMs).takeIf { it > 0 }
        scope.launch {
            LibreFM.updateNowPlaying(
                artist = scrobbleArtist,
                track = song.title,
                album = song.albumName,
                duration = durationSeconds,
            ).onSuccess {
                Log.d(TAG, "Updated Libre.fm now playing: ${song.title}")
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
                Log.e(TAG, "Failed to update Libre.fm now playing: ${song.title}", throwable)
            }
        }
    }

    fun onPlayerStateChanged(
        isPlaying: Boolean,
        song: Song?,
        durationMs: Long? = null,
    ) {
        if (song == null || !ListenBrainzManager.isScrobbleableTrack(song.title, song.artist)) return
        if (isPlaying) {
            if (!songStarted) {
                onSongStart(song, durationMs)
            } else {
                onSongResume(song)
            }
        } else {
            onSongPause()
        }
    }

    private fun String.forScrobble(): String = if (usePrimaryArtistOnly) primaryArtist() else this

    companion object {
        private const val TAG = "ScrobbleManager"
    }
}
