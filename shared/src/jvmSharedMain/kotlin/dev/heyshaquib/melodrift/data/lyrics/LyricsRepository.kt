package dev.heyshaquib.melodrift.data.lyrics

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates online lyrics lookup across allowlisted metadata/ISRC sources.
 *
 * Every enabled online source is raced concurrently, while answers are resolved
 * strictly in [order] so lower-priority hits never shadow higher-priority sources
 * still in flight. [LyricsSource.GENIUS] starts lazily only if higher-priority
 * synced sources miss.
 */
object LyricsRepository {

    /** Lyrics, and which source they turned out to come from. */
    data class Result(val source: LyricsSource, val lines: List<LyricLine>)

    suspend fun lyrics(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String? = null,
        sources: Set<LyricsSource> = LyricsSource.entries.toSet(),
        order: List<LyricsSource> = LyricsSource.entries,
        prioritizeSyllableSync: Boolean = false,
        isrc: String? = null,
        onSourceStarted: ((LyricsSource) -> Unit)? = null,
        onSourceResult: ((LyricsSource, Result?) -> Unit)? = null,
        onSourceCancelled: ((LyricsSource) -> Unit)? = null,
        onSourceError: ((LyricsSource) -> Unit)? = null,
    ): Result? {
        if (sources.size <= 1) {
            return lookup(
                videoId = videoId,
                title = title,
                artist = artist,
                durationMs = durationMs,
                album = album,
                sources = sources,
                order = order,
                prioritizeSyllableSync = prioritizeSyllableSync,
                isrc = isrc,
                onSourceStarted = onSourceStarted,
                onSourceResult = onSourceResult,
                onSourceCancelled = onSourceCancelled,
                onSourceError = onSourceError,
            )
        }
        val answer = CompletableDeferred<Result?>()
        recent[videoId] = answer
        return try {
            lookup(
                videoId = videoId,
                title = title,
                artist = artist,
                durationMs = durationMs,
                album = album,
                sources = sources,
                order = order,
                prioritizeSyllableSync = prioritizeSyllableSync,
                isrc = isrc,
                onSourceStarted = onSourceStarted,
                onSourceResult = onSourceResult,
                onSourceCancelled = onSourceCancelled,
                onSourceError = onSourceError,
            ).also { answer.complete(it) }
        } catch (error: Throwable) {
            recent.remove(videoId, answer)
            answer.cancel()
            throw error
        }
    }

    fun recent(videoId: String): Deferred<Result?>? = recent[videoId]

    private const val SHARED = 30
    private val recent: MutableMap<String, CompletableDeferred<Result?>> =
        Collections.synchronizedMap(
            object : LinkedHashMap<String, CompletableDeferred<Result?>>(SHARED, 0.75f, true) {
                override fun removeEldestEntry(
                    eldest: Map.Entry<String, CompletableDeferred<Result?>>,
                ) = size > SHARED
            },
        )

    private suspend fun lookup(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        sources: Set<LyricsSource>,
        order: List<LyricsSource>,
        prioritizeSyllableSync: Boolean,
        isrc: String?,
        onSourceStarted: ((LyricsSource) -> Unit)?,
        onSourceResult: ((LyricsSource, Result?) -> Unit)?,
        onSourceCancelled: ((LyricsSource) -> Unit)?,
        onSourceError: ((LyricsSource) -> Unit)?,
    ): Result? = coroutineScope {
        val sequence = (order + LyricsSource.offered)
            .distinct()
            .filter {
                it in sources &&
                    !it.hidden &&
                    it != LyricsSource.EMBEDDED &&
                    it != LyricsSource.LOCAL_FILE
            }
        if (sequence.isEmpty()) return@coroutineScope null

        val searchTitle = title.forLyricsSearch()
        val searchArtist = artist.artistForLyricsSearch()

        val known = isrc?.takeIf { it.isNotBlank() } ?: isrcs[videoId]
        val hit = if (known == null) {
            identify(videoId, searchTitle, searchArtist, durationMs, album, sequence)
        } else {
            null
        }
        val recording = known ?: hit?.isrc?.takeIf { it.isNotBlank() }
        val documents = SharedDocuments(this)

        val racing: List<Pair<LyricsSource, Deferred<Result?>>> = sequence.map { source ->
            val startMode = if (source == LyricsSource.GENIUS) CoroutineStart.LAZY else CoroutineStart.DEFAULT
            val fetchContext = LyricsFetchContext()
            source to async(Dispatchers.IO + fetchContext, start = startMode) {
                onSourceStarted?.invoke(source)
                try {
                    val found = fetch(
                        source = source,
                        videoId = videoId,
                        title = searchTitle,
                        artist = searchArtist,
                        durationMs = durationMs,
                        album = album,
                        isrc = recording,
                        hit = hit,
                        get = { url -> documents.get(url, fetchContext) },
                    )?.let { result(source, it) }
                    if (found == null && fetchContext.transientError && !fetchContext.definitiveAnswer) {
                        onSourceError?.invoke(source)
                    } else {
                        onSourceResult?.invoke(source, found)
                    }
                    found
                } catch (cancelled: CancellationException) {
                    onSourceCancelled?.invoke(source)
                    throw cancelled
                } catch (_: Exception) {
                    if (fetchContext.transientError && !fetchContext.definitiveAnswer) {
                        onSourceError?.invoke(source)
                    } else {
                        onSourceResult?.invoke(source, null)
                    }
                    null
                }
            }
        }

        try {
            pick(racing.map { (source, job) -> source to suspend { job.await() } }, prioritizeSyllableSync)
        } finally {
            racing.forEach { it.second.cancel() }
            documents.cancel()
        }
    }

