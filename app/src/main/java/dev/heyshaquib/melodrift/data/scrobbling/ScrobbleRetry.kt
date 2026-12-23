package dev.heyshaquib.melodrift.data.scrobbling

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.heyshaquib.melodrift.data.DebugLog as Log
import dev.heyshaquib.melodrift.data.model.Song
import dev.heyshaquib.melodrift.data.model.durationMillis
import dev.heyshaquib.melodrift.data.primaryArtist
import dev.heyshaquib.melodrift.data.settings.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Durable WorkManager-backed outbox for Libre.fm and ListenBrainz scrobbles.
 */
object ScrobbleRetry {
    private const val TAG = "ScrobbleRetry"
    private const val PREFS_NAME = "melodrift_scrobble_outbox"
    private const val PREF_KEY = "pending"
    private const val WORK_NAME = "scrobble-outbox"
    private const val RETRY_BACKOFF_SECONDS = 30L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var outbox: ScrobbleOutbox? = null

    @Volatile
    private var appContext: Context? = null

    fun install(context: Context) {
        appContext = context.applicationContext
        if (outbox == null) {
            synchronized(this) {
                if (outbox == null) outbox = ScrobbleOutbox(SharedPreferencesStore(context.applicationContext))
            }
        }
    }

    private fun requireOutbox(): ScrobbleOutbox? {
        val existing = outbox
        if (existing != null) return existing
        val context = appContext ?: return null
        install(context)
        return outbox
    }

    /** Account identifier for Libre.fm / GNU FM, scoped by normalized server endpoint. */
    fun libreFmAccount(): String {
        val sessionKey = AppSettings.librefmSessionKey.value
        if (sessionKey.isBlank()) return ""
        val endpoint = runCatching {
            LibreFM.normalizeEndpoint(AppSettings.librefmEndpoint.value.ifBlank { LibreFM.DEFAULT_API_ENDPOINT })
        }.getOrElse { LibreFM.DEFAULT_API_ENDPOINT }
        val username = AppSettings.librefmUsername.value.trim()
        val id = if (username.isNotEmpty()) username else ScrobbleOutbox.fingerprint(sessionKey)
        return "librefm:${ScrobbleOutbox.fingerprint("$endpoint\u0000$id")}"
    }

    /** Account identifier for ListenBrainz, derived from a fingerprint of the token. */
    fun listenBrainzAccount(): String {
        val token = AppSettings.listenBrainzToken.value
        return if (token.isBlank()) "" else "listenbrainz:${ScrobbleOutbox.fingerprint(token)}"
    }

    suspend fun submitLibreFm(
        artist: String,
        track: String,
        album: String?,
        durationSeconds: Int?,
        timestampSeconds: Long,
    ) {
        if (!ListenBrainzManager.isScrobbleableTrack(track, artist)) return
        val account = libreFmAccount()
        val box = requireOutbox()
        if (account.isBlank() || box == null) return
        val clampedAt = clampListenedAt(timestampSeconds)
        val queued = withContext(Dispatchers.IO) {
            box.enqueue(
                PendingScrobble(
                    provider = ScrobbleProvider.LIBREFM,
                    account = account,
                    artist = artist,
                    track = track,
                    album = album,
                    durationSeconds = durationSeconds,
                    timestampSeconds = clampedAt,
                    listenedAtSeconds = clampedAt,
                    startMs = clampedAt * 1000L,
                    endMs = clampedAt * 1000L,
                ),
            )
        }
        if (queued) flushAsync() else scheduleRetry()
    }

    suspend fun submitListenBrainz(
        song: Song,
        startMs: Long,
        endMs: Long,
        durationMs: Long?,
        primaryArtistOnly: Boolean,
    ) {
        if (!ListenBrainzManager.isScrobbleableTrack(song.title, song.artist)) return
        val account = listenBrainzAccount()
        val box = requireOutbox()
        if (account.isBlank() || box == null) return
        val artist = if (primaryArtistOnly) song.artist.primaryArtist() else song.artist
        val effectiveDurationMs = durationMs?.takeIf { it > 0L } ?: song.durationMillis()
        val durationSeconds = effectiveDurationMs.takeIf { it > 0L }?.div(1000)?.toInt()
        val listenedAt = clampListenedAt(startMs / 1000L)
        val queued = withContext(Dispatchers.IO) {
            box.enqueue(
                PendingScrobble(
                    provider = ScrobbleProvider.LISTENBRAINZ,
                    account = account,
                    artist = artist,
                    track = song.title,
                    album = song.albumName,
                    durationSeconds = durationSeconds,
                    timestampSeconds = listenedAt,
                    listenedAtSeconds = listenedAt,
                    startMs = startMs,
                    endMs = endMs,
                ),
            )
        }
        if (queued) flushAsync() else scheduleRetry()
    }

    fun flushAsync() {
        scope.launch { flush() }
    }

