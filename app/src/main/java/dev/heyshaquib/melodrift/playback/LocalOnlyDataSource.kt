package dev.heyshaquib.melodrift.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ContentDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.RawResourceDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * Strict local-only Media3 [DataSource.Factory].
 *
 * Accepts only local device schemes (`content://`, `file://`, empty path, or
 * `android.resource://`). Any network or synthetic stream URI fails fast
 * before opening a socket.
 */
@OptIn(UnstableApi::class)
class LocalOnlyDataSourceFactory(context: Context) : DataSource.Factory {

    private val appContext = context.applicationContext

    override fun createDataSource(): DataSource = LocalOnlyDataSource(appContext)
}

@OptIn(UnstableApi::class)
private class LocalOnlyDataSource(private val context: Context) : DataSource {

    private val fileSource by lazy { FileDataSource() }
    private val contentSource by lazy { ContentDataSource(context) }
    private val rawSource by lazy { RawResourceDataSource(context) }
    private val listeners = ArrayList<TransferListener>()
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
        fileSource.addTransferListener(transferListener)
        contentSource.addTransferListener(transferListener)
        rawSource.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        val scheme = uri.scheme?.lowercase()
        val chosen = when (scheme) {
            null, "", "file" -> fileSource
            "content" -> contentSource
            "android.resource", "rawresource" -> rawSource
            else -> throw IOException("Offline-only build blocked non-local URI scheme: ${uri.scheme}")
        }
        active = chosen
        return chosen.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

    override fun getUri(): Uri? = active?.uri

    override fun close() {
        val current = active ?: return
        try {
            current.close()
        } finally {
            active = null
        }
    }
}