    /**
     * Picks the highest-priority word-synced result; failing that, the first
     * line-synced one; failing that, the first plain one.
     */
    internal suspend fun pick(
        racing: List<Pair<LyricsSource, suspend () -> Result?>>,
        prioritizeSyllableSync: Boolean,
    ): Result? {
        var lineSynced: Result? = null
        var plain: Result? = null
        for ((source, await) in racing) {
            if ((lineSynced ?: plain) != null && source == LyricsSource.GENIUS) continue
            val found = try {
                await()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } ?: continue
            if (found.lines.any { it.isWordSynced }) return found
            if (found.lines.any { it.timeMs > 0 }) {
                if (!prioritizeSyllableSync) return found
                if (lineSynced == null) lineSynced = found
            } else if (plain == null) {
                plain = found
            }
        }
        return lineSynced ?: plain
    }

    private suspend fun fetch(
        source: LyricsSource,
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        isrc: String?,
        hit: BiniLyrics.Hit?,
        get: suspend (String) -> String?,
    ): List<LyricLine>? {
        val found = when (source) {
            LyricsSource.EMBEDDED, LyricsSource.LOCAL_FILE -> null
            LyricsSource.LRC_RED -> LrcRed.lyrics(title, artist, durationMs, isrc, get)
            LyricsSource.BETTER_LYRICS -> BetterLyrics.lyrics(title, artist, durationMs, album)
            LyricsSource.BETTER_LYRICS_PORTATO -> BetterLyrics.portato(title, artist, durationMs, album)
            LyricsSource.LYRICS_PLUS -> LyricsPlus.lyrics(title, artist, durationMs, album, isrc)
            LyricsSource.BINI_LYRICS ->
                (hit?.let { BiniLyrics.lyricsFor(it, get) }
                    ?: BiniLyrics.lyrics(title, artist, durationMs, album, isrc, get))
                    ?.also { remember(videoId, it.isrc) }
                    ?.lines
            LyricsSource.UNISON -> Unison.lyrics(title, artist, durationMs, album)
            LyricsSource.LRCLIB -> LrcLib.lyrics(title, artist, durationMs)
            LyricsSource.KUGOU -> KuGou.lyrics(title, artist, durationMs, album)
            LyricsSource.GENIUS -> Genius.lyrics(title, artist)
        }
        return found?.takeUnless(KuGou::isInstrumentalNotice)
    }

    private fun result(source: LyricsSource, lines: List<LyricLine>) =
        Result(source, lines.withBackgroundVocals())

    private const val IDENTIFY_TIMEOUT_MS = 2_500L

    private suspend fun identify(
        videoId: String,
        title: String,
        artist: String,
        durationMs: Long,
        album: String?,
        sequence: List<LyricsSource>,
    ): BiniLyrics.Hit? {
        if (LyricsSource.BINI_LYRICS !in sequence) return null
        val hit = withTimeoutOrNull(IDENTIFY_TIMEOUT_MS) {
            try {
                BiniLyrics.identify(title, artist, durationMs, album)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
        if (hit == null) return null
        remember(videoId, hit.isrc)
        return hit
    }

    private const val REMEMBERED = 100

    private val isrcs: MutableMap<String, String> = Collections.synchronizedMap(
        object : LinkedHashMap<String, String>(REMEMBERED, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<String, String>) = size > REMEMBERED
        },
    )

    private fun remember(videoId: String, isrc: String?) {
        if (isrc.isNullOrBlank() || videoId.isEmpty()) return
        isrcs[videoId] = isrc
    }

    private data class SharedDocResult(
        val body: String?,
        val context: LyricsFetchContext,
    )

    private class SharedDocuments(private val scope: CoroutineScope) {
        private val inFlight = ConcurrentHashMap<String, Deferred<SharedDocResult>>()

        suspend fun get(url: String, callerContext: LyricsFetchContext?): String? {
            val res = inFlight.computeIfAbsent(url) {
                val docContext = LyricsFetchContext()
                scope.async(Dispatchers.IO + docContext) {
                    SharedDocResult(lyricsHttpGet(url), docContext)
                }
            }.await()
            callerContext?.recordFrom(res.context)
            return res.body
        }

        fun cancel() = inFlight.values.forEach { it.cancel() }
    }
}
