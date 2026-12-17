package dev.heyshaquib.melodrift.data.scrobbling

import dev.heyshaquib.melodrift.data.Http
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.Parameters
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

/**
 * Audioscrobbler v2.0 client for Libre.fm and compatible HTTPS GNU FM instances.
 *
 * GNU FM accepts any 32-character client `api_key` and `api_sig` without requiring
 * proprietary per-developer registration, so zero build secrets are needed.
 */
object LibreFM {
    const val DEFAULT_API_ENDPOINT = "https://libre.fm/2.0/"
    const val DEFAULT_CLIENT_KEY = "melodrift00000000000000000000000"
    const val DEFAULT_CLIENT_SECRET = "melodrift00000000000000000000000"

    @Serializable
    data class Session(val name: String, val key: String, val subscriber: Int = 0)

    @Serializable
    data class Authentication(val session: Session)

    @Serializable
    data class TokenResponse(val token: String)

    @Serializable
    data class LibreFmError(val error: Int, val message: String)

    data class RuntimeConfig(
        val endpoint: String,
        val apiKey: String,
        val secret: String,
        val sessionKey: String?,
    )

    @Volatile
    private var runtimeConfig = RuntimeConfig(
        endpoint = DEFAULT_API_ENDPOINT,
        apiKey = DEFAULT_CLIENT_KEY,
        secret = DEFAULT_CLIENT_SECRET,
        sessionKey = null,
    )

    var sessionKey: String?
        get() = runtimeConfig.sessionKey
        set(value) {
            runtimeConfig = runtimeConfig.copy(sessionKey = value)
        }

    private val json = Json {
        isLenient = true
        ignoreUnknownKeys = true
    }

    private val client by lazy {
        HttpClient(OkHttp) {
            // Scrobbles follow the shared transport pool and timeouts.
            engine { preconfigured = Http.transportClient }
            install(ContentNegotiation) {
                json(json)
            }
            expectSuccess = false
        }
    }

