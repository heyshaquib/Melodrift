package dev.heyshaquib.melodrift.playback.smart

import android.content.ContentResolver
import android.media.MediaDataSource
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.util.Log
import java.io.IOException
import java.util.Locale

/**
 * A reader over a local track on the device, for [TrackAnalyzer].
 *
 * Reads go through `pread` rather than seek-then-read, so the descriptor
 * carries no shared position: [android.media.MediaExtractor] jumps around a
 * container freely — header, then trailer, then back — and two reads
 * interfering would present as a corrupt file rather than as a bug.
 */
internal object LocalAudioSource {

    private const val TAG = "MelodriftLocalAudio"

    /** Whether [uri] names a file on the device rather than something to fetch. */
    fun isLocal(uri: Uri): Boolean = when (uri.scheme?.lowercase(Locale.ROOT)) {
        ContentResolver.SCHEME_FILE, ContentResolver.SCHEME_CONTENT -> true
        else -> false
    }

    /**
     * Opens [uri] for random-access reading, or null when it cannot be read.
     *
     * Best-effort like the rest of the analysis: a permission the user has since
     * revoked, a row MediaStore still lists for a file that is gone, a provider
     * that only offers a forward-only stream — all answer null, and the caller
     * falls back to no analysis, which the transition policy already handles as
     * its bottom rung.
     *
     * Callers must [MediaDataSource.close] the result.
     */
    fun open(resolver: ContentResolver, uri: Uri): MediaDataSource? {
        val descriptor = runCatching { resolver.openFileDescriptor(uri, "r") }
            .onFailure { Log.w(TAG, "Cannot open $uri for analysis", it) }
            .getOrNull() ?: return null
        val size = descriptor.statSize
        if (size <= 0L) {
            // A pipe or a socket, which a provider is free to hand back and an
            // extractor cannot work with: parsing a container means seeking
            // around it, not reading it once forwards.
            Log.w(TAG, "Skipping $uri for analysis: not a seekable file")
            runCatching { descriptor.close() }
            return null
        }
        return Source(descriptor, size)
    }

    private class Source(
        private val descriptor: ParcelFileDescriptor,
        private val length: Long,
    ) : MediaDataSource() {

        override fun getSize(): Long = length

        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position < 0 || position >= length) return -1
            if (size <= 0) return 0
            // Clamped rather than left to the kernel, so a read straddling the
            // end returns the bytes that exist instead of whatever a short read
            // happened to give back.
            val wanted = minOf(size.toLong(), length - position).toInt()
            return try {
                // pread, not seek-then-read: the descriptor's file offset is
                // shared state, and the extractor reads a container out of order.
                Os.pread(descriptor.fileDescriptor, buffer, offset, wanted, position)
                    // Zero is end of stream, which [MediaDataSource] states as -1.
                    .takeIf { it > 0 } ?: -1
            } catch (error: ErrnoException) {
                throw IOException("pread of $length bytes at $position failed", error)
            }
        }

        override fun close() {
            runCatching { descriptor.close() }
        }
    }
}
