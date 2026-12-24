package dev.heyshaquib.melodrift.playback.smart

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnalysisLogTest {

    @Test
    fun debugMessagesDoNotRouteToWarnSink() {
        val debugs = mutableListOf<String>()
        val warns = mutableListOf<Pair<String, Throwable?>>()
        try {
            AnalysisLog.install(
                debug = { debugs += it },
                warn = { message, error -> warns += message to error },
            )
            AnalysisLog.d("vocal mask 336 frames in 546ms")
            assertEquals(listOf("vocal mask 336 frames in 546ms"), debugs)
            assertTrue(warns.isEmpty())

            val failure: Throwable? = IllegalStateException("boom")
            AnalysisLog.warn("Vocal inference failed", failure)
            assertEquals(listOf("Vocal inference failed" to failure), warns.toList())
        } finally {
            AnalysisLog.install(debug = {}, warn = { _, _ -> })
        }
    }
}