    private fun Map<String, String>.apiSig(secret: String): String {
        val sorted = toSortedMap()
        val toHash = sorted.entries.joinToString("") { it.key + it.value } + secret
        val digest = MessageDigest.getInstance("MD5").digest(toHash.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    private fun HttpRequestBuilder.libreFmParams(
        method: String,
        apiKey: String,
        secret: String,
        sessionKey: String? = null,
        extra: Map<String, String> = emptyMap(),
        format: String = "json",
    ) {
        headers.append(HttpHeaders.UserAgent, "Melodrift (https://github.com/heyshaquib/melodrift)")
        val paramsForSig = mutableMapOf(
            "method" to method,
            "api_key" to apiKey,
        ).apply {
            sessionKey?.let { put("sk", it) }
            putAll(extra)
        }
        val apiSig = paramsForSig.apiSig(secret)

        setBody(
            FormDataContent(
                Parameters.build {
                    paramsForSig.forEach { (key, value) -> append(key, value) }
                    append("api_sig", apiSig)
                    append("format", format)
                },
            ),
        )
    }

    suspend fun getToken() = runCatching {
        postAndDecode<TokenResponse>(method = "auth.getToken")
    }

    suspend fun getSession(token: String) = runCatching {
        postAndDecode<Authentication>(
            method = "auth.getSession",
            extra = mapOf("token" to token),
        )
    }

    fun getAuthUrl(token: String): String {
        val config = runtimeConfig
        val endpointUri = URI(config.endpoint)
        val encodedKey = URLEncoder.encode(config.apiKey, "UTF-8")
        val encodedToken = URLEncoder.encode(token, "UTF-8")
        return URI(
            endpointUri.scheme,
            endpointUri.userInfo,
            endpointUri.host,
            endpointUri.port,
            "/api/auth",
            "api_key=$encodedKey&token=$encodedToken",
            null,
        ).toString()
    }

    /**
     * Waits for the listener to approve [token] in their browser on [getAuthUrl],
     * polling until approval or expiry.
     */
    suspend fun awaitSession(
        token: String,
        pollMs: Long = 2_500L,
        timeoutMs: Long = 10 * 60_000L,
        ask: suspend (token: String) -> Result<Authentication> = { getSession(it) },
    ): Result<Authentication> {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (true) {
            val result = ask(token)
            if (!isAwaitingApproval(result)) return result
            if (System.currentTimeMillis() + pollMs > deadline) {
                return Result.failure(LibreFmException(ERROR_TOKEN_EXPIRED, "Sign-in timed out"))
            }
            kotlinx.coroutines.delay(pollMs)
        }
    }

    internal fun isAwaitingApproval(result: Result<*>): Boolean {
        val failure = result.exceptionOrNull() ?: return false
        val code = (failure as? LibreFmException)?.code ?: return true
        return code == ERROR_TOKEN_UNAUTHORIZED || code == 8 || code == 11 || code == 16 || code in 500..599
    }

    /** `auth.getSession` before the listener has approved the token. */
    const val ERROR_TOKEN_UNAUTHORIZED = 14

    /** Token expired before approval. */
    const val ERROR_TOKEN_EXPIRED = 15

    class LibreFmException(
        val code: Int,
        override val message: String,
    ) : Exception(message)

    suspend fun updateNowPlaying(
        artist: String,
        track: String,
        album: String? = null,
        trackNumber: Int? = null,
        duration: Int? = null,
    ) = runCatching {
        postAndRead(
            method = "track.updateNowPlaying",
            sessionKey = requireSessionKey(),
            extra = buildMap {
                put("artist", artist)
                put("track", track)
                album?.takeIf { it.isNotBlank() }?.let { put("album", it) }
                trackNumber?.let { put("trackNumber", it.toString()) }
                duration?.takeIf { it > 0 }?.let { put("duration", it.toString()) }
            },
        )
    }

    suspend fun scrobble(
        artist: String,
        track: String,
        timestamp: Long,
        album: String? = null,
        trackNumber: Int? = null,
        duration: Int? = null,
    ) = runCatching {
        postAndRead(
            method = "track.scrobble",
            sessionKey = requireSessionKey(),
            extra = buildMap {
                put("artist[0]", artist)
                put("track[0]", track)
                put("timestamp[0]", timestamp.toString())
                album?.takeIf { it.isNotBlank() }?.let { put("album[0]", it) }
                trackNumber?.let { put("trackNumber[0]", it.toString()) }
                duration?.takeIf { it > 0 }?.let { put("duration[0]", it.toString()) }
            },
        )
    }

    fun configure(
        endpoint: String = DEFAULT_API_ENDPOINT,
        apiKey: String = DEFAULT_CLIENT_KEY,
        secret: String = DEFAULT_CLIENT_SECRET,
        sessionKey: String? = runtimeConfig.sessionKey,
    ) {
        runtimeConfig = RuntimeConfig(
            endpoint = normalizeEndpoint(endpoint.ifBlank { DEFAULT_API_ENDPOINT }),
            apiKey = apiKey.ifBlank { DEFAULT_CLIENT_KEY },
            secret = secret.ifBlank { DEFAULT_CLIENT_SECRET },
            sessionKey = sessionKey?.takeIf { it.isNotBlank() },
        )
    }

    fun currentConfig(): RuntimeConfig = runtimeConfig

    fun isInitialized(): Boolean = runtimeConfig.apiKey.isNotEmpty() && runtimeConfig.secret.isNotEmpty()

    /**
     * Normalizes a Libre.fm / custom GNU FM API endpoint URL.
     *
     * Requires HTTPS to comply with `usesCleartextTraffic="false"` and StrictMode checks.
     */
    fun normalizeEndpoint(endpoint: String): String {
        val uri = URI(endpoint.trim())
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        require(scheme == "https") { "Libre.fm / GNU FM endpoint must use HTTPS" }
        require(!uri.host.isNullOrBlank()) { "Libre.fm / GNU FM endpoint requires a host" }
        require(uri.query == null && uri.fragment == null) { "Libre.fm / GNU FM endpoint cannot contain a query or fragment" }

        val path = uri.path
            ?.takeIf { it.isNotBlank() && it != "/" }
            ?.trimEnd('/')
            ?: "/2.0"

        return URI(
            scheme,
            uri.userInfo,
            uri.host,
            uri.port,
            "$path/",
            null,
            null,
        ).toString()
    }

    private fun requireSessionKey(): String =
        runtimeConfig.sessionKey ?: throw LibreFmException(9, "Session key missing")

    private suspend inline fun <reified T> postAndDecode(
        method: String,
        sessionKey: String? = null,
        extra: Map<String, String> = emptyMap(),
    ): T = json.decodeFromString(
        postAndRead(
            method = method,
            sessionKey = sessionKey,
            extra = extra,
        ),
    )

    private suspend fun postAndRead(
        method: String,
        sessionKey: String? = null,
        extra: Map<String, String> = emptyMap(),
    ): String {
        val config = runtimeConfig
        val response = client.post(config.endpoint) {
            libreFmParams(
                method = method,
                apiKey = config.apiKey,
                secret = config.secret,
                sessionKey = sessionKey,
                extra = extra,
            )
        }
        val responseText = response.bodyAsText()
        if (responseText.contains("\"error\"")) {
            val error = runCatching { json.decodeFromString<LibreFmError>(responseText) }.getOrNull()
            if (error != null) throw LibreFmException(error.error, error.message)
        }
        if (!response.status.isSuccess()) {
            throw LibreFmException(response.status.value, response.status.description)
        }
        return responseText
    }

    const val DEFAULT_SCROBBLE_DELAY_PERCENT = 0.5f
    const val DEFAULT_SCROBBLE_MIN_SONG_DURATION = 30
    const val DEFAULT_SCROBBLE_DELAY_SECONDS = 180
}
