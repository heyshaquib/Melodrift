package dev.heyshaquib.melodrift

import dev.heyshaquib.melodrift.data.scrobbling.LibreFM
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Libre.fm / GNU FM sign-in polling and HTTPS endpoint normalization. */
class LibrefmSignInTest {

    private val approved = LibreFM.Authentication(LibreFM.Session(name = "listener", key = "sk", subscriber = 0))

    private fun refused(code: Int) = Result.failure<LibreFM.Authentication>(LibreFM.LibreFmException(code, "no"))

    @Test
    fun `keeps asking until the token is approved`() = runTest {
        var asked = 0
        val result = LibreFM.awaitSession("t", pollMs = 1) {
            asked++
            if (asked < 3) refused(LibreFM.ERROR_TOKEN_UNAUTHORIZED) else Result.success(approved)
        }
        assertEquals(3, asked)
        assertEquals("sk", result.getOrThrow().session.key)
    }

    @Test
    fun `a dropped connection while switching apps is not the end`() = runTest {
        var asked = 0
        val result = LibreFM.awaitSession("t", pollMs = 1) {
            asked++
            if (asked == 1) Result.failure(IOException("offline")) else Result.success(approved)
        }
        assertTrue(result.isSuccess)
    }

    @Test
    fun `an expired or rejected token stops at once`() = runTest {
        var asked = 0
        val result = LibreFM.awaitSession("t", pollMs = 1) {
            asked++
            refused(LibreFM.ERROR_TOKEN_EXPIRED)
        }
        assertEquals(1, asked)
        assertEquals(LibreFM.ERROR_TOKEN_EXPIRED, (result.exceptionOrNull() as LibreFM.LibreFmException).code)
    }

    @Test
    fun `never approved times out as expired`() = runTest {
        val result = LibreFM.awaitSession("t", pollMs = 5, timeoutMs = 20) {
            refused(LibreFM.ERROR_TOKEN_UNAUTHORIZED)
        }
        assertEquals(LibreFM.ERROR_TOKEN_EXPIRED, (result.exceptionOrNull() as LibreFM.LibreFmException).code)
    }

    @Test
    fun `which answers mean not yet`() {
        assertTrue(LibreFM.isAwaitingApproval(refused(14)))
        assertTrue(LibreFM.isAwaitingApproval(refused(503)))
        assertFalse(LibreFM.isAwaitingApproval(refused(15)))
        assertFalse(LibreFM.isAwaitingApproval(refused(33)))
        assertFalse(LibreFM.isAwaitingApproval(Result.success(approved)))
    }

    @Test
    fun `normalizes https gnu fm endpoints and rejects insecure or malformed urls`() {
        assertEquals("https://libre.fm/2.0/", LibreFM.normalizeEndpoint("https://libre.fm"))
        assertEquals("https://libre.fm/2.0/", LibreFM.normalizeEndpoint("  https://libre.fm/2.0/ "))
        assertEquals("https://gnu.example.org/api/2.0/", LibreFM.normalizeEndpoint("https://gnu.example.org/api/2.0"))

        val rejected = listOf(
            "http://libre.fm/2.0/",
            "ftp://libre.fm/2.0/",
            "https:///2.0/",
            "https://libre.fm/2.0/?q=1",
            "https://libre.fm/2.0/#frag",
            "not a url",
        )
        rejected.forEach { bad ->
            assertTrue("Expected failure for $bad", runCatching { LibreFM.normalizeEndpoint(bad) }.isFailure)
        }
    }

    @Test
    fun `getAuthUrl derives api auth route on configured gnu fm host`() {
        val previous = LibreFM.currentConfig()
        try {
            LibreFM.configure(endpoint = "https://fm.example.org/custom/2.0/")
            val url = LibreFM.getAuthUrl("tok123")
            assertEquals(
                "https://fm.example.org/api/auth?api_key=${LibreFM.DEFAULT_CLIENT_KEY}&token=tok123",
                url,
            )
        } finally {
            LibreFM.configure(
                endpoint = previous.endpoint,
                apiKey = previous.apiKey,
                secret = previous.secret,
                sessionKey = previous.sessionKey,
            )
        }
    }
}
