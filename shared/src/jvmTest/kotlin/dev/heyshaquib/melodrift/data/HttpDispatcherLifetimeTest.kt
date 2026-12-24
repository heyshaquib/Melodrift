package dev.heyshaquib.melodrift.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Closing a Ktor client built on the shared transport must not take the app's
 * networking down with it. Ktor's OkHttp engine shuts down the dispatcher of the
 * client it derived from `preconfigured`, and that dispatcher is the app-wide one.
 */
class HttpDispatcherLifetimeTest {

    private lateinit var server: MockWebServer

    @BeforeTest
    fun start() {
        server = MockWebServer()
        server.start()
    }

    @AfterTest
    fun stop() = server.shutdown()

    @Test
    fun closingAKtorClientOnTheSharedTransportLeavesItUsable() = runBlocking {
        repeat(2) { server.enqueue(MockResponse().setBody("ok")) }
        val url = server.url("/").toString()

        // Short-lived request-and-close Ktor client derived from Http.transportClient.
        val shortLived = HttpClient(OkHttp) { engine { preconfigured = Http.transportClient } }
        assertEquals("ok", shortLived.get(url).bodyAsText())
        shortLived.close()
        // The engine shuts the dispatcher down in a coroutine that finishes with its job.
        withTimeout(5_000) { shortLived.engine.coroutineContext[Job]!!.join() }

        assertFalse(Http.transportClient.dispatcher.executorService.isShutdown)
        val longLived = HttpClient(OkHttp) { engine { preconfigured = Http.client } }
        assertEquals("ok", longLived.get(url).bodyAsText())
        longLived.close()
    }
}
