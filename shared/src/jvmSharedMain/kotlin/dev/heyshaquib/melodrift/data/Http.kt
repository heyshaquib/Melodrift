package dev.heyshaquib.melodrift.data

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp transport for Melodrift's allowlisted HTTPS endpoints
 * (online lyrics providers, live translation, and Libre.fm / ListenBrainz).
 *
 * Audio playback and Coil image loading remain strictly offline.
 */
object Http {

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = 16 })
        .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
        .build()

    val transportClient: OkHttpClient = baseClient

    val client: OkHttpClient = baseClient
}
