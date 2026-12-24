package dev.heyshaquib.melodrift.data

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.ExecutorService
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp transport for Melodrift's allowlisted HTTPS endpoints
 * (online lyrics providers, live translation, and Libre.fm / ListenBrainz).
 *
 * Audio playback and Coil image loading remain strictly offline.
 */
object Http {

    /**
     * The dispatcher's thread pool, which nothing outside this object can shut down.
     *
     * Ktor's OkHttp engine, on [io.ktor.client.HttpClient.close], shuts down the
     * dispatcher executor of the client it built from `preconfigured`. That client
     * comes from `newBuilder()`, so it shares this app-wide dispatcher. Closing any
     * short-lived Ktor client (such as scrobbling auth lookups or single requests)
     * would otherwise leave every later async HTTP call failing with "executor rejected"
     * until the process died. Shutdown is a no-op here, so the pool lives as long as
     * the process does. Its threads still die after a minute idle.
     */
    private class ProcessLifetimeExecutor(
        private val delegate: ExecutorService,
    ) : AbstractExecutorService() {
        override fun execute(command: Runnable) = delegate.execute(command)
        override fun shutdown() = Unit
        override fun shutdownNow(): MutableList<Runnable> = mutableListOf()
        override fun isShutdown() = false
        override fun isTerminated() = false
        override fun awaitTermination(timeout: Long, unit: TimeUnit) = false
    }

    private val dispatcherExecutor: ExecutorService = ProcessLifetimeExecutor(
        // OkHttp's own default pool: unbounded, no queue, idle threads reaped.
        ThreadPoolExecutor(0, Int.MAX_VALUE, 60, TimeUnit.SECONDS, SynchronousQueue()) { task ->
            Thread(task, "OkHttp Dispatcher").apply { isDaemon = false }
        },
    )

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .dispatcher(Dispatcher(dispatcherExecutor).apply { maxRequestsPerHost = 16 })
        .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
        .build()

    val transportClient: OkHttpClient = baseClient

    val client: OkHttpClient = baseClient
}
