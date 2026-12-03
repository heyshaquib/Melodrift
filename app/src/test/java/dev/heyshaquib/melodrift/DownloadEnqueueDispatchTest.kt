package dev.heyshaquib.melodrift

import dev.heyshaquib.melodrift.download.Downloads
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertNotSame
import org.junit.Test

class DownloadEnqueueDispatchTest {

    @Test
    fun `enqueue decisions never run on the main thread`() {
        assertNotSame(
            Dispatchers.Main,
            Downloads.enqueueDispatcher,
        )
    }
}