    suspend fun flush() {
        val box = requireOutbox() ?: return
        val scrobblingAvailable = AppSettings.scrobblingAvailable
        val libreFm = if (
            scrobblingAvailable &&
            AppSettings.librefmEnabled.value &&
            AppSettings.librefmScrobbleEnabled.value
        ) {
            libreFmAccount()
        } else {
            ""
        }
        val listenBrainz = if (scrobblingAvailable && AppSettings.listenBrainzEnabled.value) {
            listenBrainzAccount()
        } else {
            ""
        }
        val accounts = buildSet {
            if (libreFm.isNotBlank()) add(libreFm)
            if (listenBrainz.isNotBlank()) add(listenBrainz)
        }

        withContext(Dispatchers.IO) { box.retainAccounts(accounts) }
        if (accounts.isEmpty()) return

        val result = box.drain(accounts) { event -> deliver(event) }
        if (result.sent > 0 || result.dropped > 0) {
            Log.d(TAG, "scrobble drain: sent=${result.sent} dropped=${result.dropped} retrying=${result.retrying}")
        }
        if (result.remaining > 0) scheduleRetry()
    }

    fun pendingCount(): Int = requireOutbox()?.pendingCount() ?: 0

    fun clearLibreFm() {
        requireOutbox()?.clearProvider(ScrobbleProvider.LIBREFM)
    }

    fun clearListenBrainz() {
        requireOutbox()?.clearProvider(ScrobbleProvider.LISTENBRAINZ)
    }

    fun clearAll() {
        requireOutbox()?.let {
            it.clearProvider(ScrobbleProvider.LIBREFM)
            it.clearProvider(ScrobbleProvider.LISTENBRAINZ)
        }
    }

    private suspend fun deliver(event: PendingScrobble): ScrobbleDelivery = when (event.provider) {
        ScrobbleProvider.LIBREFM -> LibreFM.scrobble(
            artist = event.artist,
            track = event.track,
            timestamp = event.timestampSeconds,
            album = event.album,
            duration = event.durationSeconds,
        ).fold(
            onSuccess = { ScrobbleDelivery.Sent },
            onFailure = { classifyLibreFm(it) },
        )

        ScrobbleProvider.LISTENBRAINZ -> {
            val token = AppSettings.listenBrainzToken.value
            if (token.isBlank()) {
                ScrobbleDelivery.Permanent("signed out")
            } else {
                val code = ListenBrainzManager.submitListen(
                    token = token,
                    artist = event.artist,
                    track = event.track,
                    album = event.album,
                    durationSeconds = event.durationSeconds,
                    startMs = event.startMs,
                    endMs = event.endMs,
                    listenedAtSeconds = event.listenedAtSeconds,
                )
                classifyListenBrainz(code)
            }
        }
    }

    internal fun classifyLibreFm(failure: Throwable): ScrobbleDelivery {
        val code = (failure as? LibreFM.LibreFmException)?.code
        val reason = failure.message ?: failure::class.java.simpleName
        return when {
            code == null -> ScrobbleDelivery.Transient(reason)
            code == 29 || code == 429 -> ScrobbleDelivery.Transient("rate limited", RETRY_AFTER_RATE_LIMIT_MS)
            code == 408 || code in 500..599 -> ScrobbleDelivery.Transient(reason)
            code == 8 || code == 11 || code == 16 -> ScrobbleDelivery.Transient(reason)
            code == 4 || code == 9 || code == 10 || code == 13 || code == 26 ->
                ScrobbleDelivery.Permanent(reason)
            code in 400..499 -> ScrobbleDelivery.Permanent(reason)
            else -> ScrobbleDelivery.Permanent(reason)
        }
    }

    internal fun classifyListenBrainz(code: Int): ScrobbleDelivery = when {
        code in 200..299 -> ScrobbleDelivery.Sent
        code == ListenBrainzManager.HTTP_TRANSPORT_FAILURE -> ScrobbleDelivery.Transient("no response")
        code == 429 -> ScrobbleDelivery.Transient("rate limited", RETRY_AFTER_RATE_LIMIT_MS)
        code == 401 || code == 403 -> ScrobbleDelivery.Permanent("token rejected")
        code == 408 || code in 500..599 -> ScrobbleDelivery.Transient("HTTP $code")
        code in 400..499 -> ScrobbleDelivery.Permanent("HTTP $code")
        else -> ScrobbleDelivery.Transient("HTTP $code")
    }

    private fun scheduleRetry() {
        val context = appContext ?: return
        val request = OneTimeWorkRequestBuilder<ScrobbleRetryWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, RETRY_BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        runCatching {
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }.onFailure { Log.w(TAG, "could not schedule scrobble retry: ${it.message}") }
    }

    private fun clampListenedAt(seconds: Long): Long {
        if (seconds >= MIN_LISTEN_TIMESTAMP) return seconds
        return System.currentTimeMillis() / 1000L
    }

    private const val MIN_LISTEN_TIMESTAMP = 1_033_430_400L
    private const val RETRY_AFTER_RATE_LIMIT_MS = 15 * 60 * 1000L

    private class SharedPreferencesStore(
        context: Context,
    ) : ScrobbleStore {
        private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        override fun read(): String? = prefs.getString(PREF_KEY, null)

        @SuppressLint("ApplySharedPref")
        override fun write(text: String) {
            // Outbox persistence must be durable before work returns or process exits.
            prefs.edit(commit = true) { putString(PREF_KEY, text) }
        }
    }
}

/** WorkManager's background wake-up worker for retrying queued scrobbles once online. */
class ScrobbleRetryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        ScrobbleRetry.install(applicationContext)
        return try {
            ScrobbleRetry.flush()
            if (ScrobbleRetry.pendingCount() > 0) Result.retry() else Result.success()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: IOException) {
            Result.retry()
        }
    }
}
