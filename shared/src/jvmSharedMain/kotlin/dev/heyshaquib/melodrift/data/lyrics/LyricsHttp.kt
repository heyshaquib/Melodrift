package dev.heyshaquib.melodrift.data.lyrics

import dev.heyshaquib.melodrift.data.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

private const val LYRICS_TIMEOUT_SECONDS = 6L

internal const val LYRICS_AGENT = "Melodrift (https://github.com/heyshaquib/melodrift)"

val lyricsJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * Per-provider fetch outcome tracker carried on coroutine context so
 * [LyricsRepository] can tell a definitive provider miss (e.g. 404 / empty)
 * from a transient offline/network/5xx failure.
 */
internal class LyricsFetchContext : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<LyricsFetchContext>

    @Volatile
    var transientError: Boolean = false

    @Volatile
    var definitiveAnswer: Boolean = false

    fun recordFrom(other: LyricsFetchContext) {
        if (other.transientError) transientError = true
        if (other.definitiveAnswer) definitiveAnswer = true
    }
}

private val defaultLyricsClient: OkHttpClient by lazy {
    Http.client.newBuilder()
        .callTimeout(LYRICS_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .connectTimeout(3, TimeUnit.SECONDS)
        .build()
}

private val DEFAULT_HEADERS = mapOf(
    "User-Agent" to LYRICS_AGENT,
    "Accept" to "application/json",
)

/**
 * Executes an allowlisted HTTPS GET request cooperatively on [Dispatchers.IO],
 * propagating [CancellationException] and recording transient network/server
 * failures into any active [LyricsFetchContext].
 */
internal suspend fun lyricsHttpGet(
    url: String,
    httpClient: OkHttpClient = defaultLyricsClient,
    headers: Map<String, String> = DEFAULT_HEADERS,
): String? = withContext(Dispatchers.IO) {
    coroutineContext.ensureActive()
    val fetchCtx = currentCoroutineContext()[LyricsFetchContext]
    val request = Request.Builder()
        .url(url)
        .apply { headers.forEach { (name, value) -> header(name, value) } }
        .build()
    val call = httpClient.newCall(request)
    val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
        if (cause is CancellationException) runCatching { call.cancel() }
    }
    try {
        call.execute().use { response ->
            when {
                response.isSuccessful -> {
                    fetchCtx?.definitiveAnswer = true
                    response.body.string()
                }
                response.code == 408 || response.code == 429 || response.code >= 500 -> {
                    fetchCtx?.transientError = true
                    null
                }
                else -> {
                    fetchCtx?.definitiveAnswer = true
                    null
                }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: IOException) {
        coroutineContext.ensureActive()
        fetchCtx?.transientError = true
        null
    } finally {
        cancelHandle?.dispose()
    }
}

/** Blocking body of a successful GET, or null on any non-cancellation failure. */
internal fun lyricsGet(url: String): String? = try {
    val request = Request.Builder().url(url)
        .header("User-Agent", LYRICS_AGENT)
        .header("Accept", "application/json")
        .build()
    defaultLyricsClient.newCall(request).execute().use { response ->
        if (response.isSuccessful) response.body.string() else null
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}
